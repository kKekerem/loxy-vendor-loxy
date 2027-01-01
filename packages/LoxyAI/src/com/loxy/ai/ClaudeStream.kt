/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One streamed answer, put together again from its events: [line] by line in, whole content blocks out. */
class ClaudeStream(private val say: (String) -> Unit) {
    /** A content block as it began, and everything that was added to it. */
    class Part(val start: JSONObject) {
        val type: String = start.optString("type")
        val text = StringBuilder(start.optString("text"))
        val thinking = StringBuilder(start.optString("thinking"))
        val json = StringBuilder()
        var signature: String = start.optString("signature")

        /** A tool's input; null when it is no whole JSON object. */
        fun input(): JSONObject? = when {
            json.isEmpty() -> start.optJSONObject("input") ?: JSONObject()
            else -> try {
                JSONObject(json.toString())
            } catch (e: JSONException) {
                null
            }
        }

        /** The block as it has to go back. */
        fun whole(): JSONObject {
            val b = JSONObject(start.toString())
            when (type) {
                "text" -> b.put("text", text.toString())
                "thinking" -> b.put("thinking", thinking.toString()).put("signature", signature)
                "tool_use" -> b.put("input", input() ?: JSONObject())
            }
            return b
        }
    }

    val parts = ArrayList<Part>()
    var stop: String? = null
        private set
    var done = false
        private set

    fun line(text: String) {
        if (!text.startsWith("data:")) return
        val e = try {
            JSONObject(text.substring(5))
        } catch (x: JSONException) {
            throw AiException(AiFault.OTHER, "unreadable event")
        }
        when (e.optString("type")) {
            "content_block_start" -> {
                val i = e.getInt("index")
                // blocks come in order; the index is where they stand
                while (parts.size < i) parts.add(Part(JSONObject().put("type", "")))
                parts.add(Part(e.getJSONObject("content_block")).also { if (it.text.isNotEmpty()) say(it.text.toString()) })
            }
            "content_block_delta" -> {
                val p = parts.getOrNull(e.getInt("index")) ?: return
                val d = e.getJSONObject("delta")
                when (d.optString("type")) {
                    "text_delta" -> d.getString("text").let { p.text.append(it); say(it) }
                    "thinking_delta" -> p.thinking.append(d.getString("thinking"))
                    "signature_delta" -> p.signature = d.getString("signature")
                    "input_json_delta" -> p.json.append(d.getString("partial_json"))
                }
            }
            "message_delta" -> e.optJSONObject("delta")?.let { d -> if (!d.isNull("stop_reason")) stop = d.getString("stop_reason") }
            "message_stop" -> done = true
            "error" -> {
                val x = e.optJSONObject("error")
                throw ClaudeEngine.fault(0, x?.optString("type").orEmpty(), x?.optString("message"))
            }
        }
    }

    /**
     * The blocks that go back into the conversation. When another model took over half way, what the first one had thought
     * or was about to do before that point is left out; its text and the mark of the change stay.
     */
    fun blocks(): JSONArray {
        val change = parts.indexOfLast { it.type == "fallback" }
        val out = JSONArray()
        parts.forEachIndexed { i, p ->
            if (p.type.isEmpty()) return@forEachIndexed
            if (i < change && p.type != "text" && p.type != "fallback") return@forEachIndexed
            if (p.type == "text" && p.text.isEmpty()) return@forEachIndexed
            out.put(p.whole())
        }
        return out
    }

    fun textOnly(): JSONArray {
        val out = JSONArray()
        for (p in parts) if (p.type == "text" && p.text.isNotBlank()) out.put(p.whole())
        if (out.length() == 0) out.put(JSONObject().put("type", "text").put("text", "…"))
        return out
    }
}
