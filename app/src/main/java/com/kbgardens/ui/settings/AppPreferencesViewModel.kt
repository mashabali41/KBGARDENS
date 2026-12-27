package com.kbgardens.ui.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    URDU("ur", true);

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
        }
    }
}

enum class AppThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SYSTEM
        }
    }
}

data class AppPreferencesState(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK
)

/**
 * Persists user-selected language (English / Urdu with RTL) and theme mode
 * (System / Light / Dark — defaulting to Dark Spatial Glass) across app launches via SharedPreferences.
 */
class AppPreferencesViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        AppPreferencesState(
            language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code)),
            themeMode = AppThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.key))
        )
    )
    val state: StateFlow<AppPreferencesState> = _state.asStateFlow()

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        _state.update { it.copy(language = language) }
    }

    fun toggleLanguage() {
        val next = if (_state.value.language == AppLanguage.ENGLISH) {
            AppLanguage.URDU
        } else {
            AppLanguage.ENGLISH
        }
        setLanguage(next)
    }

    fun setThemeMode(themeMode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, themeMode.key).apply()
        _state.update { it.copy(themeMode = themeMode) }
    }

    fun toggleDarkMode(isCurrentlyDark: Boolean) {
        setThemeMode(if (isCurrentlyDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
    }

    companion object {
        private const val PREFS_NAME = "kb_gardens_prefs"
        private const val KEY_LANGUAGE = "language_code"
        private const val KEY_THEME_MODE = "theme_mode"

        fun resolveDarkTheme(themeMode: AppThemeMode, isSystemDark: Boolean): Boolean = when (themeMode) {
            AppThemeMode.SYSTEM -> isSystemDark
            AppThemeMode.LIGHT -> false
            AppThemeMode.DARK -> true
        }
    }
}
