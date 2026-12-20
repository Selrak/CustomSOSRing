package com.lorenzomarci.sosring

import android.app.Application
import android.os.UserManager

class SosRingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before the first unlock (direct boot) only LockedCallService runs; the settings below live
        // in credential-encrypted storage and cannot be read yet.
        if (!getSystemService(UserManager::class.java).isUserUnlocked) return
        PrefsManager(this).initCallRamp(BuildConfig.CALL_RAMP_DEFAULT)
        ThemeManager.applyNightMode(PrefsManager(this).themeMode)
        CryptoHelper.init(this)
        PrefsManager(this).migrateSecretsIfNeeded()
    }
}
