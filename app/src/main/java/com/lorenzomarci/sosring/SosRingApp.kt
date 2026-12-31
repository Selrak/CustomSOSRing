package com.lorenzomarci.sosring

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager

class SosRingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (getSystemService(UserManager::class.java).isUserUnlocked) {
            initUnlocked()
            return
        }
        // Before the first unlock (direct boot) only LockedCallService runs; the setup below needs
        // credential-encrypted storage. The process survives the unlock, so run it then.
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                unregisterReceiver(this)
                initUnlocked()
            }
        }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
    }

    private fun initUnlocked() {
        PrefsManager(this).initCallRamp(BuildConfig.CALL_RAMP_DEFAULT)
        ThemeManager.applyNightMode(PrefsManager(this).themeMode)
        PrefsManager(this).eraseRemovedFeatures()
        TemporaryAuthorizationStore(this).convertWeekdayShortcuts()
        EventLog.unlocked(this)
    }
}
