package dev.bri.polarbear.ai

import dev.bri.polarbear.util.Loc

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** DeepSeek API model names shown in the AI settings screen. */
object AiModels {
    /** DeepSeek's fast model; the only one that supports the built-in web search tool. */
    const val FLASH = "deepseek-flash"
    const val PRO = "deepseek-v4-pro"
    val ALL = listOf(FLASH, PRO)

    /** Older builds stored "deepseek-v4-flash"; map it to the current id. */
    fun safe(model: String?): String = when (model) {
        PRO -> PRO
        "deepseek-v4-flash", FLASH -> FLASH
        else -> FLASH
    }

    fun supportsWebTools(model: String): Boolean = safe(model) == FLASH

    fun shortLabel(model: String): String = if (model == PRO) Loc.tr("深度模型") else Loc.tr("快速")
}

/**
 * Local AI-coach preferences: DeepSeek API key, model, thinking switch, the "confirm before
 * sending" switch and the last connection test result. Everything stays in SharedPreferences on
 * this phone; nothing is synced anywhere.
 */
data class AiSettings(
    val apiKey: String = "",
    val model: String = AiModels.FLASH,
    val thinkingEnabled: Boolean = false,
    val confirmBeforeSend: Boolean = true,
    /** Send DeepSeek's built-in web search / URL reading tools with chat requests. */
    val webSearchEnabled: Boolean = true,
    /** Let the model call local history / template lookup tools executed on this phone. Off by default. */
    val localDataEnabled: Boolean = false,
    /** Attach profile, zones, template names and a short recent-training digest to every request. Off by default. */
    val autoAttachEnabled: Boolean = false,
    val lastTestOk: Boolean? = null,
    val lastTestAt: Long = 0L,
) {
    val hasKey: Boolean get() = apiKey.isNotBlank()
}

/** One successful API call, kept for the local "last 30 days" usage figure. */
data class AiUsageEntry(
    val at: Long,
    val promptTokens: Int,
    val completionTokens: Int,
    val model: String,
) {
    val total: Int get() = promptTokens + completionTokens
}

data class AiUsage(
    val requests: Int = 0,
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L,
    val entries: List<AiUsageEntry> = emptyList(),
) {
    val totalTokens: Long get() = promptTokens + completionTokens

    /** Total tokens in the last 30 days (by recorded entry). */
    fun tokensLast30Days(now: Long): Long {
        val cutoff = now - 30L * 24 * 60 * 60 * 1000
        return entries.filter { it.at >= cutoff }.sumOf { it.total.toLong() }
    }

    fun requestsLast30Days(now: Long): Int {
        val cutoff = now - 30L * 24 * 60 * 60 * 1000
        return entries.count { it.at >= cutoff }
    }
}

class AiSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("hiit_ai_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AiSettings> = _settings.asStateFlow()

    private val _usage = MutableStateFlow(loadUsage())
    val usage: StateFlow<AiUsage> = _usage.asStateFlow()

    private fun loadSettings(): AiSettings = AiSettings(
        apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
        model = AiModels.safe(prefs.getString(KEY_MODEL, AiModels.FLASH)),
        thinkingEnabled = prefs.getBoolean(KEY_THINKING, false),
        confirmBeforeSend = prefs.getBoolean(KEY_CONFIRM, true),
        webSearchEnabled = prefs.getBoolean(KEY_WEB_SEARCH, true),
        // Privacy-minimal defaults for ordinary chat; users can opt in explicitly.
        localDataEnabled = prefs.getBoolean(KEY_LOCAL_DATA, false),
        autoAttachEnabled = prefs.getBoolean(KEY_AUTO_ATTACH, false),
        lastTestOk = if (prefs.contains(KEY_LAST_TEST_OK)) prefs.getBoolean(KEY_LAST_TEST_OK, false) else null,
        lastTestAt = prefs.getLong(KEY_LAST_TEST_AT, 0L),
    )

    fun saveKey(rawKey: String) {
        val key = rawKey.trim()
        prefs.edit()
            .putString(KEY_API_KEY, key)
            .remove(KEY_LAST_TEST_OK)
            .remove(KEY_LAST_TEST_AT)
            .apply()
        _settings.value = _settings.value.copy(apiKey = key, lastTestOk = null, lastTestAt = 0L)
    }

    fun clearKey() {
        prefs.edit()
            .remove(KEY_API_KEY)
            .remove(KEY_LAST_TEST_OK)
            .remove(KEY_LAST_TEST_AT)
            .apply()
        _settings.value = _settings.value.copy(apiKey = "", lastTestOk = null, lastTestAt = 0L)
    }

    fun setModel(model: String) {
        val safe = AiModels.safe(model)
        prefs.edit().putString(KEY_MODEL, safe).apply()
        _settings.value = _settings.value.copy(model = safe)
    }

    fun setWebSearchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEB_SEARCH, enabled).apply()
        _settings.value = _settings.value.copy(webSearchEnabled = enabled)
    }

    fun setLocalDataEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_DATA, enabled).apply()
        _settings.value = _settings.value.copy(localDataEnabled = enabled)
    }

    fun setAutoAttachEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ATTACH, enabled).apply()
        _settings.value = _settings.value.copy(autoAttachEnabled = enabled)
    }

    fun setThinkingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_THINKING, enabled).apply()
        _settings.value = _settings.value.copy(thinkingEnabled = enabled)
    }

    fun setConfirmBeforeSend(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONFIRM, enabled).apply()
        _settings.value = _settings.value.copy(confirmBeforeSend = enabled)
    }

    fun setTestResult(ok: Boolean) {
        val now = System.currentTimeMillis()
        prefs.edit()
            .putBoolean(KEY_LAST_TEST_OK, ok)
            .putLong(KEY_LAST_TEST_AT, now)
            .apply()
        _settings.value = _settings.value.copy(lastTestOk = ok, lastTestAt = now)
    }

    fun recordUsage(promptTokens: Int, completionTokens: Int, model: String) {
        val current = _usage.value
        val entry = AiUsageEntry(
            at = System.currentTimeMillis(),
            promptTokens = promptTokens.coerceAtLeast(0),
            completionTokens = completionTokens.coerceAtLeast(0),
            model = model,
        )
        val entries = (current.entries + entry).takeLast(MAX_USAGE_ENTRIES)
        val updated = current.copy(
            requests = current.requests + 1,
            promptTokens = current.promptTokens + entry.promptTokens,
            completionTokens = current.completionTokens + entry.completionTokens,
            entries = entries,
        )
        persistUsage(updated)
        _usage.value = updated
    }

    fun clearUsage() {
        prefs.edit().remove(KEY_USAGE).apply()
        _usage.value = AiUsage()
    }

    private fun loadUsage(): AiUsage {
        val raw = prefs.getString(KEY_USAGE, null) ?: return AiUsage()
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until arr.length()).mapNotNull { i ->
                val e = arr.optJSONObject(i) ?: return@mapNotNull null
                AiUsageEntry(
                    at = e.optLong("at"),
                    promptTokens = e.optInt("p"),
                    completionTokens = e.optInt("c"),
                    model = e.optString("m", AiModels.FLASH),
                )
            }
            AiUsage(
                requests = o.optInt("requests", entries.size),
                promptTokens = o.optLong("prompt", entries.sumOf { it.promptTokens.toLong() }),
                completionTokens = o.optLong("completion", entries.sumOf { it.completionTokens.toLong() }),
                entries = entries,
            )
        }.getOrDefault(AiUsage())
    }

    private fun persistUsage(usage: AiUsage) {
        val arr = JSONArray()
        usage.entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("at", e.at)
                    .put("p", e.promptTokens)
                    .put("c", e.completionTokens)
                    .put("m", e.model),
            )
        }
        val o = JSONObject()
            .put("requests", usage.requests)
            .put("prompt", usage.promptTokens)
            .put("completion", usage.completionTokens)
            .put("entries", arr)
        prefs.edit().putString(KEY_USAGE, o.toString()).apply()
    }

    companion object {
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_THINKING = "thinking"
        private const val KEY_CONFIRM = "confirm_before_send"
        private const val KEY_WEB_SEARCH = "web_search"
        private const val KEY_LOCAL_DATA = "local_data"
        private const val KEY_AUTO_ATTACH = "auto_attach"
        private const val KEY_LAST_TEST_OK = "last_test_ok"
        private const val KEY_LAST_TEST_AT = "last_test_at"
        private const val KEY_USAGE = "usage"
        private const val MAX_USAGE_ENTRIES = 200
    }
}
