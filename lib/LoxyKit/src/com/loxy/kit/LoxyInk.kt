/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kit

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign

/** The system's colours, from the shared tokens.  */
class Ink(c: Context) {
    val text = Color(LoxyDesign.textPrimary(c))
    val soft = Color(LoxyDesign.textSecondary(c))
    val accent = Color(LoxyDesign.accent(c))
    val onAccent = if (accent.luminance() > 0.6f) Color.Black else Color.White
    val ground = Color(LoxyDesign.bg(c))
    val card = Color(LoxyDesign.card(c))
    val plate = text.copy(alpha = 0.09f)

    /** The accent for words one can tap: a step darker on light, lighter on dark, so that they are read as easily as the rest. */
    val words = Color(LoxyColors.words(intArrayOf(LoxyDesign.accent(c), LoxyDesign.accent(c)), ground.luminance() < 0.5f))
}

@Composable
fun rememberInk(): Ink {
    val c = LocalContext.current
    val mode = c.resources.configuration.uiMode
    return remember(c, mode) { Ink(c) }
}

/** One thing springs in where another goes. */
@Composable
fun <T> Swap(state: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    AnimatedContent(
        state, modifier,
        transitionSpec = {
            (scaleIn(spring(0.62f, 600f), 0.6f) + fadeIn(spring(1f, 700f))) togetherWith (scaleOut(spring(1f, 700f), 0.6f) + fadeOut(spring(1f, 900f)))
        },
        contentAlignment = Alignment.Center, label = "swap"
    ) { content(it) }
}

@Composable
fun Say(ink: Ink, title: String, more: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (more != null) {
            Spacer(Modifier.height(3.dp))
            Text(more, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        }
    }
}
