/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kit.material

import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonColors // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.ButtonDefaults // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonColors // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.IconButtonDefaults // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.IconToggleButtonColors // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SliderColors
import androidx.compose.material3.ToggleButtonColors // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.ToggleButtonDefaults // parca: yalnız renk tablosunun adı, düğmeyi bu dosya çizer
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyEdge
import com.loxy.kit.LoxyKitCheck
import com.loxy.kit.LoxyKitRadio
import com.loxy.kit.LoxyKitSwitch
import com.loxy.kit.rememberInk
import com.loxy.kit.solidBody
import com.loxy.parca.ParcaBekleme
import com.loxy.parca.ParcaKaydirici
import com.loxy.parca.ParcaYazi
import kotlinx.coroutines.delay

/**
 * Material's controls by name, Loxy's by looks (372, 402): the screens Android brings along (SystemUI, the credential
 * pages) ask for a "Button" or a "Switch", and with these in the place of `androidx.compose.material3`'s they get the
 * system's own parts: the button of LoxyButton (capsule, razor-thin lit line, a press that swells on a spring, no
 * ripple), Stüdyo's switch, check and radio marks, its slider and its waiting mark. Only the import of a screen changes. Colours stay the screen's; what only
 * Material's own drawing knows (strokes, elevation, the thumb's picture) is taken and not followed.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = LoxyCapsule(onClick, modifier, enabled, colors.containerColor, colors.contentColor, contentPadding, shape, BUTTON, interactionSource, content)

/** The quiet one of two: a veil on whatever is behind it, never an empty outline. */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    @Suppress("UNUSED_PARAMETER") border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = LoxyCapsule(
    onClick, modifier, enabled, if (colors.containerColor.alpha > 0f) colors.containerColor else loxyVeil(colors.contentColor),
    colors.contentColor, contentPadding, shape, BUTTON, interactionSource, content,
)

/** Only words, until it is given a stroke: then it is meant to be seen as a button. */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = TextPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = LoxyCapsule(
    onClick, modifier, enabled, if (border != null && colors.containerColor.alpha == 0f) loxyVeil(colors.contentColor) else colors.containerColor,
    colors.contentColor, contentPadding, shape, if (border != null) ROUND else BUTTON, interactionSource, content,
)

@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = CircleShape,
    content: @Composable () -> Unit,
) = LoxyCapsule(onClick, modifier, enabled, colors.containerColor, colors.contentColor, NoPadding, shape, ROUND, interactionSource) { content() }

@Composable
fun FilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) = LoxyCapsule(onClick, modifier, enabled, colors.containerColor, colors.contentColor, NoPadding, shape, ROUND, interactionSource) { content() }

/** A round button that stays on: in use it carries the accent, otherwise the veil. */
@Composable
fun IconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: IconToggleButtonColors = IconButtonDefaults.iconToggleButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) = LoxyToggle(
    checked, onCheckedChange, modifier, enabled, colors.containerColor, colors.contentColor, colors.checkedContainerColor,
    colors.checkedContentColor, NoPadding, shape, ROUND, interactionSource,
) { content() }

/** A button that stays on. [shapes] is Material's change of corners: here only the colour goes over. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") shapes: Any? = null,
    colors: ToggleButtonColors = ToggleButtonDefaults.toggleButtonColors(),
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = LoxyToggle(
    checked, onCheckedChange, modifier, enabled, colors.containerColor, colors.contentColor, colors.checkedContainerColor,
    colors.checkedContentColor, contentPadding, CircleShape, BUTTON, interactionSource, content,
)

/** Stüdyo's switch. [thumbContent] is Material's picture in the knob: a switch says on and off by itself. */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) = LoxyKitSwitch(checked, onCheckedChange, modifier, enabled)

@Composable
fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    LoxyKitCheck(checked, onCheckedChange, modifier, enabled)

@Composable
fun RadioButton(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    LoxyKitRadio(selected, onClick, modifier, enabled)

/**
 * Stüdyo's slider: the knob turns to glass under the finger, the end gives a little, the ticks are felt. [onValueChange]
 * hears the finger only. [ends]: the two signs (ParcaSembol) at its ends. Of Material's [colors] the filled part is followed; without them it is the accent.
 */
@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors? = null,
    @Suppress("UNUSED_PARAMETER") interactionSource: MutableInteractionSource? = null,
    steps: Int = 0,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    says: String? = null,
    dark: Boolean? = null,
    ends: Pair<Int, Int>? = null,
) {
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    AndroidView(
        factory = { context ->
            ParcaKaydirici(context).apply {
                if (ends != null) setUcSemboller(ends.first, ends.second)
                setDinleyici(object : ParcaKaydirici.Dinleyici {
                    override fun degisti(k: ParcaKaydirici, deger: Float, kullanici: Boolean) {
                        if (kullanici) change(deger)
                    }

                    override fun bitti(k: ParcaKaydirici) {
                        finished?.invoke()
                    }
                })
            }
        },
        update = { v ->
            v.setKoyu(dark)
            if (colors != null) v.setVurgu(colors.activeTrackColor.toArgb())
            // Material counts the ticks between the ends, Stüdyo the steps from end to end
            v.set(valueRange.start, valueRange.endInclusive, if (steps > 0) steps + 1 else 0)
            if (!v.surukleniyor() && v.deger != value) v.setDeger(value)
            v.isEnabled = enabled
            v.contentDescription = says
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** Tells the slider its range and steps only when they are others than before (each telling puts its value again). */
private fun ParcaKaydirici.set(from: Float, to: Float, steps: Int) {
    val now = Triple(from, to, steps)
    if (tag == now) return
    tag = now
    setAralik(from, to)
    setAdim(steps)
}

/** The mark that says "a moment": Stüdyo's eight petals ([ParcaBekleme]), as large as its place needs. */
@Composable
fun Waiting(modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val soft = rememberInk().soft
    val step = remember { mutableIntStateOf(0) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(ParcaBekleme.ADIM_MS)
            step.intValue = (step.intValue + 1) % ParcaBekleme.YAPRAK
        }
    }
    Box(
        modifier.progressSemantics().defaultMinSize(24.dp, 24.dp).drawBehind {
            ParcaBekleme.ciz(
                drawContext.canvas.nativeCanvas, paint, size.width / 2, size.height / 2,
                ParcaBekleme.yaricap(size.minDimension, density), color.takeOrElse { soft }.toArgb(), 1f, step.intValue)
        },
    )
}

/** Material's turning ring is [Waiting] here; how thick its line would be does not matter to it. */
@Composable
fun CircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") strokeWidth: Dp = Dp.Unspecified,
) = Waiting(modifier, color)

/** Material's shape that turns from one form into another is [Waiting] too. */
@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, color: Color = Color.Unspecified) = Waiting(modifier, color)

// ---------------------------------------------------------------------------------------------------- the one button

/** The button itself: [ground] behind [ink], flat, as it lies on the glass or the card of its window. */
@Composable
fun LoxyCapsule(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    ground: Color,
    ink: Color,
    padding: PaddingValues,
    shape: Shape = CircleShape,
    least: Dp = BUTTON,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val view = LocalView.current
    Body(
        modifier, enabled, ground, ink, padding, shape, least, interaction,
        Modifier.clickable(interaction, indication = null, enabled = enabled, role = Role.Button) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onClick()
        },
        content,
    )
}

/** The same button, which stays on. Its colours go over on a spring. */
@Composable
fun LoxyToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    ground: Color,
    ink: Color,
    checkedGround: Color,
    checkedInk: Color,
    padding: PaddingValues = ButtonPadding,
    shape: Shape = CircleShape,
    least: Dp = BUTTON,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val view = LocalView.current
    val own = if (ground.alpha > 0f) ground else loxyVeil(ink)
    val now by animateColorAsState(if (checked) checkedGround else own, spring(1f, 700f), label = "ground")
    val text by animateColorAsState(if (checked) checkedInk else ink, spring(1f, 700f), label = "ink")
    Body(
        modifier, enabled, now, text, padding, shape, least, interaction,
        Modifier.toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Checkbox) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onCheckedChange(it)
        },
        content,
    )
}

@Composable
private fun Body(
    modifier: Modifier,
    enabled: Boolean,
    ground: Color,
    ink: Color,
    padding: PaddingValues,
    shape: Shape,
    least: Dp,
    interaction: MutableInteractionSource,
    touch: Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val pressed by interaction.collectIsPressedAsState()
    val swell by animateFloatAsState(if (pressed) SWELL else 0f, spring(PRESS_DAMPING, PRESS_STIFFNESS), label = "press")
    val context = LocalContext.current
    remember(context) { LoxyEdge.watch(context) }
    // what the line is cut from: the ground as it is seen
    val seen = LoxyColors.mix(LoxyColors.ramp(ink.luminance() > 0.5f).cell, ground.copy(alpha = 1f).toArgb(), ground.alpha)
    val box = remember { RectF() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = ParcaYazi.Stil.ALT_BASLIK_KALIN.sp.sp, fontWeight = FontWeight(ParcaYazi.Stil.ALT_BASLIK_KALIN.agirlik))) {
            Row(
                modifier
                    .minimumInteractiveComponentSize()
                    .graphicsLayer {
                        scaleX = 1f + swell
                        scaleY = 1f + swell
                        alpha = if (enabled) 1f else DISABLED
                    }
                    .drawBehind {
                        if (ground.alpha == 0f) return@drawBehind
                        val short = size.minDimension
                        val asked = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x
                        // nothing square: whatever a screen asks for, a corner takes at least 40 % of the short side
                        val radius = (asked ?: 0f).coerceIn(short * 0.4f, short / 2)
                        box.set(0f, 0f, size.width, size.height)
                        paint.color = ground.toArgb()
                        solidBody(drawContext.canvas.nativeCanvas, box, radius, paint, seen, density)
                    }
                    .then(touch)
                    .defaultMinSize(least, least)
                    .padding(padding),
                Arrangement.Center,
                Alignment.CenterVertically,
                content,
            )
        }
    }
}

/** The veil of a part that is not in use, by what is written on it. */
fun loxyVeil(ink: Color) = if (ink.luminance() > 0.5f) Color(0x2EFFFFFF) else Color(0x1F000000)

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
private val TextPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
private val NoPadding = PaddingValues(0.dp)

/** The heights of Loxy's size table: a button in a window, a round one. */
private val BUTTON = 48.dp
private val ROUND = 44.dp

/** The press of LoxyButton. */
private const val SWELL = 0.085f
private const val PRESS_STIFFNESS = 700f
private const val PRESS_DAMPING = 0.56f
private const val DISABLED = 0.4f
