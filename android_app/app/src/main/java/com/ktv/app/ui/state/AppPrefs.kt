package com.ktv.app.ui.state

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import com.ktv.app.ui.theme.ThemeMode

enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    ZH_HANT("zh-Hant");

    companion object {
        fun fromLocaleList(list: LocaleList): AppLanguage {
            if (list.isEmpty) return SYSTEM
            val tag = list.toLanguageTags().lowercase()
            return when {
                tag.startsWith("zh") -> ZH_HANT
                tag.startsWith("en") -> ENGLISH
                else -> SYSTEM
            }
        }
    }
}

object AppPrefs {
    private const val PREF_NAME = "ktv_ui_prefs"
    private const val KEY_ONBOARDING = "onboarding_done"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_JOB_START_PREFIX = "job_start_"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isOnboardingDone(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ONBOARDING, false)

    fun setOnboardingDone(ctx: Context, done: Boolean = true) {
        prefs(ctx).edit().putBoolean(KEY_ONBOARDING, done).apply()
    }

    fun getThemeMode(ctx: Context): ThemeMode =
        ThemeMode.fromKey(prefs(ctx).getString(KEY_THEME, ThemeMode.DARK.key))

    fun setThemeMode(ctx: Context, mode: ThemeMode) {
        prefs(ctx).edit().putString(KEY_THEME, mode.key).apply()
    }

    fun isKeepScreenOn(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_KEEP_SCREEN_ON, true)

    fun setKeepScreenOn(ctx: Context, keepOn: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_KEEP_SCREEN_ON, keepOn).apply()
    }

    fun recordJobStart(ctx: Context, jobId: String, nowMs: Long = System.currentTimeMillis()) {
        prefs(ctx).edit().putLong(KEY_JOB_START_PREFIX + jobId, nowMs).apply()
    }

    fun getJobStart(ctx: Context, jobId: String): Long =
        prefs(ctx).getLong(KEY_JOB_START_PREFIX + jobId, 0L)

    fun clearJobStart(ctx: Context, jobId: String) {
        prefs(ctx).edit().remove(KEY_JOB_START_PREFIX + jobId).apply()
    }

    fun getAppLanguage(ctx: Context): AppLanguage {
        return try {
            val lm = ctx.getSystemService(LocaleManager::class.java)
            AppLanguage.fromLocaleList(lm.applicationLocales)
        } catch (_: Throwable) {
            AppLanguage.SYSTEM
        }
    }

    fun setAppLanguage(ctx: Context, lang: AppLanguage) {
        try {
            val lm = ctx.getSystemService(LocaleManager::class.java)
            lm.applicationLocales = if (lang.tag == null) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(lang.tag)
            }
        } catch (_: Throwable) {}
    }
}
