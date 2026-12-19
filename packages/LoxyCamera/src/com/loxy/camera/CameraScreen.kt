/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.camera

import android.graphics.RectF
import android.net.Uri
import android.util.Size
import android.view.HapticFeedbackConstants
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.loxy.common.LoxySquircle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.viewinterop.AndroidView

/** Apple's camera yellow (the selected zoom / mode). */
private val CameraYellow = Color(0xFFFFD60A)

/**
 * Item 257 (16 Dec): the system glass of the "medya_kontrol" place (clear glass by default) behind a control, as
 * iOS 26's Camera puts its controls on Liquid Glass over the picture (LOXY_SIVI_CAM_YERLERI.md B1 #13). A capsule
 * (a circle when square); the glass refracts the live viewfinder under it.
 */
@Composable
private fun GlassBack(modifier: Modifier) {
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            android.view.View(ctx).apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                outlineProvider =
                    object : android.view.ViewOutlineProvider() {
                        override fun getOutline(v: android.view.View, o: android.graphics.Outline) {
                            if (v.width < 1 || v.height < 1) {
                                o.setRoundRect(0, 0, 1, 1, 0.5f)
                                o.alpha = 0f
                                return
                            }
                            o.setRoundRect(0, 0, v.width, v.height, minOf(v.width, v.height) / 2f)
                        }
                    }
                setLoxyGlassPlace("medya_kontrol")
            }
        },
        modifier = modifier,
    )
}

/** Springs of the screen: everything that moves overshoots a little and settles (Loxy). */
private val Bouncy = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

@Composable
fun LoxyCameraTheme(content: @Composable () -> Unit) {
    // The camera is always dark; the colours are the system's (black, white, accent on Loxy).
    MaterialTheme(colorScheme = dynamicDarkColorScheme(LocalContext.current), content = content)
}

/** Loxy G2 squircle (constitution Madde 19) as a Compose shape. */
class SquircleShape(private val radiusFraction: Float, private val n: Float) : Shape {
    override fun createOutline(size: GeoSize, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(
            LoxySquircle.rect(
                    RectF(0f, 0f, size.width, size.height),
                    size.minDimension * radiusFraction,
                    n,
                )
                .asComposePath()
        )
}

private val ThumbShape = SquircleShape(0.32f, LoxySquircle.N_ICON)

@Composable
fun CameraScreen(
    controller: CameraController,
    secure: Boolean,
    hasPermissions: () -> Boolean,
    requestPermissions: () -> Unit,
    openMedia: (Uri) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(hasPermissions()) }
    if (!granted) {
        PermissionScreen(onRequest = {
            requestPermissions()
            granted = hasPermissions()
        })
        return
    }
    DisposableEffect(lifecycleOwner) {
        controller.start(lifecycleOwner)
        onDispose { controller.release() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Viewfinder(controller, Modifier.align(Alignment.Center))
        TopBar(controller, Modifier.align(Alignment.TopCenter))
        BottomControls(controller, secure, openMedia, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.permission_title),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.permission_text),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(24.dp))
        // THE system button (item 263): a capsule of liquid glass with the accent inside, the Stüdyo press
        val label = stringResource(R.string.permission_button)
        val request by rememberUpdatedState(onRequest)
        AndroidView(
            factory = { ctx ->
                com.android.internal.loxy.LoxyButton(ctx)
                    .setKind(com.android.internal.loxy.LoxyButton.KIND_PRIMARY)
                    .apply { setOnClickListener { request() } }
            },
            update = { it.text = label },
        )
    }
}

@Composable
private fun Viewfinder(controller: CameraController, modifier: Modifier) {
    val request = controller.surfaceRequest
    // A short dim on every shot (the shutter "blink").
    val blink = remember { Animatable(0f) }
    LaunchedEffect(controller.shots) {
        if (controller.shots > 0) {
            blink.snapTo(0.6f)
            blink.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }
    val ratio = if (controller.mode == CaptureMode.PHOTO) 3f / 4f else 9f / 16f
    val animatedRatio by animateFloatAsState(ratio, Bouncy, label = "ratio")
    var size by remember { mutableStateOf(GeoSize.Zero) }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(animatedRatio)
            .clip(SquircleShape(0.06f, LoxySquircle.N_CARD))
            .pointerInput(controller) {
                size = GeoSize(this.size.width.toFloat(), this.size.height.toFloat())
                detectTapGestures { o -> controller.focus(o.x, o.y, size.width, size.height) }
            }
            .pointerInput(controller) {
                detectTransformGestures { _, _, zoom, _ -> controller.zoomTo(controller.zoom * zoom) }
            }
    ) {
        if (request != null) {
            CameraXViewfinder(surfaceRequest = request, modifier = Modifier.fillMaxSize())
        }
        if (controller.error) {
            Text(
                stringResource(R.string.no_camera),
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = blink.value }.background(Color.Black))
    }
}

@Composable
private fun TopBar(controller: CameraController, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (icon, label) =
            when (controller.flash) {
                FlashSetting.OFF -> Icons.Rounded.FlashOff to R.string.flash_off
                FlashSetting.AUTO -> Icons.Rounded.FlashAuto to R.string.flash_auto
                FlashSetting.ON -> Icons.Rounded.FlashOn to R.string.flash_on
            }
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            GlassBack(Modifier.matchParentSize())
            IconButton(
                onClick = { controller.cycleFlash() },
                enabled = controller.mode == CaptureMode.PHOTO,
            ) {
                Icon(icon, contentDescription = stringResource(label), tint = Color.White)
            }
        }
        if (controller.recording) RecordingTimer()
    }
}

@Composable
private fun RecordingTimer() {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            seconds++
        }
    }
    Text(
        "%02d:%02d".format(seconds / 60, seconds % 60),
        color = Color.White,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        modifier =
            Modifier.clip(SquircleShape(0.5f, LoxySquircle.N_TILE))
                .background(MaterialTheme.colorScheme.error)
                .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun BottomControls(
    controller: CameraController,
    secure: Boolean,
    openMedia: (Uri) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ZoomChips(controller)
        Spacer(Modifier.height(12.dp))
        // the mode switch: one glass capsule, the chosen mode in the camera yellow
        Box(contentAlignment = Alignment.Center) {
            GlassBack(Modifier.matchParentSize())
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                CaptureMode.entries.forEach { m ->
                    val sel = controller.mode == m
                    Text(
                        stringResource(
                            if (m == CaptureMode.PHOTO) R.string.mode_photo else R.string.mode_video
                        ),
                        color = if (sel) CameraYellow else Color.White,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.sp,
                        modifier =
                            Modifier.clip(SquircleShape(0.5f, LoxySquircle.N_TILE))
                                .clickable(enabled = !controller.recording) { controller.switchMode(m) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(controller.lastCapture, enabled = !secure, openMedia = openMedia)
            Shutter(controller)
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                GlassBack(Modifier.matchParentSize())
                IconButton(
                    onClick = { controller.flip() },
                    enabled = !controller.recording,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(Icons.Rounded.FlipCameraAndroid, stringResource(R.string.flip), tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ZoomChips(controller: CameraController) {
    val stops = buildList {
        if (controller.minZoom < 0.95f) add(controller.minZoom)
        add(1f)
        if (controller.maxZoom >= 2f) add(2f)
        if (controller.maxZoom >= 5f) add(5f)
    }
    if (stops.size < 2) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (s in stops) {
            val selected = kotlin.math.abs(controller.zoom - s) < 0.05f
            // glass circles as iOS 26's zoom buttons; the chosen one is bigger and yellow
            val grow by animateFloatAsState(if (selected) 1f else 0.84f, Bouncy, label = "zoom")
            Box(
                Modifier.size(42.dp)
                    .scale(grow)
                    .clip(SquircleShape(0.5f, LoxySquircle.N_ICON))
                    .clickable { controller.zoomTo(s) },
                contentAlignment = Alignment.Center,
            ) {
                GlassBack(Modifier.matchParentSize())
                Text(
                    if (s < 1f) "%.1f".format(s) else if (selected) "%.0f×".format(s) else "%.0f".format(s),
                    color = if (selected) CameraYellow else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun Shutter(controller: CameraController) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.86f else 1f, Bouncy, label = "press")
    val video = controller.mode == CaptureMode.VIDEO
    // Video: the inner shape turns red; while recording it shrinks to a rounded square.
    val inner by animateFloatAsState(if (controller.recording) 0.42f else 0.82f, Bouncy, label = "in")
    val innerColor = if (video) MaterialTheme.colorScheme.error else Color.White
    val label =
        stringResource(
            if (!video) R.string.shutter
            else if (controller.recording) R.string.stop
            else R.string.record
        )
    Box(
        Modifier.size(80.dp)
            .semantics { contentDescription = label }
            .scale(press)
            .border(4.dp, Color.White, SquircleShape(0.5f, LoxySquircle.N_ICON))
            .clickable(interactionSource = source, indication = null) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                controller.shutter()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(80.dp * inner)
                .clip(SquircleShape(if (controller.recording) 0.22f else 0.5f, LoxySquircle.N_ICON))
                .background(innerColor)
        )
    }
}

@Composable
private fun Thumbnail(uri: Uri?, enabled: Boolean, openMedia: (Uri) -> Unit) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap =
            if (uri == null || !enabled) null
            else withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.loadThumbnail(uri, Size(192, 192), null)
                        .asImageBitmap()
                } catch (e: Exception) {
                    null
                }
            }
    }
    val appear by animateFloatAsState(if (bitmap != null) 1f else 0.85f, Bouncy, label = "thumb")
    Box(
        Modifier.size(56.dp)
            .scale(appear)
            .clip(ThumbShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(enabled = enabled && uri != null) { uri?.let(openMedia) },
    ) {
        bitmap?.let {
            Image(
                it,
                contentDescription = stringResource(R.string.last_capture),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
