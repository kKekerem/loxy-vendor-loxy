/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.calculator

import android.content.res.Configuration
import android.graphics.RectF
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loxy.common.LoxySquircle
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Loxy Hesap Makinesi: Material 3 on the system colours (black / white and the accent on Loxy),
 * Loxy squircle keys that spring when pressed, the result follows the expression as it is typed.
 */
class CalculatorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        setContent {
            val context = LocalContext.current
            val dark =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            MaterialTheme(
                colorScheme =
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            ) {
                Calculator()
            }
        }
    }
}

private class Squircle(private val fraction: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(
            LoxySquircle.rect(
                    RectF(0f, 0f, size.width, size.height),
                    size.minDimension * fraction,
                    LoxySquircle.N_ICON,
                )
                .asComposePath()
        )
}

private enum class Kind { DIGIT, OPERATOR, FUNCTION, EQUALS }

private val KEYS =
    listOf(
        listOf("C" to Kind.FUNCTION, "( )" to Kind.FUNCTION, "%" to Kind.FUNCTION, "÷" to Kind.OPERATOR),
        listOf("7" to Kind.DIGIT, "8" to Kind.DIGIT, "9" to Kind.DIGIT, "×" to Kind.OPERATOR),
        listOf("4" to Kind.DIGIT, "5" to Kind.DIGIT, "6" to Kind.DIGIT, "−" to Kind.OPERATOR),
        listOf("1" to Kind.DIGIT, "2" to Kind.DIGIT, "3" to Kind.DIGIT, "+" to Kind.OPERATOR),
        listOf("0" to Kind.DIGIT, "," to Kind.DIGIT, "⌫" to Kind.FUNCTION, "=" to Kind.EQUALS),
    )

@Composable
private fun Calculator() {
    var expr by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<String?>(null) } // after "=": the result is the input
    val preview = remember(expr) { Evaluator.format(Evaluator.eval(expr)) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(colors.background).systemBarsPadding().padding(16.dp)
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            text = expr.ifEmpty { "0" },
            style = MaterialTheme.typography.displayMedium,
            color = colors.onBackground,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = shown ?: preview.orEmpty(),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onBackground.copy(alpha = 0.55f),
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        Spacer(Modifier.height(24.dp))
        for (row in KEYS) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((label, kind) in row) {
                    Key(label, kind, Modifier.weight(1f)) {
                        shown = null
                        expr = Evaluator.input(expr, label)
                        if (label == "=") {
                            val r = Evaluator.format(Evaluator.eval(expr))
                            if (r != null) expr = r
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Key(label: String, kind: Kind, modifier: Modifier, onClick: () -> Unit) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Springy press: the key sinks, overshoots back and settles.
    val scale by
        animateFloatAsState(
            if (pressed) 0.9f else 1f,
            spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
            label = "key",
        )
    val c = MaterialTheme.colorScheme
    val (bg, fg) =
        when (kind) {
            Kind.DIGIT -> c.surfaceContainerHigh to c.onSurface
            Kind.FUNCTION -> c.secondaryContainer to c.onSecondaryContainer
            Kind.OPERATOR -> c.primaryContainer to c.onPrimaryContainer
            Kind.EQUALS -> c.primary to c.onPrimary
        }
    Box(
        modifier
            .aspectRatio(1f)
            .scale(scale)
            .clip(Squircle(0.42f))
            .background(bg)
            .clickable(interactionSource = source, indication = null) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 28.sp, fontWeight = FontWeight.Medium)
    }
}

/** Input editing and a small exact evaluator (+ − × ÷ %, parentheses, decimal comma). */
private object Evaluator {
    private val OPS = setOf('+', '−', '×', '÷')

    fun input(expr: String, key: String): String =
        when (key) {
            "C" -> ""
            "⌫" -> expr.dropLast(1)
            "=" -> expr
            "( )" -> {
                val open = expr.count { it == '(' } - expr.count { it == ')' }
                val last = expr.lastOrNull()
                if (open > 0 && last != null && (last.isDigit() || last == ')' || last == '%')) {
                    "$expr)"
                } else {
                    expr + (if (last != null && (last.isDigit() || last == ')')) "×(" else "(")
                }
            }
            "," -> {
                val number = expr.takeLastWhile { it.isDigit() || it == ',' }
                if (number.contains(',')) expr else expr + (if (number.isEmpty()) "0," else ",")
            }
            else -> {
                val last = expr.lastOrNull()
                val k = key[0]
                if (k in OPS && last != null && last in OPS) expr.dropLast(1) + key
                else if (k in OPS && expr.isEmpty() && k != '−') expr
                else expr + key
            }
        }

    fun eval(expr: String): BigDecimal? =
        try {
            if (expr.isEmpty()) null else Parser(expr.trimEnd { it in OPS || it == '(' }).parse()
        } catch (e: RuntimeException) {
            null
        }

    fun format(v: BigDecimal?): String? {
        if (v == null) return null
        val r = v.round(MathContext(12, RoundingMode.HALF_EVEN)).stripTrailingZeros()
        val plain = if (r.scale() < 0) r.setScale(0) else r
        return plain.toPlainString().replace('.', ',').replace("-", "−")
    }

    private class Parser(private val s: String) {
        private var i = 0
        private val mc = MathContext(20, RoundingMode.HALF_EVEN)

        fun parse(): BigDecimal {
            val v = sum()
            if (i != s.length) throw IllegalArgumentException("junk")
            return v
        }

        private fun sum(): BigDecimal {
            var v = product()
            while (i < s.length && (s[i] == '+' || s[i] == '−')) {
                val op = s[i++]
                val r = product()
                v = if (op == '+') v.add(r, mc) else v.subtract(r, mc)
            }
            return v
        }

        private fun product(): BigDecimal {
            var v = unary()
            while (i < s.length && (s[i] == '×' || s[i] == '÷')) {
                val op = s[i++]
                val r = unary()
                v = if (op == '×') v.multiply(r, mc) else v.divide(r, mc)
            }
            return v
        }

        private fun unary(): BigDecimal =
            if (i < s.length && s[i] == '−') {
                i++
                unary().negate()
            } else {
                percent()
            }

        private fun percent(): BigDecimal {
            var v = atom()
            while (i < s.length && s[i] == '%') {
                i++
                v = v.divide(BigDecimal(100), mc)
            }
            return v
        }

        private fun atom(): BigDecimal {
            if (i < s.length && s[i] == '(') {
                i++
                val v = sum()
                if (i < s.length && s[i] == ')') i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == ',')) i++
            if (start == i) throw IllegalArgumentException("number expected")
            return BigDecimal(s.substring(start, i).replace(',', '.'))
        }
    }
}
