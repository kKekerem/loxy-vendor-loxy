package com.cove.bridge.ui

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.View
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.internal.loxy.LoxyButton

/*
 * Loxy OS (items 13 + 263/273): Cove's controls are THE system's controls, not Material 3 — the user, 16 Dec:
 * "artık tüm her şey bizim butonlarımızla olacak". Cove is platform-signed with platform APIs, so it uses the framework's
 * com.android.internal.loxy widgets inside AndroidView, the same as Settings.
 */

/**
 * THE system button: LoxyButton — a capsule of the system's liquid glass (the real backdrop every frame), the accent
 * inside the glass for [primary], the spring press of Stüdyo's button (grows 8.5 %, k 700 ζ 0.56). An [icon] is drawn in
 * the label's colour in front of the text and centred with it.
 */
@Composable
internal fun LoxyGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    icon: ImageVector? = null,
    textSizeSp: Float = 15f,
) {
    val latest by rememberUpdatedState(onClick)
    val iconDrawable = if (icon != null) rememberIconDrawable(icon, 17.dp) else null
    AndroidView(
        modifier = modifier,
        factory = { ctx -> LoxyButton(ctx).apply { setOnClickListener { latest() } } },
        update = { b ->
            b.setKind(if (primary) LoxyButton.KIND_PRIMARY else LoxyButton.KIND_GLASS)
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            if (iconDrawable != null) {
                iconDrawable.setTint(b.currentTextColor)
                iconDrawable.setBounds(0, 0, iconDrawable.intrinsicWidth, iconDrawable.intrinsicHeight)
                // the icon is a character of the label, so it stays centred with the text in a wide button
                val label = SpannableStringBuilder("￼ ").append(text)
                label.setSpan(ImageSpan(iconDrawable, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.text = label
                b.contentDescription = text
            } else {
                b.text = text
                b.contentDescription = null
            }
            b.isEnabled = enabled
        },
    )
}

/**
 * THE system switch (LoxySwitch: the Stüdyo switch, glass knob while held), controlled: Compose owns the state and the
 * tap ([toggleable], role Switch), the View only shows it — so a rejected change never leaves it out of step.
 */
@Composable
internal fun LoxyCoveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    AndroidView(
        modifier = modifier.toggleable(
            value = checked,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        factory = { ctx ->
            android.widget.Switch(ctx).apply {
                background = null
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        },
        update = { sw ->
            if (sw.isChecked != checked) sw.isChecked = checked
            sw.isEnabled = enabled
            sw.isPressed = pressed && enabled
        },
    )
}

/** [icon] drawn once into a bitmap of [size] (black; the button tints it with its label colour). */
@Composable
private fun rememberIconDrawable(icon: ImageVector, size: Dp): Drawable {
    val painter = rememberVectorPainter(icon)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resources = LocalContext.current.resources
    return remember(icon, size, density, direction) {
        val px = with(density) { size.roundToPx() }.coerceAtLeast(1)
        val bitmap = ImageBitmap(px, px)
        CanvasDrawScope().draw(density, direction, Canvas(bitmap), Size(px.toFloat(), px.toFloat())) {
            with(painter) { draw(this@draw.size) }
        }
        BitmapDrawable(resources, bitmap.asAndroidBitmap())
    }
}
