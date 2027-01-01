/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.view.View
import android.view.WindowManager
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.internal.loxy.LoxyButton
import com.loxy.common.LoxyHaptics
import com.loxy.common.LoxyColors
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private val Yellow
    get() = Color(YELLOW)

/** The empty place of the picture while no camera delivers one. */
private val Ground = Color(LoxyColors.CELL_DARK)

/** Round corners of the picture. */
private val PICTURE_CORNER = 30.dp
private val PictureShape = RoundedCornerShape(PICTURE_CORNER) // parca: görüntünün köşesi

/**
 * From the end of a photo down ([Controls]; the design the user chose on 23 Dec, item 353.2 A): the words of the modes,
 * the row of the shutter and their gaps. The picture stands in black, only the zoom lies on it.
 */
internal val OVER_MODES = 28.dp
internal val MODES = 36.dp
internal val OVER_SHUTTER = 29.dp
internal val UNDER_SHUTTER = 51.dp
private val BELOW = OVER_MODES + MODES + OVER_SHUTTER + SHUTTER + UNDER_SHUTTER

/** From the status bar to a video: the row of the bare symbols. */
internal val OVER_VIDEO = 61.dp

/** A video reaches behind the shutter; all of the controls go up by this much so that none stands on its edge. */
internal val RISE = 20.dp

@Composable
internal fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    weight: Int = 500,
    color: Color = Color.White,
) {
    BasicText(
        text,
        modifier,
        TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight(weight), textAlign = TextAlign.Center),
    )
}

/** A view of the system's in the screen that comes and goes on a spring ([Presence]). */
@Composable
internal fun <T : View> Control(
    there: Boolean,
    make: (Context) -> T,
    modifier: Modifier = Modifier,
    update: (T) -> Unit,
) {
    AndroidView(
        factory = { c -> make(c).also { it.setTag(R.id.presence, Presence(it, there)) } },
        modifier = modifier,
        update = {
            (it.getTag(R.id.presence) as Presence).set(there)
            update(it)
        },
    )
}

/** The system's button with words. */
@Composable
internal fun Capsule(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    AndroidView(
        factory = { c ->
            LoxyButton(c)
                .setKind(if (primary) LoxyButton.KIND_PRIMARY else LoxyButton.KIND_GLASS)
                .apply { setOnClickListener { click() } }
        },
        modifier = modifier,
        update = { it.text = text },
    )
}

@Composable
fun CameraScreen(
    controller: CameraController,
    angle: () -> Float,
    hasPermissions: () -> Boolean,
    requestPermissions: () -> Unit,
    openMedia: (Uri) -> Unit,
    use: (File) -> Unit,
    cancel: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(hasPermissions()) }
    if (!granted) {
        PermissionScreen {
            requestPermissions()
            granted = hasPermissions()
        }
        return
    }
    DisposableEffect(lifecycleOwner) {
        controller.start(lifecycleOwner)
        onDispose { controller.release() }
    }
    // a photo is 3:4 and stands above the controls, a video is 9:16 and lies under them
    val tall = animateFloatAsState(if (controller.mode == CaptureMode.VIDEO) 1f else 0f, spring(0.82f, 340f), label = "")
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Picture(controller, angle, { tall.value })
        TopBar(controller, angle(), cancel, Modifier.align(Alignment.TopCenter))
        Controls(controller, angle(), { tall.value }, openMedia, Modifier.align(Alignment.BottomCenter))
        controller.review?.let { Review(it, controller, use) }
        // the touch that wakes the camera does nothing else (CameraActivity.onUserInteraction wakes it)
        if (controller.asleep) {
            Box(
                Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown().consume() }
                }
            ) {
                Words(
                    stringResource(R.string.asleep),
                    Modifier.align(Alignment.Center),
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        }
        if (controller.screenLight) ScreenLight()
    }
}

/** The front camera's flash: the whole screen white, as bright as it goes. */
@Composable
private fun ScreenLight() {
    val window = (LocalContext.current as Activity).window
    DisposableEffect(window) {
        val before = window.attributes.screenBrightness
        window.attributes =
            window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose { window.attributes = window.attributes.apply { screenBrightness = before } }
    }
    Box(Modifier.fillMaxSize().background(Color.White))
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Words(stringResource(R.string.permission_title), size = 24, weight = 600)
        Spacer(Modifier.height(12.dp))
        Words(stringResource(R.string.permission_text), color = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.height(24.dp))
        Capsule(stringResource(R.string.permission_button), true, Modifier, onRequest)
    }
}

/** What a finger on the picture is doing. */
private enum class Doing { NOTHING, ZOOM, SWIPE, LIGHT, DONE }

@Composable
private fun Picture(controller: CameraController, angle: () -> Float, tall: () -> Float) {
    val request = controller.surfaceRequest
    val transformer = remember { MutableCoordinateTransformer() }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.getTop(density) + with(density) { OVER_VIDEO.roundToPx() }
    val bottom = WindowInsets.navigationBars.getBottom(density) + with(density) { BELOW.roundToPx() }

    // a short dim at the moment of the exposure
    val blink = remember { Animatable(0f) }
    LaunchedEffect(controller.shots) {
        if (controller.shots > 0) {
            blink.snapTo(0.8f)
            blink.animateTo(0f, spring(1f, 260f))
        }
    }
    // between two cameras there is no picture: its place stays, dark, until the new one delivers
    val cover =
        animateFloatAsState(
            if (controller.live) 0f else 1f,
            if (controller.live) spring(1f, 170f) else spring(1f, 2400f),
            label = "",
        )
    Box(
        Modifier.layout { m, c ->
                val w = c.maxWidth
                val h = c.maxHeight
                val photo = w * 4f / 3f
                val video = minOf(w * 16f / 9f, h.toFloat())
                val photoTop = (h - bottom - photo).coerceIn(0f, maxOf(0f, h - photo))
                val videoTop = top.toFloat().coerceIn(0f, maxOf(0f, h - video))
                val t = tall()
                val p = m.measure(Constraints.fixed(w, lerp(photo, video, t).roundToInt()))
                layout(w, h) { p.place(0, lerp(photoTop, videoTop, t).roundToInt()) }
            }
            .clip(PictureShape)
            .background(Ground)
            .edge(Ground, PICTURE_CORNER)
            .pointerInput(controller) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val from = down.position
                    var doing = Doing.NOTHING
                    var moved = Offset.Zero
                    var held = false
                    val at = { lock: Boolean ->
                        val s = with(transformer) { from.transform() }
                        controller.focusAt(from.x, from.y, s.x, s.y, lock)
                    }
                    val until = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
                    var now = down.uptimeMillis
                    while (true) {
                        val e =
                            if (doing == Doing.NOTHING && !held)
                                withTimeoutOrNull((until - now).coerceAtLeast(1L)) { awaitPointerEvent() }
                            else awaitPointerEvent()
                        if (e == null) {
                            held = true
                            at(true)
                            continue
                        }
                        now = e.changes.first().uptimeMillis
                        val fingers = e.changes.count { it.pressed }
                        if (fingers == 0) {
                            if (doing == Doing.NOTHING && !held) at(false)
                            if (doing == Doing.SWIPE && abs(moved.x) > 48.dp.toPx()) {
                                // the words of the modes go with the finger: "Video" stands left of "Fotoğraf"
                                controller.choose(if (moved.x > 0) CaptureMode.VIDEO else CaptureMode.PHOTO)
                            }
                            break
                        }
                        if (fingers >= 2) doing = Doing.ZOOM
                        if (doing == Doing.ZOOM) {
                            if (fingers >= 2) controller.zoomTo(controller.zoom * e.calculateZoom())
                            e.changes.forEach { it.consume() }
                            continue
                        }
                        val step = e.changes.first().positionChange()
                        moved += step
                        if (doing == Doing.NOTHING && moved.getDistance() > viewConfiguration.touchSlop) {
                            doing =
                                when {
                                    abs(moved.x) > abs(moved.y) -> Doing.SWIPE
                                    controller.focus != null -> Doing.LIGHT
                                    else -> Doing.DONE
                                }
                        }
                        if (doing == Doing.LIGHT) controller.expose(-step.y / 130.dp.toPx())
                        e.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        if (request != null) {
            CameraXViewfinder(
                surfaceRequest = request,
                modifier = Modifier.fillMaxSize(),
                coordinateTransformer = transformer,
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.value }.background(Ground))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = blink.value }.background(Color.Black))
        if (controller.error) {
            Words(stringResource(R.string.no_camera), Modifier.align(Alignment.Center))
        }
        FocusFrame(controller)
        val view = LocalView.current
        LaunchedEffect(controller.countdown) { if (controller.countdown > 0) LoxyHaptics.tick(view) }
        Control(
            controller.countdown > 0,
            { c -> CountdownNumber(c) },
            Modifier.align(Alignment.Center).size(260.dp),
        ) {
            it.setSeconds(controller.countdown)
            it.setAngle(angle())
        }
    }
}

/** Where the camera focuses, and the light beside it: drag up and down on the picture to change it. */
@Composable
private fun FocusFrame(controller: CameraController) {
    val f = controller.focus
    var last by remember { mutableStateOf<FocusPoint?>(null) }
    if (f != null && f != last) last = f
    val there = animateFloatAsState(if (f != null) 1f else 0f, spring(1f, 500f), label = "")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(f?.id) {
        if (f != null) {
            pop.snapTo(1.5f)
            pop.animateTo(1f, spring(0.6f, 460f))
        }
    }
    val p = last ?: return
    val sun = painterResource(R.drawable.ic_sun)
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = there.value }) {
        val side = 76.dp.toPx() * pop.value
        val line = 1.5.dp.toPx()
        val r = side * 0.42f
        drawRoundRect( // parca: odak çerçevesi
            Yellow,
            Offset(p.x - side / 2f, p.y - side / 2f),
            Size(side, side),
            CornerRadius(r, r),
            style = Stroke(line),
        )
        if (!controller.canExpose) return@Canvas
        val icon = 22.dp.toPx()
        val gap = 76.dp.toPx() / 2f + 20.dp.toPx()
        val x = if (p.x + gap + icon > size.width) p.x - gap else p.x + gap
        val reach = 62.dp.toPx()
        val y = p.y - controller.exposure * reach
        if (controller.exposure != 0f) {
            // the track, open where the sun stands
            val clear = icon / 2f + 5.dp.toPx()
            val ink = Yellow.copy(alpha = 0.7f)
            if (y - clear > p.y - reach) {
                drawLine(ink, Offset(x, p.y - reach), Offset(x, y - clear), line, StrokeCap.Round)
            }
            if (y + clear < p.y + reach) {
                drawLine(ink, Offset(x, y + clear), Offset(x, p.y + reach), line, StrokeCap.Round)
            }
        }
        translate(x - icon / 2f, y - icon / 2f) {
            with(sun) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(Yellow)) }
        }
    }
    if (f?.locked == true) {
        Box(Modifier.fillMaxSize()) {
            Words(
                stringResource(R.string.locked),
                Modifier.align(Alignment.TopCenter)
                    .padding(top = 14.dp)
                    .background(Yellow, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                size = 13,
                weight = 600,
                color = Color.Black,
            )
        }
    }
}
