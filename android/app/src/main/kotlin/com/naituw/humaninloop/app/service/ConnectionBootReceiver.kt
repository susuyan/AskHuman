package com.naituw.humaninloop.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.naituw.humaninloop.app.AskHumanApplication

/** The encrypted pairing store is available after the first unlock. */
class ConnectionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        (context.applicationContext as AskHumanApplication).container.restoreAfterBoot()
    }
}
