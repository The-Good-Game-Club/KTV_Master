package com.ktv.app.ui.state

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.PowerManager
import com.ktv.app.JobOrchestrator
import com.ktv.app.ModelRepository
import com.ktv.app.R
import com.ktv.app.readStage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AnalysisInfo(
    val key: String = "",
    val range: String = "",
    val semitones: Int = 0,
)

data class JobSummary(
    val jobId: String,
    val displayName: String,
    val stage: String,
    val lastModifiedMs: Long,
    val outBytes: Long,
    val pitchShift: Int,
    val analysis: AnalysisInfo?,
    val lang: String,
    val isAudioOnly: Boolean,
) {
    val isDone: Boolean get() = stage == "RENDERED"
    val isFailed: Boolean get() = stage.startsWith("FAILED")
    val isDraft: Boolean get() = stage == "NEW"
    val isInProgressOrPaused: Boolean get() = !isDone && !isFailed && !isDraft
}

enum class FailureKind {
    NOMODELS_LOW_SPACE,
    NOMODELS_MISSING,
    TOO_LONG,
    ALIGN_FAILED,
    RENDER_FAILED,
    GENERIC,
}

enum class StepStatus { DONE, CACHED, ACTIVE, PAUSED, PENDING, FAILED }

data class ProgressSnapshot(
    val checkpointStage: String, // Raw state.json stage or "INIT"
    val isRunning: Boolean,
    val isThermalPaused: Boolean,
    val isInterrupted: Boolean,
    val isModelUnpacking: Boolean,
    val skippedDemucs: Boolean,
    val skippedAlign: Boolean,
    val activeAlignBlock: Int?, // 1-based if detected from pipe_log.txt
    val stepStatuses: List<StepStatus>, // 5 steps: Prepare, Extract, Separate, Align, Render
    val progressFraction: Float,
    val activeStepTitleRes: Int,
    val etaMode: EtaMode,
    val failureKind: FailureKind?,
    val logTail: String,
    val startedAtMs: Long,
)

enum class EtaMode { FULL, REALIGN, FAST_RENDER }

object ActiveJobTracker {
    @Volatile
    var lastStartedJobId: String? = null

    @Volatile
    var lastStartedAtMs: Long = 0L

    fun markStarted(ctx: Context, jobId: String) {
        val now = System.currentTimeMillis()
        lastStartedJobId = jobId
        lastStartedAtMs = now
        AppPrefs.recordJobStart(ctx, jobId, now)
    }

    fun markStopped(jobId: String) {
        if (lastStartedJobId == jobId) {
            lastStartedJobId = null
        }
    }
}

object JobRepository {
    private const val MIN_MODEL_SPACE_BYTES = 1500L * 1024L * 1024L

    fun jobsRoot(ctx: Context): File = File(ctx.filesDir, "jobs")

    fun jobDir(ctx: Context, jobId: String): File = File(jobsRoot(ctx), jobId)

    fun readDisplayName(jobDir: File, fallbackUntitled: String): String {
        val raw = runCatching { File(jobDir, "name.txt").takeIf { it.exists() }?.readText()?.trim() }
            .getOrNull()
            .orEmpty()
        if (raw.isNotBlank()) return raw.substringBeforeLast('.')
        // Detect built-in 10s sample clip by lyrics
        val lyr = runCatching { File(jobDir, "lyrics.txt").takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
        if (lyr.startsWith("Twinkle twinkle")) return "Twinkle Twinkle (Demo)"
        return "$fallbackUntitled · ${formatShortDate(jobDir.lastModified())}"
    }

    fun readAnalysis(jobDir: File): AnalysisInfo? {
        val f = File(jobDir, "analysis.txt")
        if (!f.exists()) return null
        return runCatching {
            val txt = f.readText()
            val key = Regex("key=([^\n]+)").find(txt)?.groupValues?.get(1)?.trim().orEmpty()
            val range = Regex("range=([^\n]+)").find(txt)?.groupValues?.get(1)?.trim().orEmpty()
            val semi = Regex("semitones=(\\d+)").find(txt)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (key.isEmpty() && range.isEmpty()) null else AnalysisInfo(
                key = if (key == "?") "" else key,
                range = if (range == "?") "" else range,
                semitones = semi,
            )
        }.getOrNull()
    }

    fun readPitch(jobDir: File): Int = runCatching {
        File(jobDir, "key.txt").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
    }.getOrDefault(0)

    fun readLang(jobDir: File): String = runCatching {
        File(jobDir, "lang.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
    }.getOrDefault("")

    fun listSummaries(ctx: Context, fallbackUntitled: String, limit: Int? = null): List<JobSummary> {
        val root = jobsRoot(ctx)
        val dirs = root.listFiles()?.filter { it.isDirectory }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        val slice = if (limit != null) dirs.take(limit) else dirs
        return slice.map { d -> buildSummary(d, fallbackUntitled) }
    }

    fun buildSummary(d: File, fallbackUntitled: String): JobSummary {
        val st = readStage(d) ?: "NEW"
        val out = File(d, "out.mp4")
        val rawName = runCatching { File(d, "name.txt").takeIf { it.exists() }?.readText()?.trim() }
            .getOrNull().orEmpty().lowercase(Locale.US)
        val isAudio = rawName.endsWith(".mp3") || rawName.endsWith(".m4a") ||
            rawName.endsWith(".wav") || rawName.endsWith(".flac") || rawName.endsWith(".aac") ||
            rawName.endsWith(".ogg")
        return JobSummary(
            jobId = d.name,
            displayName = readDisplayName(d, fallbackUntitled),
            stage = st,
            lastModifiedMs = d.lastModified(),
            outBytes = if (out.exists()) out.length() else 0L,
            pitchShift = readPitch(d),
            analysis = readAnalysis(d),
            lang = readLang(d),
            isAudioOnly = isAudio,
        )
    }

    @Suppress("DEPRECATION")
    fun isOrchestratorRunning(ctx: Context): Boolean {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val target = JobOrchestrator::class.java.name
            am.getRunningServices(50).any { it.service.className == target }
        } catch (_: Throwable) {
            false
        }
    }

    fun readLogTail(jobDir: File, maxLines: Int = 40): List<String> {
        val f = File(jobDir, "pipe_log.txt")
        if (!f.exists()) return emptyList()
        return runCatching {
            val lines = f.readLines()
            if (lines.size <= maxLines) lines else lines.takeLast(maxLines)
        }.getOrDefault(emptyList())
    }

    fun inspectProgress(ctx: Context, jobId: String): ProgressSnapshot {
        val dir = jobDir(ctx, jobId)
        val stage = readStage(dir) ?: "INIT"
        val logLines = readLogTail(dir, 50)
        val logJoined = logLines.joinToString("\n")
        val tailShort = logLines.takeLast(8).joinToString("\n")

        val orchRunning = isOrchestratorRunning(ctx)
        val justStarted = ActiveJobTracker.lastStartedJobId == jobId &&
            (System.currentTimeMillis() - ActiveJobTracker.lastStartedAtMs) < 3500L
        val terminal = stage == "RENDERED" || stage.startsWith("FAILED")
        val isRunning = !terminal && (orchRunning || justStarted)
        val isInterrupted = !terminal && !isRunning && stage != "INIT" && stage != "NEW"

        // Thermal pause: check both system thermal level & SIGSTOP/SIGCONT order in pipe_log.txt
        val sysThermalSevere = try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE
        } catch (_: Throwable) {
            false
        }
        val lastStopIdx = logLines.indexOfLast { it.contains("SIGSTOP") }
        val lastContIdx = logLines.indexOfLast { it.contains("SIGCONT") }
        val logThermalPaused = lastStopIdx >= 0 && lastStopIdx > lastContIdx
        val isThermalPaused = isRunning && (stage == "AUDIO_EXTRACTED") && (sysThermalSevere || logThermalPaused)

        // First-run model unpack detection
        val modelsReady = File(File(ctx.filesDir, "models"), ModelRepository.READY).exists()
        val hasAssetModels = runCatching { ctx.assets.list("models")?.isNotEmpty() == true }.getOrDefault(false)
        val isModelUnpacking = isRunning && (stage == "INIT" || stage == "IMPORTED") && hasAssetModels && !modelsReady

        // Detect cached stems / align skips from files or pipe_log
        val work = File(dir, "work")
        val haveStems = File(work, "accomp44.wav").exists() && File(work, "vocals16k_pad.wav").length() > 1000L
        val haveAlign = File(dir, "align_out.tsv").length() > 0L
        val hasRealign = File(dir, "realign.txt").exists() || logJoined.contains("realign flag")
        val skippedDemucs = logJoined.contains("resume: skip stage0/demucs") || (haveStems && (stage == "INIT" || stage == "IMPORTED" || stage == "SEPARATED" || stage == "ALIGNED"))
        val skippedAlign = logJoined.contains("resume: skip align") || (!hasRealign && haveStems && haveAlign && (stage == "INIT" || stage == "IMPORTED" || stage == "ALIGNED"))

        // Active align block from pipe_log
        val lastBlockMatch = logLines.lastOrNull { it.contains("align block ") }
        val activeAlignBlock = lastBlockMatch?.let {
            Regex("align block (\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull()?.plus(1)
        }

        // Determine truthful step statuses for the 5 steps:
        // [0] Prepare, [1] Extract audio, [2] Separate vocals, [3] Align lyrics, [4] Render video
        val activeState = when {
            isThermalPaused || isInterrupted -> StepStatus.PAUSED
            else -> StepStatus.ACTIVE
        }

        val steps = when {
            stage == "RENDERED" -> listOf(StepStatus.DONE, StepStatus.DONE, StepStatus.DONE, StepStatus.DONE, StepStatus.DONE)
            stage.startsWith("FAILED") -> {
                val failIdx = when {
                    stage == "FAILED_NOMODELS" -> 0
                    logJoined.contains("render") -> 4
                    logJoined.contains("align") || logJoined.contains("lrc parse") -> 3
                    logJoined.contains("demucs") || logJoined.contains("stage1") || logJoined.contains("stage2") || logJoined.contains("too long") -> 2
                    logJoined.contains("stage0") -> 1
                    haveAlign -> 4
                    haveStems -> 3
                    else -> 1
                }
                List(5) { idx ->
                    when {
                        idx < failIdx -> StepStatus.DONE
                        idx == failIdx -> StepStatus.FAILED
                        else -> StepStatus.PENDING
                    }
                }
            }
            stage == "ALIGNED" -> listOf(
                StepStatus.DONE,
                if (skippedDemucs) StepStatus.CACHED else StepStatus.DONE,
                if (skippedDemucs) StepStatus.CACHED else StepStatus.DONE,
                if (skippedAlign) StepStatus.CACHED else StepStatus.DONE,
                activeState,
            )
            stage == "SEPARATED" -> listOf(
                StepStatus.DONE,
                if (skippedDemucs) StepStatus.CACHED else StepStatus.DONE,
                if (skippedDemucs) StepStatus.CACHED else StepStatus.DONE,
                activeState,
                StepStatus.PENDING,
            )
            stage == "AUDIO_EXTRACTED" -> listOf(
                StepStatus.DONE,
                StepStatus.DONE,
                activeState,
                StepStatus.PENDING,
                StepStatus.PENDING,
            )
            stage == "IMPORTED" -> {
                if (skippedDemucs && skippedAlign) {
                    listOf(StepStatus.DONE, StepStatus.CACHED, StepStatus.CACHED, StepStatus.CACHED, activeState)
                } else if (skippedDemucs) {
                    listOf(StepStatus.DONE, StepStatus.CACHED, StepStatus.CACHED, activeState, StepStatus.PENDING)
                } else if (isModelUnpacking) {
                    listOf(activeState, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING)
                } else {
                    listOf(StepStatus.DONE, activeState, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING)
                }
            }
            else -> listOf(activeState, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING)
        }

        val activeTitleRes = when {
            stage == "RENDERED" -> R.string.stage_done
            stage.startsWith("FAILED") -> R.string.stage_failed
            steps[4] == StepStatus.ACTIVE || steps[4] == StepStatus.PAUSED -> R.string.stage_rendering
            steps[3] == StepStatus.ACTIVE || steps[3] == StepStatus.PAUSED -> R.string.stage_aligning
            steps[2] == StepStatus.ACTIVE || steps[2] == StepStatus.PAUSED -> R.string.stage_separating
            steps[1] == StepStatus.ACTIVE || steps[1] == StepStatus.PAUSED -> R.string.stage_extracting
            else -> R.string.stage_preparing
        }

        val progressFraction = when {
            stage == "RENDERED" -> 1f
            steps[4] == StepStatus.ACTIVE || steps[4] == StepStatus.PAUSED -> 0.86f
            steps[3] == StepStatus.ACTIVE || steps[3] == StepStatus.PAUSED -> 0.66f
            steps[2] == StepStatus.ACTIVE || steps[2] == StepStatus.PAUSED -> 0.25f
            steps[1] == StepStatus.ACTIVE || steps[1] == StepStatus.PAUSED -> 0.12f
            else -> 0.05f
        }

        val etaMode = when {
            skippedDemucs && skippedAlign -> EtaMode.FAST_RENDER
            skippedDemucs -> EtaMode.REALIGN
            else -> EtaMode.FULL
        }

        val failureKind = if (stage.startsWith("FAILED")) {
            classifyFailure(ctx, stage, logJoined)
        } else null

        val startedAtMs = AppPrefs.getJobStart(ctx, jobId).takeIf { it > 0L }
            ?: File(dir, "pipe_log.txt").takeIf { it.exists() }?.lastModified()?.takeIf { it > 0L }
            ?: dir.lastModified()

        return ProgressSnapshot(
            checkpointStage = stage,
            isRunning = isRunning,
            isThermalPaused = isThermalPaused,
            isInterrupted = isInterrupted,
            isModelUnpacking = isModelUnpacking,
            skippedDemucs = skippedDemucs,
            skippedAlign = skippedAlign,
            activeAlignBlock = activeAlignBlock,
            stepStatuses = steps,
            progressFraction = progressFraction,
            activeStepTitleRes = activeTitleRes,
            etaMode = etaMode,
            failureKind = failureKind,
            logTail = tailShort,
            startedAtMs = startedAtMs,
        )
    }

    private fun classifyFailure(ctx: Context, stage: String, logJoined: String): FailureKind {
        if (stage == "FAILED_NOMODELS") {
            val free = ctx.filesDir.usableSpace
            return if (free < MIN_MODEL_SPACE_BYTES) FailureKind.NOMODELS_LOW_SPACE else FailureKind.NOMODELS_MISSING
        }
        val low = logJoined.lowercase(Locale.US)
        return when {
            low.contains("input too long") -> FailureKind.TOO_LONG
            low.contains("lrc parse") || low.contains("align") -> FailureKind.ALIGN_FAILED
            low.contains("render") -> FailureKind.RENDER_FAILED
            else -> FailureKind.GENERIC
        }
    }

    fun loadVideoThumbnail(videoFile: File): Bitmap? {
        if (!videoFile.exists() || videoFile.length() < 1024L) return null
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val atUs = if (durMs > 2000L) (durMs * 150L) else 500_000L // ~15% into video
            mmr.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(0L)
        } catch (_: Throwable) {
            null
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    fun readVideoDimensionsAndDuration(videoFile: File): Triple<Long, Int, Int> {
        if (!videoFile.exists() || videoFile.length() == 0L) return Triple(0L, 0, 0)
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            Triple(dur, w, h)
        } catch (_: Throwable) {
            Triple(0L, 0, 0)
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    fun checkpointLabelRes(stage: String): Int = when (stage) {
        "IMPORTED" -> R.string.stage_ckpt_imported
        "AUDIO_EXTRACTED" -> R.string.stage_ckpt_audio
        "SEPARATED" -> R.string.stage_ckpt_separated
        "ALIGNED" -> R.string.stage_ckpt_aligned
        "RENDERED" -> R.string.stage_done
        "NEW" -> R.string.stage_draft
        else -> if (stage.startsWith("FAILED")) R.string.stage_failed else R.string.stage_preparing
    }

    fun activeOrStatusLabelRes(stage: String, isActive: Boolean): Int = when {
        stage == "RENDERED" -> R.string.stage_done
        stage.startsWith("FAILED") -> R.string.stage_failed
        stage == "NEW" -> R.string.stage_draft
        !isActive -> R.string.stage_paused
        stage == "IMPORTED" -> R.string.stage_extracting
        stage == "AUDIO_EXTRACTED" -> R.string.stage_separating
        stage == "SEPARATED" -> R.string.stage_aligning
        stage == "ALIGNED" -> R.string.stage_rendering
        else -> R.string.stage_preparing
    }

    fun formatDurationMmSs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatTimecodeDeci(ms: Int): String {
        val clamped = ms.coerceAtLeast(0)
        val totalSec = clamped / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        val d = (clamped % 1000) / 100
        return String.format(Locale.US, "%02d:%02d.%d", m, s, d)
    }

    fun formatShortDate(ms: Long): String {
        return try {
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ms))
        } catch (_: Throwable) {
            ""
        }
    }

    fun isAccepted(jobDir: File): Boolean = File(jobDir, "accepted.txt").exists()

    fun markAccepted(jobDir: File) {
        try {
            File(jobDir, "accepted.txt").writeText(System.currentTimeMillis().toString())
        } catch (_: Throwable) {}
    }

    fun clearAccepted(jobDir: File) {
        try {
            File(jobDir, "accepted.txt").delete()
        } catch (_: Throwable) {}
    }
}
