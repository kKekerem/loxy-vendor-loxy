/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LifecycleOwner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CaptureMode { PHOTO, VIDEO }

enum class FlashSetting(val imageMode: Int) {
    OFF(ImageCapture.FLASH_MODE_OFF),
    AUTO(ImageCapture.FLASH_MODE_AUTO),
    ON(ImageCapture.FLASH_MODE_ON);

    fun next() = entries[(ordinal + 1) % entries.size]
}

/**
 * CameraX for the screen: binds the preview with photo or video capture (one at a time, so
 * LIMITED / LEGACY camera HALs never get more streams than they support) and exposes the state
 * the UI draws.
 */
class CameraController(private val context: Context) {
    var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)
        private set
    var mode by mutableStateOf(CaptureMode.PHOTO)
        private set
    var front by mutableStateOf(false)
        private set
    var flash by mutableStateOf(FlashSetting.OFF)
        private set
    var zoom by mutableFloatStateOf(1f)
        private set
    var minZoom by mutableFloatStateOf(1f)
        private set
    var maxZoom by mutableFloatStateOf(1f)
        private set
    var recording by mutableStateOf(false)
        private set
    var lastCapture by mutableStateOf<Uri?>(null)
        private set
    var error by mutableStateOf(false)
        private set
    /** Bumped on every shot: the UI flashes the viewfinder. */
    var shots by mutableStateOf(0)
        private set

    private var provider: ProcessCameraProvider? = null
    private var owner: LifecycleOwner? = null
    private var camera: Camera? = null
    private val preview =
        Preview.Builder().build().apply { setSurfaceProvider { surfaceRequest = it } }
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    fun start(owner: LifecycleOwner) {
        this.owner = owner
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    provider = future.get()
                    bind()
                } catch (e: Exception) {
                    Log.w(TAG, "No camera provider", e)
                    error = true
                }
            },
            context.mainExecutor,
        )
    }

    fun switchMode(m: CaptureMode) {
        if (m == mode || recording) return
        mode = m
        bind()
    }

    fun flip() {
        if (recording) return
        front = !front
        bind()
    }

    fun cycleFlash() {
        flash = flash.next()
        imageCapture?.flashMode = flash.imageMode
    }

    fun setZoom(ratio: Float) {
        val r = ratio.coerceIn(minZoom, maxZoom)
        camera?.cameraControl?.setZoomRatio(r)
        zoom = r
    }

    /** Focus and meter at ([x], [y]) of a viewfinder of [w] x [h]. */
    fun focus(x: Float, y: Float, w: Float, h: Float) {
        val c = camera ?: return
        if (w <= 0f || h <= 0f) return
        val point = SurfaceOrientedMeteringPointFactory(w, h).createPoint(x, y)
        c.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
    }

    fun shutter() {
        when (mode) {
            CaptureMode.PHOTO -> takePhoto()
            CaptureMode.VIDEO -> if (recording) stopVideo() else startVideo()
        }
    }

    private fun bind() {
        val p = provider ?: return
        val o = owner ?: return
        val selector =
            if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            p.unbindAll()
            val c =
                when (mode) {
                    CaptureMode.PHOTO -> {
                        val ic =
                            ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .setFlashMode(flash.imageMode)
                                .build()
                        imageCapture = ic
                        videoCapture = null
                        p.bindToLifecycle(o, selector, preview, ic)
                    }
                    CaptureMode.VIDEO -> {
                        val recorder =
                            Recorder.Builder()
                                .setQualitySelector(
                                    QualitySelector.from(
                                        Quality.FHD,
                                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                                    )
                                )
                                .build()
                        val vc = VideoCapture.withOutput(recorder)
                        videoCapture = vc
                        imageCapture = null
                        p.bindToLifecycle(o, selector, preview, vc)
                    }
                }
            camera = c
            val state = c.cameraInfo.zoomState.value
            minZoom = state?.minZoomRatio ?: 1f
            maxZoom = state?.maxZoomRatio ?: 1f
            zoom = 1f
            error = false
        } catch (e: Exception) {
            Log.w(TAG, "Unable to bind the camera", e)
            camera = null
            error = true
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
        val options =
            ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    contentValues("image/jpeg", "DCIM/Camera", "jpg"),
                )
                .build()
        shots++
        ic.takePicture(
            options,
            context.mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    lastCapture = output.savedUri
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.w(TAG, "Photo failed", exception)
                }
            },
        )
    }

    @SuppressLint("MissingPermission") // CameraActivity asks for RECORD_AUDIO first
    private fun startVideo() {
        val vc = videoCapture ?: return
        val options =
            MediaStoreOutputOptions.Builder(
                    context.contentResolver,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                )
                .setContentValues(contentValues("video/mp4", "DCIM/Camera", "mp4"))
                .build()
        activeRecording =
            vc.output.prepareRecording(context, options).withAudioEnabled().start(
                context.mainExecutor
            ) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> recording = true
                    is VideoRecordEvent.Finalize -> {
                        recording = false
                        activeRecording = null
                        if (!event.hasError()) lastCapture = event.outputResults.outputUri
                    }
                    else -> Unit
                }
            }
    }

    private fun stopVideo() {
        activeRecording?.stop()
    }

    fun release() {
        activeRecording?.stop()
        provider?.unbindAll()
    }

    companion object {
        private const val TAG = "LoxyCamera"
    }
}
