/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Haptic vocabulary of the Loxy controls (item 151). One place decides which pattern a gesture gets, so a switch,
 * a slider end and a segment change always feel the same in every app. Uses the view's haptic path, which honours
 * the system "Touch feedback" setting.
 */
public final class LoxyHaptics {

    private LoxyHaptics() { }

    /** A switch flipped, a button committed. */
    public static void toggle(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    /** A slider step, a segment change, a picker detent. */
    public static void tick(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
    }

    /** A slider reached its end, a rubber band hit its limit. */
    public static void edge(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
    }

    /** A long press opened something (expanded control, context menu). */
    public static void longPress(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    /** Something refused (disabled control tapped). */
    public static void reject(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.REJECT);
    }
}
