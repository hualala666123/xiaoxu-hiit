package dev.bri.polarbear.util

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Languages the UI can be shown in. Simplified Chinese is the default. */
enum class AppLanguage(val code: String, val tag: String, val nativeName: String) {
    ZH_CN("zh_cn", "zh-CN", "简体中文"),
    ZH_TW("zh_tw", "zh-TW", "繁體中文"),
    EN("en", "en", "English"),
    DE("de", "de", "Deutsch"),
    FR("fr", "fr", "Français"),
    JA("ja", "ja", "日本語"),
    KO("ko", "ko", "한국어");

    companion object {
        /** Languages offered in Settings: Simplified Chinese first (the default), then the rest. */
        val OPTIONS: List<AppLanguage> = listOf(ZH_CN, ZH_TW, EN, DE, FR, JA, KO)

        fun fromCode(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: ZH_CN
    }
}

/**
 * Tiny runtime localization layer.
 *
 * The app's own texts are written in Simplified Chinese at the call sites and passed through
 * [tr]; a per-language table (assets/i18n/<lang>.json, Chinese source -> translation) supplies the
 * other languages and falls back to the Chinese original when a key is missing. [tr] also accepts
 * values for `{0}`, `{1}` ... placeholders and translates exact matches of well-known dynamic
 * strings (built-in template and phase names) so stored records show in the selected language.
 */
object Loc {
    private const val PREFS = "app_language"
    private const val KEY_LANG = "language"

    private var appContext: Context? = null
    private val tables = HashMap<String, Map<String, String>>()

    /** Language picked in Settings; defaults to Simplified Chinese. */
    @Volatile
    var current: AppLanguage = AppLanguage.ZH_CN
        private set

    @Volatile
    private var table: Map<String, String> = emptyMap()

    /** Read the stored preference without an Application instance (used in attachBaseContext). */
    fun storedSelection(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AppLanguage.fromCode(prefs.getString(KEY_LANG, null))
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        apply(storedSelection(context))
    }

    fun setLanguage(lang: AppLanguage) {
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANG, lang.code).apply()
        apply(lang)
    }

    private fun apply(lang: AppLanguage) {
        current = lang
        table = if (lang == AppLanguage.ZH_CN) emptyMap() else load(lang)
    }

    private fun load(lang: AppLanguage): Map<String, String> {
        tables[lang.code]?.let { return it }
        val ctx = appContext ?: return emptyMap()
        val loaded = runCatching {
            val text = ctx.assets.open("i18n/${lang.code}.json").use { it.readBytes().toString(Charsets.UTF_8) }
            val obj = JSONObject(text)
            val map = HashMap<String, String>(obj.length() * 2)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (v.isNotEmpty()) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
        tables[lang.code] = loaded
        return loaded
    }

    /**
     * Translate a Chinese UI text to the active language. [args] fill `{0}`, `{1}` ... placeholders
     * in the original text. Unknown texts (user content, AI output) are returned unchanged.
     */
    fun tr(text: String, vararg args: Any?): String {
        val tpl = table[text] ?: text
        if (args.isEmpty()) return tpl
        var out = tpl
        args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
        return out
    }

    /** Locale for the speech engine and other system integrations. */
    fun locale(): Locale = current.tag.let { tag ->
        if (tag.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(tag)
    }

    /** English name of the active language, used in AI prompts. */
    fun aiLanguageName(): String = when (current) {
        AppLanguage.EN -> "English"
        AppLanguage.DE -> "German (Deutsch)"
        AppLanguage.FR -> "French (Français)"
        AppLanguage.ZH_CN -> "Simplified Chinese"
        AppLanguage.ZH_TW -> "Traditional Chinese"
        AppLanguage.JA -> "Japanese"
        AppLanguage.KO -> "Korean"
    }
}
