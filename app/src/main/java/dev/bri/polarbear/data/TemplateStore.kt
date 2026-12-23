package dev.bri.polarbear.data

import dev.bri.polarbear.util.Loc

import android.content.Context
import dev.bri.polarbear.workout.DefaultTemplate
import dev.bri.polarbear.workout.PresetTemplates
import dev.bri.polarbear.workout.TEMPLATE_PHASE_DURATION_RANGE
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.ZoneSlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local template store backed by SharedPreferences (JSON). Holds the built-in editable
 * "默认模板" plus any user-created templates, and which template is currently selected.
 */
class TemplateStore(context: Context) {

    private val prefs = context.getSharedPreferences("hiit_templates_prefs", Context.MODE_PRIVATE)

    private val _templates = MutableStateFlow(load())
    val templates: StateFlow<List<WorkoutTemplate>> = _templates.asStateFlow()

    private val _currentId = MutableStateFlow(prefs.getLong(KEY_CURRENT, 0L))
    val currentId: StateFlow<Long> = _currentId.asStateFlow()

    init {
        var list = _templates.value
        var changed = false
        if (list.none { it.isDefault }) {
            val default = WorkoutTemplate(
                id = nextId(list),
                name = DefaultTemplate.NAME,
                isDefault = true,
                items = DefaultTemplate.items(),
            )
            list = listOf(default) + list
            changed = true
        }
        // 1.0–1.2 shipped the beginner template as「默认模板」; give it its proper name once.
        val renamed = list.map {
            if (it.isDefault && it.name == DefaultTemplate.LEGACY_NAME) it.copy(name = DefaultTemplate.NAME) else it
        }
        if (renamed != list) {
            list = renamed
            changed = true
        }
        // Seed the extra presets once; templates the user deletes afterwards stay deleted.
        if (!prefs.getBoolean(KEY_PRESETS_SEEDED, false)) {
            val existingNames = list.map { it.name }.toSet()
            var nextId = list.maxOfOrNull { it.id } ?: 0L
            val additions = PresetTemplates.all()
                .filter { it.name !in existingNames }
                .map { preset ->
                    nextId += 1L
                    WorkoutTemplate(
                        id = nextId,
                        name = preset.name,
                        isDefault = false,
                        items = preset.items,
                        isMaxHrTest = preset.isMaxHrTest,
                    )
                }
            if (additions.isNotEmpty()) {
                list = list + additions
                changed = true
            }
            prefs.edit().putBoolean(KEY_PRESETS_SEEDED, true).apply()
        }
        // Added in 1.5.0: seed the max-heart-rate test preset for existing installs once.
        if (!prefs.getBoolean(KEY_MAXHR_TEST_SEEDED, false)) {
            val alreadyThere = list.any { it.name == PresetTemplates.MAX_HR_TEST }
            if (!alreadyThere) {
                val preset = PresetTemplates.all().first { it.name == PresetTemplates.MAX_HR_TEST }
                list = list + WorkoutTemplate(
                    id = nextId(list),
                    name = preset.name,
                    isDefault = false,
                    items = preset.items,
                    isMaxHrTest = true,
                )
                changed = true
            }
            prefs.edit().putBoolean(KEY_MAXHR_TEST_SEEDED, true).apply()
        }
        // 1.5.0 seeded a 30-minute test; replace untouched copies with the 5-minute version.
        if (!prefs.getBoolean(KEY_MAXHR_SHORT_MIGRATED, false)) {
            val legacyItems = PresetTemplates.legacyLongTestItems()
            val legacyIndex = list.indexOfFirst {
                it.isMaxHrTest && it.name == PresetTemplates.LEGACY_MAX_HR_TEST && it.items == legacyItems
            }
            if (legacyIndex >= 0) {
                val shortPreset = PresetTemplates.all().first { it.name == PresetTemplates.MAX_HR_TEST }
                val updated = list.toMutableList()
                updated[legacyIndex] = updated[legacyIndex].copy(
                    name = shortPreset.name,
                    items = shortPreset.items,
                )
                list = updated
                changed = true
            }
            prefs.edit().putBoolean(KEY_MAXHR_SHORT_MIGRATED, true).apply()
        }
        // Added in 1.10.0: seed the two steady-state aerobic presets for existing installs once.
        if (prefs.getBoolean(KEY_AEROBIC_PRESETS_SEEDED, false).not()) {
            val aerobicNames = setOf(PresetTemplates.AEROBIC_STEADY_30, PresetTemplates.AEROBIC_ENDURANCE_45)
            val existingNames = list.map { it.name }.toSet()
            var nextId = list.maxOfOrNull { it.id } ?: 0L
            val additions = PresetTemplates.all()
                .filter { it.name in aerobicNames && it.name !in existingNames }
                .map { preset ->
                    nextId += 1L
                    WorkoutTemplate(
                        id = nextId,
                        name = preset.name,
                        isDefault = false,
                        items = preset.items,
                        isMaxHrTest = preset.isMaxHrTest,
                    )
                }
            if (additions.isNotEmpty()) {
                list = list + additions
                changed = true
            }
            prefs.edit().putBoolean(KEY_AEROBIC_PRESETS_SEEDED, true).apply()
        }
        if (changed) {
            _templates.value = list
            persist(list)
        }
        if (list.none { it.id == _currentId.value }) {
            val fallback = list.first { it.isDefault }.id
            _currentId.value = fallback
            prefs.edit().putLong(KEY_CURRENT, fallback).apply()
        }
    }

    fun get(id: Long): WorkoutTemplate? = _templates.value.firstOrNull { it.id == id }

    fun current(): WorkoutTemplate = get(_currentId.value) ?: _templates.value.first()

    fun setCurrent(id: Long) {
        if (get(id) != null && _currentId.value != id) {
            _currentId.value = id
            prefs.edit().putLong(KEY_CURRENT, id).apply()
        }
    }

    fun update(template: WorkoutTemplate) {
        val list = _templates.value.map { if (it.id == template.id) template else it }
        _templates.value = list
        persist(list)
    }

    /** Create a new custom template, save it and make it the current one. */
    fun create(name: String, items: List<TemplateItem>): WorkoutTemplate {
        val t = addCustom(name, items)
        setCurrent(t.id)
        return t
    }

    /** Save a custom template without switching the current one (e.g. AI / clipboard import). */
    fun addCustom(name: String, items: List<TemplateItem>): WorkoutTemplate {
        val list = _templates.value
        val t = WorkoutTemplate(
            id = nextId(list),
            name = name.trim().ifBlank { Loc.tr("我的模板") },
            isDefault = false,
            items = items,
        )
        val newList = list + t
        _templates.value = newList
        persist(newList)
        return t
    }

    /** Copy a template under a unique "… 副本" name; the original is not modified. */
    fun duplicate(id: Long): WorkoutTemplate? {
        val src = get(id) ?: return null
        val list = _templates.value
        val base = Loc.tr("{0} 副本", src.name)
        var name = base
        var n = 2
        while (list.any { it.name == name }) {
            name = Loc.tr("{0} 副本 {1}", src.name, n)
            n += 1
        }
        val copy = WorkoutTemplate(
            id = nextId(list),
            name = name,
            isDefault = false,
            items = src.items,
            isMaxHrTest = src.isMaxHrTest,
        )
        val newList = list + copy
        _templates.value = newList
        persist(newList)
        return copy
    }

    /** Custom templates can be deleted; the built-in default template cannot. */
    fun delete(id: Long) {
        val t = get(id) ?: return
        if (t.isDefault) return
        val list = _templates.value.filterNot { it.id == id }
        _templates.value = list
        persist(list)
        if (_currentId.value == id) {
            setCurrent(list.first { it.isDefault }.id)
        }
    }

    private fun nextId(list: List<WorkoutTemplate>): Long =
        (list.maxOfOrNull { it.id } ?: 0L) + 1L

    private fun load(): List<WorkoutTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, null) ?: return emptyList()
        return runCatching { TemplateCodec.decode(raw) }.getOrDefault(emptyList())
    }

    private fun persist(list: List<WorkoutTemplate>) {
        prefs.edit().putString(KEY_TEMPLATES, TemplateCodec.encode(list)).apply()
    }

    companion object {
        private const val KEY_TEMPLATES = "templates_v1"
        private const val KEY_CURRENT = "current_template_id"
        private const val KEY_PRESETS_SEEDED = "presets_seeded_v13"
        private const val KEY_MAXHR_TEST_SEEDED = "maxhr_test_seeded_v15"
        private const val KEY_MAXHR_SHORT_MIGRATED = "maxhr_test_short_v151"
        private const val KEY_AEROBIC_PRESETS_SEEDED = "aerobic_presets_v110"
    }
}

internal object TemplateCodec {
    fun encode(list: List<WorkoutTemplate>): String {
        val arr = JSONArray()
        list.forEach { t ->
            val o = JSONObject()
            o.put("id", t.id)
            o.put("name", t.name)
            o.put("default", t.isDefault)
            if (t.isMaxHrTest) o.put("maxHrTest", true)
            val items = JSONArray()
            t.items.forEach { item -> items.put(encodeItem(item)) }
            o.put("items", items)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun encodeItem(item: TemplateItem): JSONObject = when (item) {
        is TemplateItem.PhaseItem -> JSONObject().apply {
            put("type", "phase")
            put("phase", encodePhase(item.phase))
        }
        is TemplateItem.BlockItem -> JSONObject().apply {
            put("type", "block")
            put("repeat", item.repeatCount)
            put("phases", JSONArray().apply { item.phases.forEach { put(encodePhase(it)) } })
        }
    }

    private fun encodePhase(p: TemplatePhase): JSONObject = JSONObject().apply {
        put("name", p.name)
        put("duration", p.durationSeconds)
        put("zone", p.zone.key)
    }

    fun decode(raw: String): List<WorkoutTemplate> {
        val arr = JSONArray(raw)
        val out = mutableListOf<WorkoutTemplate>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val items = mutableListOf<TemplateItem>()
            val arrItems = o.optJSONArray("items") ?: JSONArray()
            for (j in 0 until arrItems.length()) {
                val io = arrItems.optJSONObject(j) ?: continue
                when (io.optString("type")) {
                    "phase" -> io.optJSONObject("phase")?.let { decodePhase(it) }?.let {
                        items += TemplateItem.PhaseItem(it)
                    }
                    "block" -> {
                        val phases = mutableListOf<TemplatePhase>()
                        io.optJSONArray("phases")?.let { pa ->
                            for (k in 0 until pa.length()) {
                                pa.optJSONObject(k)?.let { po -> decodePhase(po)?.let { phases += it } }
                            }
                        }
                        items += TemplateItem.BlockItem(
                            repeatCount = io.optInt("repeat", 1).coerceIn(1, 99),
                            phases = phases,
                        )
                    }
                }
            }
            out += WorkoutTemplate(
                id = o.optLong("id", 0L),
                name = o.optString("name").ifBlank { Loc.tr("未命名模板") },
                isDefault = o.optBoolean("default", false),
                items = items,
                isMaxHrTest = o.optBoolean("maxHrTest", false),
            )
        }
        return out.filter { it.id > 0L }
    }

    private fun decodePhase(o: JSONObject): TemplatePhase? {
        val zone = ZoneSlot.fromKey(o.optString("zone")) ?: return null
        return TemplatePhase(
            name = o.optString("name").ifBlank { Loc.tr("阶段") },
            durationSeconds = o.optInt("duration", 60).coerceIn(TEMPLATE_PHASE_DURATION_RANGE),
            zone = zone,
        )
    }
}
