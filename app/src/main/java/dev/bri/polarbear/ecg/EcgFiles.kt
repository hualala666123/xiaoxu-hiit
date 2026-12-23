package dev.bri.polarbear.ecg

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dev.bri.polarbear.data.model.EcgRecord
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Raw waveform storage. Samples are stored as 16-bit signed little-endian microvolts in a private
 * app file (130 Hz * 2 bytes = 260 B/s, about 78 KB for 5 minutes). Room only keeps metadata.
 */
object EcgFiles {
    const val SAMPLE_RATE = 130

    fun dir(context: Context): File = File(context.filesDir, "ecg").apply { mkdirs() }

    fun newRecordingFile(context: Context, startedAt: Long): File =
        File(dir(context), "ecg_$startedAt.bin")

    fun writeSamples(file: File, samples: IntArray) {
        val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) buf.putShort(clamp(s).toShort())
        file.outputStream().use { it.write(buf.array()) }
    }

    fun openStream(file: File): BufferedOutputStream =
        BufferedOutputStream(FileOutputStream(file), 16 * 1024)

    fun writeSample(stream: BufferedOutputStream, value: Int) {
        val v = clamp(value)
        stream.write(v and 0xFF)
        stream.write((v shr 8) and 0xFF)
    }

    fun readSamples(filePath: String): IntArray {
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return IntArray(0)
        return runCatching {
            val bytes = file.readBytes()
            val count = bytes.size / 2
            val buf = ByteBuffer.wrap(bytes, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN)
            IntArray(count) { buf.short.toInt() }
        }.getOrDefault(IntArray(0))
    }

    fun delete(filePath: String) {
        runCatching { File(filePath).delete() }
    }

    /** Reduces a waveform to [targetPoints] peak-preserving points for list sparklines. */
    fun downsample(samples: IntArray, targetPoints: Int): IntArray {
        if (samples.isEmpty() || targetPoints <= 0) return IntArray(0)
        if (samples.size <= targetPoints) return samples
        val out = IntArray(targetPoints)
        for (i in 0 until targetPoints) {
            val start = (i.toLong() * samples.size / targetPoints).toInt()
            val end = (((i + 1).toLong() * samples.size / targetPoints).toInt()).coerceAtMost(samples.size)
            var best = samples[start]
            var bestAbs = abs(best)
            for (j in start until end) {
                val a = abs(samples[j])
                if (a > bestAbs) {
                    bestAbs = a
                    best = samples[j]
                }
            }
            out[i] = best
        }
        return out
    }

    fun exportCsv(context: Context, record: EcgRecord, samples: IntArray): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(record.startedAt))
        val file = File(dir, "ecg-$stamp.csv")
        file.bufferedWriter(Charsets.UTF_8).use { w ->
            w.appendLine("elapsed_ms,microvolts")
            val sr = record.sampleRate.coerceAtLeast(1)
            for (i in samples.indices) {
                val ms = i * 1000L / sr
                w.append(ms.toString()).append(',').append(samples[i].toString()).append('\n')
            }
        }
        return file
    }

    fun shareExportedFile(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, file.name)) }
    }

    private fun clamp(v: Int): Int = v.coerceIn(-32768, 32767)
}
