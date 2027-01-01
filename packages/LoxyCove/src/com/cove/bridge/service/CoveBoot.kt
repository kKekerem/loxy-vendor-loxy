package com.cove.bridge.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Cove runs with the phone, not from the first time its page is opened. */
class CoveBoot : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) CoveBridgeService.start(context)
    }
}
