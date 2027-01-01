/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kit

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.View
import android.widget.CompoundButton
import android.widget.PopupMenu
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.internal.loxy.LoxyButton
import com.loxy.parca.ParcaRenkDugmesi
import com.loxy.parca.ParcaRenkNoktasi
import com.loxy.parca.ParcaSembol
import kotlin.math.roundToInt

/*
 * Loxy OS (items 13 + 263/273): the controls of Loxy's own apps are THE system's controls, not Material 3 — the user, 16 Dec:
 * "artık tüm her şey bizim butonlarımızla olacak". The apps are platform-signed with platform APIs, so they use the framework's
 * com.android.internal.loxy widgets inside AndroidView, the same as Settings.
 */

/**
 * THE system button: LoxyButton — a capsule of the system's liquid glass (the real backdrop every frame), the accent
 * inside the glass for [primary], the spring press of Stüdyo's button (grows 8.5 %, k 700 ζ 0.56). A [symbol] of ParcaSembol is drawn in
 * the label's colour in front of the text and centred with it; so is [picture], for what the set has no symbol of. [danger]:
 * what cannot be taken back. [says]: what is read out when the label alone is not enough.
 */
@Composable
fun LoxyGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    symbol: Int? = null,
    textSizeSp: Float = 15f,
    danger: Boolean = false,
    picture: Drawable? = null,
    says: String? = null,
) {
    val latest by rememberUpdatedState(onClick)
    val px = with(LocalDensity.current) { 19.dp.roundToPx() }
    val iconDrawable: Drawable? = remember(symbol, picture, px) { if (symbol != null) ParcaSembol.of(symbol).optik().boy(px) else picture?.mutate() }
    AndroidView(
        modifier = modifier,
        factory = { ctx -> LoxyButton(ctx).apply { setOnClickListener { latest() } } },
        update = { b ->
            b.setKind(if (danger) LoxyButton.KIND_DESTRUCTIVE else if (primary) LoxyButton.KIND_PRIMARY else LoxyButton.KIND_GLASS)
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            if (iconDrawable != null) {
                iconDrawable.setTint(b.currentTextColor)
                iconDrawable.setBounds(0, 0, px, px)
                // the icon is a character of the label, so it stays centred with the text in a wide button
                val label = SpannableStringBuilder("￼ ").append(text)
                label.setSpan(ImageSpan(iconDrawable, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.text = label
                b.contentDescription = says ?: text
            } else {
                b.text = text
                b.contentDescription = says
            }
            b.isEnabled = enabled
        },
    )
}

/**
 * THE system switch (LoxySwitch: the Stüdyo switch, glass knob while held), controlled: Compose owns the state and the
 * tap ([toggleable], role Switch), the View only shows it — so a rejected change never leaves it out of step. Without
 * [onCheckedChange] it is only shown: the row around it takes the tap.
 */
@Composable
fun LoxyKitSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = Mark(checked, onCheckedChange, modifier, enabled, Role.Switch) { android.widget.Switch(it) }

/** THE system's check mark (LoxyMark), controlled as [LoxyKitSwitch]. */
@Composable
fun LoxyKitCheck(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Mark(checked, onCheckedChange, modifier, enabled, Role.Checkbox) { android.widget.CheckBox(it) }

/** THE system's mark of the one chosen among several (LoxyMark), controlled as [LoxyKitSwitch]. */
@Composable
fun LoxyKitRadio(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Mark(selected, onClick?.let { tap -> { _ -> tap() } }, modifier, enabled, Role.RadioButton) { android.widget.RadioButton(it) }

@Composable
private fun Mark(
    checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean, role: Role, make: (Context) -> CompoundButton,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 397: the switch itself takes the touch, so its knob can be dragged; the toggleable stays for talkback and keys
    val drags = role == Role.Switch && onChange != null
    val now = androidx.compose.runtime.rememberUpdatedState(checked)
    val tell = androidx.compose.runtime.rememberUpdatedState(onChange)
    AndroidView(
        modifier =
            if (onChange == null) modifier
            else modifier.toggleable(checked, interaction, null, enabled, role, onChange),
        factory = { ctx ->
            make(ctx).apply {
                background = null
                isClickable = drags
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (drags) {
                    setOnCheckedChangeListener { v, on ->
                        if (on != now.value) {
                            tell.value?.invoke(on)
                            // whoever holds the setting may have said no
                            v.postDelayed({ if (v.isChecked != now.value) v.isChecked = now.value }, 400)
                        }
                    }
                }
            }
        },
        update = { v ->
            if (v.isChecked != checked) v.isChecked = checked
            v.isEnabled = enabled
            if (!drags) v.isPressed = pressed && enabled
        },
    )
}

/** A line of [SystemMenu]; [checked] null = it is not a choice. [picture]: of a real thing (a person), in its own colours. */
class MenuLine(
    val title: String, val symbol: Int? = null, val checked: Boolean? = null, val enabled: Boolean = true, val picture: Drawable? = null, val onTap: () -> Unit
)

/**
 * THE system's menu (PopupMenu, dressed by LoxyMenu), springing out of the Box it is put in. It must be the FIRST thing in
 * that Box, so that the button drawn over it keeps its touches.
 */
@Composable
fun BoxScope.SystemMenu(open: Boolean, lines: List<MenuLine>, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val latest by rememberUpdatedState(lines)
    val anchor = remember { arrayOfNulls<View>(1) }
    AndroidView(factory = { View(it).also { v -> anchor[0] = v } }, modifier = Modifier.matchParentSize())
    DisposableEffect(open) {
        val from = anchor[0]
        if (!open || from == null) return@DisposableEffect onDispose {}
        val menu = PopupMenu(from.context, from) // parca: sistemin menüsü LoxyMenu ile çizilir
        latest.forEachIndexed { i, line ->
            menu.menu.add(if (line.checked == null) 0 else 1, i, i, line.title).apply {
                isEnabled = line.enabled
                if (line.picture != null) {
                    val size = (28 * from.resources.displayMetrics.density).roundToInt()
                    icon = LayerDrawable(arrayOf(line.picture)).apply { setLayerSize(0, size, size) }
                } else if (line.symbol != null) {
                    icon = ParcaSembol.of(line.symbol).optik()
                }
            }
        }
        if (latest.any { it.checked != null }) menu.menu.setGroupCheckable(1, true, true)
        latest.forEachIndexed { i, line -> if (line.checked == true) menu.menu.findItem(i).isChecked = true }
        menu.setForceShowIcon(latest.any { it.symbol != null || it.picture != null })
        menu.setOnMenuItemClickListener { item ->
            latest.getOrNull(item.itemId)?.onTap?.invoke()
            true
        }
        menu.setOnDismissListener { dismiss() }
        menu.show()
        onDispose {
            menu.setOnDismissListener(null)
            menu.dismiss()
        }
    }
}

/** A colour one can choose ([ParcaRenkDugmesi]): a dot of [size] that springs into a ring when it is the [chosen] one. */
@Composable
fun ColorChoice(color: Color, says: String, chosen: Boolean, modifier: Modifier = Modifier, size: Dp = 34.dp, onTap: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    AndroidView(
        factory = { ctx -> ParcaRenkDugmesi(ctx, size.value, color.toArgb(), says).apply { setOnClickListener { tap() } } },
        update = { v ->
            v.renk(color.toArgb())
            v.secili(chosen, v.isLaidOut)
        },
        modifier = modifier.size(maxOf(size, 44.dp)),
    )
}

/** A colour only shown ([ParcaRenkNoktasi]). */
@Composable
fun ColorDot(color: Color, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dot = remember(context, color, size) { ParcaRenkNoktasi(context, size.value, color.toArgb(), false) }
    Spacer(
        modifier.size(size).drawBehind {
            dot.setBounds(0, 0, this.size.width.toInt(), this.size.height.toInt())
            dot.draw(drawContext.canvas.nativeCanvas)
        }
    )
}

/** A round button that stays on: the accent springs into it, and [sign] is drawn in the colour that goes with the ground. */
@Composable
fun RoundToggle(ink: Ink, on: Boolean, says: String, size: Dp = 44.dp, onChange: (Boolean) -> Unit, sign: @Composable (Color) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.86f else 1f, spring(0.55f, 900f), label = "press")
    val ground by animateColorAsState(if (on) ink.accent else ink.plate, spring(1f, 700f), label = "ground")
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = press; scaleY = press }
            .clip(CircleShape)
            .solid(ground)
            .toggleable(on, touch, null, true, Role.Switch, onChange)
            .semantics { contentDescription = says },
        Alignment.Center
    ) { sign(if (on) ink.onAccent else ink.text) }
}
