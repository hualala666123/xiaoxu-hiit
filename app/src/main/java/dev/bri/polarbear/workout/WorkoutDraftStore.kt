package dev.bri.polarbear.workout

import android.content.Context
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.ZoneSnapshot
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight checkpoint of a running workout so a process kill / crash does not lose the
 * phases that were already finished. Only finished phases (plus the interrupted current phase)
 * are stored; no heart-rate curve is persisted. On next launch the user is asked whether to
 * save it as an interrupted record or discard it — the workout is never auto-resumed.
 */
data class WorkoutDraft(
    val templateName: String,
    val templateSummary: String,
    val mode: String,
    val startedAt: Long,
    val updatedAt: Long,
    val maxHrUsed: Int,
    val blockRoundsTotal: Int,
    val completedRounds: Int,
    val totalPhasesPlanned: Int,
    val highPlannedSeconds: Int,
    val highInZoneSeconds: Int,
    val smartTargetPct: Int,
    val smartThresholdPct: Int,
    val records: List<SessionPhaseRecord>,
    val zones: List<ZoneSnapshot>,
)

object WorkoutDraftStore {
    private const val PREFS = "workout_draft"
    private const val KEY = "json"

    fun save(context: Context, draft: WorkoutDraft) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, encode(draft))
            .apply()
    }

    fun load(context: Context): WorkoutDraft? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return null
        return runCatching { decode(raw) }.getOrNull()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    /** Persist the draft as a completed "interrupted" session. Returns the new session id. */
    suspend fun saveAsInterrupted(context: Context, draft: WorkoutDraft): Long {
        val app = context.applicationContext as PolarBearApp
        val duration = draft.records.sumOf { it.actualDurationSeconds }
        val session = WorkoutSession(
            templateName = draft.templateName,
            startedAt = draft.startedAt,
            endedAt = draft.updatedAt,
            endReason = "INTERRUPTED",
            totalPhasesPlanned = draft.totalPhasesPlanned,
            totalPhasesCompleted = countFinishedPhases(draft.records),
            durationSeconds = duration,
            avgHr = null,
            maxHr = null,
            maxHrUsed = draft.maxHrUsed,
            completedRounds = draft.completedRounds,
            totalRounds = draft.blockRoundsTotal,
            highPlannedSeconds = draft.highPlannedSeconds,
            highInZoneSeconds = draft.highInZoneSeconds,
            templateSummary = draft.templateSummary,
            mode = draft.mode,
            smartTargetPct = draft.smartTargetPct,
            smartThresholdPct = draft.smartThresholdPct,
        )
        val id = app.sessionRepository.save(
            session = session,
            zoneSnapshots = draft.zones,
            hrSamples = emptyList(),
            phaseRecords = draft.records.mapIndexed { idx, r -> r.copy(id = 0, sessionId = 0, sortOrder = idx) },
        )
        if (id > 0) clear(context)
        return id
    }

    private fun encode(d: WorkoutDraft): String {
        val root = JSONObject()
        root.put("v", 1)
        root.put("templateName", d.templateName)
        root.put("templateSummary", d.templateSummary)
        root.put("mode", d.mode)
        root.put("startedAt", d.startedAt)
        root.put("updatedAt", d.updatedAt)
        root.put("maxHrUsed", d.maxHrUsed)
        root.put("blockRoundsTotal", d.blockRoundsTotal)
        root.put("completedRounds", d.completedRounds)
        root.put("totalPhasesPlanned", d.totalPhasesPlanned)
        root.put("highPlannedSeconds", d.highPlannedSeconds)
        root.put("highInZoneSeconds", d.highInZoneSeconds)
        root.put("smartTargetPct", d.smartTargetPct)
        root.put("smartThresholdPct", d.smartThresholdPct)
        root.put("records", JSONArray().apply {
            d.records.forEach { r ->
                put(JSONObject().apply {
                    put("phaseName", r.phaseName)
                    put("planned", r.plannedDurationSeconds)
                    put("actual", r.actualDurationSeconds)
                    put("status", r.completionStatus)
                    r.blockId?.let { put("blockId", it) }
                    r.blockRepIndex?.let { put("rep", it) }
                    r.blockTotalReps?.let { put("reps", it) }
                    r.zoneKey?.let { put("zoneKey", it) }
                    put("effective", r.effectiveSeconds)
                    put("target", r.targetEffectiveSeconds)
                    put("adjust", r.aiAdjustSeconds)
                    r.aiSource?.let { put("source", it) }
                    r.peakBpm?.let { put("peak", it) }
                    put("zoneLowPct", r.zoneLowPct)
                    put("zoneHighPct", r.zoneHighPct)
                })
            }
        })
        root.put("zones", JSONArray().apply {
            d.zones.forEach { z ->
                put(JSONObject().apply {
                    put("name", z.name)
                    put("color", z.colorArgb)
                    put("bpmMin", z.bpmMin)
                    put("bpmMax", z.bpmMax)
                    put("order", z.sortOrder)
                    put("lowPct", z.lowPct)
                    put("highPct", z.highPct)
                })
            }
        })
        return root.toString()
    }

    private fun decode(raw: String): WorkoutDraft? {
        val root = JSONObject(raw)
        if (root.optInt("v", 0) != 1) return null
        val records = mutableListOf<SessionPhaseRecord>()
        val recArr = root.optJSONArray("records") ?: JSONArray()
        for (i in 0 until recArr.length()) {
            val o = recArr.getJSONObject(i)
            records += SessionPhaseRecord(
                sessionId = 0,
                sortOrder = i,
                phaseName = o.optString("phaseName"),
                plannedDurationSeconds = o.optInt("planned"),
                actualDurationSeconds = o.optInt("actual"),
                completionStatus = o.optString("status"),
                blockId = if (o.has("blockId")) o.optLong("blockId") else null,
                blockRepIndex = if (o.has("rep")) o.optInt("rep") else null,
                blockTotalReps = if (o.has("reps")) o.optInt("reps") else null,
                zoneKey = if (o.has("zoneKey")) o.optString("zoneKey") else null,
                effectiveSeconds = o.optInt("effective"),
                targetEffectiveSeconds = o.optInt("target"),
                aiAdjustSeconds = o.optInt("adjust"),
                aiSource = if (o.has("source")) o.optString("source") else null,
                peakBpm = if (o.has("peak")) o.optInt("peak") else null,
                zoneLowPct = o.optInt("zoneLowPct"),
                zoneHighPct = o.optInt("zoneHighPct"),
            )
        }
        val zones = mutableListOf<ZoneSnapshot>()
        val zoneArr = root.optJSONArray("zones") ?: JSONArray()
        for (i in 0 until zoneArr.length()) {
            val o = zoneArr.getJSONObject(i)
            zones += ZoneSnapshot(
                sessionId = 0,
                name = o.optString("name"),
                colorArgb = o.optInt("color"),
                bpmMin = o.optInt("bpmMin"),
                bpmMax = o.optInt("bpmMax"),
                sortOrder = o.optInt("order", i),
                lowPct = o.optInt("lowPct"),
                highPct = o.optInt("highPct"),
            )
        }
        if (records.isEmpty()) return null
        return WorkoutDraft(
            templateName = root.optString("templateName"),
            templateSummary = root.optString("templateSummary"),
            mode = root.optString("mode", "STANDARD"),
            startedAt = root.optLong("startedAt"),
            updatedAt = root.optLong("updatedAt"),
            maxHrUsed = root.optInt("maxHrUsed", 180),
            blockRoundsTotal = root.optInt("blockRoundsTotal"),
            completedRounds = root.optInt("completedRounds"),
            totalPhasesPlanned = root.optInt("totalPhasesPlanned"),
            highPlannedSeconds = root.optInt("highPlannedSeconds"),
            highInZoneSeconds = root.optInt("highInZoneSeconds"),
            smartTargetPct = root.optInt("smartTargetPct"),
            smartThresholdPct = root.optInt("smartThresholdPct"),
            records = records,
            zones = zones,
        )
    }
}
