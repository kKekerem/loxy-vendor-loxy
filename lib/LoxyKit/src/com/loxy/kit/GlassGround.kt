/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.internal.loxy.LoxyMaterial
import com.loxy.common.LoxyEdge
import kotlin.math.min

/**
 * THE system glass as the ground of something: put it behind the content, as large as it. Which of the three kinds it is,
 * the user chooses in Loxy UI for [place]; when the glass is off there, the same shape is solid, [solid], with its thin
 * lit edge. [tint] dyes the glass (its alpha says how much); without one it takes its place's own.
 */
@Composable
fun GlassGround(place: String, radius: Dp, solid: Color, modifier: Modifier = Modifier, tint: Color? = null) {
    val r = with(LocalDensity.current) { radius.toPx() }
    AndroidView({ GlassGroundView(it, place) }, modifier, update = {
        it.shape(r, solid.toArgb())
        it.dye(tint?.toArgb() ?: 0)
    })
}

private class GlassGroundView(context: Context, private val place: String) : View(context) {
    private var radius = 0f
    private var solid = 0
    private var glass = false
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        LoxyEdge.watch(context)
    }

    fun shape(r: Float, color: Int) {
        if (r == radius && color == solid && glass == isLoxyGlass) return
        radius = r
        solid = color
        glass = LoxyMaterial.dress(this, place, r, null, 0)
        if (!glass) outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, min(radius, min(view.width, view.height) / 2f))
        }
        invalidateOutline()
        invalidate()
    }

    private var dyed = 0

    fun dye(color: Int) {
        if (!glass || color == dyed) return
        dyed = color
        setLoxyGlassTint(color)
    }

    override fun onDraw(c: Canvas) {
        if (glass) return
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = min(radius, min(box.width(), box.height()) / 2f)
        fill.color = solid
        LoxyEdge.body(c, box, r, fill, resources.displayMetrics.density)
    }
}
