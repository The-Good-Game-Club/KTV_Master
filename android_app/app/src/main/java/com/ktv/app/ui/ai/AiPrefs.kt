package com.ktv.app.ui.ai

import android.content.Context
import com.ktv.app.BuildConfig

enum class AiProviderMode(val key: String) {
    OFFICIAL("official"),
    SELF("self");

    companion object {
        fun fromKey(k: String?): AiProviderMode = entries.firstOrNull { it.key == k } ?: OFFICIAL
    }
}

data class ResolvedLlmConfig(
    val mode: AiProviderMode,
    val baseUrl: String,
    val model: String,
    val apiKey: String,
)

enum class ConfigIssue {
    OFFICIAL_NOT_IN_BUILD,
    OFFICIAL_QUOTA_EXHAUSTED,
    SELF_MISSING_KEY,
    SELF_INVALID_URL,
    SELF_MISSING_MODEL,
}

sealed class ConfigResolution {
    data class Ready(val config: ResolvedLlmConfig) : ConfigResolution()
    data class Blocked(val issue: ConfigIssue) : ConfigResolution()
}

object AiPrefs {
    private const val PREF_NAME = "ktv_ai_prefs"
    private const val KEY_MODE = "ai_mode"
    private const val KEY_OFFICIAL_USED = "official_free_used"
    private const val KEY_SELF_BASE = "self_base_url"
    private const val KEY_SELF_MODEL = "self_model"
    private const val KEY_AI_CONSENT = "ai_cloud_consent"

    const val OFFICIAL_FREE_QUOTA = 3
    const val DEFAULT_SELF_BASE_URL = "https://opencode.ai/inference/go/openai/v1"
    const val DEFAULT_SELF_MODEL = "deepseek-v4.1-flash"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getMode(ctx: Context): AiProviderMode =
        AiProviderMode.fromKey(prefs(ctx).getString(KEY_MODE, AiProviderMode.OFFICIAL.key))

    fun setMode(ctx: Context, mode: AiProviderMode) {
        prefs(ctx).edit().putString(KEY_MODE, mode.key).apply()
    }

    fun getOfficialUsed(ctx: Context): Int =
        prefs(ctx).getInt(KEY_OFFICIAL_USED, 0).coerceIn(0, OFFICIAL_FREE_QUOTA)

    fun getOfficialRemaining(ctx: Context): Int =
        (OFFICIAL_FREE_QUOTA - getOfficialUsed(ctx)).coerceAtLeast(0)

    fun incrementOfficialUsed(ctx: Context) {
        val next = (getOfficialUsed(ctx) + 1).coerceAtMost(OFFICIAL_FREE_QUOTA)
        prefs(ctx).edit().putInt(KEY_OFFICIAL_USED, next).apply()
    }

    fun isOfficialInBuild(): Boolean =
        BuildConfig.OFFICIAL_LLM_BASE.isNotBlank() &&
            BuildConfig.OFFICIAL_LLM_MODEL.isNotBlank() &&
            BuildConfig.OFFICIAL_LLM_KEY.isNotBlank()

    fun getSelfBaseUrl(ctx: Context): String =
        prefs(ctx).getString(KEY_SELF_BASE, DEFAULT_SELF_BASE_URL)
            ?.trim()
            ?.ifEmpty { DEFAULT_SELF_BASE_URL }
            ?: DEFAULT_SELF_BASE_URL

    fun setSelfBaseUrl(ctx: Context, url: String) {
        prefs(ctx).edit().putString(KEY_SELF_BASE, url.trim()).apply()
    }

    fun getSelfModel(ctx: Context): String =
        prefs(ctx).getString(KEY_SELF_MODEL, DEFAULT_SELF_MODEL)
            ?.trim()
            ?.ifEmpty { DEFAULT_SELF_MODEL }
            ?: DEFAULT_SELF_MODEL

    fun setSelfModel(ctx: Context, model: String) {
        prefs(ctx).edit().putString(KEY_SELF_MODEL, model.trim()).apply()
    }

    fun hasAiConsent(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AI_CONSENT, false)

    fun setAiConsent(ctx: Context, granted: Boolean = true) {
        prefs(ctx).edit().putBoolean(KEY_AI_CONSENT, granted).apply()
    }

    fun resolveActiveConfig(ctx: Context, checkQuota: Boolean = true): ConfigResolution {
        return when (getMode(ctx)) {
            AiProviderMode.OFFICIAL -> {
                if (!isOfficialInBuild()) {
                    ConfigResolution.Blocked(ConfigIssue.OFFICIAL_NOT_IN_BUILD)
                } else if (checkQuota && getOfficialRemaining(ctx) <= 0) {
                    ConfigResolution.Blocked(ConfigIssue.OFFICIAL_QUOTA_EXHAUSTED)
                } else {
                    ConfigResolution.Ready(
                        ResolvedLlmConfig(
                            mode = AiProviderMode.OFFICIAL,
                            baseUrl = BuildConfig.OFFICIAL_LLM_BASE.trim(),
                            model = BuildConfig.OFFICIAL_LLM_MODEL.trim(),
                            apiKey = BuildConfig.OFFICIAL_LLM_KEY.trim(),
                        )
                    )
                }
            }
            AiProviderMode.SELF -> {
                val base = getSelfBaseUrl(ctx)
                val model = getSelfModel(ctx)
                val key = SecureKeyStore.loadApiKey(ctx).trim()
                when {
                    !isValidHttpsUrl(base) -> ConfigResolution.Blocked(ConfigIssue.SELF_INVALID_URL)
                    model.isBlank() -> ConfigResolution.Blocked(ConfigIssue.SELF_MISSING_MODEL)
                    key.isBlank() -> ConfigResolution.Blocked(ConfigIssue.SELF_MISSING_KEY)
                    else -> ConfigResolution.Ready(
                        ResolvedLlmConfig(
                            mode = AiProviderMode.SELF,
                            baseUrl = base,
                            model = model,
                            apiKey = key,
                        )
                    )
                }
            }
        }
    }

    fun isValidHttpsUrl(url: String): Boolean {
        return try {
            val u = java.net.URL(url.trim())
            u.protocol.equals("https", ignoreCase = true) && !u.host.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }
}
