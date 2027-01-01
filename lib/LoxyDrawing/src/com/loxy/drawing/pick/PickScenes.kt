/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import com.loxy.common.LoxyCam
import com.loxy.common.LoxyGlassHue
import com.loxy.common.LoxyGround
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxyMaterial
import com.loxy.drawing.panel.PanelPlan
import java.util.Locale

/** Which settings are chosen on pictures, with what scene, and which settings belong to the chosen thing. */
object PickScenes {
    private class Entry(val scene: () -> PickScene, val related: List<String>, val names: Map<String, String>)

    private val all = HashMap<String, Entry>()

    private fun add(key: String, scene: () -> PickScene, related: List<String> = emptyList(), vararg names: Pair<String, String>) {
        all[key] = Entry(scene, related, mapOf(*names))
    }

    init {
        add(
            LoxyKeys.SB_BATTERY_STYLE, ::BatteryScene, listOf(LoxyKeys.SB_BATTERY_PERCENT, LoxyKeys.SB_BATTERY_SIZE),
            "icon" to "Android", "dots" to "Noktalar", "text" to "Yazı",
        )
        add(LoxyKeys.SB_CLOCK_POSITION, ::ClockPlaceScene, listOf("clock_seconds"))
        add(LoxyKeys.DOCK_STYLE, { HomeBottomScene(LoxyKeys.DOCK_STYLE) }, listOf("loxy_drawer_button"),
            "float" to "Yüzen", "edge" to "Kenardan", "none" to "Boş")
        add(LoxyKeys.ICON_BIG, { HomeBottomScene(LoxyKeys.ICON_BIG) }, listOf("loxy_icon_size", LoxyKeys.ICON_LABELS), "0" to "Küçük", "1" to "Büyük")
        add(LoxyKeys.ICON_LABELS, { HomeBottomScene(LoxyKeys.ICON_LABELS) }, listOf("loxy_icon_size"))
        add(LoxyKeys.HOME_GRID, ::HomeGridScene, listOf("loxy_icon_size"))
        add(LoxyKeys.DRAWER_LAYOUT, ::DrawerScene, emptyList(),
            "vertical" to "Liste", "paged" to "Sayfalı", "alpha" to "Harflerle")
        add("loxy_recents_style", ::RecentsScene, emptyList(),
            "duz" to "Düz", "egri" to "Eğri", "yigin" to "Yığın", "kucuk" to "Küçük", "dikey" to "Deste", "izgara" to "Izgara")
        add("loxy_back_anim", ::BackScene, emptyList(),
            "kart" to "Kart", "sayfa" to "Sayfa", "orta" to "Ortada", "parmak" to "Parmakla")
        add(LoxyKeys.ICON_MODE, { IconScene(LoxyKeys.ICON_MODE, false) }, listOf(LoxyKeys.ICON_LIGHT, ClearIcons.THROUGH, LoxyKeys.ICON_COLOR_BG, LoxyKeys.ICON_SHADE,
            LoxyKeys.ICON_STRENGTH, LoxyKeys.ICON_COLOR_GLYPH, LoxyKeys.ICON_COLOR_DETAIL),
            "duo" to "İki renk", "default" to "Kendi rengi", "clear" to "Berrak", "dark" to "Koyu", "tinted" to "Tek renk", "tones" to "Renk tonları",
            "auto" to "Otomatik", "trio" to "Üç renk")
        add(LoxyKeys.ICON_LIGHT, { IconScene(LoxyKeys.ICON_LIGHT, false) }, listOf(LoxyKeys.ICON_MODE), "auto" to "Otomatik", "light" to "Açık", "dark" to "Koyu")
        add(LoxyKeys.WIDGET_SHAPE, ::WidgetShapeScene, emptyList(), "loxy" to "Loxy", "round" to "Yuvarlak", "pill" to "Hap", "arch" to "Kemer",
            "four_sided_cookie" to "Kurabiye")
        add("loxy_v_shape", { IconScene("loxy_v_shape", true) })
        add("loxy_icon_anim", ::LiveIconScene, emptyList(), "1" to "Canlı", "0" to "Durgun")
        add(LoxyKeys.QS_TILE_SHAPE, { PanelScene(LoxyKeys.QS_TILE_SHAPE) }, emptyList(), "ios" to "Daire", "rounded" to "Yumuşak")
        add(PanelPainter.SLIDERS, { PanelScene(PanelPainter.SLIDERS) }, listOf(LoxyKeys.QS_SLIDER_POSITION),
            "vertical" to "Dikey", "horizontal" to "Yatay")
        add(LoxyKeys.QS_SLIDER_POSITION, { PanelScene(LoxyKeys.QS_SLIDER_POSITION) })
        add(PanelPainter.MEDIA, { PanelScene(PanelPainter.MEDIA) }, emptyList(), "large" to "Büyük")
        for ((surface, drawer) in listOf(LoxyMaterial.SHADE to false, LoxyMaterial.DRAWER to true)) {
            add(LoxyGround.key(surface, LoxyGround.KIND), { GroundScene(drawer) },
                listOf(LoxyGround.COLOR, LoxyGround.THROUGH, LoxyGround.THROUGH_SOLID).map { LoxyGround.key(surface, it) },
                "yogun" to "Yoğun cam", "hafif" to "Hafif cam", "seffaf" to "Şeffaf cam", "yok" to "Camsız")
        }
        add(PanelPainter.LAYOUT, ::PanelLayoutScene, emptyList(), "dual" to "Bölünmüş", "unified" to "Tek panel")
        add(PanelPlan.KEY, ::PanelOpeningScene, listOf(PanelPainter.LAYOUT), "perde" to "Perde", "yay" to "Yaylı", "cam" to "Köşeden",
            "hizli" to "Hızlı")
        add("loxy_notif_card", ::NotificationCardScene, emptyList(), "pixel" to "Standart", "ios" to "Ayrık", "minimal" to "Sıkı")
        add("loxy_notif_anim", ::NotificationArrivalScene, emptyList(), "notch_detach" to "Çentikten", "island" to "Adadan",
            "spring_drop" to "Yaylı", "slide_side" to "Yandan", "pop" to "Büyüyerek", "droplet" to "Damla",
            "fade_rise" to "Yükselerek", "flip" to "Kapak", "aosp" to "Android")
        add("loxy_kb_anim", ::TypingScene, emptyList(), "particles" to "Kıvılcım", "ripple" to "Işık dalgası",
            "none" to "Kapalı")
        add("loxy_kb_theme", ::KeyboardThemeScene, listOf(LoxyKeys.KB_KEY_COLOR, LoxyKeys.KB_TEXT_COLOR), "auto" to "Sistem", "dark" to "Koyu",
            "light" to "Açık", "amoled" to "Siyah", "accent" to "Vurgu", "aosp" to "Android")
        add("loxy_kb_bg", ::KeyboardGroundScene, listOf(LoxyKeys.KB_BG_COLOR), "theme" to "Tema", "solid" to "Düz renk")
        add("loxy_island_mode", ::IslandScene, emptyList(), "auto" to "Otomatik", "island" to "Dinamik ada", "notch" to "Çentik",
            "pill" to "Hap", "nowbar" to "Alt şerit", "off" to "Kapalı")
        add("loxy_edge_style", ::EdgeLightScene, listOf("loxy_edge_width"), "line" to "Çizgi", "wave" to "Dalga",
            "shimmer" to "Parıltı", "pulse" to "Nabız", "prism" to "Prizma")
        add(LoxyKeys.CHARGE_ANIM, ::ChargeScene, listOf("loxy_charge_height"), "energy" to "Enerji", "notch" to "Çentikten",
            "capsule" to "Kapsül", "crystal" to "Cam mercek", "liquid" to "Sıvı", "wave" to "Dalga", "rings" to "Halkalar",
            "bolt" to "Şimşek", "off" to "Kapalı")
        for ((key, on) in listOf("loxy_screen_off_anim" to false, "loxy_screen_on_anim" to true)) {
            add(key, { CurtainScene(on) }, emptyList(), "fade" to "Sönme", "crt" to "Eski TV", "crystal" to "Kristal",
                "sweep" to "Göz kapağı", "notch" to "Çentiğe", "iris" to "İris", "pulse_ring" to "Halka",
                "liquid_curtain" to "Sıvı", "dots" to "Noktalar", "blinds" to "Panjur", "squircle" to "Simge", "off" to "Android")
        }
        add(LoxyKeys.UNLOCK_EFFECT, ::UnlockScene, listOf(LoxyKeys.UNLOCK_ANIM, LoxyKeys.WALL_FLOW), "akis" to "Tek akış", "none" to "Yok",
            "fade" to "Solma", "swirl" to "Girdap", "curtain" to "Perde", "ripple" to "Su", "mosaic" to "Taşlar",
            "wave" to "Kumaş", "iris" to "Açıklık", "dissolve" to "Toz", "zoom_blur" to "İçinden")
        add(LoxyKeys.FP_ANIM, ::FingerScene, listOf(LoxyKeys.UNLOCK_EFFECT, LoxyKeys.UNLOCK_ANIM, LoxyKeys.WALL_FLOW), "rear" to "Arkadan ışık", "pressure_ripple" to "Basınç",
            "print" to "Parmak izi", "ring" to "Halka", "prism" to "Prizma", "dotscan" to "Noktalar", "glass" to "Cam mercek",
            "aosp" to "Android", "off" to "Kapalı")
        add(LoxyKeys.AOD_STYLE, ::AodScene, emptyList(), "lock" to "Kilit saati", "dim_wallpaper" to "Duvar kağıdıyla",
            "tam_ekran" to "Önce duvar kağıdı", "black" to "İnce", "orta" to "Ortada", "dots" to "Noktalar", "led" to "LED saat")
        add(LoxyKeys.BUTTON_ANIM, ::KeyScene, emptyList(), "liquid_drop" to "Kenar şişer", "edge_glow" to "Işık", "ripple" to "Halkalar",
            "line_sweep" to "Işık çizgisi", "pulse" to "Çubuk", "spark" to "Kıvılcım", "glass" to "Cam mercek", "off" to "Kapalı")
        add(LoxyKeys.VOLUME_POSITION, ::VolumeScene, emptyList(), "notch" to "Çentikte", "right" to "Sağ panel", "left" to "Sol panel",
            "kapsul" to "Kapsül", "damla" to "Damla", "sesler" to "Bütün sesler")
        add(LoxyKeys.POWER_MENU_STYLE, ::PowerScene, emptyList(), "slide" to "Kaydır", "cek" to "Yukarı / aşağı", "daire" to "Daireler",
            "side" to "Tuşun yanında", "pills" to "Android")
        for ((key, on) in listOf(LoxyKeys.MOTION_APP_OPEN to true, LoxyKeys.MOTION_APP_CLOSE to false)) {
            add(key, { AppWindowScene(on) }, emptyList(), "0" to "Simgeden", "1" to "Kavisli", "2" to "Esnek", "3" to "Derinlik",
                "4" to "Ortadan", "5" to "Alttan", "6" to "Yandan", "7" to "Damla", "8" to "Yalın", "9" to "İçine dal", "10" to "Kart", "11" to "Akışkan", "12" to "Aralanan", "13" to "Kapsül")
        }
        add(CrossingScene.KEY, ::CrossingScene, emptyList(), "crystal" to "Kristal", "crt" to "Eski TV", "iris" to "İris", "notch" to "Çentiğe",
            "fade" to "Sönme", "off" to "Kapalı")
        add(LoxyKeys.WALL_EFFECT, ::WeatherScene, emptyList(), "none" to "Yok", "rain" to "Yağmur", "window" to "Camda yağmur", "snow" to "Kar", "fog" to "Sis")
        add(SwitchScene.STYLE, { SwitchScene(SwitchScene.STYLE) }, listOf(SwitchScene.COLOR), "standart" to "Sade", "etiketli" to "İşaretli",
            "cerceveli" to "Çerçeveli", "aosp" to "Android")
        add(SwitchScene.COLOR, { SwitchScene(SwitchScene.COLOR) }, emptyList(), "yesil" to "Yeşil", "vurgu" to "Vurgu")
        add(LoxyKeys.SLIDER_STYLE, ::SliderScene, emptyList(), "loxy" to "Cam topuz", "m3" to "Android", "thick" to "Kalın", "thin" to "İnce")
        add(LoxyKeys.CHECK_STYLE, ::CheckScene, emptyList(), "loxy" to "Loxy", "aosp" to "Android")
        add(LoxyKeys.ALERT_STYLE, ::AlertScene, emptyList(), "loxy" to "Loxy", "aosp" to "Android")
        add(LoxyKeys.MENU_STYLE, ::MenuScene, emptyList(), "loxy" to "Loxy", "aosp" to "Android")
        add(LOCK_CLOCK, ::LockClockScene, LOCK_CLOCK_PARTS.map { LOCK_CLOCK + it })
        add(ThemeScene.MODE, { ThemeScene(ThemeScene.MODE) }, emptyList(), "solar" to "Güneşe göre", "light" to "Açık", "dark" to "Koyu", "extra_dark" to "Siyah")
        add(ThemeScene.ACCENT, { ThemeScene(ThemeScene.ACCENT) }, listOf("loxy_v_accent_hex"), "auto" to "Duvar kağıdı", "#0091FF" to "Mavi", "#00C0E8" to "Camgöbeği",
            "#6155F5" to "Çivit", "#CB30E0" to "Mor", "#FF2D55" to "Pembe", "#FF383C" to "Kırmızı", "#FF8D28" to "Turuncu", "#FFCC00" to "Sarı",
            "#34C759" to "Yeşil", "#00C8B3" to "Nane", "#00C3D0" to "Turkuaz", "#FFFFFF" to "Beyaz")
        add(ThemeScene.ICONS, { ThemeScene(ThemeScene.ICONS) }, emptyList(), "category" to "Kategori", "accent" to "Vurgu", "mono" to "Siyah / beyaz",
            "gray" to "Gri", "aosp" to "Android")
        add("loxy_v_font", ::FontScene, emptyList(), "com.loxy.overlay.font.rubik" to "Rubik",
            "com.loxy.overlay.font.loxysans" to "Loxy Sans", "com.loxy.overlay.font.round" to "Yuvarlak",
            "com.loxy.overlay.font.plain" to "Google Sans", "default" to "Roboto",
            "com.loxy.overlay.font.inter" to "Inter", "com.loxy.overlay.font.manrope" to "Manrope", "com.loxy.overlay.font.condensed" to "Dar",
            "com.loxy.overlay.font.source" to "Source Sans", "com.android.theme.font.notoserifsource" to "Noto Serif",
            "com.loxy.overlay.font.casual" to "Rahat", "com.loxy.overlay.font.cursive" to "El yazısı")
        add(CardHueScene.KEY, ::CardHueScene, listOf(LoxyCam.KEY + "renk.guc", CardHueScene.OWN) + LoxyCam.parts("renkli").map { LoxyCam.KEY + "parca.$it.renkli" },
            LoxyGlassHue.FROM_BEHIND to "Arkadan", LoxyGlassHue.FROM_APP to "Uygulama", LoxyGlassHue.FROM_ACCENT to "Vurgu",
            LoxyGlassHue.FROM_OWN to "Seçtiğin", LoxyGlassHue.NONE to "Renksiz")
        add(GlassLookScene.KEY, ::GlassLookScene, emptyList(), "buz" to "Buz", "duru" to "Duru", "bugu" to "Buğu", "kar" to "Kar", "kristal" to "Kristal")
        for ((place, scene) in GlassScene.PLACES) add(GlassScene.key(place), scene, emptyList(),
            "yok" to "Camsız", "seffaf" to "Şeffaf", "hafif" to "Hafif", "yogun" to "Yoğun")
    }

    /** Not a setting of its own: a view of the clock in the lock screen's document. */
    const val LOCK_CLOCK = "loxy_v_lock_clock"
    val LOCK_CLOCK_PARTS get() = listOf("_cam", "_kind", "_size", "_weight", "_width", "_tall", "_color", "_seconds", "_depth")

    fun has(key: String) = key in all

    fun of(key: String): PickScene? = all[key]?.scene?.invoke()

    fun related(key: String): List<String> = all[key]?.related ?: emptyList()

    /** What the phone does as long as nobody has chosen. */
    fun first(key: String): String = if (LoxyCam.isKey(key)) LoxyCam.factory(key) ?: "" else all[key]?.names?.keys?.firstOrNull() ?: ""

    /** Item 346.4: the options that wait behind "Daha fazla", where a choice has more than a few. */
    private val more: Map<String, Set<String>> = HashMap<String, Set<String>>().apply {
        put("loxy_v_shape", listOf("teardrop", "hexagon", "cookie7", "clover", "flower", "sunny").map { "com.loxy.overlay.shape.$it" }.toSet())
        put(LoxyKeys.ICON_MODE, setOf("trio", "pixel"))
        put(LoxyKeys.WIDGET_SHAPE, setOf("arch", "four_sided_cookie"))
        put("loxy_notif_anim", setOf("pop", "droplet", "fade_rise", "flip", "aosp"))
        for (key in listOf("loxy_screen_off_anim", "loxy_screen_on_anim")) {
            put(key, setOf("crt", "notch", "iris", "liquid_curtain", "squircle"))
        }
        put(LoxyKeys.CHARGE_ANIM, setOf("liquid", "wave", "rings", "bolt"))
        put(LoxyKeys.UNLOCK_EFFECT, setOf("swirl", "curtain", "mosaic", "wave", "dissolve", "zoom_blur"))
        put(LoxyKeys.FP_ANIM, setOf("pressure_ripple", "prism", "dotscan", "aosp"))
        put(LoxyKeys.BUTTON_ANIM, setOf("ripple", "line_sweep", "pulse", "spark"))
        for (key in listOf(LoxyKeys.MOTION_APP_OPEN, LoxyKeys.MOTION_APP_CLOSE)) put(key, setOf("4", "5", "6"))
        put("loxy_v_font", setOf("com.loxy.overlay.font.condensed", "com.loxy.overlay.font.source", "com.android.theme.font.notoserifsource",
            "com.loxy.overlay.font.casual", "com.loxy.overlay.font.cursive"))
    }

    fun waits(key: String, value: String): Boolean = more[key]?.contains(value) == true

    private val TURKISH = Locale("tr")

    /** What the list's own [text] says besides the [name]: the part in brackets, or a text that is clearly longer. */
    fun about(name: String, text: String): String? {
        val inside = text.substringAfter('(', "").substringBeforeLast(')', "")
        val rest = when {
            inside.isNotEmpty() && inside.lowercase(TURKISH) !in name.lowercase(TURKISH) -> inside
            '(' !in text && text.length > name.length + 8 && !text.startsWith(name, ignoreCase = true) -> text
            else -> return null
        }
        return rest.replaceFirstChar { it.titlecase(TURKISH) }
    }

    /** A short name for a button; without one, what the list's own [name] says before the brackets. */
    fun name(key: String, value: String, name: String): String = all[key]?.names?.get(value)?.ifEmpty { null } ?: name.substringBefore(" (")
}
