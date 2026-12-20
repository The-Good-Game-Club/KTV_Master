package com.ktv.app.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ktv.app.JobOrchestrator
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.fmtSize
import com.ktv.app.ui.ai.AiPatchEngine
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.SectionHeader
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StageSpotlightCard
import com.ktv.app.ui.components.StatusPill
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.AnalysisInfo
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.theme.LocalKtvColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    ctx: Context,
    jobId: String,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()
    val untitled = stringResource(R.string.common_untitled)
    val noPlayerMsg = stringResource(R.string.result_no_player)
    val shareChooserTitle = stringResource(R.string.result_share_chooser)
    val activeGuardMsg = stringResource(R.string.home_job_active_guard)

    val jobDir = remember(jobId) { JobRepository.jobDir(ctx, jobId) }
    val outFile = remember(jobId) { File(jobDir, "out.mp4") }

    var songTitle by remember(jobId) { mutableStateOf("") }
    var outExists by remember(jobId) { mutableStateOf(outFile.exists() && outFile.length() > 0L) }
    var outSize by remember(jobId) { mutableLongStateOf(if (outFile.exists()) outFile.length() else 0L) }
    var durMs by remember(jobId) { mutableLongStateOf(0L) }
    var dims by remember(jobId) { mutableStateOf("") }
    var pitchShift by remember(jobId) { mutableIntStateOf(0) }
    var analysis by remember(jobId) { mutableStateOf<AnalysisInfo?>(null) }
    var thumb by remember(jobId) { mutableStateOf<Bitmap?>(null) }

    var saving by remember { mutableStateOf(false) }
    var savedFileName by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }

    // Acceptance check & AI fine-tune state (input sheet stays hidden until user taps 微調)
    var accepted by remember(jobId) { mutableStateOf(JobRepository.isAccepted(jobDir)) }
    var revCount by remember(jobId) { mutableIntStateOf(AiPatchEngine.currentRevisionCount(jobDir)) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showUndoConfirm by remember { mutableStateOf(false) }
    val acceptedToast = stringResource(R.string.accept_done_toast)

    LaunchedEffect(jobId) {
        withContext(Dispatchers.IO) {
            val nm = JobRepository.readDisplayName(jobDir, untitled)
            val an = JobRepository.readAnalysis(jobDir)
            val p = JobRepository.readPitch(jobDir)
            val exists = outFile.exists() && outFile.length() > 0L
            val sz = if (exists) outFile.length() else 0L
            val (d, w, h) = if (exists) JobRepository.readVideoDimensionsAndDuration(outFile) else Triple(0L, 0, 0)
            val bmp = if (exists) JobRepository.loadVideoThumbnail(outFile) else null
            val isAcc = JobRepository.isAccepted(jobDir)
            val revs = AiPatchEngine.currentRevisionCount(jobDir)
            withContext(Dispatchers.Main) {
                songTitle = nm
                analysis = an
                pitchShift = p
                outExists = exists
                outSize = sz
                durMs = d
                dims = if (w > 0 && h > 0) "${w}×${h}" else ""
                thumb = bmp
                accepted = isAcc
                revCount = revs
            }
        }
    }

    BackHandler { onBack() }

    fun playPreview() {
        if (!outExists) return
        try {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", outFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(intent)
        } catch (_: Throwable) {
            onShowMessage(noPlayerMsg)
        }
    }

    fun triggerRerender() {
        if (JobRepository.isOrchestratorRunning(ctx)) {
            onShowMessage(activeGuardMsg)
            return
        }
        ActiveJobTracker.markStarted(ctx, jobId)
        val oi = Intent(ctx, JobOrchestrator::class.java)
        oi.putExtra("job", jobId)
        ctx.startForegroundService(oi)
        go(Scr.Progress(jobId))
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.result_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_back),
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (!outExists) {
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.errorContainer,
                        borderColor = cs.error.copy(alpha = 0.5f),
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.result_missing_video),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onErrorContainer,
                            )
                            Spacer(Modifier.height(12.dp))
                            StageGlowButton(
                                text = stringResource(R.string.result_btn_rerender),
                                iconRes = R.drawable.ic_refresh,
                                onClick = { triggerRerender() },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                } else {
                    // 16:9 Stage Video Preview Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF0A0C12))
                            .clickable { playPreview() },
                    ) {
                        val bmp = thumb
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = stringResource(R.string.result_play_video),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                Color(0xFF1A1526),
                                                Color(0xFF121829),
                                                Color(0xFF211A10),
                                            )
                                        )
                                    ),
                            )
                        }
                        // Dark gradient scrim for contrast
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.55f))
                                    )
                                )
                        )
                        // Center Play Button
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(cs.primary.copy(alpha = 0.92f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_play),
                                contentDescription = stringResource(R.string.result_play_video),
                                tint = cs.onPrimary,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        // Top-left Ready badge
                        StatusPill(
                            text = stringResource(R.string.result_badge_ready),
                            tone = BadgeTone.SUCCESS,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                        )
                        // Bottom-right technical pill
                        val metaOverlay = buildList {
                            if (dims.isNotEmpty()) add(dims)
                            if (durMs > 0) add(JobRepository.formatDurationMmSs(durMs))
                            if (outSize > 0) add(fmtSize(outSize))
                        }.joinToString(" • ")
                        if (metaOverlay.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = metaOverlay,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                }

                // Song Title & Date
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = songTitle.ifBlank { untitled },
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (revCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = stringResource(R.string.accept_rev_badge, revCount),
                            tone = BadgeTone.ACTIVE,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = JobRepository.formatShortDate(jobDir.lastModified()),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                // Acceptance Check Strip ([完成] / [微調]) — AI input appears ONLY after tapping [微調]
                if (outExists) {
                    Spacer(Modifier.height(14.dp))
                    if (!accepted) {
                        StageSpotlightCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = stringResource(R.string.accept_card_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.accept_card_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            JobRepository.markAccepted(jobDir)
                                            accepted = true
                                            onShowMessage(acceptedToast)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = cs.primary,
                                            contentColor = cs.onPrimary,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.accept_btn_done))
                                    }
                                    OutlinedButton(
                                        onClick = { showAiSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, cs.tertiary.copy(alpha = 0.7f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.tertiary),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_tune),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.accept_btn_finetune))
                                    }
                                }
                                if (revCount > 0) {
                                    Spacer(Modifier.height(4.dp))
                                    TextButton(
                                        onClick = { showUndoConfirm = true },
                                        modifier = Modifier.align(Alignment.End),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.accept_btn_undo),
                                            color = cs.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        KtvCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = kc.successContainer,
                            borderColor = kc.success.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.accept_done_badge),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kc.success,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (revCount > 0) {
                                        TextButton(onClick = { showUndoConfirm = true }) {
                                            Text(
                                                text = stringResource(R.string.accept_btn_undo),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    TextButton(onClick = { showAiSheet = true }) {
                                        Text(
                                            text = stringResource(R.string.accept_btn_finetune),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = cs.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Vocal & Key Analysis Card
                val an = analysis
                if (an != null || pitchShift != 0) {
                    Spacer(Modifier.height(14.dp))
                    SectionHeader(title = stringResource(R.string.result_analysis_title))
                    Spacer(Modifier.height(8.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            AnalysisStatCell(
                                label = stringResource(R.string.result_orig_key),
                                value = an?.key?.ifEmpty { "—" } ?: "—",
                                accent = cs.primary,
                                modifier = Modifier.weight(1f),
                            )
                            AnalysisStatCell(
                                label = stringResource(R.string.result_vocal_range),
                                value = an?.range?.ifEmpty { "—" } ?: "—",
                                accent = cs.secondary,
                                modifier = Modifier.weight(1.2f),
                            )
                            val pitchText = when {
                                pitchShift == 0 -> "0"
                                pitchShift > 0 -> "+$pitchShift"
                                else -> "$pitchShift"
                            }
                            AnalysisStatCell(
                                label = stringResource(R.string.result_pitch_shift),
                                value = stringResource(R.string.common_semitone_fmt, pitchText),
                                accent = cs.tertiary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Primary CTA: Save to Gallery (Movies/KTV)
                StageGlowButton(
                    text = when {
                        saving -> stringResource(R.string.result_btn_saving)
                        savedFileName != null -> stringResource(R.string.result_btn_saved)
                        else -> stringResource(R.string.result_btn_save_gallery)
                    },
                    iconRes = if (savedFileName != null) R.drawable.ic_check else R.drawable.ic_save,
                    enabled = outExists && !saving,
                    onClick = {
                        saving = true
                        statusError = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching {
                                    val rawName = try { File(jobDir, "name.txt").readText().trim() } catch (_: Throwable) { "" }
                                    val stem = (rawName.ifBlank { jobId }).substringBeforeLast('.')
                                        .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                                    val pitch = try { File(jobDir, "key.txt").readText().trim() } catch (_: Throwable) { "" }
                                    val range = try {
                                        Regex("range=([^\n]+)").find(File(jobDir, "analysis.txt").readText())
                                            ?.groupValues?.get(1)?.trim() ?: ""
                                    } catch (_: Throwable) { "" }
                                    val fname = if (range.isNotEmpty() && range != "?") {
                                        "${stem}_${pitch.ifBlank { "0" }}_${range}.mp4"
                                    } else {
                                        "ktv_$jobId.mp4"
                                    }
                                    val values = ContentValues().apply {
                                        put(MediaStore.Video.Media.DISPLAY_NAME, fname)
                                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/KTV")
                                        put(MediaStore.Video.Media.IS_PENDING, 1)
                                    }
                                    val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                                        ?: error("MediaStore URI null")
                                    ctx.contentResolver.openOutputStream(uri)?.use { o ->
                                        outFile.inputStream().use { i -> i.copyTo(o) }
                                    }
                                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                                    ctx.contentResolver.update(uri, done, null, null)
                                    fname
                                }
                            }
                            saving = false
                            res.onSuccess { fname ->
                                savedFileName = fname
                                onShowMessage(ctx.getString(R.string.result_btn_saved))
                            }.onFailure { e ->
                                statusError = ctx.getString(R.string.result_save_failed, e.message ?: "")
                            }
                        }
                    },
                )

                if (savedFileName != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.result_saved_as, savedFileName!!),
                        style = MaterialTheme.typography.bodySmall,
                        color = kc.success,
                    )
                }
                if (statusError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = statusError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.error,
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Secondary Actions: Share & Tune Lyrics/Key
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            try {
                                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", outFile)
                                val i = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                ctx.startActivity(Intent.createChooser(i, shareChooserTitle))
                            } catch (e: Exception) {
                                statusError = ctx.getString(R.string.result_share_failed, e.message ?: "")
                            }
                        },
                        enabled = outExists,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.result_btn_share), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    FilledTonalButton(
                        onClick = { go(Scr.Tune(jobId)) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.result_btn_tune), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Re-render utility row
                KtvCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = cs.surfaceContainerLow,
                    onClick = { triggerRerender() },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.result_btn_rerender),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.result_btn_rerender_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showAiSheet) {
        AiFineTuneSheet(
            ctx = ctx,
            jobId = jobId,
            onDismiss = { showAiSheet = false },
            onShowMessage = onShowMessage,
            go = go,
        )
    }

    if (showUndoConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.accept_undo_confirm_title),
            body = stringResource(R.string.accept_undo_confirm_body),
            confirmText = stringResource(R.string.accept_undo_confirm_cta),
            onConfirm = {
                showUndoConfirm = false
                if (JobRepository.isOrchestratorRunning(ctx)) {
                    onShowMessage(activeGuardMsg)
                    return@ConfirmDialog
                }
                scope.launch {
                    val restored = withContext(Dispatchers.IO) {
                        AiPatchEngine.restoreLastBackup(ctx, jobId)
                    }
                    if (restored) {
                        ActiveJobTracker.markStarted(ctx, jobId)
                        val oi = Intent(ctx, JobOrchestrator::class.java)
                        oi.putExtra("job", jobId)
                        ctx.startForegroundService(oi)
                        go(Scr.Progress(jobId))
                    }
                }
            },
            onDismiss = { showUndoConfirm = false },
        )
    }
}

@Composable
private fun AnalysisStatCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = accent,
            maxLines = 1,
        )
    }
}
