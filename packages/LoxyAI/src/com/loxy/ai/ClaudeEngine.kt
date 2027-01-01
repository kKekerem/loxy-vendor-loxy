/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Claude, through Anthropic's Messages API. The system image has no Gradle and no SDK jars, so this speaks the HTTP
 * interface directly; the shapes are those of anthropic-version 2026-10-21.
 *
 * [effort]: how much the model thinks before it answers. Loxy AI's short questions run on "low".
 */
class ClaudeEngine(
    private val key: String, private val model: String = FIRST_MODEL, private val effort: String = "low", private val host: String = HOST
) : AiEngine {

    override fun models(): List<AiModel> {
        val c = open("/v1/models?limit=100")
        try {
            val body = JSONObject(read(c))
            val data = body.getJSONArray("data")
            // only those that take what this class sends: a stated effort, and thinking the model itself decides on
            return (0 until data.length()).map { data.getJSONObject(it) }.filter { m ->
                val can = m.optJSONObject("capabilities")
                can?.optJSONObject("effort")?.optJSONObject("low")?.optBoolean("supported") == true &&
                    can.optJSONObject("thinking")?.optJSONObject("types")?.optJSONObject("adaptive")?.optBoolean("supported") == true
            }.map { AiModel(it.getString("id"), it.optString("display_name", it.getString("id"))) }
        } catch (e: IOException) {
            throw AiException(AiFault.NO_NET, e.message)
        } catch (e: JSONException) {
            throw AiException(AiFault.OTHER, e.message)
        } finally {
            c.disconnect()
        }
    }

    override fun ask(history: JSONArray, system: String, tools: List<AiTool>, gone: () -> Boolean, say: (String) -> Unit, does: (String) -> Unit) {
        // a question that needs several tools comes back once per tool; more rounds than this is a loop
        repeat(ROUNDS) {
            val turn = send(history, system, tools, gone, say)
            if (gone()) return
            when (turn.stop) {
                "refusal" -> throw AiException(AiFault.REFUSED)
                "max_tokens" -> {
                    // a tool whose input was cut is not run; the text that came stays
                    history.put(message("assistant", turn.textOnly()))
                    throw AiException(AiFault.CUT)
                }
            }
            history.put(message("assistant", turn.blocks()))
            if (turn.stop != "tool_use") return
            val results = JSONArray()
            for (b in turn.parts) {
                if (b.type != "tool_use") continue
                results.put(run(b, tools, does))
            }
            history.put(message("user", results))
        }
        throw AiException(AiFault.OTHER, "too many rounds")
    }

    private fun run(b: ClaudeStream.Part, tools: List<AiTool>, does: (String) -> Unit): JSONObject {
        val out = JSONObject().put("type", "tool_result").put("tool_use_id", b.start.getString("id"))
        val input = b.input()
        val tool = tools.firstOrNull { it.name == b.start.getString("name") }
        val wrong = when {
            input == null -> "INVALID_JSON: the input could not be read, send it again"
            tool == null -> "There is no such tool"
            else -> missing(tool.input, input)
        }
        if (wrong != null) return out.put("is_error", true).put("content", wrong)
        does(tool!!.name)
        tool.run(input!!).fold(
            { out.put("content", it) },
            { out.put("is_error", true).put("content", it.message ?: it.javaClass.simpleName) },
        )
        return out
    }

    private fun send(history: JSONArray, system: String, tools: List<AiTool>, gone: () -> Boolean, say: (String) -> Unit): ClaudeStream {
        val c = open("/v1/messages")
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val body = body(history, system, tools)
            if (body.has("fallbacks")) c.setRequestProperty("anthropic-beta", "server-side-fallback-2026-07-01")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) throw fault(c.responseCode, c.errorStream)
            val s = ClaudeStream(say)
            c.inputStream.bufferedReader().use { r ->
                while (!gone() && !s.done) s.line(r.readLine() ?: break)
            }
            if (!s.done && !gone()) throw AiException(AiFault.NO_NET, "the stream ended early")
            return s
        } catch (e: IOException) {
            if (gone()) return ClaudeStream(say)
            throw AiException(AiFault.NO_NET, e.message)
        } finally {
            c.disconnect()
        }
    }

    internal fun body(history: JSONArray, system: String, tools: List<AiTool>): JSONObject {
        val b = JSONObject()
            .put("model", model)
            .put("max_tokens", 64000)
            .put("stream", true)
            .put("output_config", JSONObject().put("effort", effort))
            .put("system", JSONArray().put(JSONObject().put("type", "text").put("text", system)))
            .put("cache_control", JSONObject().put("type", "ephemeral"))
            .put("messages", history)
        // when a safety check declines, the service itself tries its other model; not every model has one
        if (FALLBACK.any(model::startsWith)) b.put("fallbacks", "default")
        if (tools.isNotEmpty()) {
            val list = JSONArray()
            for (t in tools) {
                list.put(
                    JSONObject().put("name", t.name).put("description", t.about).put("input_schema", t.input).put("eager_input_streaming", true)
                )
            }
            b.put("tools", list)
        }
        return b
    }

    private fun open(path: String): HttpURLConnection {
        val c = URL(host + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 90_000
        c.instanceFollowRedirects = false
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2026-10-21")
        return c
    }

    private fun read(c: HttpURLConnection): String {
        if (c.responseCode != 200) throw fault(c.responseCode, c.errorStream)
        return c.inputStream.bufferedReader().use(BufferedReader::readText)
    }

    companion object {
        const val HOST = "https://api.anthropic.com"
        private const val ROUNDS = 8
        const val FIRST_MODEL = "claude-opus-5-5"
        private val FALLBACK = listOf("claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5")

        fun message(role: String, content: JSONArray): JSONObject = JSONObject().put("role", role).put("content", content)

        internal fun fault(code: Int, body: InputStream?): AiException {
            val text = body?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            val error = runCatching { JSONObject(text).getJSONObject("error") }.getOrNull()
            return fault(code, error?.optString("type").orEmpty(), error?.optString("message"))
        }

        internal fun fault(code: Int, type: String, says: String?): AiException = AiException(
            when {
                type == "authentication_error" || code == 401 -> AiFault.BAD_KEY
                type == "billing_error" || code == 402 -> AiFault.NO_CREDIT
                type == "permission_error" || code == 403 -> AiFault.NOT_ALLOWED
                type == "not_found_error" || code == 404 -> AiFault.NO_MODEL
                type == "request_too_large" || code == 413 -> AiFault.TOO_LONG
                type == "rate_limit_error" || code == 429 -> AiFault.TOO_MANY
                type == "overloaded_error" || type == "timeout_error" || code >= 500 -> AiFault.BUSY
                else -> AiFault.OTHER
            },
            says,
        )

        /** The names a tool must get and did not. */
        internal fun missing(schema: JSONObject, input: JSONObject): String? {
            val need = schema.optJSONArray("required") ?: return null
            for (i in 0 until need.length()) if (!input.has(need.getString(i))) return "Missing: " + need.getString(i)
            return null
        }
    }
}
