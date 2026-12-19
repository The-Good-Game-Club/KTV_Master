package com.ktv.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ktv.app.JobOrchestrator
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.KaraokeCountdownDots
import com.ktv.app.ui.components.KaraokeSweepProgressBar
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.SectionHeader
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StageSpotlightCard
import com.ktv.app.ui.components.StatusPill
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.AppPrefs
import com.ktv.app.ui.state.EtaMode
import com.ktv.app.ui.state.FailureKind
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.state.ProgressSnapshot
import com.ktv.app.ui.state.StepStatus
import com.ktv.app.ui.theme.LocalKtvColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    ctx: Context,
    jobId: String,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()
    val untitled = stringResource(R.string.common_untitled)
    val stillRunningToast = stringResource(R.string.progress_still_running_toast)

    var snapshot by remember(jobId) { mutableStateOf<ProgressSnapshot?>(null) }
    var songTitle by remember(jobId) { mutableStateOf("") }
    var songMeta by remember(jobId) { mutableStateOf("") }
    var elapsedSec by remember(jobId) { mutableLongStateOf(0L) }
    var keepScreenOn by remember { mutableStateOf(AppPrefs.isKeepScreenOn(ctx)) }
    var showCancelDialog by remember { mutableStateOf(false) }
    var showTechDetails by remember { mutableStateOf(false) }
    var pollNonce by remember(jobId) { mutableStateOf(0) }

    // Keep screen awake while ProgressScreen is visible & switch is enabled
    val view = LocalView.current
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }

    // Load song display title once
    LaunchedEffect(jobId) {
        val (title, meta) = withContext(Dispatchers.IO) {
            val dir = JobRepository.jobDir(ctx, jobId)
            val nm = JobRepository.readDisplayName(dir, untitled)
            val pitch = JobRepository.readPitch(dir)
            val lang = JobRepository.readLang(dir)
            val parts = buildList {
                if (lang.isNotEmpty()) add(lang)
                if (pitch != 0) add("Key ${if (pitch > 0) "+$pitch" else "$pitch"}")
            }
            nm to parts.joinToString(" • ")
        }
        songTitle = title
        songMeta = meta
    }

    // Poll truthful pipeline status every 1s
    LaunchedEffect(jobId, pollNonce) {
        while (true) {
            val snap = withContext(Dispatchers.IO) { JobRepository.inspectProgress(ctx, jobId) }
            snapshot = snap
            if (snap.isRunning) {
                elapsedSec = ((System.currentTimeMillis() - snap.startedAtMs) / 1000L).coerceAtLeast(0L)
            }
            if (snap.checkpointStage == "RENDERED") {
                ActiveJobTracker.markStopped(jobId)
                go(Scr.Result(jobId))
                break
            }
            if (snap.checkpointStage.startsWith("FAILED")) {
                ActiveJobTracker.markStopped(jobId)
                break
            }
            delay(1000)
        }
    }

    fun minimizeToHome() {
        if (snapshot?.isRunning == true) {
            onShowMessage(stillRunningToast)
        }
        go(Scr.Home)
    }

    fun resumeOrRetry() {
        ActiveJobTracker.markStarted(ctx, jobId)
        val oi = Intent(ctx, JobOrchestrator::class.java)
        oi.putExtra("job", jobId)
        ctx.startForegroundService(oi)
        pollNonce++
    }

    BackHandler { minimizeToHome() }

    val snap = snapshot
    val isFailed = snap?.failureKind != null
    val isInterrupted = snap?.isInterrupted == true
    val isThermalPaused = snap?.isThermalPaused == true
    val isRunning = snap?.isRunning == true

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.progress_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = { minimizeToHome() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_back),
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                actions = {
                    if (isRunning) {
                        IconButton(onClick = { showCancelDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.progress_btn_stop),
                                tint = cs.onSurfaceVariant,
                            )
                        }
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
                // Song title header
                Text(
                    text = songTitle.ifBlank { untitled },
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (songMeta.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = songMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Main status hero card (Running / Interrupted / Error)
                when {
                    isFailed && snap != null -> {
                        ErrorHeroCard(
                            failureKind = snap.failureKind!!,
                            onRetry = { resumeOrRetry() },
                            onOpenSettings = { go(Scr.Settings) },
                            onEditLyrics = { go(Scr.NewJob(jobId)) },
                        )
                    }
                    isInterrupted && snap != null -> {
                        InterruptedHeroCard(
                            lastCheckpoint = stringResource(JobRepository.checkpointLabelRes(snap.checkpointStage)),
                            onResume = { resumeOrRetry() },
                            onDelete = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        JobRepository.jobDir(ctx, jobId).deleteRecursively()
                                    }
                                    go(Scr.Home)
                                }
                            },
                        )
                    }
                    else -> {
                        val activeTitle = if (snap != null) {
                            stringResource(snap.activeStepTitleRes)
                        } else {
                            stringResource(R.string.stage_preparing)
                        }
                        val etaText = when (snap?.etaMode ?: EtaMode.FULL) {
                            EtaMode.FAST_RENDER -> stringResource(R.string.progress_eta_fast)
                            EtaMode.REALIGN -> stringResource(R.string.progress_eta_realign)
                            EtaMode.FULL -> stringResource(R.string.progress_eta_full)
                        }
                        StageSpotlightCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(20.dp),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.progress_elapsed_label),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                        Text(
                                            text = JobRepository.formatDurationMmSs(elapsedSec * 1000L),
                                            style = MaterialTheme.typography.headlineLarge.copy(
                                                fontFeatureSettings = "tnum",
                                                fontSize = 32.sp,
                                            ),
                                            color = cs.onSurface,
                                        )
                                    }
                                    KaraokeCountdownDots(active = isRunning && !isThermalPaused)
                                }

                                Spacer(Modifier.height(12.dp))

                                Text(
                                    text = activeTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isThermalPaused) kc.warning else cs.primary,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )

                                if (snap?.isModelUnpacking == true) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.stage_model_unpack_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.secondary,
                                    )
                                } else if (snap?.activeAlignBlock != null && snap.stepStatuses.getOrNull(3) == StepStatus.ACTIVE) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.stage_align_block_hint, snap.activeAlignBlock),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.secondary,
                                    )
                                }

                                Spacer(Modifier.height(14.dp))

                                KaraokeSweepProgressBar(
                                    progress = snap?.progressFraction ?: 0.06f,
                                    indeterminate = isRunning && !isThermalPaused,
                                    paused = isThermalPaused,
                                )

                                Spacer(Modifier.height(10.dp))

                                Text(
                                    text = etaText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Thermal Pause Banner
                if (isThermalPaused) {
                    Spacer(Modifier.height(12.dp))
                    KtvCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        containerColor = kc.warningContainer,
                        borderColor = kc.warning.copy(alpha = 0.6f),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                painter = painterResource(R.drawable.ic_warning),
                                contentDescription = null,
                                tint = kc.warning,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.progress_thermal_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kc.warning,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.progress_thermal_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // 5-Step Truthful Stage Timeline
                SectionHeader(title = stringResource(R.string.progress_timeline_title))
                Spacer(Modifier.height(8.dp))
                val statuses = snap?.stepStatuses ?: listOf(
                    StepStatus.ACTIVE, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING, StepStatus.PENDING
                )
                val stepLabels = listOf(
                    stringResource(R.string.stage_preparing),
                    stringResource(R.string.stage_extracting),
                    stringResource(R.string.stage_separating),
                    stringResource(R.string.stage_aligning),
                    stringResource(R.string.stage_rendering),
                )
                KtvCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = cs.surfaceContainer,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        stepLabels.forEachIndexed { idx, label ->
                            val st = statuses.getOrElse(idx) { StepStatus.PENDING }
                            val subBadge = when {
                                st == StepStatus.CACHED -> stringResource(R.string.stage_cached)
                                idx == 2 && st == StepStatus.ACTIVE -> stringResource(R.string.stage_longest_hint)
                                else -> null
                            }
                            TimelineStepRow(
                                label = label,
                                status = st,
                                badge = subBadge,
                            )
                        }
                    }
                }

                if (!isFailed && !isInterrupted) {
                    Spacer(Modifier.height(14.dp))

                    // Calm Background Guidance Card
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.surfaceContainerLow,
                        borderColor = cs.secondary.copy(alpha = if (kc.isDark) 0.3f else 0.2f),
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.progress_bg_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.secondary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.progress_bg_guidance),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Keep Screen Awake Toggle
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.surfaceContainer,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.progress_keep_screen_on),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.progress_keep_screen_on_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = keepScreenOn,
                                onCheckedChange = {
                                    keepScreenOn = it
                                    AppPrefs.setKeepScreenOn(ctx, it)
                                },
                            )
                        }
                    }
                }

                // Expandable Technical Details (especially helpful on errors)
                if (snap != null && (isFailed || snap.logTail.isNotBlank())) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "${if (showTechDetails) "▾" else "▸"} ${stringResource(R.string.progress_tech_details)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier
                            .clickable { showTechDetails = !showTechDetails }
                            .padding(vertical = 6.dp),
                    )
                    AnimatedVisibility(visible = showTechDetails) {
                        KtvCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = cs.surfaceContainerLow,
                            contentPadding = PaddingValues(12.dp),
                        ) {
                            Text(
                                text = "checkpoint=${snap.checkpointStage}  running=${snap.isRunning}\n${snap.logTail.ifBlank { "(no log yet)" }}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Bottom Action Buttons
                FilledTonalButton(
                    onClick = { minimizeToHome() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isRunning) R.string.progress_btn_bg else R.string.common_back
                        )
                    )
                }

                if (isRunning) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showCancelDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cs.error.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.progress_btn_stop))
                    }
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text(stringResource(R.string.progress_cancel_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    stringResource(R.string.progress_cancel_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(onClick = { showCancelDialog = false }) {
                    Text(stringResource(R.string.progress_cancel_keep_running))
                }
            },
            dismissButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        onClick = {
                            showCancelDialog = false
                            ActiveJobTracker.markStopped(jobId)
                            ctx.stopService(Intent(ctx, JobOrchestrator::class.java))
                            go(Scr.Home)
                        }
                    ) {
                        Text(stringResource(R.string.progress_cancel_stop_save))
                    }
                    TextButton(
                        onClick = {
                            showCancelDialog = false
                            ActiveJobTracker.markStopped(jobId)
                            ctx.stopService(Intent(ctx, JobOrchestrator::class.java))
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    JobRepository.jobDir(ctx, jobId).deleteRecursively()
                                }
                                go(Scr.Home)
                            }
                        }
                    ) {
                        Text(stringResource(R.string.progress_cancel_stop_delete), color = cs.error)
                    }
                }
            },
        )
    }
}

@Composable
private fun TimelineStepRow(
    label: String,
    status: StepStatus,
    badge: String?,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val inf = rememberInfiniteTransition(label = "pulse")
    val pulse by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0.38f,
        animationSpec = infiniteRepeatable(tween(1100, easing = EaseInOut), RepeatMode.Reverse),
        label = "pulseAlpha",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (status) {
                StepStatus.DONE, StepStatus.CACHED -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (status == StepStatus.CACHED) cs.surfaceContainerHigh else kc.successContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = if (status == StepStatus.CACHED) cs.onSurfaceVariant else kc.success,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                StepStatus.ACTIVE -> {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .alpha(pulse)
                            .clip(CircleShape)
                            .background(cs.primary.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(cs.primary)
                        )
                    }
                }
                StepStatus.PAUSED -> {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(kc.warningContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pause),
                            contentDescription = null,
                            tint = kc.warning,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                StepStatus.FAILED -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(cs.errorContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                StepStatus.PENDING -> {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(cs.outline),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (status == StepStatus.ACTIVE) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = when (status) {
                StepStatus.ACTIVE -> cs.onSurface
                StepStatus.FAILED -> cs.error
                StepStatus.PAUSED -> kc.warning
                StepStatus.DONE -> cs.onSurface
                StepStatus.CACHED, StepStatus.PENDING -> cs.onSurfaceVariant
            },
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            StatusPill(
                text = badge,
                tone = if (status == StepStatus.ACTIVE) BadgeTone.ACTIVE else BadgeTone.NEUTRAL,
            )
        }
    }
}

@Composable
private fun InterruptedHeroCard(
    lastCheckpoint: String,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    KtvCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = kc.warningContainer,
        borderColor = kc.warning.copy(alpha = 0.6f),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_pause),
                    contentDescription = null,
                    tint = kc.warning,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.progress_interrupted_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = kc.warning,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.progress_interrupted_body, lastCheckpoint),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(14.dp))
            StageGlowButton(
                text = stringResource(R.string.progress_btn_resume),
                iconRes = R.drawable.ic_play,
                onClick = onResume,
            )
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = onDelete,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.common_delete), color = cs.error)
            }
        }
    }
}

@Composable
private fun ErrorHeroCard(
    failureKind: FailureKind,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditLyrics: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val (titleRes, bodyRes) = when (failureKind) {
        FailureKind.NOMODELS_LOW_SPACE -> R.string.err_nomodels_space_title to R.string.err_nomodels_space_body
        FailureKind.NOMODELS_MISSING -> R.string.err_nomodels_missing_title to R.string.err_nomodels_missing_body
        FailureKind.TOO_LONG -> R.string.err_too_long_title to R.string.err_too_long_body
        FailureKind.ALIGN_FAILED -> R.string.err_align_title to R.string.err_align_body
        FailureKind.RENDER_FAILED -> R.string.err_render_title to R.string.err_render_body
        FailureKind.GENERIC -> R.string.err_generic_title to R.string.err_generic_body
    }
    KtvCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.errorContainer,
        borderColor = cs.error.copy(alpha = 0.6f),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = cs.error,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onErrorContainer,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onErrorContainer,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (failureKind != FailureKind.TOO_LONG) {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                    ) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
                if (failureKind == FailureKind.NOMODELS_LOW_SPACE || failureKind == FailureKind.RENDER_FAILED) {
                    OutlinedButton(onClick = onOpenSettings, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.err_open_settings))
                    }
                }
                if (failureKind == FailureKind.ALIGN_FAILED) {
                    OutlinedButton(onClick = onEditLyrics, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.err_edit_lyrics))
                    }
                }
            }
        }
    }
}
