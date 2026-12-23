package dev.bri.polarbear.ai

import dev.bri.polarbear.util.Loc

import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.TEMPLATE_MAX_BLOCK_PHASES
import dev.bri.polarbear.workout.TEMPLATE_MAX_ITEMS
import dev.bri.polarbear.workout.TEMPLATE_NAME_MAX_CHARS
import dev.bri.polarbear.workout.TEMPLATE_PHASE_DURATION_RANGE
import dev.bri.polarbear.workout.TEMPLATE_REPEAT_RANGE
import dev.bri.polarbear.workout.TEMPLATE_TOTAL_DURATION_RANGE
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.countTemplatePhases
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.templateTotalSeconds
import org.json.JSONObject

/**
 * Parses a template JSON block out of a DeepSeek reply. Accepts the whole reply text (looks for
 * the first balanced JSON object containing an "items" array) and validates the structure so a
 * malformed template never reaches the local store.
 */
object TemplateImportParser {

    /**
     * [zones] holds the heart-rate zone overrides the reply asked for (may be null/empty); they
     * are merged into the user's global zones when the template is imported.
     */
    data class ParsedTemplate(
        val name: String,
        val items: List<TemplateItem>,
        val zones: List<ZoneRange>? = null,
    ) {
        val hasZoneChanges: Boolean get() = !zones.isNullOrEmpty()
    }

    /** Merge proposed zone overrides into the user's zones and re-normalise the ordering. */
    fun applyZones(current: List<ZoneRange>, proposed: List<ZoneRange>?): List<ZoneRange> {
        if (proposed.isNullOrEmpty()) return normalizeZones(current)
        val merged = current.map { z -> proposed.firstOrNull { it.slot == z.slot } ?: z }
        return normalizeZones(merged)
    }

    fun parse(text: String?): Result<ParsedTemplate> {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) {
            return Result.failure(IllegalArgumentException(Loc.tr("回复内容是空的")))
        }
        var lastError: String? = null
        for (json in findJsonObjects(raw)) {
            val obj = runCatching { JSONObject(json) }.getOrNull() ?: continue
            if (obj.optJSONArray("items") == null) continue
            val parsed = parseObject(obj)
            if (parsed.isSuccess) return parsed
            lastError = parsed.exceptionOrNull()?.message
        }
        return Result.failure(
            IllegalArgumentException(
                lastError ?: Loc.tr("回复里没有找到模板 JSON（需要有包含 items 的 json 代码块）"),
            ),
        )
    }

    private fun parseObject(obj: JSONObject): Result<ParsedTemplate> = runCatching {
        val name = obj.optString("name").trim().take(TEMPLATE_NAME_MAX_CHARS).ifBlank { Loc.tr("AI 模板") }
        val arr = obj.optJSONArray("items") ?: throw IllegalArgumentException(Loc.tr("模板缺少 items"))
        if (arr.length() == 0) throw IllegalArgumentException(Loc.tr("模板至少需要一个阶段"))
        if (arr.length() > TEMPLATE_MAX_ITEMS) {
            throw IllegalArgumentException(Loc.tr("模板阶段/重复块太多（最多 {0} 个）", TEMPLATE_MAX_ITEMS))
        }
        val zones = parseZones(obj.opt("zones"))

        val items = mutableListOf<TemplateItem>()
        for (i in 0 until arr.length()) {
            val io = arr.optJSONObject(i) ?: throw IllegalArgumentException(Loc.tr("items 第 {0} 项不是对象", i + 1))
            val type = io.optString("type").trim().lowercase()
            val phasesArr = io.optJSONArray("phases")
            if (type == "block" || (type.isEmpty() && phasesArr != null)) {
                val repeat = optIntAny(io, "repeat", "repeatCount")
                    ?: throw IllegalArgumentException(Loc.tr("第 {0} 项重复块缺少 repeat", i + 1))
                if (repeat !in TEMPLATE_REPEAT_RANGE) {
                    throw IllegalArgumentException(
                        Loc.tr("重复次数 repeat 需在 {0}–{1}（当前 {2}）", TEMPLATE_REPEAT_RANGE.first, TEMPLATE_REPEAT_RANGE.last, repeat),
                    )
                }
                if (phasesArr == null || phasesArr.length() == 0) {
                    throw IllegalArgumentException(Loc.tr("第 {0} 项重复块里没有阶段", i + 1))
                }
                if (phasesArr.length() > TEMPLATE_MAX_BLOCK_PHASES) {
                    throw IllegalArgumentException(Loc.tr("一个重复块最多 {0} 个阶段", TEMPLATE_MAX_BLOCK_PHASES))
                }
                val phases = mutableListOf<TemplatePhase>()
                for (j in 0 until phasesArr.length()) {
                    val po = phasesArr.optJSONObject(j)
                        ?: throw IllegalArgumentException(Loc.tr("重复块第 {0} 个阶段不是对象", j + 1))
                    phases += parsePhase(po, Loc.tr("重复块第 {0} 个阶段", j + 1))
                }
                items += TemplateItem.BlockItem(repeatCount = repeat, phases = phases)
            } else {
                items += TemplateItem.PhaseItem(parsePhase(io, Loc.tr("第 {0} 个阶段", i + 1)))
            }
        }
        if (countTemplatePhases(items) == 0) throw IllegalArgumentException(Loc.tr("模板至少需要一个阶段"))
        val total = templateTotalSeconds(items)
        if (total !in TEMPLATE_TOTAL_DURATION_RANGE) {
            if (total < TEMPLATE_TOTAL_DURATION_RANGE.first) {
                throw IllegalArgumentException(Loc.tr("总时长太短（{0}），至少 3 分钟", formatMinSec(total)))
            } else {
                throw IllegalArgumentException(Loc.tr("总时长太长（{0}），最多 180 分钟", formatMinSec(total)))
            }
        }
        ParsedTemplate(name, items, zones)
    }

    private fun parsePhase(o: JSONObject, where: String): TemplatePhase {
        val rawName = o.optString("name").trim()
        if (rawName.isEmpty()) throw IllegalArgumentException(Loc.tr("{0} 缺少 name", where))
        val duration = optIntAny(o, "durationSec", "duration", "durationSeconds")
            ?: throw IllegalArgumentException(Loc.tr("{0} 缺少 durationSec", where))
        if (duration !in TEMPLATE_PHASE_DURATION_RANGE) {
            throw IllegalArgumentException(Loc.tr("{0} 的 durationSec 需在 5–7200 秒（当前 {1}）", where, duration))
        }
        val zoneRaw = o.optString("zone").trim().lowercase()
        val zone = ZoneSlot.fromKey(zoneRaw) ?: throw IllegalArgumentException(
            Loc.tr("{0} 的 zone 只能是 {1}（当前「{2}」）", where, ZoneSlot.entries.joinToString(" / ") { it.key }, zoneRaw),
        )
        return TemplatePhase(name = rawName.take(24), durationSeconds = duration, zone = zone)
    }

    /**
     * Optional "zones" block from the model. Accepts:
     *   {"easy":{"low":50,"high":60}, "recovery":{...}, "hard":{"low":75,"high":100}}
     *   {"hard":[75,100]}  /  [{"slot":"hard","low":75,"high":100}]
     * Values are clamped into 30–100 with low < high; unknown keys are ignored.
     */
    private fun parseZones(raw: Any?): List<ZoneRange>? {
        if (raw == null) return null
        val out = mutableListOf<ZoneRange>()
        fun slotOf(key: String?): ZoneSlot? = when (key?.trim()?.lowercase()) {
            "easy", "green", "warmup" -> ZoneSlot.EASY
            "recovery", "rec", "blue" -> ZoneSlot.RECOVERY
            "hard", "red", "high" -> ZoneSlot.HARD
            "aerobic", "aero", "steady", "teal" -> ZoneSlot.AEROBIC
            else -> null
        }
        fun intOf(o: JSONObject, vararg keys: String): Int? {
            for (k in keys) if (o.has(k) && !o.isNull(k)) {
                val v = o.optInt(k, Int.MIN_VALUE)
                if (v != Int.MIN_VALUE) return v
            }
            return null
        }
        fun add(slot: ZoneSlot?, low: Int?, high: Int?) {
            if (slot == null || low == null || high == null) return
            val lo = if (slot == ZoneSlot.AEROBIC) low.coerceIn(40, 89) else low.coerceIn(30, 99)
            val hi = if (slot == ZoneSlot.AEROBIC) high.coerceIn(lo + 1, 90) else high.coerceIn(lo + 1, 100)
            out.removeAll { it.slot == slot }
            out += ZoneRange(slot, lo, hi)
        }
        when (raw) {
            is JSONObject -> {
                val keys = raw.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    when (val v = raw.opt(k)) {
                        is JSONObject -> add(slotOf(k), intOf(v, "low", "lowPct", "min"), intOf(v, "high", "highPct", "max"))
                        is org.json.JSONArray -> if (v.length() >= 2) {
                            add(slotOf(k), v.optInt(0, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }, v.optInt(1, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE })
                        }
                    }
                }
            }
            is org.json.JSONArray -> {
                for (i in 0 until raw.length()) {
                    val o = raw.optJSONObject(i) ?: continue
                    add(slotOf(o.optString("slot").ifBlank { o.optString("zone") }), intOf(o, "low", "lowPct", "min"), intOf(o, "high", "highPct", "max"))
                }
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun optIntAny(o: JSONObject, vararg keys: String): Int? {
        for (k in keys) {
            if (o.has(k) && !o.isNull(k)) {
                val v = o.optInt(k, Int.MIN_VALUE)
                if (v != Int.MIN_VALUE) return v
            }
        }
        return null
    }

    /** Every balanced {...} substring, left to right, skipping braces inside JSON strings. */
    private fun findJsonObjects(text: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '{') {
                val end = matchingBrace(text, i)
                if (end > i) {
                    out += text.substring(i, end + 1)
                    i = end + 1
                    continue
                }
            }
            i++
        }
        return out
    }

    private fun matchingBrace(text: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
        }
        return -1
    }
}
