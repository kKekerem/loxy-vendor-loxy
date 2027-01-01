/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import org.json.JSONArray
import org.json.JSONObject

/** Something Loxy AI can do on the phone by itself. [run] answers with what happened, in words, for the model to go on. */
class AiTool(val name: String, val about: String, val input: JSONObject, val run: (JSONObject) -> Result<String>)

/** One model of the service: its name for the program and for people. */
class AiModel(val id: String, val name: String)

/** What went wrong, so that the screen can say what to do about it. */
enum class AiFault { NO_KEY, BAD_KEY, NO_CREDIT, NOT_ALLOWED, NO_MODEL, TOO_LONG, TOO_MANY, BUSY, NO_NET, REFUSED, CUT, OTHER }

class AiException(val fault: AiFault, message: String? = null) : Exception(message)

/**
 * The service behind Loxy AI (item 351.3). Loxy AI's screens know only this; which company answers is decided by the key.
 * The first one is Claude ([ClaudeEngine]).
 */
interface AiEngine {
    /** Models this key may use, best first. Blocking; throws [AiException]. */
    fun models(): List<AiModel>

    /**
     * One turn of a conversation. [history] is only added to, never rewritten: the answer's blocks go back as they came.
     * [say] gets the answer's text piece by piece, [does] the name of a tool when it starts. Blocking; throws
     * [AiException]; stops when [gone] says so.
     */
    fun ask(history: JSONArray, system: String, tools: List<AiTool>, gone: () -> Boolean, say: (String) -> Unit, does: (String) -> Unit)
}
