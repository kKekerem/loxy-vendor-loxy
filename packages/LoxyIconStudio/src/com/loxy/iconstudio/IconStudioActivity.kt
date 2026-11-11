/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.iconstudio

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.Log
import android.util.PathParser
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loxy.common.LoxyGlassShader
import com.loxy.common.LoxyKeys
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Loxy İkon Stüdyosu: the look of the launcher icons with a live preview of the user's own
 * apps on the user's own wallpaper. Every choice is written at once; the launcher redraws its
 * icons by itself. Flat modes have no effect at all (user, 11 Nov).
 */
class IconStudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val night =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            val scheme =
                if (night) {
                    dynamicDarkColorScheme(context)
                        .copy(background = Color.Black, surface = Color.Black)
                } else {
                    dynamicLightColorScheme(context)
                }
            MaterialTheme(colorScheme = scheme) { StudioScreen() }
        }
    }
}

private const val PREVIEW_COUNT = 12
private const val PREVIEW_COLUMNS = 4
private const val ICON_PX = 168

/** One render thread: the drawables of the preview are not thread safe. */
private val renderDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

@Composable
private fun StudioScreen() {
    val context = LocalContext.current
    val cr = context.contentResolver
    var mode by remember { mutableStateOf(StudioPrefs.mode(cr)) }
    var bg by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_BG)) }
    var glyph by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_GLYPH)) }
    var detail by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_DETAIL)) }
    val shape = remember { StudioPrefs.shape(cr) }
    val look = remember(mode, bg, glyph, detail) { StudioPrefs.look(context, mode, bg, glyph, detail) }
    /** Per-app colours (raw JSON) and the app being coloured on its own (null = every app). */
    var appRaw by remember { mutableStateOf(StudioPrefs.appColors(cr)) }
    var target by remember { mutableStateOf<PreviewApp?>(null) }
    val renderer = remember { IconRenderer(context) }
    var apps by remember { mutableStateOf<List<PreviewApp>>(emptyList()) }
    var icons by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var wallpaper by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(renderDispatcher) { IconRenderer.previewApps(context, PREVIEW_COUNT) }
        wallpaper = withContext(renderDispatcher) { loadWallpaper(context) }
    }
    LaunchedEffect(look, appRaw, apps) {
        if (apps.isEmpty()) return@LaunchedEffect
        icons =
            withContext(renderDispatcher) {
                apps.map {
                    val pkg = it.info.componentName.packageName
                    val own = StudioPrefs.lookForApp(context, look, appRaw, pkg)
                    renderer.render(it, ICON_PX, own).asImageBitmap()
                }
            }
    }
    val targetPkg = target?.info?.componentName?.packageName
    // The colour rows edit either every app or the chosen one.
    val shownBg = if (targetPkg == null) bg else StudioPrefs.appRole(appRaw, targetPkg, "bg")
    val shownGlyph =
        if (targetPkg == null) glyph else StudioPrefs.appRole(appRaw, targetPkg, "glyph")

    Column(
        modifier =
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .systemBarsPadding()
    ) {
        // The top third is for looking (constitution): the live preview, nothing to touch.
        Preview(apps, icons, wallpaper)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                Section("Görünüm")
                ChipRow(StudioPrefs.MODES, mode) {
                    mode = it
                    StudioPrefs.put(cr, LoxyKeys.ICON_MODE, it)
                }
            }
            if (look.flat) {
                item {
                    Section("Uygulama")
                    TargetRow(apps, icons, target) { target = it }
                }
                item {
                    Section("Zemin")
                    SwatchRow(look, LoxyKeys.ICON_COLOR_BG, shownBg, targetPkg != null) {
                        if (targetPkg == null) {
                            bg = it
                            StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_BG, it)
                        } else {
                            appRaw = StudioPrefs.putAppRole(cr, targetPkg, "bg", it)
                        }
                    }
                }
                item {
                    Section("Simge")
                    SwatchRow(look, LoxyKeys.ICON_COLOR_GLYPH, shownGlyph, targetPkg != null) {
                        if (targetPkg == null) {
                            glyph = it
                            StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_GLYPH, it)
                        } else {
                            appRaw = StudioPrefs.putAppRole(cr, targetPkg, "glyph", it)
                        }
                    }
                }
                if (mode == LoxyGlassShader.MODE_TRIO && targetPkg == null) {
                    item {
                        Section("Üçüncü renk")
                        SwatchRow(look, LoxyKeys.ICON_COLOR_DETAIL, detail, false) {
                            detail = it
                            StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_DETAIL, it)
                        }
                    }
                }
            }
            item {
                Section("Şekil")
                ShapeRow(shape) { pkg ->
                    // The overlay change restarts this screen with the new mask.
                    StudioPrefs.putShape(context, pkg)
                }
            }
            item {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "Varsayılana dön",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable {
                                StudioPrefs.reset(context)
                                mode = StudioPrefs.DEFAULT_MODE
                                bg = ""
                                glyph = ""
                                detail = ""
                                appRaw = ""
                                target = null
                            }
                            .padding(vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun Preview(apps: List<PreviewApp>, icons: List<ImageBitmap>, wallpaper: ImageBitmap?) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xFF101012))
    ) {
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            for (row in apps.indices.chunked(PREVIEW_COLUMNS)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (i in row) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val bmp = icons.getOrNull(i)
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = apps[i].label,
                                    modifier = Modifier.size(56.dp),
                                )
                            } else {
                                Spacer(Modifier.size(56.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = apps[i].label,
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    repeat(PREVIEW_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** "Tüm uygulamalar" or one app of the preview: what the colour rows below edit. */
@Composable
private fun TargetRow(
    apps: List<PreviewApp>,
    icons: List<ImageBitmap>,
    selected: PreviewApp?,
    onPick: (PreviewApp?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            TargetChip(label = "Tüm uygulamalar", icon = null, on = selected == null) {
                onPick(null)
            }
        }
        items(apps.size) { i ->
            val app = apps[i]
            TargetChip(
                label = app.label,
                icon = icons.getOrNull(i),
                on = selected?.info?.componentName == app.info.componentName,
            ) {
                onPick(app)
            }
        }
    }
}

@Composable
private fun TargetChip(label: String, icon: ImageBitmap?, on: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.clip(RoundedCornerShape(20.dp))
                .background(
                    if (on) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .clickable(onClick = onClick)
                .padding(
                    start = if (icon != null) 8.dp else 18.dp,
                    end = 18.dp,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
    ) {
        if (icon != null) {
            Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color =
                if (on) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 10.dp),
    )
}

@Composable
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { (value, label) ->
            val on = value == selected
            Text(
                text = label,
                color =
                    if (on) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                modifier =
                    Modifier.clip(RoundedCornerShape(20.dp))
                        .background(
                            if (on) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .clickable { onPick(value) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun SwatchRow(
    look: IconLook,
    role: String,
    selected: String,
    inherit: Boolean,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(StudioPrefs.SWATCHES) { swatch ->
            val on = swatch.value == selected
            val ring by
                animateDpAsState(
                    targetValue = if (on) 3.dp else 0.dp,
                    animationSpec =
                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                    label = "swatchRing",
                )
            val color = Color(StudioPrefs.swatchColor(context, look, swatch, role, inherit))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(64.dp).clickable { onPick(swatch.value) },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(48.dp)
                            // A 0 dp border is a hairline in Compose: transparent when off.
                            .border(
                                ring,
                                if (on) MaterialTheme.colorScheme.onBackground
                                else Color.Transparent,
                                CircleShape,
                            )
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(1.dp, Color(0x33808080), CircleShape),
                ) {
                    if (swatch.value.isEmpty()) {
                        Text(
                            text = "A",
                            color = if (luminance(color) > 0.5f) Color.Black else Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = swatch.label,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ShapeRow(selected: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val paths = remember { StudioPrefs.SHAPES.map { shapePath(context, it.first) } }
    val fill = MaterialTheme.colorScheme.onBackground
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(StudioPrefs.SHAPES.size) { i ->
            val (pkg, label) = StudioPrefs.SHAPES[i]
            val on = pkg == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier.width(76.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                        )
                        .clickable { if (!on) onPick(pkg) }
                        .padding(vertical = 10.dp),
            ) {
                val path = paths[i]
                Canvas(modifier = Modifier.size(44.dp)) {
                    if (path != null) {
                        val s = size.minDimension / 100f
                        translate((size.width - 100f * s) / 2f, (size.height - 100f * s) / 2f) {
                            scale(s, s, pivot = Offset.Zero) {
                                drawPath(path.asComposePath(), fill)
                            }
                        }
                    } else {
                        drawCircle(fill)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The icon mask of a shape overlay (config_icon_mask, 100 x 100 view port), null if unreadable. */
private fun shapePath(context: Context, pkg: String): android.graphics.Path? =
    try {
        val res = context.packageManager.getResourcesForApplication(pkg)
        val id = res.getIdentifier("config_icon_mask", "string", pkg)
        if (id == 0) null else PathParser.createPathFromPathData(res.getString(id))
    } catch (e: Exception) {
        Log.w("LoxyIconStudio", "No icon mask in $pkg", e)
        null
    }

/** The home wallpaper, scaled down for the preview card; null without one. */
private fun loadWallpaper(context: Context): ImageBitmap? =
    try {
        val d = WallpaperManager.getInstance(context).drawable as? BitmapDrawable
        val src = d?.bitmap
        if (src == null) {
            null
        } else {
            val w = 720
            val h = (src.height * (w / src.width.toFloat())).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(src, w, h, true).asImageBitmap()
        }
    } catch (e: RuntimeException) {
        Log.w("LoxyIconStudio", "No wallpaper for the preview", e)
        null
    }

private fun luminance(c: Color): Float = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
