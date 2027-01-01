package com.cove.bridge.service

import android.os.Bundle
import com.cove.bridge.data.CoveUiState

/**
 * Loxy OS (item 185, "Cove'u çentiğe uyarla"): Cove's live state for the notch island. The state rides as extras on
 * Cove's own ongoing connection notification, so nothing new is opened to other apps: only the system (SystemUI's
 * notification listener, which builds the island) reads another app's notification extras. Keys are fixed: the
 * SystemUI side reads exactly these.
 */
object LoxyAda {
    const val TUR = "loxy.ada.tur"
    const val BAGLANTI = "loxy.cove.baglanti"
    const val YOL = "loxy.cove.yol"
    const val PC = "loxy.cove.pc"
    const val PC_PILLI = "loxy.cove.pc_pilli"
    const val PC_PIL = "loxy.cove.pc_pil"
    const val PC_SARJDA = "loxy.cove.pc_sarjda"
    const val MEDYA_BASLIK = "loxy.cove.medya_baslik"
    const val MEDYA_SANATCI = "loxy.cove.medya_sanatci"
    const val MEDYA_KAYNAK = "loxy.cove.medya_kaynak"
    const val MEDYA_CALIYOR = "loxy.cove.medya_caliyor"
    const val MEDYA_KONUM = "loxy.cove.medya_konum"
    const val MEDYA_SURE = "loxy.cove.medya_sure"
    const val AKTARIM_DOSYA = "loxy.cove.aktarim_dosya"
    const val AKTARIM_YON = "loxy.cove.aktarim_yon"
    const val AKTARIM_ILERLEME = "loxy.cove.aktarim_ilerleme"
    const val YANSITILAN = "loxy.cove.yansitilan"

    fun extras(s: CoveUiState): Bundle = Bundle().apply {
        putString(TUR, "cove")
        putString(BAGLANTI, s.linkState.name)
        putString(YOL, s.activeTransport)
        putString(PC, s.pcPower.pcName)
        putBoolean(PC_PILLI, s.pcPower.hasBattery)
        putInt(PC_PIL, s.pcPower.batteryLevel)
        putBoolean(PC_SARJDA, s.pcPower.isCharging)
        s.pcMedia?.let {
            putString(MEDYA_BASLIK, it.title)
            putString(MEDYA_SANATCI, it.artist)
            putString(MEDYA_KAYNAK, it.sourceApp)
            putBoolean(MEDYA_CALIYOR, it.isPlaying)
            putLong(MEDYA_KONUM, it.positionMs)
            putLong(MEDYA_SURE, it.durationMs)
        }
        s.activeTransfer?.let {
            putString(AKTARIM_DOSYA, it.fileName)
            putString(AKTARIM_YON, it.direction)
            putFloat(AKTARIM_ILERLEME, it.progress)
        }
        putInt(YANSITILAN, s.mirroredNotifCount)
    }

    /**
     * Only what the island shows: a change elsewhere (the feed, the PC list) must not re-post the notification.
     * Progress in 2 % steps, the media position not at all (the island runs its own clock from position + playing).
     */
    fun anahtar(s: CoveUiState): String = buildString {
        append(s.linkState.name).append('|').append(s.activeTransport).append('|').append(s.pcPower.pcName)
        append('|').append(s.pcPower.hasBattery).append(s.pcPower.batteryLevel).append(s.pcPower.isCharging)
        s.pcMedia?.let { append('|').append(it.title).append(it.artist).append(it.isPlaying).append(it.durationMs) }
        s.activeTransfer?.let {
            append('|').append(it.fileName).append(it.direction).append((it.progress * 50).toInt())
        }
        append('|').append(s.mirroredNotifCount).append(s.screenShown)
    }
}
