/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What the user chose in Settings > Loxy AI (the key itself is in [AiKey]). */
class AiPrefs(context: Context) {
    private val store = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    /** The model that answers. */
    var model: String
        get() = store.getString("model", null) ?: ClaudeEngine.FIRST_MODEL
        set(v) = store.edit().putString("model", v).apply()

    /** The models the key may use, as the service last listed them. */
    var models: List<AiModel>
        get() {
            val a = JSONArray(store.getString("models", "[]"))
            return (0 until a.length()).map { a.getJSONObject(it) }.map { AiModel(it.getString("id"), it.getString("name")) }
        }
        set(v) {
            val a = JSONArray()
            for (m in v) a.put(JSONObject().put("id", m.id).put("name", m.name))
            store.edit().putString("models", a.toString()).apply()
        }

    /** Whether what is on the screen goes along with every question, or only when the user adds it. */
    var screenAlways: Boolean
        get() = store.getBoolean("screen", false)
        set(v) = store.edit().putBoolean("screen", v).apply()

    /** Whether it listens as soon as it opens. */
    var listen: Boolean
        get() = store.getBoolean("listen", true)
        set(v) = store.edit().putBoolean("listen", v).apply()

    /** Who was the assistant, and what the power key did, before Loxy AI took over: given back when it is switched off. */
    var before: String?
        get() = store.getString("before", null)
        set(v) = store.edit().putString("before", v).apply()

    var powerBefore: Int
        get() = store.getInt("power", -1)
        set(v) = store.edit().putInt("power", v).apply()
}
