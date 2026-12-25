package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig

data class ExternalVisionModel(
    val label: String,
    val modelId: String,
    val timeoutMs: Long
)

enum class ExternalVisionProvider(
    val id: String,
    val displayName: String,
    val endpointUrl: String,
    val keyPrefixHint: String,
    val signupHint: String,
    val models: List<ExternalVisionModel>
) {
    GROQ(
        id = "groq",
        displayName = "Groq (Llama 4 Vision)",
        endpointUrl = "https://api.groq.com/openai/v1/chat/completions",
        keyPrefixHint = "gsk_...",
        signupHint = "console.groq.com/keys",
        models = listOf(
            ExternalVisionModel(
                label = "groq/llama-4-maverick",
                modelId = "meta-llama/llama-4-maverick-17b-128e-instruct",
                timeoutMs = 18_000L
            ),
            ExternalVisionModel(
                label = "groq/llama-4-scout",
                modelId = "meta-llama/llama-4-scout-17b-16e-instruct",
                timeoutMs = 16_000L
            )
        )
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter (Free VLM Pool)",
        endpointUrl = "https://openrouter.ai/api/v1/chat/completions",
        keyPrefixHint = "sk-or-v1-...",
        signupHint = "openrouter.ai/keys",
        models = listOf(
            ExternalVisionModel(
                label = "openrouter/gemma-4-31b",
                modelId = "google/gemma-4-31b-it:free",
                timeoutMs = 22_000L
            ),
            ExternalVisionModel(
                label = "openrouter/nemotron-3.5-vl",
                modelId = "nvidia/nemotron-3.5-super-vl:free",
                timeoutMs = 24_000L
            ),
            ExternalVisionModel(
                label = "openrouter/free",
                modelId = "openrouter/free",
                timeoutMs = 22_000L
            )
        )
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral (Small 4 Vision)",
        endpointUrl = "https://api.mistral.ai/v1/chat/completions",
        keyPrefixHint = "Mistral API key",
        signupHint = "console.mistral.ai/api-keys",
        models = listOf(
            ExternalVisionModel(
                label = "mistral/mistral-small",
                modelId = "mistral-small-latest",
                timeoutMs = 22_000L
            )
        )
    )
}

/**
 * Local-only API key & routing config for optional external Vision providers (Groq, OpenRouter, Mistral).
 * Keys are stored strictly on-device in MODE_PRIVATE SharedPreferences (never synced to Firestore,
 * never logged in Logcat), with optional fallback to local .env BuildConfig fields.
 */
class AiProviderConfig(context: Context? = null) {

    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getApiKeys(provider: ExternalVisionProvider): List<String> {
        val localRaw = prefs?.getString(prefKeyFor(provider), "").orEmpty().trim()
        val source = if (localRaw.isNotEmpty()) localRaw else readBuildConfigKey(provider)
        return parseKeyPool(source)
    }

    fun getApiKey(provider: ExternalVisionProvider): String {
        return getApiKeys(provider).firstOrNull().orEmpty()
    }

    fun getMaskedDisplay(provider: ExternalVisionProvider): String {
        val keys = getApiKeys(provider)
        if (keys.isEmpty()) return ""
        val first = maskApiKey(keys.first())
        return if (keys.size > 1) "$first (+${keys.size - 1})" else first
    }

    fun hasUserOverrideKey(provider: ExternalVisionProvider): Boolean {
        return prefs?.getString(prefKeyFor(provider), "").orEmpty().trim().isNotEmpty()
    }

    fun isConfigured(provider: ExternalVisionProvider): Boolean {
        return getApiKey(provider).isNotEmpty()
    }

    fun hasAnyExternalProvider(): Boolean {
        return ExternalVisionProvider.entries.any { isConfigured(it) }
    }

    fun setApiKey(provider: ExternalVisionProvider, rawKey: String) {
        val cleaned = rawKey.trim()
        prefs?.edit()?.apply {
            if (cleaned.isEmpty()) remove(prefKeyFor(provider))
            else putString(prefKeyFor(provider), cleaned)
        }?.apply()
    }

    fun clearApiKey(provider: ExternalVisionProvider) {
        prefs?.edit()?.remove(prefKeyFor(provider))?.apply()
    }

    fun isFastHedgedEnabled(): Boolean {
        return prefs?.getBoolean(KEY_FAST_HEDGED, true) ?: true
    }

    fun setFastHedgedEnabled(enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_FAST_HEDGED, enabled)?.apply()
    }

    private fun prefKeyFor(provider: ExternalVisionProvider): String = "api_key_${provider.id}"

    private fun readBuildConfigKey(provider: ExternalVisionProvider): String {
        val fieldName = when (provider) {
            ExternalVisionProvider.GROQ -> "GROQ_API_KEY"
            ExternalVisionProvider.OPENROUTER -> "OPENROUTER_API_KEY"
            ExternalVisionProvider.MISTRAL -> "MISTRAL_API_KEY"
        }
        return runCatching {
            val field = BuildConfig::class.java.getDeclaredField(fieldName)
            (field.get(null) as? String).orEmpty().trim()
        }.getOrDefault("")
    }

    companion object {
        private const val PREFS_NAME = "raklens_ai_providers"
        private const val KEY_FAST_HEDGED = "fast_hedged_fallback"

        fun parseKeyPool(raw: String): List<String> {
            return raw.split(',', ';', '\n', '\r')
                .map { it.trim().trim('"', '\'') }
                .filter { it.isNotEmpty() }
                .distinct()
        }

        fun maskApiKey(key: String): String {
            val trimmed = key.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.length <= 8) return "••••"
            return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
        }
    }
}
