package com.kbgardens

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.initialize

/**
 * Application entry point initializing Firebase and installing Firebase App Check
 * via the variant-specific {@code AppCheckInstaller} (Debug provider in debug
 * builds; Play Integrity in release builds).
 */
class KbGardensApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                Firebase.initialize(this)
            }
            AppCheckInstaller.install()
        }
    }
}
