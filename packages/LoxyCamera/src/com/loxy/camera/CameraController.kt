/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.media.AudioManager
import android.media.MediaActionSound
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MeteringPoint
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.PendingRecording
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LifecycleOwner
import com.loxy.common.LoxySpringValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class CaptureMode { PHOTO, VIDEO }

enum class FlashSetting { OFF, AUTO, ON }

/** Where the user touched to focus, in the viewfinder; [locked]: held, so focus and light stay until the next touch. */
data class FocusPoint(val x: Float, val y: Float, val locked: Boolean, val id: Int)

/** A picture just taken: what the round picture beside the shutter shows. */
data class Shot(val uri: Uri, val fresh: Boolean)

/**
 * CameraX for the screen: binds the preview with photo or video capture (one at a time, so LIMITED / LEGACY camera
 * HALs never get more streams than they support) and exposes the state the UI draws. Main thread.
 *
 * <p>[job] is another app's request for one picture or video (item 333.3): it goes to a file of ours first and is only
 * handed over when the user takes it.
 */
class CameraController(private val context: Context, val job: CaptureJob?, private val secure: Boolean) {
    var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)
        private set
    var mode by mutableStateOf(if (job?.video == true) CaptureMode.VIDEO else CaptureMode.PHOTO)
        private set
    var front by mutableStateOf(job?.front == true)
        private set
    private var backFlash by mutableStateOf(FlashSetting.OFF)
    private var frontFlash by mutableStateOf(FlashSetting.OFF)
    /** Each side of the phone keeps its own: the front one's is the whole screen in white. */
    val flash: FlashSetting
        get() = if (front) frontFlash else backFlash
    /** Light while filming. */
    var torch by mutableStateOf(false)
        private set
    /** Whether this camera has a light; the front one uses the screen as light for photos. */
    var hasFlash by mutableStateOf(false)
        private set
    /** The zoom as the user reads it: 1 is the main lens, below it the wide one. */
    var zoom by mutableFloatStateOf(1f)
        private set
    var minZoom by mutableFloatStateOf(1f)
        private set
    var maxZoom by mutableFloatStateOf(1f)
        private set
    var recording by mutableStateOf(false)
        private set
    var recordedSeconds by mutableLongStateOf(0L)
        private set
    var last by mutableStateOf<Shot?>(null)
        private set
    var error by mutableStateOf(false)
        private set
    /** Pictures are flowing: false from a change of camera or mode until the new one delivers its first frame. */
    var live by mutableStateOf(false)
        private set
    /** The camera is off because nobody touched the screen for a while; [wake] turns it on again. */
    var asleep by mutableStateOf(false)
        private set
    /** Bumped on every shot: the UI blinks the viewfinder. */
    var shots by mutableIntStateOf(0)
        private set
    /** Seconds before the shot: 0, 3 or 10. */
    var timer by mutableIntStateOf(0)
        private set
    /** Seconds left; 0 when nothing is counting. */
    var countdown by mutableIntStateOf(0)
        private set
    var focus by mutableStateOf<FocusPoint?>(null)
        private set
    /** The light set by hand, -1 to 1 of what the camera allows; 0 as measured. */
    var exposure by mutableFloatStateOf(0f)
        private set
    var canExpose by mutableStateOf(false)
        private set
    /** The picture or video taken for another app, waiting for "Kullan" or "Yeniden çek". */
    var review by mutableStateOf<File?>(null)
        private set
    /** The screen is the flash of the front camera: all white, as bright as it goes. */
    var screenLight by mutableStateOf(false)
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val sound by lazy { MediaActionSound() }
    private val audio = context.getSystemService(AudioManager::class.java)
    private var provider: ProcessCameraProvider? = null
    private var owner: LifecycleOwner? = null
    private var camera: Camera? = null
    /** The wide lens as a camera of its own, when the phone shows it as one. */
    private var wideInfo: CameraInfo? = null
    private var wideRatio = 1f
    private var wide = false
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var rotation = Surface.ROTATION_0
    @Volatile private var session: CameraCaptureSession? = null
    private var focusId = 0
    /** The point of the last measuring, and whether it stays until the next touch. */
    private var metered: MeteringPoint? = null
    private var stays = false

    /** The steps of the zoom bar: the wide lens, the main one, then what the camera can enlarge. */
    val stops: FloatArray
        get() {
            val s = ArrayList<Float>(4)
            if (minZoom < 0.95f) s.add(minZoom)
            for (z in floatArrayOf(1f, 2f, 5f)) if (z <= maxZoom + 0.01f) s.add(z)
            return s.toFloatArray()
        }

    // ------------------------------------------------------------------ the camera

    fun start(owner: LifecycleOwner) {
        this.owner = owner
        // the lock screen's camera shows only what it took itself
        if (job == null && !secure) loadLast()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    val p = future.get()
                    provider = p
                    findWide(p)
                    bind()
                } catch (e: Exception) {
                    Log.w(TAG, "No camera provider", e)
                    error = true
                }
            },
            context.mainExecutor,
        )
    }

    /** Another back camera that sees clearly more than the main one is the wide lens. */
    private fun findWide(p: ProcessCameraProvider) {
        val w =
            p.availableCameraInfos
                .filter { it.lensFacing == CameraSelector.LENS_FACING_BACK }
                .minByOrNull { it.intrinsicZoomRatio } ?: return
        if (w.intrinsicZoomRatio > 0.8f) return
        wideInfo = w
        wideRatio = (w.intrinsicZoomRatio * 10).roundToInt() / 10f
    }

    private fun ratio(video: Boolean) =
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (video) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            )
            .build()

    private fun buildPreview(video: Boolean): Preview {
        val b = Preview.Builder().setResolutionSelector(ratio(video))
        // the first finished frame of a new session: the new camera really shows something
        Camera2Interop.Extender(b)
            .setSessionCaptureCallback(
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        s: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult,
                    ) {
                        if (s === session) return
                        session = s
                        handler.post { live = true }
                    }
                }
            )
        return b.build().apply { setSurfaceProvider { surfaceRequest = it } }
    }

    private fun bind() {
        val p = provider ?: return
        val o = owner ?: return
        val w = wideInfo
        val selector =
            when {
                front -> CameraSelector.DEFAULT_FRONT_CAMERA
                wide && w != null -> w.cameraSelector
                else -> CameraSelector.DEFAULT_BACK_CAMERA
            }
        dropFocus()
        gliding = false
        glide.stop()
        live = false
        try {
            p.unbindAll()
            val info = p.getCameraInfo(selector)
            hasFlash = info.hasFlashUnit()
            val c =
                when (mode) {
                    CaptureMode.PHOTO -> {
                        val ic =
                            ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .setResolutionSelector(ratio(false))
                                .setTargetRotation(rotation)
                                .build()
                        ic.screenFlash = if (front && !hasFlash) light else null
                        imageCapture = ic
                        videoCapture = null
                        applyFlash()
                        p.bindToLifecycle(o, selector, buildPreview(false), ic)
                    }
                    CaptureMode.VIDEO -> {
                        val recorder =
                            Recorder.Builder()
                                .setQualitySelector(
                                    QualitySelector.from(
                                        if (job?.small == true) Quality.SD else Quality.FHD,
                                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                                    )
                                )
                                .build()
                        val vc =
                            VideoCapture.Builder(recorder)
                                .setTargetRotation(rotation)
                                .setMirrorMode(MirrorMode.MIRROR_MODE_OFF)
                                .setVideoStabilizationEnabled(
                                    Recorder.getVideoCapabilities(info).isStabilizationSupported
                                )
                                .build()
                        videoCapture = vc
                        imageCapture = null
                        p.bindToLifecycle(o, selector, buildPreview(true), vc)
                    }
                }
            camera = c
            val state = c.cameraInfo.zoomState.value
            val most = state?.maxZoomRatio ?: 1f
            when {
                front -> {
                    minZoom = state?.minZoomRatio ?: 1f
                    maxZoom = most
                }
                w != null -> {
                    minZoom = wideRatio
                    if (!wide) maxZoom = most
                }
                else -> {
                    minZoom = state?.minZoomRatio ?: 1f
                    maxZoom = most
                }
            }
            if (!(wide && zoom < 1f)) zoom = 1f
            apply(zoom)
            canExpose = c.cameraInfo.exposureState.isExposureCompensationSupported
            if (mode == CaptureMode.VIDEO && torch && hasFlash) c.cameraControl.enableTorch(true)
            error = false
        } catch (e: Exception) {
            Log.w(TAG, "Unable to bind the camera", e)
            camera = null
            error = true
        }
    }

    fun choose(m: CaptureMode) {
        if (m == mode || recording || job != null) return
        cancelCountdown()
        mode = m
        torch = false
        bind()
    }

    fun flip() {
        if (recording) return
        cancelCountdown()
        front = !front
        wide = false
        zoom = 1f
        torch = false
        bind()
    }

    /** How the phone is held, as a Surface.ROTATION_ value: pictures are saved upright (item 333.2). */
    fun setRotation(value: Int) {
        if (value == rotation) return
        rotation = value
        imageCapture?.targetRotation = value
        // a video keeps the way it was started
        if (!recording) videoCapture?.targetRotation = value
    }

    // ------------------------------------------------------------------ light

    /** The screen as flash: white first, then the picture. */
    private val light =
        object : ImageCapture.ScreenFlash {
            override fun apply(expirationTimeMillis: Long, listener: ImageCapture.ScreenFlashListener) {
                screenLight = true
                // the panel needs a moment to be white and at full brightness
                handler.postDelayed({ listener.onCompleted() }, 220)
            }

            override fun clear() {
                screenLight = false
            }
        }

    private fun applyFlash() {
        val ic = imageCapture ?: return
        ic.flashMode =
            when {
                flash == FlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
                !hasFlash -> if (front) ImageCapture.FLASH_MODE_SCREEN else ImageCapture.FLASH_MODE_OFF
                flash == FlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
                else -> ImageCapture.FLASH_MODE_ON
            }
    }

    /** Off, on by itself, on; the screen has no "by itself"; while filming the light is on or off. */
    fun nextFlash() {
        if (mode == CaptureMode.VIDEO) {
            if (!hasFlash) return
            torch = !torch
            camera?.cameraControl?.enableTorch(torch)
            return
        }
        val next =
            when (flash) {
                FlashSetting.OFF -> if (hasFlash) FlashSetting.AUTO else FlashSetting.ON
                FlashSetting.AUTO -> FlashSetting.ON
                FlashSetting.ON -> FlashSetting.OFF
            }
        if (front) frontFlash = next else backFlash = next
        applyFlash()
    }

    // ------------------------------------------------------------------ zoom

    /** A tapped step: the picture travels there on a spring, equally fast at every size. */
    private val glide =
        LoxySpringValue(0f, floatArrayOf(210f, 1f)) { v, _, settled -> if (!settled || gliding) move(exp(v)) }
    private var gliding = false

    fun glideTo(value: Float) {
        val z = value.coerceIn(minZoom, maxZoom)
        if (wideInfo != null && !front && (z < 1f) != wide) {
            zoomTo(z) // another lens: there is no way between the two
            return
        }
        gliding = false
        glide.snapTo(ln(zoom))
        gliding = true
        glide.animateTo(ln(z))
    }

    fun zoomTo(value: Float) {
        gliding = false
        glide.stop()
        move(value)
    }

    private fun move(value: Float) {
        val z = value.coerceIn(minZoom, maxZoom)
        if (wideInfo != null && !front) {
            val w = z < 1f
            if (w != wide) {
                // a recording belongs to one lens
                if (recording) {
                    zoom = if (wide) 0.99f else 1f
                    apply(zoom)
                    return
                }
                wide = w
                zoom = z
                bind()
                return
            }
        }
        zoom = z
        apply(z)
    }

    private fun apply(z: Float) {
        camera?.cameraControl?.setZoomRatio(if (wide) z / wideRatio else z)
    }

    // ------------------------------------------------------------------ focus and light

    /**
     * Focus and measure the light at a point. ([x], [y]) is where the finger is in the viewfinder, ([sx], [sy]) the
     * same point on the camera's own picture, which lies on its side (item 333.1).
     */
    fun focusAt(x: Float, y: Float, sx: Float, sy: Float, lock: Boolean) {
        val c = camera ?: return
        val r = surfaceRequest?.resolution ?: return
        val point = SurfaceOrientedMeteringPointFactory(r.width.toFloat(), r.height.toFloat()).createPoint(sx, sy)
        metered = point
        stays = lock
        compensate(0f)
        meter(c)
        val f = FocusPoint(x, y, lock, ++focusId)
        focus = f
        handler.removeCallbacks(endFocus)
        if (!lock) handler.postDelayed(endFocus, FOCUS_MS)
    }

    private fun meter(c: Camera) {
        val action = FocusMeteringAction.Builder(metered ?: return)
        if (stays) action.disableAutoCancel() else action.setAutoCancelDuration(FOCUS_MS, TimeUnit.MILLISECONDS)
        c.cameraControl.startFocusAndMetering(action.build())
    }

    private val endFocus = Runnable { dropFocus() }

    private fun dropFocus() {
        handler.removeCallbacks(endFocus)
        focus = null
        compensate(0f)
    }

    /** The light by hand: the point then stays until the next touch. */
    fun expose(by: Float) {
        val c = camera ?: return
        if (focus == null || !canExpose) return
        if (!stays) {
            stays = true
            handler.removeCallbacks(endFocus)
            meter(c)
        }
        compensate((exposure + by).coerceIn(-1f, 1f))
    }

    private fun compensate(value: Float) {
        if (exposure == value) return
        exposure = value
        val c = camera ?: return
        val range = c.cameraInfo.exposureState.exposureCompensationRange
        val index = if (value >= 0f) value * range.upper else -value * range.lower
        c.cameraControl.setExposureCompensationIndex(index.roundToInt())
    }

    // ------------------------------------------------------------------ the shot

    fun nextTimer() {
        cancelCountdown()
        timer = if (timer == 0) 3 else if (timer == 3) 10 else 0
    }

    private val tick =
        object : Runnable {
            override fun run() {
                countdown--
                if (countdown > 0) handler.postDelayed(this, 1000) else fire()
            }
        }

    private fun cancelCountdown() {
        handler.removeCallbacks(tick)
        countdown = 0
    }

    fun shutter() {
        when {
            asleep || review != null || camera == null -> Unit
            recording -> stopVideo()
            countdown > 0 -> cancelCountdown()
            timer > 0 -> {
                countdown = timer
                handler.postDelayed(tick, 1000)
            }
            else -> fire()
        }
    }

    private fun fire() {
        if (mode == CaptureMode.PHOTO) takePhoto() else startVideo()
    }

    private fun play(which: Int) {
        if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL || MediaActionSound.mustPlayShutterSound()) {
            sound.play(which)
        }
    }

    private fun contentValues(mime: String, dir: String, ext: String) =
        ContentValues().apply {
            val name = "LOXY_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
        }

    private fun takePhoto() {
        val ic = imageCapture ?: return
        val file = job?.newFile(context)
        val options =
            if (file != null) ImageCapture.OutputFileOptions.Builder(file).build()
            else
                ImageCapture.OutputFileOptions.Builder(
                        context.contentResolver,
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        contentValues("image/jpeg", FOLDER, "jpg"),
                    )
                    .build()
        ic.takePicture(
            options,
            context.mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onCaptureStarted() {
                    // the moment the sensor is exposed, not the moment of the touch
                    shots++
                    play(MediaActionSound.SHUTTER_CLICK)
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (file != null) review = file else output.savedUri?.let { last = Shot(it, true) }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "Photo failed", exception)
                    file?.delete()
                }
            },
        )
    }

    @SuppressLint("MissingPermission") // CameraActivity asks for RECORD_AUDIO first
    private fun startVideo() {
        val vc = videoCapture ?: return
        val file = job?.newFile(context)
        val pending: PendingRecording =
            if (file != null) {
                val b = FileOutputOptions.Builder(file)
                if (job!!.seconds > 0) b.setDurationLimitMillis(job.seconds * 1000L)
                if (job.bytes > 0) b.setFileSizeLimit(job.bytes)
                vc.output.prepareRecording(context, b.build())
            } else {
                vc.output.prepareRecording(
                    context,
                    MediaStoreOutputOptions.Builder(
                            context.contentResolver,
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        )
                        .setContentValues(contentValues("video/mp4", FOLDER, "mp4"))
                        .build(),
                )
            }
        play(MediaActionSound.START_VIDEO_RECORDING)
        recordedSeconds = 0
        activeRecording =
            pending.withAudioEnabled().start(context.mainExecutor) { event ->
                recordedSeconds = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                when (event) {
                    is VideoRecordEvent.Start -> recording = true
                    is VideoRecordEvent.Finalize -> {
                        recording = false
                        activeRecording = null
                        videoCapture?.targetRotation = rotation
                        play(MediaActionSound.STOP_VIDEO_RECORDING)
                        // stopped at another app's limit is a finished video, not a failure
                        val done =
                            !event.hasError() ||
                                event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED ||
                                event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                        when {
                            !done -> {
                                Log.w(TAG, "Video failed: " + event.error, event.cause)
                                file?.delete()
                            }
                            file != null -> review = file
                            else -> last = Shot(event.outputResults.outputUri, true)
                        }
                    }
                    else -> Unit
                }
            }
    }

    private fun stopVideo() {
        activeRecording?.stop()
    }

    /** "Yeniden çek": the file goes, the camera is there again. */
    fun retake() {
        review?.delete()
        review = null
    }

    // ------------------------------------------------------------------ the last picture

    /** The newest picture or video this camera took (an app may read its own media without a permission). */
    private fun loadLast() {
        val resolver = context.contentResolver
        val app = context.applicationContext
        Thread {
                val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                val uri =
                    try {
                        resolver
                            .query(
                                files,
                                arrayOf(MediaStore.MediaColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE),
                                MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND " +
                                    MediaStore.MediaColumns.OWNER_PACKAGE_NAME + " = ? AND " +
                                    MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (1, 3)",
                                arrayOf("$FOLDER%", app.packageName),
                                MediaStore.MediaColumns.DATE_ADDED + " DESC",
                            )
                            ?.use { c ->
                                if (!c.moveToFirst()) null
                                else
                                    ContentUris.withAppendedId(
                                        if (c.getInt(1) == 3) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                        c.getLong(0),
                                    )
                            }
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "No last picture", e)
                        null
                    }
                handler.post { if (last?.fresh != true) last = uri?.let { Shot(it, false) } }
            }
            .start()
    }

    // ------------------------------------------------------------------ rest

    /** Item 319: turns the camera off, never while it records. */
    fun sleep(): Boolean {
        if (recording || activeRecording != null || countdown > 0) return false
        provider?.unbindAll()
        camera = null
        live = false
        asleep = true
        return true
    }

    fun wake() {
        if (!asleep) return
        asleep = false
        bind()
    }

    /** The screen leaves: a recording ends properly, nothing keeps counting. */
    fun pause() {
        cancelCountdown()
        activeRecording?.stop()
        screenLight = false
    }

    fun release() {
        cancelCountdown()
        handler.removeCallbacks(endFocus)
        activeRecording?.stop()
        provider?.unbindAll()
        camera = null
        sound.release()
    }

    companion object {
        private const val TAG = "LoxyCamera"
        private const val FOLDER = "DCIM/Camera"
        private const val FOCUS_MS = 4000L
    }
}
