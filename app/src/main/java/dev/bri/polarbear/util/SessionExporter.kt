package dev.bri.polarbear.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Exports one saved session as TCX (HR series) or CSV for external analysis. */
object SessionExporter {

    fun shareTcx(context: Context, details: WorkoutSessionWithDetails) {
        val file = writeTcx(context, details)
        shareFile(context, file, "application/tcx+xml")
    }

    fun shareCsv(context: Context, details: WorkoutSessionWithDetails) {
        val file = writeCsv(context, details)
        shareFile(context, file, "text/csv")
    }

    fun writeTcx(context: Context, details: WorkoutSessionWithDetails): File {
        val s = details.session
        val samples = details.hrSamples.sortedBy { it.elapsedMs }
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
        val startIso = iso.format(Date(s.startedAt))
        val totalSec = s.durationSeconds.coerceAtLeast(0)
        val xml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">""").append('\n')
            append("  <Activities><Activity Sport=\"Other\">").append('\n')
            append("    <Id>").append(startIso).append("</Id>").append('\n')
            append("    <Lap StartTime=\"").append(startIso).append("\">").append('\n')
            append("      <TotalTimeSeconds>").append(totalSec).append("</TotalTimeSeconds>").append('\n')
            append("      <DistanceMeters>0</DistanceMeters>").append('\n')
            append("      <Calories>0</Calories>").append('\n')
            append("      <Intensity>Active</Intensity>").append('\n')
            append("      <TriggerMethod>Manual</TriggerMethod>").append('\n')
            append("      <Track>").append('\n')
            samples.forEach { sample ->
                append("        <Trackpoint><Time>")
                    .append(iso.format(Date(s.startedAt + sample.elapsedMs)))
                    .append("</Time><HeartRateBpm><Value>")
                    .append(sample.bpm)
                    .append("</Value></HeartRateBpm></Trackpoint>")
                    .append('\n')
            }
            append("      </Track>").append('\n')
            append("    </Lap>").append('\n')
            append("  </Activity></Activities>").append('\n')
            append("</TrainingCenterDatabase>").append('\n')
        }
        val file = exportFile(context, "workout-${s.id}.tcx")
        file.writeText(xml, Charsets.UTF_8)
        return file
    }

    fun writeCsv(context: Context, details: WorkoutSessionWithDetails): File {
        val samples = details.hrSamples.sortedBy { it.elapsedMs }
        val csv = buildString {
            append("elapsed_seconds,bpm").append('\n')
            samples.forEach { append(it.elapsedMs / 1000L).append(',').append(it.bpm).append('\n') }
        }
        val file = exportFile(context, "workout-${details.session.id}.csv")
        file.writeText(csv, Charsets.UTF_8)
        return file
    }

    private fun exportFile(context: Context, name: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, name)
    }

    private fun shareFile(context: Context, file: File, mime: String) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, file.name))
        }
    }
}
