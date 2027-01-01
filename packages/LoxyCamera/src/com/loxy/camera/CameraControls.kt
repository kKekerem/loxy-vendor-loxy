/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.graphics.ImageDecoder
import android.graphics.RectF
import android.net.Uri
import android.util.Size as PixelSize
import android.view.HapticFeedbackConstants
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as mix
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxyHaptics
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val BAR = 44.dp
internal val ROUND = 52.dp
internal val SHUTTER = 78.dp

/** A symbol to touch: bare on the black of the screen, or on a solid round body of the colour [ground]. */
@Composable
private fun Symbol(
    symbol: Int,
    label: String,
    angle: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = BAR,
    there: Boolean = true,
    active: Boolean = false,
    ground: Int = 0,
    /** Every new value turns the symbol half round. */
    spins: Int = 0,
) {
    val click by rememberUpdatedState(onClick)
    val seen = remember { intArrayOf(spins) }
    Control(
        there,
        { c -> SymbolButton(c, ground).apply { setOnClickListener { click() } } },
        modifier.size(size),
    ) { b ->
        b.show(symbol)
        b.setActive(active)
        b.setAngle(angle)
        b.contentDescription = label
        b.isClickable = there
        if (seen[0] != spins) {
            seen[0] = spins
            b.spin()
        }
    }
}

@Composable
internal fun TopBar(controller: CameraController, angle: Float, cancel: () -> Unit, modifier: Modifier) {
    val video = controller.mode == CaptureMode.VIDEO
    val rests = !controller.recording && controller.countdown == 0
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 13.dp)) {
        Row(Modifier.align(Alignment.TopStart), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (controller.job != null) {
                Symbol(R.drawable.ic_close, stringResource(R.string.close), angle, cancel, there = rests)
            }
            Symbol(
                when {
                    video -> R.drawable.ic_light
                    controller.flash == FlashSetting.OFF -> R.drawable.ic_flash_off
                    controller.flash == FlashSetting.AUTO -> R.drawable.ic_flash_auto
                    else -> R.drawable.ic_flash_on
                },
                stringResource(
                    when {
                        video -> R.string.light
                        controller.flash == FlashSetting.OFF -> R.string.flash_off
                        controller.flash == FlashSetting.AUTO -> R.string.flash_auto
                        else -> R.string.flash_on
                    }
                ),
                angle,
                { controller.nextFlash() },
                // a video has no light where the camera has none; a photo of the front one has the screen
                there = if (video) controller.hasFlash else rests && (controller.hasFlash || controller.front),
                active = if (video) controller.torch else controller.flash != FlashSetting.OFF,
            )
        }
        // on the picture, under its upper edge
        Control(
            controller.recording,
            { c -> RecordTime(c) },
            Modifier.align(Alignment.TopCenter).padding(top = OVER_VIDEO + 9.dp),
        ) {
            it.setSeconds(controller.recordedSeconds)
        }
        Symbol(
            when (controller.timer) {
                3 -> R.drawable.ic_timer_3
                10 -> R.drawable.ic_timer_10
                else -> R.drawable.ic_timer
            },
            if (controller.timer == 0) stringResource(R.string.timer_off)
            else stringResource(R.string.timer_on, controller.timer),
            angle,
            { controller.nextTimer() },
            Modifier.align(Alignment.TopEnd),
            there = rests,
            active = controller.timer > 0,
        )
    }
}

@Composable
internal fun Controls(
    controller: CameraController,
    angle: Float,
    tall: () -> Float,
    openMedia: (Uri) -> Unit,
    modifier: Modifier,
) {
    val rests = !controller.recording && controller.countdown == 0
    var flips by remember { mutableIntStateOf(0) }
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = UNDER_SHUTTER).offset {
            IntOffset(0, -(RISE.toPx() * tall()).roundToInt())
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Control(
            controller.stops.size > 1 && controller.countdown == 0,
            { c -> ZoomBar(c).apply { onZoom = { z, glide -> if (glide) controller.glideTo(z) else controller.zoomTo(z) } } },
        ) {
            it.setStops(controller.stops, controller.maxZoom)
            it.setZoom(controller.zoom)
            it.setAngle(angle)
        }
        Spacer(Modifier.height(OVER_MODES + 13.dp))
        // an app that asked for a picture gets a picture: nothing to choose
        if (controller.job == null) Modes(controller, rests, tall) else Spacer(Modifier.height(MODES))
        Spacer(Modifier.height(OVER_SHUTTER))
        Box(Modifier.fillMaxWidth().height(SHUTTER).padding(horizontal = 36.dp)) {
            LastPicture(controller.last, rests, angle, openMedia, Modifier.align(Alignment.CenterStart))
            Shutter(controller, Modifier.align(Alignment.Center))
            Symbol(
                R.drawable.ic_flip,
                stringResource(R.string.flip),
                angle,
                {
                    flips++
                    controller.flip()
                },
                Modifier.align(Alignment.CenterEnd),
                size = ROUND,
                there = rests,
                ground = BODY,
                spins = flips,
            )
        }
    }
}

/** What the camera makes, in the order the words stand: a swipe on the picture moves them the same way. */
private val ORDER = listOf(CaptureMode.VIDEO, CaptureMode.PHOTO)

/** The modes as words. The chosen one stands over the shutter, yellow; the others glide past it on a spring. */
@Composable
private fun Modes(controller: CameraController, there: Boolean, tall: () -> Float) {
    val view = LocalView.current
    val names = mapOf(
        CaptureMode.VIDEO to stringResource(R.string.mode_video),
        CaptureMode.PHOTO to stringResource(R.string.mode_photo),
    )
    val at = animateFloatAsState(ORDER.indexOf(controller.mode).toFloat(), spring(0.78f, 340f), label = "")
    val seen = animateFloatAsState(if (there) 1f else 0f, spring(1f, 620f), label = "")
    val pick = { m: CaptureMode ->
        if (m != controller.mode) {
            LoxyHaptics.tick(view)
            controller.choose(m)
        }
    }
    Layout(
        content = {
            for ((i, m) in ORDER.withIndex()) {
                val near = (1f - abs(at.value - i)).coerceIn(0f, 1f)
                Box(
                    Modifier.height(MODES)
                        .selectable(
                            selected = controller.mode == m,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = there,
                            role = Role.Tab,
                        ) {
                            pick(m)
                        }
                        .padding(horizontal = 14.dp),
                    Alignment.Center,
                ) {
                    BasicText(
                        names.getValue(m),
                        style =
                            TextStyle(
                                color = mix(Color.White.copy(alpha = 0.8f), Color(YELLOW), near),
                                fontSize = LoxyDesign.TYPE_BODY.sp,
                                fontWeight = FontWeight((500 + 200 * near).roundToInt()),
                                // a video lies behind the words: they stay readable on a bright one
                                shadow = Shadow(Color.Black.copy(alpha = 0.5f * tall().coerceIn(0f, 1f)), blurRadius = 10f),
                            ),
                        maxLines = 1,
                    )
                }
            }
        },
        modifier =
            Modifier.fillMaxWidth()
                .height(MODES)
                .graphicsLayer { alpha = seen.value }
                .pointerInput(there) {
                    if (!there) return@pointerInput
                    var way = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { way = 0f },
                        onDragEnd = {
                            if (abs(way) > 24.dp.toPx()) {
                                val i = ORDER.indexOf(controller.mode) + if (way > 0f) -1 else 1
                                ORDER.getOrNull(i)?.let(pick)
                            }
                        },
                    ) { change, by ->
                        change.consume()
                        way += by
                    }
                },
    ) { words, c ->
        val p = words.map { it.measure(Constraints(maxHeight = c.maxHeight)) }
        val left = IntArray(p.size)
        for (i in 1 until p.size) left[i] = left[i - 1] + p[i - 1].width
        val middle = { i: Int -> left[i] + p[i].width / 2f }
        val i = at.value.toInt().coerceIn(0, p.size - 2)
        val focus = lerp(middle(i), middle(i + 1), at.value - i)
        layout(c.maxWidth, c.maxHeight) {
            for (n in p.indices) p[n].place((c.maxWidth / 2f - focus + left[n]).roundToInt(), 0)
        }
    }
}

/** The one thing only a camera has: a ring with a disc in it; white for a photo, red for a video, smaller while it runs. */
@Composable
private fun Shutter(controller: CameraController, modifier: Modifier) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val video = controller.mode == CaptureMode.VIDEO
    val runs = controller.recording || controller.countdown > 0
    val press = animateFloatAsState(if (pressed) 1f else 0f, spring(0.55f, 800f), label = "")
    val stop = animateFloatAsState(if (runs) 1f else 0f, spring(0.68f, 480f), label = "")
    val red = animateFloatAsState(if (video) 1f else 0f, spring(1f, 480f), label = "")
    val label =
        stringResource(
            when {
                runs -> R.string.stop
                video -> R.string.record
                else -> R.string.shutter
            }
        )
    Canvas(
        modifier.size(SHUTTER).semantics { contentDescription = label }.clickable(source, null) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            controller.shutter()
        }
    ) {
        val ring = 3.2.dp.toPx()
        drawCircle(Color.White, (size.minDimension - ring) / 2f, style = Stroke(ring))
        val t = stop.value
        val s = lerp(65.dp.toPx(), 30.dp.toPx(), t) * (1f - 0.1f * press.value)
        val r = s * lerp(0.5f, 0.42f, t.coerceIn(0f, 1f))
        val body = mix(Color.White, Color(RED), red.value.coerceIn(0f, 1f))
        val x = (size.width - s) / 2f
        val y = (size.height - s) / 2f
        drawRoundRect(body, Offset(x, y), Size(s, s), CornerRadius(r, r)) // parca: çekim düğmesi, kenarı LoxyEdge
        LoxyEdge.draw(drawContext.canvas.nativeCanvas, RectF(x, y, x + s, y + s), r, body.toArgb(), 1f, density)
    }
}

/** The last picture, round; a new one springs into its place, touching it opens the gallery. */
@Composable
private fun LastPicture(shot: Shot?, there: Boolean, angle: Float, openMedia: (Uri) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(shot) {
        val b =
            if (shot == null) null
            else
                withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.loadThumbnail(shot.uri, PixelSize(192, 192), null).asImageBitmap()
                    } catch (e: IOException) {
                        null
                    }
                }
        bitmap = b
        if (b != null && shot?.fresh == true) {
            pop.snapTo(0.5f)
            pop.animateTo(1f, spring(0.52f, 420f))
        }
    }
    val alpha = animateFloatAsState(if (there && bitmap != null) 1f else 0f, spring(1f, 620f), label = "")
    val turn = animateFloatAsState(angle, spring(0.70f, 230f), label = "")
    val b = bitmap ?: return
    Image(
        b,
        contentDescription = stringResource(R.string.last_capture),
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(ROUND)
                .graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = pop.value
                    scaleY = pop.value
                    rotationZ = turn.value
                }
                .clip(CircleShape)
                .edge(Color(BODY), ROUND / 2)
                .clickable(enabled = there && shot != null) { shot?.let { openMedia(it.uri) } },
    )
}

/** The picture or video another app asked for: take it or make a new one. */
@Composable
internal fun Review(file: File, controller: CameraController, use: (File) -> Unit) {
    BackHandler { controller.retake() }
    var sent by remember(file) { mutableStateOf(false) }
    var bitmap by remember(file) { mutableStateOf<ImageBitmap?>(null) }
    val video = controller.job?.video == true
    val width = LocalView.current.width.coerceAtLeast(720)
    if (!video) {
        LaunchedEffect(file) {
            bitmap =
                withContext(Dispatchers.IO) {
                    try {
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
                                val k = (width.toFloat() / minOf(info.size.width, info.size.height)).coerceAtMost(1f)
                                d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
                            }
                            .asImageBitmap()
                    } catch (e: IOException) {
                        null
                    }
                }
        }
    }
    Column(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown() } }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 14.dp)
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (video) {
                AndroidView(
                    factory = { c ->
                        VideoView(c).apply {
                            setOnPreparedListener {
                                it.isLooping = true
                                start()
                            }
                            setVideoPath(file.path)
                        }
                    },
                    onRelease = { it.stopPlayback() },
                )
            } else {
                bitmap?.let {
                    Image(
                        it,
                        contentDescription = stringResource(R.string.last_capture),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Capsule(stringResource(R.string.retake), false, Modifier.weight(1f).height(52.dp)) {
                if (!sent) controller.retake()
            }
            Capsule(stringResource(R.string.use), true, Modifier.weight(1f).height(52.dp)) {
                if (!sent) {
                    sent = true
                    use(file)
                }
            }
        }
    }
}
