package com.lorenzomarci.sosring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            // Before the first unlock: only the device-protected snapshot is readable.
            if (!context.getSystemService(android.os.UserManager::class.java).isUserUnlocked &&
                DirectBootSnapshot.load(context)?.enabled == true) {
                Log.i("SOSRing", "Locked boot: starting the locked-boot call service")
                LockedCallService.start(context)
            }
            return
        }
        if (ServiceRestorePolicy.shouldRestore(intent.action)) {
            if (PrefsManager(context).monitoringSetUp) CallMonitorService.start(context)
        }
    }
}
