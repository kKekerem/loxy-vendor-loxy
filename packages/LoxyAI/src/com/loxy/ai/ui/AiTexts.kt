/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai.ui

import com.loxy.ai.AiFault
import com.loxy.ai.R

/** What went wrong, in the words of the person who has to do something about it. */
fun faultText(f: AiFault): Int = when (f) {
    AiFault.NO_KEY -> R.string.fault_no_key
    AiFault.BAD_KEY -> R.string.fault_bad_key
    AiFault.NO_CREDIT -> R.string.fault_no_credit
    AiFault.NOT_ALLOWED -> R.string.fault_not_allowed
    AiFault.NO_MODEL -> R.string.fault_no_model
    AiFault.TOO_LONG -> R.string.fault_too_long
    AiFault.TOO_MANY -> R.string.fault_too_many
    AiFault.BUSY -> R.string.fault_busy
    AiFault.NO_NET -> R.string.fault_no_net
    AiFault.REFUSED -> R.string.fault_refused
    AiFault.CUT -> R.string.fault_cut
    AiFault.OTHER -> R.string.fault_other
}

fun doingText(tool: String): Int = when (tool) {
    "open_app" -> R.string.doing_open_app
    "open_settings" -> R.string.doing_open_settings
    "set_timer" -> R.string.doing_timer
    "set_alarm" -> R.string.doing_alarm
    "set_torch" -> R.string.doing_torch
    "set_media_volume" -> R.string.doing_volume
    else -> R.string.doing_state
}
