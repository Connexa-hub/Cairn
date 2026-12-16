package com.cairn.app.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real in-call recording, best lawful Android path.
 *
 * Android gives third-party dialers no direct tap on the cellular audio
 * stream (VOICE_CALL is system-only), so Cairn records with
 * [MediaRecorder.AudioSource.VOICE_COMMUNICATION] — tuned for voice calls
 * and, on many devices, picking up the far side through echo cancellation
 * — falling back to the plain microphone when that source refuses to
 * start. Speakerphone makes the other side much clearer. Quality and
 * far-side audibility genuinely vary by OEM/carrier; the settings copy
 * says so instead of promising Truecaller-style results (which on modern
 * Android rely on the same mic path or privileged/system placement).
 *
 * No accessibility service is used: it would trigger Android's
 * restricted-settings flow for sideloaded builds.
 *
 * Files live in `filesDir/recordings/` as
 * `rec_yyyyMMdd_HHmmss_<digits>.m4a` with a `.meta` sidecar
 * (number / name / started-at / duration / source). App-private storage;
 * sharing goes through FileProvider.
 */
object CallRecorder {

    data class RecordingState(
        val isRecording: Boolean = false,
        val number: String? = null,
        val displayName: String? = null,
        val startedAtMillis: Long = 0L,
        val filePath: String? = null,
        val sourceLabel: String? = null
    )

    data class Recording(
        val file: File,
        val number: String,
        val displayName: String?,
        val startedAtMillis: Long,
        val durationSeconds: Long,
        val sourceLabel: String?
    )

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun recordingsDir(context: Context): File =
        File(context.filesDir, "recordings").apply { mkdirs() }

    /**
     * Start recording. Returns false (and records nothing) without
     * RECORD_AUDIO, if already recording, or if both audio sources fail.
     */
    @Synchronized
    fun start(context: Context, number: String?, displayName: String?): Boolean {
        if (_state.value.isRecording) return true
        if (!hasPermission(context)) return false
        val startedAt = System.currentTimeMillis()
        val file = File(
            recordingsDir(context),
            fileNameFor(startedAt, number)
        )
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "Voice communication",
            MediaRecorder.AudioSource.MIC to "Microphone"
        )
        for ((source, label) in sources) {
            val candidate = newRecorder(context)
            val ok = runCatching {
                candidate.setAudioSource(source)
                candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                candidate.setAudioEncodingBitRate(64_000)
                candidate.setAudioSamplingRate(44_100)
                candidate.setOutputFile(file.absolutePath)
                candidate.prepare()
                candidate.start()
            }.isSuccess
            if (ok) {
                recorder = candidate
                _state.value = RecordingState(
                    isRecording = true,
                    number = number,
                    displayName = displayName,
                    startedAtMillis = startedAt,
                    filePath = file.absolutePath,
                    sourceLabel = label
                )
                return true
            }
            runCatching { candidate.reset() }
            runCatching { candidate.release() }
            runCatching { file.delete() }
        }
        return false
    }

    /** Stop and save; returns the saved recording, or null if none/too short. */
    @Synchronized
    fun stop(): Recording? {
        val current = _state.value
        val active = recorder
        recorder = null
        _state.value = RecordingState()
        if (active == null || !current.isRecording) return null
        val stoppedCleanly = runCatching { active.stop() }.isSuccess
        runCatching { active.reset() }
        runCatching { active.release() }
        val file = current.filePath?.let { File(it) } ?: return null
        // MediaRecorder.stop() throws when stopped almost immediately and
        // leaves a corrupt/empty file: never keep a fake recording.
        if (!stoppedCleanly || !file.exists() || file.length() < MIN_FILE_BYTES) {
            runCatching { file.delete() }
            return null
        }
        val durationSeconds =
            ((System.currentTimeMillis() - current.startedAtMillis) / 1000L)
                .coerceAtLeast(0L)
        val recording = Recording(
            file = file,
            number = current.number.orEmpty(),
            displayName = current.displayName,
            startedAtMillis = current.startedAtMillis,
            durationSeconds = durationSeconds,
            sourceLabel = current.sourceLabel
        )
        runCatching {
            metaFileFor(file).writeText(encodeMeta(recording))
        }
        return recording
    }

    fun isRecording(): Boolean = _state.value.isRecording

    /** All saved recordings, newest first. */
    fun list(context: Context): List<Recording> =
        recordingsDir(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".m4a") }
            ?.mapNotNull { file -> readRecording(file) }
            ?.sortedByDescending { it.startedAtMillis }
            ?: emptyList()

    /** Recordings for one number (digit-suffix match, format-tolerant). */
    fun listForNumber(context: Context, number: String?): List<Recording> {
        val digits = number.orEmpty().filter { it.isDigit() }
        if (digits.isEmpty()) return emptyList()
        return list(context).filter { recording ->
            numbersMatch(recording.number, digits)
        }
    }

    fun delete(recording: Recording): Boolean {
        val deleted = runCatching { recording.file.delete() }.getOrDefault(false)
        runCatching { metaFileFor(recording.file).delete() }
        return deleted
    }

    private fun readRecording(file: File): Recording? {
        val meta = runCatching {
            metaFileFor(file).takeIf { it.exists() }?.readText()
        }.getOrNull()
        val parsed = meta?.let { decodeMeta(it) }
        if (parsed != null) return parsed.copy(file = file)
        // No sidecar (e.g. process died mid-call): recover from filename.
        val fromName = parseFileName(file.name) ?: return null
        return Recording(
            file = file,
            number = fromName.second,
            displayName = null,
            startedAtMillis = fromName.first,
            durationSeconds = 0L,
            sourceLabel = null
        )
    }

    private fun newRecorder(context: Context): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    private fun metaFileFor(file: File): File =
        File(file.parentFile, file.nameWithoutExtension + ".meta")

    private const val MIN_FILE_BYTES = 1024L

    // ---- Pure filename / metadata logic (unit-tested) ----

    fun fileNameFor(startedAtMillis: Long, number: String?): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(Date(startedAtMillis))
        val digits = number.orEmpty().filter { it.isDigit() }
            .ifEmpty { "unknown" }
        return "rec_${stamp}_$digits.m4a"
    }

    /** (startedAtMillis, digits) from a recording filename, or null. */
    fun parseFileName(name: String): Pair<Long, String>? {
        val match = Regex("""rec_(\d{8})_(\d{6})_(.+)\.m4a""").matchEntire(name)
            ?: return null
        val startedAt = runCatching {
            SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
                .parse(match.groupValues[1] + match.groupValues[2])?.time
        }.getOrNull() ?: return null
        return startedAt to match.groupValues[3]
    }

    fun encodeMeta(recording: Recording): String = listOf(
        "number=${recording.number}",
        "name=${recording.displayName.orEmpty()}",
        "startedAt=${recording.startedAtMillis}",
        "durationSeconds=${recording.durationSeconds}",
        "source=${recording.sourceLabel.orEmpty()}"
    ).joinToString("\n")

    fun decodeMeta(raw: String): Recording? {
        val fields = raw.lineSequence().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
        }.toMap()
        val startedAt = fields["startedAt"]?.toLongOrNull() ?: return null
        return Recording(
            file = File(""),
            number = fields["number"].orEmpty(),
            displayName = fields["name"]?.takeIf { it.isNotBlank() },
            startedAtMillis = startedAt,
            durationSeconds = fields["durationSeconds"]?.toLongOrNull() ?: 0L,
            sourceLabel = fields["source"]?.takeIf { it.isNotBlank() }
        )
    }

    /** Same subscriber number despite +, country code, or formatting. */
    fun numbersMatch(a: String?, b: String?): Boolean {
        val da = a.orEmpty().filter { it.isDigit() }
        val db = b.orEmpty().filter { it.isDigit() }
        if (da.isEmpty() || db.isEmpty()) return false
        if (da == db) return true
        val tail = minOf(9, da.length, db.length)
        return tail >= 7 && da.takeLast(tail) == db.takeLast(tail)
    }
}
