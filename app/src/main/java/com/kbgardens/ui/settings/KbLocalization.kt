package com.kbgardens.ui.settings

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.kbgardens.ui.theme.KbGardensTheme
import java.util.Locale

val LocalKbResources = staticCompositionLocalOf<Resources?> { null }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }
val LocalIsDarkTheme = staticCompositionLocalOf { false }

fun createLocalizedResources(context: Context, language: AppLanguage): Resources {
    val locale = Locale.forLanguageTag(language.code)
    val config = Configuration(context.resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    return context.createConfigurationContext(config).resources
}

/**
 * Resolves a string resource using the user's in-app language selection (English or Urdu)
 * without requiring an Activity restart.
 */
@Composable
@ReadOnlyComposable
fun kbString(@StringRes id: Int): String {
    val resources = LocalKbResources.current ?: LocalContext.current.resources
    return resources.getString(id)
}

/**
 * Provides runtime Urdu/English localization, RTL/LTR layout direction, and Light/Dark theming.
 */
@Composable
fun ProvideKbLocalizationAndTheme(
    preferences: AppPreferencesState,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val localizedResources = remember(context, preferences.language) {
        createLocalizedResources(context, preferences.language)
    }
    val layoutDirection = if (preferences.language.isRtl) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    val darkTheme = AppPreferencesViewModel.resolveDarkTheme(
        themeMode = preferences.themeMode,
        isSystemDark = isSystemInDarkTheme()
    )

    CompositionLocalProvider(
        LocalKbResources provides localizedResources,
        LocalAppLanguage provides preferences.language,
        LocalIsDarkTheme provides darkTheme,
        LocalLayoutDirection provides layoutDirection
    ) {
        KbGardensTheme(darkTheme = darkTheme, content = content)
    }
}
