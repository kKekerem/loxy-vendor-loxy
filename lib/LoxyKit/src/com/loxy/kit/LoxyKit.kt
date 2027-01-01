/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kit

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxySquircle
import com.loxy.parca.ParcaSembol

/**
 * The system's card: the curve of the corner runs into the side instead of stopping at it. Only to fill with; as a clip it
 * would cost a mask in every frame. A list is one card in [pieces]: the first has the upper corners, the last the lower ones.
 */
class CardShape(private val first: Boolean = true, private val last: Boolean = true) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { LoxyDesign.RADIUS_CARD.dp.toPx() }.coerceAtMost(size.minDimension / 2)
        val corners = (if (first) LoxySquircle.CORNER_TOP_LEFT or LoxySquircle.CORNER_TOP_RIGHT else 0) or
            (if (last) LoxySquircle.CORNER_BOTTOM_LEFT or LoxySquircle.CORNER_BOTTOM_RIGHT else 0)
        return Outline.Generic(LoxySquircle.rect(RectF(0f, 0f, size.width, size.height), r, LoxySquircle.N_CARD, corners).asComposePath())
    }

    override fun equals(other: Any?) = other is CardShape && other.first == first && other.last == last
    override fun hashCode() = (if (first) 1 else 0) + (if (last) 2 else 0)
}

/** The thin lit line along the edge of a card or of a capsule ([capsule]); see [LoxyEdge]. */
fun Modifier.edge(ground: Color, first: Boolean = true, last: Boolean = true, capsule: Boolean = false): Modifier =
    drawWithContent {
        drawContent()
        val r = if (capsule) size.minDimension / 2 else LoxyDesign.RADIUS_CARD.dp.toPx().coerceAtMost(size.minDimension / 2)
        LoxyEdge.row(drawContext.canvas.nativeCanvas, RectF(0f, 0f, size.width, size.height), r, first, last, ground.toArgb(), 1f, density)
    }

/** A rounded body in [fill]'s one flat colour and its line; [seen]: that colour over what is behind it. */
internal fun solidBody(c: android.graphics.Canvas, box: RectF, radius: Float, fill: Paint, seen: Int, density: Float) {
    LoxySquircle.draw(c, box, radius, fill)
    LoxyEdge.row(c, box, radius, true, true, seen, 1f, density)
}

/** A solid capsule or circle with its edge. */
fun Modifier.solid(color: Color): Modifier = drawWithCache {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }
    val box = RectF(0f, 0f, size.width, size.height)
    onDrawBehind { solidBody(drawContext.canvas.nativeCanvas, box, size.minDimension / 2, fill, color.toArgb(), density) }
}

@Composable
fun Card(ink: Ink, modifier: Modifier = Modifier, first: Boolean = true, last: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val shape = remember(first, last) { CardShape(first, last) }
    Column(modifier.fillMaxWidth().background(ink.card, shape).edge(ink.card, first, last), content = content)
}

/** A symbol of the system's own set ([ParcaSembol]) of [size]; [says] null = the text beside it says it already. */
@Composable
fun Sign(id: Int, size: Dp, tint: Color, modifier: Modifier = Modifier, says: String? = null) {
    val symbol = remember(id) { ParcaSembol.of(id).optik() }
    Spacer(
        modifier
            .size(size)
            .then(if (says == null) Modifier else Modifier.semantics { contentDescription = says })
            .drawBehind {
                symbol.setTint(tint.toArgb())
                symbol.setBounds(0, 0, this.size.width.toInt(), this.size.height.toInt())
                symbol.draw(drawContext.canvas.nativeCanvas)
            }
    )
}

@Composable
fun GroupTitle(ink: Ink, text: String) {
    Text(
        text, Modifier.padding(start = 24.dp, top = 22.dp, bottom = 8.dp), color = ink.soft,
        fontSize = LoxyDesign.TYPE_GROUP_HEADER.sp, fontWeight = FontWeight.SemiBold
    )
}

/** A line of a card: a round sign, what it is, what to know about it, and what stands at its end. */
@Composable
fun Line(
    ink: Ink, symbol: Int?, title: String, more: String?, onTap: (() -> Unit)?, end: (@Composable () -> Unit)? = null
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val light by animateFloatAsState(if (pressed) 1f else 0f, spring(1f, 700f), label = "line")
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                // the finger's mark is a rounded piece inside the card
                if (light > 0.004f) {
                    val x = 6.dp.toPx()
                    val y = 4.dp.toPx()
                    val r = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx())
                    drawRoundRect(ink.text.copy(alpha = 0.08f * light), Offset(x, y), Size(size.width - 2 * x, size.height - 2 * y), r) // parca: parmağın izi
                }
            }
            .then(if (onTap != null) Modifier.clickable(touch, null, role = Role.Button, onClick = onTap) else Modifier)
            .heightIn(min = LoxyDesign.ROW_TWO_LINE.dp)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (symbol != null) {
            Box(Modifier.size(42.dp).background(ink.plate, CircleShape), Alignment.Center) {
                Sign(symbol, 23.dp, ink.text)
            }
            Spacer(Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!more.isNullOrEmpty()) {
                Text(more, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (end != null) {
            Spacer(Modifier.size(12.dp))
            end()
        }
    }
}

/** A round button with its name under it. */
@Composable
fun RoundAction(ink: Ink, symbol: Int, name: String, enabled: Boolean, modifier: Modifier = Modifier, strong: Boolean = false, onTap: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.55f, 900f), label = "press")
    val light by animateFloatAsState(if (enabled) 1f else 0.38f, spring(1f, 300f), label = "on")
    Column(modifier.graphicsLayer { alpha = light }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(60.dp)
                .graphicsLayer { scaleX = press; scaleY = press }
                .clip(CircleShape)
                .solid(if (strong) ink.accent else ink.card)
                .clickable(touch, null, enabled, role = Role.Button, onClick = onTap),
            Alignment.Center
        ) {
            Sign(symbol, 27.dp, if (strong) ink.onAccent else ink.text)
        }
        Spacer(Modifier.height(7.dp))
        Text(name, color = ink.text, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

/** A bare round button inside a line. */
@Composable
fun RoundIcon(ink: Ink, symbol: Int, says: String, size: Dp = 44.dp, filled: Boolean = false, enabled: Boolean = true, onTap: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.86f else 1f, spring(0.55f, 900f), label = "press")
    val on by animateFloatAsState(if (enabled) 1f else 0.38f, spring(1f, 300f), label = "on")
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = press; scaleY = press; alpha = on }
            .clip(CircleShape)
            .solid(if (filled) ink.accent else ink.plate)
            .clickable(touch, null, enabled, says, Role.Button, onTap),
        Alignment.Center
    ) { Sign(symbol, size * 0.54f, if (filled) ink.onAccent else ink.text) }
}

/** A capsule to write in. [secret]: the letters show as dots. */
@Composable
fun WriteField(
    ink: Ink, value: String, hint: String, modifier: Modifier = Modifier, keys: KeyboardOptions = KeyboardOptions.Default,
    done: () -> Unit = {}, ground: androidx.compose.ui.graphics.Color = ink.card, secret: Boolean = false, end: (@Composable () -> Unit)? = null, onChange: (String) -> Unit
) {
    val style = TextStyle(color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp)
    BasicTextField(
        value, onChange, modifier, textStyle = style, singleLine = true, cursorBrush = SolidColor(ink.accent), keyboardOptions = keys,
        keyboardActions = KeyboardActions { done() },
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None
    ) { field ->
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(ground, CircleShape).padding(start = 22.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            end?.invoke()
        }
    }
}

/** How far something is: a capsule that a spring fills. */
@Composable
fun Bar(ink: Ink, part: Float, modifier: Modifier = Modifier) {
    val at by animateFloatAsState(part.coerceIn(0f, 1f), spring(1f, 130f), label = "bar")
    val fill = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val box = remember { RectF() }
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val c = drawContext.canvas.nativeCanvas
        val r = size.height / 2
        val well = LoxyColors.track(ink.accent.toArgb(), ink.ground.luminance() < 0.5f)
        fill.color = well
        box.set(0f, 0f, size.width, size.height)
        solidBody(c, box, r, fill, well, density)
        fill.color = ink.accent.toArgb()
        box.right = (size.width * at).coerceAtLeast(size.height)
        solidBody(c, box, r, fill, ink.accent.toArgb(), density)
    }
}
