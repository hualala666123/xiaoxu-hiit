package dev.bri.polarbear.viewmodel

import dev.bri.polarbear.util.Loc

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.workout.DefaultTemplate
import dev.bri.polarbear.workout.PresetTemplates
import dev.bri.polarbear.workout.TEMPLATE_REPEAT_RANGE
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.validateTemplate
import dev.bri.polarbear.workout.validateTemplateName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which phase a tap in the template editor refers to (existing or being added). */
sealed class PhaseTarget {
    data object AddTopLevel : PhaseTarget()
    data class AddInBlock(val blockIndex: Int) : PhaseTarget()
    data class EditTopLevel(val index: Int) : PhaseTarget()
    data class EditInBlock(val blockIndex: Int, val phaseIndex: Int) : PhaseTarget()
}

/** Holds the editable draft of one template (edit existing or create new). */
class TemplateEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PolarBearApp
    private val store = app.templateStore

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _items = MutableStateFlow<List<TemplateItem>>(emptyList())
    val items: StateFlow<List<TemplateItem>> = _items.asStateFlow()

    var isNew: Boolean = false
        private set
    var isDefault: Boolean = false
        private set
    var isMaxHrTest: Boolean = false
        private set

    private var editingId: Long = -1L
    private var loaded = false

    /** True when the draft has unsaved edits (name or phases). */
    var dirty: Boolean = false
        private set

    val canDeleteTemplate: Boolean get() = !isNew && !isDefault

    fun load(templateId: Long) {
        if (loaded && editingId == templateId) return
        loaded = true
        editingId = templateId
        dirty = false
        val existing = if (templateId > 0L) store.get(templateId) else null
        if (existing == null) {
            isNew = true
            isDefault = false
            isMaxHrTest = false
            _name.value = ""
            _items.value = DefaultTemplate.items()
        } else {
            isNew = false
            isDefault = existing.isDefault
            isMaxHrTest = existing.isMaxHrTest
            _name.value = existing.name
            _items.value = existing.items
        }
    }

    fun onNameChange(value: String) {
        _name.value = value
        dirty = true
    }

    fun addBlock() {
        _items.value = _items.value + DefaultTemplate.newBlock()
        dirty = true
    }

    /** Aerobic repeat block: 4 × (5:00 aerobic + 2:00 recovery). */
    fun addAerobicBlock() {
        _items.value = _items.value + TemplateItem.BlockItem(
            repeatCount = 4,
            phases = listOf(
                TemplatePhase("有氧", 5 * 60, ZoneSlot.AEROBIC),
                TemplatePhase("恢复", 2 * 60, ZoneSlot.RECOVERY),
            ),
        )
        dirty = true
    }

    /** New-template starting point: "hiit" (default 8×1), "aerobic" (steady state) or "blank". */
    fun applyStarter(kind: String) {
        _items.value = when (kind) {
            "hiit" -> DefaultTemplate.items()
            "aerobic" -> PresetTemplates.all().first { it.name == PresetTemplates.AEROBIC_STEADY_30 }.items
            else -> listOf(
                TemplateItem.PhaseItem(TemplatePhase("热身", 10 * 60, ZoneSlot.EASY)),
            )
        }
        dirty = true
    }

    fun removeBlock(index: Int) {
        val list = _items.value.toMutableList()
        if (list.getOrNull(index) is TemplateItem.BlockItem) {
            list.removeAt(index)
            _items.value = list
            dirty = true
        }
    }

    fun changeRepeat(index: Int, delta: Int) {
        val list = _items.value.toMutableList()
        val item = list.getOrNull(index) as? TemplateItem.BlockItem ?: return
        // Same 1–60 range as the import parser: imported templates can be adjusted step by step.
        val next = (item.repeatCount + delta).coerceIn(TEMPLATE_REPEAT_RANGE.first, TEMPLATE_REPEAT_RANGE.last)
        if (next != item.repeatCount) {
            list[index] = item.copy(repeatCount = next)
            _items.value = list
            dirty = true
        }
    }

    fun phaseFor(target: PhaseTarget): TemplatePhase? = when (target) {
        PhaseTarget.AddTopLevel, is PhaseTarget.AddInBlock -> null
        is PhaseTarget.EditTopLevel ->
            (_items.value.getOrNull(target.index) as? TemplateItem.PhaseItem)?.phase
        is PhaseTarget.EditInBlock ->
            (_items.value.getOrNull(target.blockIndex) as? TemplateItem.BlockItem)
                ?.phases?.getOrNull(target.phaseIndex)
    }

    fun commitPhase(target: PhaseTarget, phase: TemplatePhase) {
        val list = _items.value.toMutableList()
        when (target) {
            PhaseTarget.AddTopLevel -> list.add(TemplateItem.PhaseItem(phase))
            is PhaseTarget.AddInBlock -> {
                val b = list.getOrNull(target.blockIndex) as? TemplateItem.BlockItem ?: return
                list[target.blockIndex] = b.copy(phases = b.phases + phase)
            }
            is PhaseTarget.EditTopLevel -> {
                if (target.index !in list.indices) return
                list[target.index] = TemplateItem.PhaseItem(phase)
            }
            is PhaseTarget.EditInBlock -> {
                val b = list.getOrNull(target.blockIndex) as? TemplateItem.BlockItem ?: return
                if (target.phaseIndex !in b.phases.indices) return
                val phases = b.phases.toMutableList()
                phases[target.phaseIndex] = phase
                list[target.blockIndex] = b.copy(phases = phases)
            }
        }
        _items.value = list
        dirty = true
    }

    fun deletePhase(target: PhaseTarget) {
        val list = _items.value.toMutableList()
        when (target) {
            is PhaseTarget.EditTopLevel -> {
                if (target.index in list.indices) list.removeAt(target.index)
            }
            is PhaseTarget.EditInBlock -> {
                val b = list.getOrNull(target.blockIndex) as? TemplateItem.BlockItem ?: return
                if (target.phaseIndex !in b.phases.indices) return
                val phases = b.phases.toMutableList().also { it.removeAt(target.phaseIndex) }
                if (phases.isEmpty()) list.removeAt(target.blockIndex)
                else list[target.blockIndex] = b.copy(phases = phases)
            }
            else -> return
        }
        _items.value = list
        dirty = true
    }

    /** Last validation problem from [save]; null when the draft is valid. */
    var lastError: String? = null
        private set

    /** Persist the draft. New templates are created and become the current template. */
    fun save(): Boolean {
        val currentItems = _items.value
        val nameError = validateTemplateName(_name.value)
        val errors = listOfNotNull(nameError) + validateTemplate(currentItems)
        if (errors.isNotEmpty()) {
            lastError = errors.first()
            return false
        }
        lastError = null
        val finalName = _name.value.trim().ifBlank { Loc.tr("我的模板") }
        if (isNew) {
            val created = store.create(finalName, currentItems)
            editingId = created.id
            isNew = false
            _name.value = created.name
        } else {
            store.update(
                WorkoutTemplate(
                    id = editingId,
                    name = finalName,
                    isDefault = isDefault,
                    items = currentItems,
                    isMaxHrTest = isMaxHrTest,
                )
            )
        }
        dirty = false
        return true
    }

    fun delete(): Boolean {
        if (isNew || isDefault) return false
        store.delete(editingId)
        return true
    }
}
