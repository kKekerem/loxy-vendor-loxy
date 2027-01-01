package com.cove.bridge.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LinkState {
    Disconnected,
    Discovering,
    Connecting,
    Connected
}

data class DiscoveredPc(
    val pcDeviceId: String,
    val pcName: String,
    val host: String,
    val port: Int,
    val isUsb: Boolean = false,
    val viaBluetooth: Boolean = false,
    /** Its Cove is from before the sealed link. */
    val old: Boolean = false
)

data class PcPowerState(
    val pcName: String = "PC",
    val hasBattery: Boolean = false,
    val batteryLevel: Int = 100,
    val isCharging: Boolean = true
)

data class PcMediaInfo(
    val sourceApp: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val mediaUri: String? = null,
    val artworkBase64: String? = null,
    val artworkHash: String? = null
)

data class ReceivedPcFile(
    val transferId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val contentUri: Uri,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PcFeedItem(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val rawText: String? = null,
    val file: ReceivedPcFile? = null
)

data class ActiveTransferBanner(
    val fileName: String,
    val direction: String,
    val progress: Float,
    val detail: String
)

data class CoveUiState(
    val linkState: LinkState = LinkState.Disconnected,
    val activeHost: String = "",
    val activeTransport: String = "",
    val pcPower: PcPowerState = PcPowerState(),
    val pcMedia: PcMediaInfo? = null,
    val phoneMedia: PcMediaInfo? = null,
    val discoveredPcs: List<DiscoveredPc> = emptyList(),
    val feed: List<PcFeedItem> = emptyList(),
    val activeTransfer: ActiveTransferBanner? = null,
    val mirroredNotifCount: Int = 0,
    /** The computer shows this phone's screen. */
    val screenShown: Boolean = false,
    val lastError: String? = null
)

object CoveStateStore {
    private val _state = MutableStateFlow(CoveUiState())
    val state: StateFlow<CoveUiState> = _state.asStateFlow()

    fun setLink(
        linkState: LinkState,
        host: String = _state.value.activeHost,
        transport: String = _state.value.activeTransport,
        error: String? = null
    ) {
        _state.update {
            it.copy(
                linkState = linkState,
                activeHost = host,
                activeTransport = transport,
                pcMedia = if (linkState == LinkState.Disconnected) null else it.pcMedia,
                lastError = error
            )
        }
    }

    fun setPcPower(power: PcPowerState) {
        _state.update { it.copy(pcPower = power) }
    }

    fun setPcMedia(media: PcMediaInfo?) {
        _state.update { it.copy(pcMedia = media) }
    }

    fun setPhoneMedia(media: PcMediaInfo?) {
        _state.update { it.copy(phoneMedia = media) }
    }

    fun addOrUpdateDiscoveredPc(pc: DiscoveredPc) {
        _state.update { cur ->
            val filtered = cur.discoveredPcs.filterNot { it.host == pc.host && it.port == pc.port }
            val merged = listOf(pc) + filtered
            // Prefer Wi-Fi (including BLE-found Wi-Fi / Hotspot) cleanly alongside USB
            cur.copy(discoveredPcs = merged.sortedByDescending { (if (it.viaBluetooth) 2 else 0) + (if (!it.isUsb) 1 else 0) })
        }
    }

    fun setScreen(shown: Boolean) {
        _state.update { it.copy(screenShown = shown) }
    }

    fun setTransfer(banner: ActiveTransferBanner?) {
        _state.update { it.copy(activeTransfer = banner) }
    }

    fun pushFeedItem(item: PcFeedItem) {
        _state.update { cur ->
            cur.copy(feed = (listOf(item) + cur.feed.filterNot { it.id == item.id }).take(40))
        }
    }

    fun incrementMirroredNotifications() {
        _state.update { it.copy(mirroredNotifCount = it.mirroredNotifCount + 1) }
    }
}
