/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.iconstudio

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Log
import android.util.PathParser
import android.widget.HorizontalScrollView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassShader
import com.loxy.common.LoxyKeys
import com.loxy.kit.Card
import com.loxy.kit.CardShape
import com.loxy.kit.GlassGround
import com.loxy.kit.GroupTitle
import com.loxy.kit.Ink
import com.loxy.kit.edge
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaCip
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaKaydirici
import com.loxy.parca.ParcaRenkPaneli
import com.loxy.parca.ParcaRenkSatiri
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/**
 * Loxy Simge Stüdyosu: the look of the launcher icons with a live preview of the user's own
 * apps on the user's own wallpaper. Every choice is written at once; the launcher redraws its
 * icons by itself. Flat modes have no effect at all (user, 11 Nov).
 */
class IconStudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StudioScreen() }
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
    val ink = rememberInk()
    val cr = context.contentResolver
    var mode by remember { mutableStateOf(StudioPrefs.mode(cr)) }
    var bg by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_BG)) }
    var glyph by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_GLYPH)) }
    var detail by remember { mutableStateOf(StudioPrefs.role(cr, LoxyKeys.ICON_COLOR_DETAIL)) }
    val shape = remember { StudioPrefs.shape(cr) }
    /** Item 366, the shades of one colour: how deep it is, how much of the app's own colours goes. */
    var shade by remember { mutableStateOf(StudioPrefs.percent(cr, LoxyKeys.ICON_SHADE, 50)) }
    var strength by remember { mutableStateOf(StudioPrefs.percent(cr, LoxyKeys.ICON_STRENGTH, 100)) }
    /** Item 404.5: the light or the dark side of the clear icons. */
    var light by remember { mutableStateOf(StudioPrefs.light(cr)) }
    val look =
        remember(mode, bg, glyph, detail, shade, strength, light) {
            StudioPrefs.look(context, mode, bg, glyph, detail, shade, strength, light)
        }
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
    val wanted by rememberUpdatedState(look to appRaw)
    LaunchedEffect(apps) {
        if (apps.isEmpty()) return@LaunchedEffect
        // icons of ice take longer than a frame: while a colour is dragged the newest look follows the finished one
        snapshotFlow { wanted }.conflate().collect { (now, raw) ->
            icons =
                withContext(renderDispatcher) {
                    apps.map {
                        val pkg = it.info.componentName.packageName
                        val own = StudioPrefs.lookForApp(context, now, raw, pkg)
                        renderer.render(it, ICON_PX, own).asImageBitmap()
                    }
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
            Modifier.fillMaxSize().background(ink.ground)
                .systemBarsPadding()
    ) {
        // The top third is for looking (constitution): the live preview, nothing to touch.
        Preview(ink, apps, icons, wallpaper, look)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                GroupTitle(ink, "Görünüm")
                Chips(StudioPrefs.MODES.map { Chip(it.second) }, StudioPrefs.MODES.indexOfFirst { it.first == mode }) {
                    mode = StudioPrefs.MODES[it].first
                    StudioPrefs.put(cr, LoxyKeys.ICON_MODE, mode)
                }
            }
            if (look.clear) {
                item {
                    GroupTitle(ink, "Açık mı koyu mu")
                    Chips(StudioPrefs.LIGHTS.map { Chip(it.second) }, StudioPrefs.LIGHTS.indexOfFirst { it.first == light }) {
                        light = StudioPrefs.LIGHTS[it].first
                        // the look may still be stored under its old name, which had the side in it
                        StudioPrefs.put(cr, LoxyKeys.ICON_MODE, mode)
                        StudioPrefs.put(cr, LoxyKeys.ICON_LIGHT, light)
                    }
                }
            }
            if (look.flat) {
                item {
                    GroupTitle(ink, "Uygulama")
                    // "Tüm uygulamalar" or one app of the preview: what the colours below paint
                    val chips = remember(apps, icons) {
                        listOf(Chip("Tüm uygulamalar")) +
                            apps.mapIndexed { i, app -> Chip(app.label, icons.getOrNull(i)?.let { BitmapDrawable(context.resources, it.asAndroidBitmap()) }) }
                    }
                    Chips(chips, 1 + apps.indexOfFirst { it.info.componentName == target?.info?.componentName }) {
                        target = apps.getOrNull(it - 1)
                    }
                }
                item {
                    GroupTitle(ink, if (look.tones) "Renk" else "Zemin")
                    Colour(ink, look, LoxyKeys.ICON_COLOR_BG, shownBg, targetPkg != null) { value, settled ->
                        if (targetPkg == null) {
                            bg = value
                            if (settled) StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_BG, value)
                        } else {
                            appRaw = if (settled) StudioPrefs.putAppRole(cr, targetPkg, "bg", value)
                                else StudioPrefs.withAppRole(appRaw, targetPkg, "bg", value)
                        }
                    }
                }
                if (look.tones) {
                    item {
                        GroupTitle(ink, "Ton (koyudan açığa)")
                        Percent(ink, "Ton", shade, { shade = it }) { StudioPrefs.putPercent(cr, LoxyKeys.ICON_SHADE, it) }
                    }
                    item {
                        GroupTitle(ink, "Filtre gücü")
                        Percent(ink, "Filtre gücü", strength, { strength = it }) { StudioPrefs.putPercent(cr, LoxyKeys.ICON_STRENGTH, it) }
                    }
                } else {
                    item {
                        GroupTitle(ink, "Simge")
                        Colour(ink, look, LoxyKeys.ICON_COLOR_GLYPH, shownGlyph, targetPkg != null) { value, settled ->
                            if (targetPkg == null) {
                                glyph = value
                                if (settled) StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_GLYPH, value)
                            } else {
                                appRaw = if (settled) StudioPrefs.putAppRole(cr, targetPkg, "glyph", value)
                                    else StudioPrefs.withAppRole(appRaw, targetPkg, "glyph", value)
                            }
                        }
                    }
                }
                if (mode == LoxyGlassShader.MODE_TRIO && targetPkg == null) {
                    item {
                        GroupTitle(ink, "Üçüncü renk")
                        Colour(ink, look, LoxyKeys.ICON_COLOR_DETAIL, detail, false) { value, settled ->
                            detail = value
                            if (settled) StudioPrefs.put(cr, LoxyKeys.ICON_COLOR_DETAIL, value)
                        }
                    }
                }
            }
            item {
                GroupTitle(ink, "Şekil")
                Shapes(ink, shape) { pkg ->
                    // The overlay change restarts this screen with the new mask.
                    StudioPrefs.putShape(context, pkg)
                }
            }
            item {
                val reset by rememberUpdatedState {
                    StudioPrefs.reset(context)
                    mode = StudioPrefs.DEFAULT_MODE
                    light = LoxyGlassShader.LIGHT_AUTO
                    bg = ""
                    glyph = ""
                    detail = ""
                    shade = 50
                    strength = 100
                    appRaw = ""
                    target = null
                }
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), Alignment.Center) {
                    AndroidView({ c ->
                        ParcaDugme(c).tur(ParcaDugme.Tur.IKINCIL).boy(ParcaDugme.Boy.BUYUK).yazi("Varsayılana dön").apply { setOnClickListener { reset() } }
                    })
                }
            }
        }
    }
}

@Composable
private fun Preview(ink: Ink, apps: List<PreviewApp>, icons: List<ImageBitmap>, wallpaper: ImageBitmap?, look: IconLook) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(CARD)
                .background(ink.card)
                .edge(ink.card)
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
                                Box {
                                    // Item 404.5: the glass of a clear icon is the system's own, over the wallpaper behind it
                                    if (look.clear) {
                                        GlassGround("simge", 23.dp, Color(look.bg), Modifier.size(56.dp), Color(look.bg))
                                    }
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = apps[i].label,
                                        modifier = Modifier.size(56.dp),
                                    )
                                }
                            } else {
                                Spacer(Modifier.size(56.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = apps[i].label,
                                color = Color.White,
                                fontSize = LoxyDesign.TYPE_LABEL.sp,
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

private val CARD = CardShape()

/** One word to choose, with an app's own icon in front of it. */
private class Chip(val name: String, val icon: Drawable? = null)

/** The system's chips in one line that scrolls; one of them is on. */
@Composable
private fun Chips(chips: List<Chip>, at: Int, onPick: (Int) -> Unit) {
    val pick by rememberUpdatedState(onPick)
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                val side = LoxyDesign.dpi(context, LoxyDesign.PAGE_MARGIN - 4f)
                setPadding(side, 0, side, 0)
                addView(ParcaCip.Grup(context).tekSecim(true))
            }
        },
        update = { row ->
            val group = row.getChildAt(0) as ParcaCip.Grup
            while (group.childCount > chips.size) group.removeViewAt(group.childCount - 1)
            chips.forEachIndexed { i, chip ->
                val fresh = i >= group.childCount
                val view = if (fresh) group.ekle(chip.name, -1).vurgu(LoxyDesign.accent(row.context)) else group.getChildAt(i) as ParcaCip
                if (view.metin() != chip.name) view.metin(chip.name)
                view.simge(chip.icon)
                view.dinleyici(object : ParcaCip.Dinleyici {
                    override fun secimDegisti(c: ParcaCip, on: Boolean) {
                        if (on) pick(i)
                    }
                })
                if (view.secili() != (i == at)) view.secili(i == at, !fresh)
            }
        },
    )
}

/** Loxy's own slider, 0..100: [onMove] with the finger, [onDone] when it lets go (that one is stored). */
@Composable
private fun Percent(ink: Ink, name: String, value: Int, onMove: (Int) -> Unit, onDone: (Int) -> Unit) {
    val move by rememberUpdatedState(onMove)
    val done by rememberUpdatedState(onDone)
    Card(ink, Modifier.padding(horizontal = LoxyDesign.PAGE_MARGIN.dp)) { AndroidView(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(44.dp),
        factory = { context ->
            ParcaKaydirici(context).apply {
                setAralik(0f, 100f)
                contentDescription = name
                setDinleyici(
                    object : ParcaKaydirici.Dinleyici {
                        override fun degisti(k: ParcaKaydirici, deger: Float, kullanici: Boolean) {
                            if (!kullanici) return
                            move(deger.roundToInt())
                            // a tap or a key moves it without a drag
                            if (!k.surukleniyor()) done(deger.roundToInt())
                        }

                        override fun bitti(k: ParcaKaydirici) = done(k.deger.roundToInt())
                    }
                )
            }
        },
        update = { if (!it.surukleniyor() && it.deger.roundToInt() != value) it.setDeger(value.toFloat(), true) },
    ) }
}

/** One colour of the icons: the phone's own choices, the system's colours and, at the end, every colour there is. */
@Composable
private fun Colour(ink: Ink, look: IconLook, role: String, value: String, inherit: Boolean, onPick: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val pick by rememberUpdatedState(onPick)
    val automatic = StudioPrefs.colorOf(context, look, "", role, inherit)
    val roles = remember(automatic, role) {
        val seen = HashSet<Int>()
        StudioPrefs.SWATCHES.map { ParcaRenkPaneli.Rol(it.value, it.short, it.label, StudioPrefs.colorOf(context, look, it.value, role, inherit)) to it }
            .filter { (_, s) -> s.value.isEmpty() || seen.add(StudioPrefs.colorOf(context, look, s.value, role, inherit)) }
            .map { it.first }
    }
    Card(ink, Modifier.padding(horizontal = LoxyDesign.PAGE_MARGIN.dp)) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            factory = { c -> ParcaRenkSatiri(c).pay(LoxyDesign.dpi(c, LoxyDesign.CARD_PADDING)) },
            update = {
                it.dinleyici { v, _, settled -> pick(v, settled) }
                if (it.tag !== roles) {
                    it.tag = roles
                    it.roller(roles)
                }
                it.deger(value, StudioPrefs.colorOf(context, look, value, role, inherit))
            },
        )
    }
}

@Composable
private fun Shapes(ink: Ink, selected: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val paths = remember { StudioPrefs.SHAPES.map { shapePath(context, it.first) } }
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
                        .then(if (on) Modifier.background(ink.card, CARD).edge(ink.card) else Modifier)
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { if (!on) onPick(pkg) }
                        .padding(vertical = 10.dp),
            ) {
                val path = paths[i]
                Canvas(modifier = Modifier.size(44.dp)) {
                    if (path != null) {
                        val s = size.minDimension / 100f
                        translate((size.width - 100f * s) / 2f, (size.height - 100f * s) / 2f) {
                            scale(s, s, pivot = Offset.Zero) {
                                drawPath(path.asComposePath(), if (on) ink.accent else ink.text)
                            }
                        }
                    } else {
                        drawCircle(if (on) ink.accent else ink.text)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    color = if (on) ink.text else ink.soft,
                    fontSize = LoxyDesign.TYPE_LABEL.sp,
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
