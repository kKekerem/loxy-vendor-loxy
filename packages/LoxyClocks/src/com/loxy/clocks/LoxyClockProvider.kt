/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.content.Context
import com.android.internal.annotations.Keep
import com.android.systemui.customization.clocks.TimeKeeperImpl
import com.android.systemui.log.LogcatOnlyMessageBuffer
import com.android.systemui.log.core.LogLevel
import com.android.systemui.plugins.annotations.Requires
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMessageBuffers
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMetadata
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPickerConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockProviderPlugin
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings

/** Loxy clock faces. Ids match Settings > Loxy UI > Lock screen > Clock style. */
@Keep
@Requires(target = ClockProviderPlugin::class, version = ClockProviderPlugin.VERSION)
class LoxyClockProvider : ClockProviderPlugin {
    private lateinit var hostCtx: Context
    private lateinit var pluginCtx: Context
    private lateinit var messageBuffers: ClockMessageBuffers

    override fun onCreate(hostCtx: Context, pluginCtx: Context) {
        this.hostCtx = hostCtx
        this.pluginCtx = pluginCtx
    }

    override fun initialize(buffers: ClockMessageBuffers?) {
        messageBuffers = buffers ?: ClockMessageBuffers(LogcatOnlyMessageBuffer(LogLevel.DEBUG))
    }

    override fun getClocks(): List<ClockMetadata> = LoxyClockStyle.entries.map { ClockMetadata(it.id) }

    override fun createClock(ctx: Context, settings: ClockSettings): ClockController {
        val style = LoxyClockStyle.fromId(settings.clockId)
            ?: throw IllegalArgumentException("${settings.clockId} unsupported by LoxyClocks")
        return LoxyClockController(ctx, pluginCtx, settings, style, messageBuffers, TimeKeeperImpl())
    }

    override fun getClockPickerConfig(settings: ClockSettings): ClockPickerConfig {
        val style = LoxyClockStyle.fromId(settings.clockId)
            ?: throw IllegalArgumentException("${settings.clockId} unsupported by LoxyClocks")
        return ClockPickerConfig(
            style.id,
            pluginCtx.resources.getString(style.nameRes),
            pluginCtx.resources.getString(R.string.clock_desc),
            LoxyClockThumbnail(style),
        )
    }
}

enum class LoxyClockStyle(val id: String, val nameRes: Int) {
    GLASS("LOXY_GLASS", R.string.clock_glass),
    SERIF("LOXY_SERIF", R.string.clock_serif),
    SANS("LOXY_SANS", R.string.clock_sans),
    CYBER("LOXY_CYBER", R.string.clock_cyber),
    HAIRLINE("LOXY_HAIRLINE", R.string.clock_hairline),
    CURSIVE("LOXY_CURSIVE", R.string.clock_cursive),
    DOTS("LOXY_DOTS", R.string.clock_dots);

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id }
    }
}
