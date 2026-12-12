package com.kbgardens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kbgardens.notifications.KbNotificationHelper
import com.kbgardens.ui.navigation.KbNavGraph
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.ProvideKbLocalizationAndTheme

/**
 * Single Activity hosting the Jetpack Compose UI, Navigation graph,
 * persistent Urdu/English RTL preferences, and Light/Dark theme support.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KbNotificationHelper.ensureNotificationChannel(this)
        enableEdgeToEdge()

        setContent {
            val appPreferencesViewModel: AppPreferencesViewModel = viewModel()
            val preferences by appPreferencesViewModel.state.collectAsStateWithLifecycle()
            val isDark = AppPreferencesViewModel.resolveDarkTheme(
                themeMode = preferences.themeMode,
                isSystemDark = isSystemInDarkTheme()
            )

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            ProvideKbLocalizationAndTheme(preferences = preferences) {
                KbNavGraph(appPreferencesViewModel = appPreferencesViewModel)
            }
        }
    }
}
