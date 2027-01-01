/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.Manifest
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Loxy Kamera (item 333). The controls are the system's own (LoxyButton, LoxySegment, the clear system glass); the
 * camera is CameraX ([CameraController]). It is also the camera other apps get when they ask for one picture or video
 * ([CaptureJob]).
 */
open class CameraActivity : ComponentActivity() {
    /** Over the lock screen: no gallery, nothing of the user's media is shown. */
    protected open val secure = false

    private lateinit var controller: CameraController
    private val handler = Handler(Looper.getMainLooper())

    /** How far the symbols are turned; counts on past 360 so that they always take the short way. */
    private var angle by mutableFloatStateOf(0f)

    /**
     * The screen itself stays upright (a camera that turns its whole screen loses the picture for a moment); the
     * symbols and the saved pictures follow the phone.
     */
    private lateinit var held: OrientationEventListener

    /**
     * Item 319 (23 Dec 2026): a camera that was opened by accident on the lock screen ran for more than an hour on the
     * charger and heated the battery to 50 °C. Untouched for [IDLE_MS] the camera turns off and the screen may go dark;
     * the one of the lock screen closes. A recording is never cut short.
     */
    private val idle = Runnable { rest() }

    private fun rest() {
        when {
            controller.recording -> watch()
            secure -> finish()
            controller.sleep() -> window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else -> watch()
        }
    }

    private fun watch() {
        handler.removeCallbacks(idle)
        handler.postDelayed(idle, IDLE_MS)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller.wake()
        watch()
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller.wake()
        held.enable()
        watch()
    }

    override fun onPause() {
        handler.removeCallbacks(idle)
        held.disable()
        controller.pause()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setDecorFitsSystemWindows(false)
        controller = CameraController(this, CaptureJob.of(this), secure)
        val action = intent?.action
        if (action == MediaStore.INTENT_ACTION_VIDEO_CAMERA) controller.choose(CaptureMode.VIDEO)
        held =
            object : OrientationEventListener(this) {
                private var quarter = 0

                override fun onOrientationChanged(degrees: Int) {
                    if (degrees == ORIENTATION_UNKNOWN) return // lying flat: as it was
                    // a new quarter only when the phone is clearly in it
                    val off = Math.floorMod(degrees - quarter * 90 + 180, 360) - 180
                    if (Math.abs(off) < 60) return
                    val to = Math.floorMod((degrees + 45) / 90, 4)
                    var by = Math.floorMod(to - quarter + 2, 4) - 2
                    if (by == -2) by = 2
                    quarter = to
                    angle -= by * 90f
                    controller.setRotation(
                        when (to) {
                            1 -> Surface.ROTATION_270
                            2 -> Surface.ROTATION_180
                            3 -> Surface.ROTATION_90
                            else -> Surface.ROTATION_0
                        }
                    )
                }
            }
        setContent {
            CameraScreen(
                controller = controller,
                angle = { angle },
                hasPermissions = ::hasPermissions,
                requestPermissions = { requestPermissions(PERMISSIONS, REQUEST_PERMISSIONS) },
                openMedia = ::open,
                use = ::deliver,
                cancel = {
                    controller.retake()
                    finish()
                },
            )
        }
    }

    /** The gallery, on the picture just taken; from the lock screen only after it is unlocked. */
    private fun open(uri: Uri) {
        val view =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, contentResolver.getType(uri))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val go = {
            try {
                startActivity(view)
            } catch (e: ActivityNotFoundException) {
                Log.w("LoxyCamera", "No app shows $uri", e)
            }
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!secure || !keyguard.isKeyguardLocked) {
            go()
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    go()
                }
            },
        )
    }

    /** "Kullan": the app that asked gets its picture or video. */
    private fun deliver(file: File) {
        val job = controller.job ?: return
        Thread {
                val answer = job.deliver(this, file)
                handler.post {
                    if (answer != null) setResult(RESULT_OK, answer)
                    finish()
                }
            }
            .start()
    }

    /** The volume keys (and a camera key) are the shutter. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_CAMERA -> {
                if (controller.review != null) return super.onKeyDown(keyCode, event)
                if (event.repeatCount == 0) controller.shutter()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val shutter =
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
                keyCode == KeyEvent.KEYCODE_CAMERA
        return (shutter && controller.review == null) || super.onKeyUp(keyCode, event)
    }

    private fun hasPermissions(): Boolean =
        PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) recreate()
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        private const val REQUEST_PERMISSIONS = 1
        private const val IDLE_MS = 120_000L
    }
}

/** The lock screen camera (STILL_IMAGE_CAMERA_SECURE). */
class SecureCameraActivity : CameraActivity() {
    override val secure = true
}
