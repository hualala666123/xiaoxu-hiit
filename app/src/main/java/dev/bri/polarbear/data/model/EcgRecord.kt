package dev.bri.polarbear.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Metadata for one saved single-lead ECG recording. The raw waveform lives in a private binary
 * file (see [filePath]); only summary metrics and the AI interpretation are stored in Room.
 */
@Entity(tableName = "ecg_records")
data class EcgRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val durationMs: Long,
    val sampleRate: Int,
    val sampleCount: Int,
    val beatCount: Int = 0,
    val avgHr: Int? = null,
    val minHr: Int? = null,
    val maxHr: Int? = null,
    val rmssdMs: Double? = null,
    val sdnnMs: Double? = null,
    val noisePct: Double? = null,
    val irregularPct: Double? = null,
    /** "GOOD" | "FAIR" | "POOR" */
    val quality: String = "POOR",
    val filePath: String,
    /** "NONE" | "DONE" | "ERROR" */
    val aiStatus: String = "NONE",
    val aiTitle: String? = null,
    val aiBody: String? = null,
    /** Newline-separated bullet points (basis + advice) returned by the AI. */
    val aiBasis: String? = null,
    val aiError: String? = null,
) {
    val qualityGood: Boolean get() = quality == "GOOD"
    val qualityFair: Boolean get() = quality == "FAIR"
    val qualityPoor: Boolean get() = quality == "POOR"
}
