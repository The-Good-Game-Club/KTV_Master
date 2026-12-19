package com.ktv.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ktv.app.JobOrchestrator
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.fmtSize
import com.ktv.app.queryDisplayName
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KaraokeCountdownDots
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.SectionHeader
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StageSpotlightCard
import com.ktv.app.ui.components.StatusPill
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.state.JobSummary
import com.ktv.app.ui.theme.LocalKtvColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HomeScreen(
    ctx: Context,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()
    val untitled = stringResource(R.string.common_untitled)
    val activeGuardMsg = stringResource(R.string.home_job_active_guard)

    var copying by remember { mutableStateOf(false) }
    var startingDemo by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var jobs by remember { mutableStateOf<List<JobSummary>>(emptyList()) }
    var orchRunning by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<JobSummary?>(null) }

    // Poll recent jobs + active worker state quietly while Home is visible
    LaunchedEffect(refresh) {
        while (true) {
            val loaded = withContext(Dispatchers.IO) {
                val list = JobRepository.listSummaries(ctx, untitled, limit = 6)
                val running = JobRepository.isOrchestratorRunning(ctx)
                list to running
            }
            jobs = loaded.first
            orchRunning = loaded.second
            delay(2500)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            copying = true
            scope.launch {
                val jobId = "j" + System.currentTimeMillis()
                val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
                jobDir.mkdirs()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { inp ->
                        File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                    }
                    queryDisplayName(ctx, uri)?.let { File(jobDir, "name.txt").writeText(it) }
                }
                copying = false
                go(Scr.NewJob(jobId))
            }
        }
    }

    // Banner candidate: currently running or most recent paused/interrupted job
    val activeBannerJob = jobs.firstOrNull { it.isInProgressOrPaused }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Brand Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_mic),
                            contentDescription = null,
                            tint = cs.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = cs.onBackground,
                            )
                            Spacer(Modifier.width(8.dp))
                            KaraokeCountdownDots(active = orchRunning)
                        }
                        Text(
                            text = stringResource(R.string.home_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Conditional Active / Resumable Job Banner
            if (activeBannerJob != null) {
                val isActiveNow = orchRunning && (
                    ActiveJobTracker.lastStartedJobId == null ||
                        ActiveJobTracker.lastStartedJobId == activeBannerJob.jobId
                    )
                val stageText = stringResource(
                    if (isActiveNow) JobRepository.activeOrStatusLabelRes(activeBannerJob.stage, true)
                    else JobRepository.checkpointLabelRes(activeBannerJob.stage)
                )
                KtvCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = if (isActiveNow) cs.primaryContainer.copy(alpha = 0.72f) else kc.warningContainer,
                    borderColor = if (isActiveNow) cs.primary.copy(alpha = 0.6f) else kc.warning.copy(alpha = 0.5f),
                    onClick = { go(Scr.Progress(activeBannerJob.jobId)) },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isActiveNow) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = cs.primary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_pause),
                                contentDescription = null,
                                tint = kc.warning,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    if (isActiveNow) R.string.home_banner_active_title
                                    else R.string.home_banner_paused_title
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isActiveNow) cs.primary else kc.warning,
                            )
                            Text(
                                text = stringResource(
                                    if (isActiveNow) R.string.home_banner_active_sub
                                    else R.string.home_banner_paused_sub,
                                    activeBannerJob.displayName,
                                    stageText,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                Spacer(Modifier.height(14.dp))
            }

            // Hero KTV Stage Import Card
            StageSpotlightCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_music_note),
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.home_hero_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.home_import_formats),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    StageGlowButton(
                        text = stringResource(if (copying) R.string.home_btn_importing else R.string.home_btn_import),
                        iconRes = R.drawable.ic_add,
                        enabled = !copying && !startingDemo,
                        onClick = { pick.launch(arrayOf("video/*", "audio/*")) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Secondary 10-Second Demo Card (prominent for new users & Play reviewers)
            KtvCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = cs.surfaceContainerLow,
                borderColor = cs.tertiary.copy(alpha = if (kc.isDark) 0.32f else 0.2f),
                onClick = {
                    if (startingDemo || copying) return@KtvCard
                    if (orchRunning) {
                        onShowMessage(activeGuardMsg)
                        return@KtvCard
                    }
                    startingDemo = true
                    scope.launch {
                        val jobId = "s" + System.currentTimeMillis()
                        val jobDir = File(File(ctx.filesDir, "jobs"), jobId)
                        withContext(Dispatchers.IO) {
                            jobDir.mkdirs()
                            ctx.assets.open("sample.mp4").use { inp ->
                                File(jobDir, "source.mp4").outputStream().use { out -> inp.copyTo(out) }
                            }
                            File(jobDir, "name.txt").writeText("Twinkle_Twinkle_Demo.mp4")
                            File(jobDir, "lyrics.txt").writeText("Twinkle twinkle little star\nHow I wonder what you are\n")
                            File(jobDir, "lrc.txt").writeText("[00:00.30]Twinkle twinkle little star\n[00:03.79]How I wonder what you are\n")
                            File(jobDir, "trans.txt").writeText("\n")
                            File(jobDir, "lang.txt").writeText("English")
                        }
                        ActiveJobTracker.markStarted(ctx, jobId)
                        val oi = Intent(ctx, JobOrchestrator::class.java)
                        oi.putExtra("job", jobId)
                        ctx.startForegroundService(oi)
                        startingDemo = false
                        go(Scr.Progress(jobId))
                    }
                },
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(cs.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (startingDemo) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = cs.tertiary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_play),
                                contentDescription = null,
                                tint = cs.tertiary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_demo_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.home_demo_subtitle),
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

            Spacer(Modifier.height(22.dp))

            // Recent Projects Section
            SectionHeader(
                title = stringResource(R.string.home_section_recent),
                trailing = if (jobs.isNotEmpty()) {
                    {
                        TextButton(onClick = { go(Scr.Library) }) {
                            Text(stringResource(R.string.home_see_all), color = cs.primary)
                        }
                    }
                } else null,
            )

            Spacer(Modifier.height(6.dp))

            if (jobs.isEmpty()) {
                KtvCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = cs.surfaceContainerLow,
                    contentPadding = PaddingValues(24.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_mic),
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.home_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.home_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    jobs.forEach { job ->
                        ProjectSummaryCard(
                            job = job,
                            isRunningNow = orchRunning && job.isInProgressOrPaused &&
                                (ActiveJobTracker.lastStartedJobId == null || ActiveJobTracker.lastStartedJobId == job.jobId),
                            onOpen = {
                                when {
                                    job.isDone -> go(Scr.Result(job.jobId))
                                    job.isDraft -> go(Scr.NewJob(job.jobId))
                                    else -> go(Scr.Progress(job.jobId))
                                }
                            },
                            onTune = if (job.isDone) {
                                { go(Scr.Tune(job.jobId)) }
                            } else null,
                            onDelete = if (job.isDone || job.isDraft || job.isFailed || !orchRunning) {
                                { deleteTarget = job }
                            } else null,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.delete_job_title, target.displayName),
            body = stringResource(R.string.delete_job_body),
            confirmText = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        JobRepository.jobDir(ctx, target.jobId).deleteRecursively()
                    }
                    refresh++
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
fun ProjectSummaryCard(
    job: JobSummary,
    isRunningNow: Boolean,
    onOpen: () -> Unit,
    onTune: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    val badgeTone = when {
        job.isDone -> BadgeTone.SUCCESS
        job.isFailed -> BadgeTone.ERROR
        job.isDraft -> BadgeTone.NEUTRAL
        isRunningNow -> BadgeTone.ACTIVE
        else -> BadgeTone.WARNING
    }
    val statusText = stringResource(JobRepository.activeOrStatusLabelRes(job.stage, isRunningNow))

    val metaParts = buildList {
        add(JobRepository.formatShortDate(job.lastModifiedMs))
        if (job.outBytes > 0) add(fmtSize(job.outBytes))
        job.analysis?.key?.takeIf { it.isNotEmpty() }?.let { add(it) }
        if (job.pitchShift != 0) add(if (job.pitchShift > 0) "+${job.pitchShift}st" else "${job.pitchShift}st")
    }

    KtvCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        contentPadding = PaddingValues(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (job.isAudioOnly) cs.secondaryContainer else cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (job.isAudioOnly) R.drawable.ic_music_note else R.drawable.ic_movie),
                    contentDescription = null,
                    tint = if (job.isAudioOnly) cs.secondary else cs.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = job.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(text = statusText, tone = badgeTone)
            if (onDelete != null || onTune != null) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more),
                            contentDescription = stringResource(R.string.common_more_options),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_open)) },
                            onClick = { menuExpanded = false; onOpen() },
                        )
                        if (onTune != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.result_btn_tune)) },
                                onClick = { menuExpanded = false; onTune() },
                            )
                        }
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.common_delete), color = cs.error) },
                                onClick = { menuExpanded = false; onDelete() },
                            )
                        }
                    }
                }
            }
        }
    }
}
