/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.internal.app.AssistUtils
import com.loxy.ai.ui.AiScreen
import com.loxy.drawing.ai.AiLightView

/**
 * What the key brings up (item 351.2): light that is born at the key and runs round the edge of the screen, and at the
 * bottom a field to ask in. The app behind stays as it was and can be seen. Everything here lives while it is open; the
 * conversation is not kept.
 */
class AiSession(context: Context) : VoiceInteractionSession(context) {
    private val prefs = AiPrefs(context)
    private val key = AiKey(context)
    private val owner = Owner()
    private lateinit var light: AiLightView
    private var leaving = false
    private var left = false

    private var app = ""
    private var words = ""
    private var picture: Bitmap? = null

    var chat by mutableStateOf<AiChat?>(null)
        private set

    /** On the screen, or on its way out. */
    var shown by mutableStateOf(false)
        private set

    /** There is something of the screen to add to a question. */
    var canSee by mutableStateOf(false)
        private set

    /** The user has added the screen to the next question. */
    var sees by mutableStateOf(false)

    var hasKey by mutableStateOf(false)
        private set

    val ear = AiEar(context, { if (::light.isInitialized) light.voice(it) }) { ask(it) }

    init {
        setTheme(R.style.Theme_LoxyAi_Session)
    }

    override fun onCreateContentView(): View {
        val c = context
        window.window?.run {
            setDecorFitsSystemWindows(false)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        val root = FrameLayout(c)
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        light = AiLightView(c).apply { onGone = { if (!shown) hide() } }
        root.addView(light, MATCH_PARENT, MATCH_PARENT)
        root.addView(ComposeView(c).apply { setContent { AiScreen(this@AiSession) } }, MATCH_PARENT, MATCH_PARENT)
        // Compose looks for the owners from the top of the window
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(owner)
            it.setViewTreeSavedStateRegistryOwner(owner)
        }
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.to(Lifecycle.State.RESUMED)
        left = false
        leaving = false
        hasKey = key.present
        sees = false
        canSee = words.isNotEmpty() || picture != null
        val tools = AiTools(context) { go(it) }
        chat?.close()
        chat = AiChat({ key.get()?.let { ClaudeEngine(it, prefs.model) } }, AiWords.SCREEN, tools.all)
        val at = birth(args?.getInt(AssistUtils.INVOCATION_TYPE_KEY, AssistUtils.INVOCATION_TYPE_UNKNOWN) ?: 0)
        light.light.from(at.first, at.second)
        light.set(true)
        shown = true
        if (hasKey && prefs.listen && ear.able) ear.start()
    }

    override fun onHide() {
        super.onHide()
        ear.cancel()
        chat?.close()
        chat = null
        shown = false
        words = ""
        app = ""
        picture = null
        canSee = false
        owner.to(Lifecycle.State.CREATED)
    }

    override fun onDestroy() {
        owner.to(Lifecycle.State.DESTROYED)
        super.onDestroy()
    }

    override fun onHandleAssist(state: AssistState) {
        val s = state.assistStructure ?: return
        app = s.activityComponent?.packageName?.let { label(it) }.orEmpty()
        words = read(s)
        canSee = words.isNotEmpty() || picture != null
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        picture = screenshot
        canSee = words.isNotEmpty() || screenshot != null
    }

    override fun onBackPressed() = close()

    override fun onCloseSystemDialogs() = close()

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.onKeyDown(keyCode, event)
    }

    fun ask(text: String) {
        val c = chat ?: return
        ear.cancel()
        val with = (sees || prefs.screenAlways) && canSee
        c.ask(text, if (with) AiSight(app, words, picture) else null)
        sees = false
    }

    /** The answer came to its end, or something new began: the light follows, and a page it opened comes to the front. */
    fun busy(on: Boolean) {
        light.think(on)
        if (!on && left) close()
    }

    fun openSettings() {
        startAssistantActivity(Intent(context, com.loxy.ai.ui.AiSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        close()
    }

    /** The light goes back to where it came from; the window follows when it is gone. */
    fun close() {
        if (leaving) return
        leaving = true
        ear.cancel()
        chat?.stop()
        shown = false
        light.set(false)
    }

    private fun go(i: Intent) {
        // timers and alarms start without a page of their own
        if (!i.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)) left = true
        startAssistantActivity(i)
    }

    /** Where the finger is: on the power key, or at the bottom of the screen. */
    private fun birth(how: Int): Pair<Float, Float> = when (how) {
        AssistUtils.INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS, AssistUtils.INVOCATION_TYPE_ASSIST_BUTTON -> 1f to powerKey()
        else -> 0.5f to 1f
    }

    /** The height of the power key as a share of the screen: the same measure SystemUI draws its own key effects from. */
    private fun powerKey(): Float {
        val r = context.packageManager.getResourcesForApplication(SYSTEMUI)
        val id = r.getIdentifier("physical_power_button_center_screen_location_y", "dimen", SYSTEMUI)
        return if (id == 0) 0.35f else r.getDimension(id) / context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.height()
    }

    private fun label(pkg: String): String = runCatching {
        context.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
    }.getOrDefault(pkg)

    /** The words that can be read on the screen, in their order; nothing out of a password field. */
    private fun read(s: AssistStructure): String {
        val out = StringBuilder()
        fun node(n: AssistStructure.ViewNode) {
            if (n.visibility != View.VISIBLE || out.length > MOST) return
            val kind = n.inputType
            val secret = kind and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && kind and InputType.TYPE_MASK_VARIATION in PASSWORDS ||
                kind and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER && kind and InputType.TYPE_MASK_VARIATION == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            if (!secret) (n.text ?: n.contentDescription)?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append(it).append('\n') }
            for (i in 0 until n.childCount) node(n.getChildAt(i))
        }
        for (i in 0 until s.windowNodeCount) node(s.getWindowNodeAt(i).rootViewNode)
        return out.toString().take(MOST).trim()
    }

    /** What Compose needs to live in a window that belongs to no activity. */
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle
            get() = registry
        override val savedStateRegistry
            get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun to(state: Lifecycle.State) {
            registry.currentState = state
        }
    }

    private companion object {
        const val SYSTEMUI = "com.android.systemui"
        const val MOST = 12_000
        val PASSWORDS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        )
    }
}
