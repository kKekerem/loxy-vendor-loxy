/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.content.Context
import android.icu.util.TimeZone
import com.android.systemui.customization.clocks.DigitalTimeFormatter
import com.android.systemui.customization.clocks.TimeKeeper
import com.android.systemui.plugins.keyguard.data.model.AlarmData
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.data.model.ZenData
import com.android.systemui.plugins.keyguard.ui.clocks.ClockConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEventListeners
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMessageBuffers
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import com.android.systemui.plugins.keyguard.ui.clocks.TimeFormatKind
import java.io.PrintWriter
import java.util.Locale

class LoxyClockController(
    hostCtx: Context,
    private val pluginCtx: Context,
    settings: ClockSettings,
    style: LoxyClockStyle,
    messageBuffers: ClockMessageBuffers,
    timeKeeper: TimeKeeper,
) : ClockController {
    private val timeFormatter = DigitalTimeFormatter("hh:mm", timeKeeper)

    override val smallClock = LoxyClockFaceController(
        hostCtx, pluginCtx, settings, style, timeFormatter,
        messageBuffers.smallClockMessageBuffer, isLargeClock = false,
    )

    override val largeClock = LoxyClockFaceController(
        hostCtx, pluginCtx, settings, style, timeFormatter,
        messageBuffers.largeClockMessageBuffer, isLargeClock = true,
    )

    override val config = ClockConfig(
        style.id,
        pluginCtx.resources.getString(style.nameRes),
        pluginCtx.resources.getString(R.string.clock_desc),
    )

    override val eventListeners = ClockEventListeners()

    override val events = object : ClockEvents {
        override fun onTimeZoneChanged(timeZone: TimeZone) {
            timeFormatter.timeKeeper.timeZone = timeZone
            tick()
        }

        override fun onTimeFormatChanged(formatKind: TimeFormatKind) {
            timeFormatter.formatKind = formatKind
            tick()
        }

        override fun onLocaleChanged(locale: Locale) {
            timeFormatter.locale = locale
            tick()
        }

        override fun onWeatherDataChanged(data: WeatherData) {}

        override fun onAlarmDataChanged(data: AlarmData) {}

        override fun onZenDataChanged(data: ZenData) {}
    }

    private fun tick() {
        smallClock.events.onTimeTick()
        largeClock.events.onTimeTick()
    }

    override fun initialize(isDarkTheme: Boolean, dozeFraction: Float, foldFraction: Float) {
        for (face in listOf(smallClock, largeClock)) {
            face.events.onThemeChanged(face.theme.copy(isDarkTheme = isDarkTheme))
            face.animations.doze(dozeFraction)
            face.animations.fold(foldFraction)
            face.events.onTimeTick()
        }
    }

    override fun dump(pw: PrintWriter) {
        pw.println("LoxyClockController ${config.id}")
    }
}
