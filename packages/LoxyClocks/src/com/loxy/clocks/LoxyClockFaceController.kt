/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.content.Context
import com.android.systemui.customization.clocks.DigitalFormatter
import com.android.systemui.customization.clocks.DigitalTimespec
import com.android.systemui.customization.clocks.DigitalTimespecHandler
import com.android.systemui.customization.clocks.view.DefaultClockFaceLayout
import com.android.systemui.log.core.Logger
import com.android.systemui.log.core.MessageBuffer
import com.android.systemui.plugins.keyguard.VRect
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAnimations
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPositionAnimationArgs
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.plugins.keyguard.ui.clocks.ThemeConfig

class LoxyClockFaceController(
    hostCtx: Context,
    private val pluginCtx: Context,
    settings: ClockSettings,
    style: LoxyClockStyle,
    private val timeFormatter: DigitalFormatter,
    messageBuffer: MessageBuffer,
    isLargeClock: Boolean,
) : ClockFaceController {
    private val logger = Logger(messageBuffer, "LoxyClockFace")
    private val timespec = DigitalTimespecHandler(DigitalTimespec.TIME_FULL_FORMAT, timeFormatter)

    override val config = ClockFaceConfig()
    override var theme = ThemeConfig(isDarkTheme = true, settings.seedColor)

    override val view: LoxyClockView = LoxyClockView(hostCtx, style, isLargeClock).apply {
        id = if (isLargeClock) ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE
        else ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL
        setTime(timespec.getText().toString())
    }

    override val layout = DefaultClockFaceLayout(view)

    override val events = object : ClockFaceEvents {
        override fun onTimeTick() {
            // The time keeper's calendar moves only when updated (13 Nov: the lock and AOD
            // clock stood at the minute the clock was created).
            timeFormatter.timeKeeper.updateTime()
            view.setTime(timespec.getText().toString())
        }

        override fun onThemeChanged(theme: ThemeConfig) {
            this@LoxyClockFaceController.theme = theme
            view.setThemeColor(theme.getDefaultColor(pluginCtx), theme.isDarkTheme)
        }

        override fun onFontSettingChanged(fontSizePx: Float) {
            view.setBaseTextSize(fontSizePx)
        }

        override fun onTargetRegionChanged(targetRegion: VRect) {}

        override fun onSecondaryDisplayChanged(onSecondaryDisplay: Boolean) {}
    }

    override val animations = object : ClockAnimations {
        override fun enter() = view.enter()

        override fun doze(fraction: Float) = view.setDozeFraction(fraction)

        override fun fold(fraction: Float) {}

        override fun charge() = view.chargePulse()

        override fun onPickerCarouselSwiping(swipingFraction: Float) {}

        override fun onPositionAnimated(args: ClockPositionAnimationArgs) {}

        override fun onFidgetTap(x: Float, y: Float) = view.chargePulse()

        override fun onFontAxesChanged(style: ClockAxisStyle) {}
    }

    init {
        logger.i("Created ${style.id} large=$isLargeClock")
    }
}
