package com.ktv.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ktv.app.JobOrchestrator
import com.ktv.app.LrcHit
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.lrclibSearch
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KeyShiftStepper
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.SectionHeader
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StatusPill
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.theme.LocalKtvColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val LRC_TAG_REGEX = Regex("\\[\\d{1,2}:\\d{2}(\\.\\d+)?]")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewJobScreen(
    ctx: Context,
    jobId: String,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()

    var lyrics by remember { mutableStateOf("") }
    // Persist exact English strings ("Korean", "Chinese", "English") for pipeline lang.txt
    var lang by remember { mutableStateOf("Korean") }
    var key by remember { mutableIntStateOf(0) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    var fileReady by remember { mutableStateOf(false) }
    var fileName by remember { mutableStateOf("") }
    var durMs by remember { mutableStateOf(0L) }
    var videoW by remember { mutableIntStateOf(0) }
    var videoH by remember { mutableIntStateOf(0) }

    var q by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<LrcHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var lrcStatus by remember { mutableStateOf("") }
    var lrcIsError by remember { mutableStateOf(false) }

    val activeGuardMsg = stringResource(R.string.home_job_active_guard)
    val lrcNotFoundMsg = stringResource(R.string.newjob_lrc_not_found)
    val lrcErrMsg = stringResource(R.string.newjob_lrc_err)
    val untitled = stringResource(R.string.common_untitled)

    // Load file metadata (and any existing lyrics if editing a failed job)
    LaunchedEffect(jobId) {
        val jd = JobRepository.jobDir(ctx, jobId)
        val existingLyrics = withContext(Dispatchers.IO) {
            val lrcF = File(jd, "lrc.txt")
            val lyrF = File(jd, "lyrics.txt")
            val langF = File(jd, "lang.txt")
            val keyF = File(jd, "key.txt")
            val lyrText = when {
                lrcF.exists() -> runCatching { lrcF.readText() }.getOrDefault("")
                lyrF.exists() -> runCatching { lyrF.readText() }.getOrDefault("")
                else -> ""
            }
            val savedLang = runCatching { langF.takeIf { it.exists() }?.readText()?.trim() }.getOrNull()
            val savedKey = runCatching { keyF.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() }.getOrNull()
            Triple(lyrText, savedLang, savedKey)
        }
        if (lyrics.isEmpty() && existingLyrics.first.isNotBlank()) lyrics = existingLyrics.first
        existingLyrics.second?.takeIf { it in listOf("Korean", "Chinese", "English") }?.let { lang = it }
        existingLyrics.third?.let { key = it.coerceIn(-12, 12) }

        val src = File(jd, "source.mp4")
        var attempts = 0
        while ((!src.exists() || src.length() == 0L) && attempts++ < 200) {
            delay(100)
        }
        val meta = withContext(Dispatchers.IO) {
            val nm = runCatching { File(jd, "name.txt").takeIf { it.exists() }?.readText()?.trim() }
                .getOrNull().orEmpty()
            val (d, w, h) = JobRepository.readVideoDimensionsAndDuration(src)
            listOf(nm, d.toString(), w.toString(), h.toString(), (src.exists() && src.length() > 0L).toString())
        }
        fileName = meta[0]
        durMs = meta[1].toLongOrNull() ?: 0L
        videoW = meta[2].toIntOrNull() ?: 0
        videoH = meta[3].toIntOrNull() ?: 0
        fileReady = meta[4].toBoolean()
        if (q.isEmpty() && fileName.isNotBlank()) {
            q = fileName.substringBeforeLast('.')
        }
    }

    val txtPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) lyrics = text
            }
        }
    }

    fun handleBack() {
        if (lyrics.isNotBlank() || key != 0) {
            showDiscardDialog = true
        } else {
            go(Scr.Home)
        }
    }

    BackHandler { handleBack() }

    val isLrc = remember(lyrics) { LRC_TAG_REGEX.containsMatchIn(lyrics) }
    val nonBlankLines = remember(lyrics) { lyrics.lines().count { it.isNotBlank() } }
    val isOverSoftLimit = durMs > 600_000L && durMs <= 660_000L
    val isOverHardLimit = durMs > 660_000L
    val canStart = fileReady && lyrics.isNotBlank() && !isOverHardLimit

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.newjob_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = { handleBack() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_back),
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
        bottomBar = {
            Surface(
                color = cs.surface,
                border = BorderStroke(1.dp, cs.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StageGlowButton(
                            text = stringResource(R.string.newjob_btn_start),
                            iconRes = R.drawable.ic_mic,
                            enabled = canStart,
                            onClick = {
                                if (JobRepository.isOrchestratorRunning(ctx)) {
                                    onShowMessage(activeGuardMsg)
                                    return@StageGlowButton
                                }
                                val jobDir = JobRepository.jobDir(ctx, jobId)
                                val hasLrc = LRC_TAG_REGEX.containsMatchIn(lyrics)
                                if (hasLrc) {
                                    File(jobDir, "lrc.txt").writeText(lyrics)
                                    val lines = lyrics.split("\n")
                                    val main = lines.joinToString("\n") { it.substringAfter("]", it).substringBefore("||").trim() }
                                    val trans = lines.joinToString("\n") { it.substringAfter("||", "").trim() }
                                    File(jobDir, "lyrics.txt").writeText(main)
                                    File(jobDir, "trans.txt").writeText(trans)
                                } else {
                                    val lines = lyrics.split("\n")
                                    val main = lines.joinToString("\n") { it.substringBefore("||").trim() }
                                    val trans = lines.joinToString("\n") { it.substringAfter("||", "").trim() }
                                    File(jobDir, "lyrics.txt").writeText(main)
                                    File(jobDir, "trans.txt").writeText(trans)
                                    File(jobDir, "lrc.txt").delete()
                                }
                                File(jobDir, "lang.txt").writeText(lang)
                                File(jobDir, "key.txt").writeText(key.toString())
                                ActiveJobTracker.markStarted(ctx, jobId)
                                val oi = Intent(ctx, JobOrchestrator::class.java)
                                oi.putExtra("job", jobId)
                                ctx.startForegroundService(oi)
                                go(Scr.Progress(jobId))
                            },
                        )
                        if (!canStart && fileReady && !isOverHardLimit) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.newjob_start_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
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
                // Media Metadata Header Card
                KtvCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = cs.surfaceContainer,
                ) {
                    if (!fileReady) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.newjob_preparing_file),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    } else {
                        val isAudioOnly = videoW <= 0 || videoH <= 0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isAudioOnly) cs.secondaryContainer else cs.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(if (isAudioOnly) R.drawable.ic_music_note else R.drawable.ic_movie),
                                    contentDescription = null,
                                    tint = if (isAudioOnly) cs.secondary else cs.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = fileName.ifBlank { untitled },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                val detail = buildList {
                                    if (durMs > 0) add(JobRepository.formatDurationMmSs(durMs))
                                    if (videoW > 0 && videoH > 0) add("${videoW}×${videoH}")
                                }.joinToString(" • ")
                                if (detail.isNotEmpty()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                if (isAudioOnly) {
                                    Spacer(Modifier.height(4.dp))
                                    StatusPill(
                                        text = stringResource(R.string.newjob_audio_only_badge),
                                        tone = BadgeTone.ACTIVE,
                                    )
                                }
                            }
                        }
                    }
                }

                // Duration warning / hard limit banner
                if (isOverHardLimit || isOverSoftLimit) {
                    Spacer(Modifier.height(10.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (isOverHardLimit) cs.errorContainer else kc.warningContainer,
                        borderColor = if (isOverHardLimit) cs.error.copy(alpha = 0.6f) else kc.warning.copy(alpha = 0.6f),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                painter = painterResource(R.drawable.ic_warning),
                                contentDescription = null,
                                tint = if (isOverHardLimit) cs.error else kc.warning,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isOverHardLimit) {
                                        stringResource(R.string.newjob_err_too_long_title)
                                    } else {
                                        stringResource(R.string.newjob_warn_long_title, JobRepository.formatDurationMmSs(durMs))
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isOverHardLimit) cs.onErrorContainer else kc.warning,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(
                                        if (isOverHardLimit) R.string.newjob_err_too_long_body
                                        else R.string.newjob_warn_long_body
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOverHardLimit) cs.onErrorContainer else cs.onSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // LRCLIB Search Card
                SectionHeader(title = stringResource(R.string.newjob_btn_search_lrc_toggle))
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        label = { Text(stringResource(R.string.newjob_lrc_query_label)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                    )
                    FilledTonalButton(
                        enabled = q.isNotBlank() && !searching,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 52.dp),
                        onClick = {
                            searching = true
                            lrcStatus = ""
                            lrcIsError = false
                            hits = emptyList()
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { runCatching { lrclibSearch(q) } }
                                searching = false
                                r.onSuccess { list ->
                                    hits = list
                                    lrcIsError = false
                                    lrcStatus = if (list.isEmpty()) {
                                        lrcNotFoundMsg
                                    } else {
                                        ctx.getString(R.string.newjob_lrc_found, list.size)
                                    }
                                }.onFailure {
                                    lrcIsError = true
                                    lrcStatus = lrcErrMsg
                                }
                            }
                        },
                    ) {
                        if (searching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.newjob_btn_search_lrc))
                        }
                    }
                }

                if (lrcStatus.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = lrcStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lrcIsError) cs.error else cs.onSurfaceVariant,
                    )
                }

                if (hits.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.surfaceContainerLow,
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        Column {
                            hits.forEachIndexed { idx, h ->
                                if (idx > 0) HorizontalDivider(color = cs.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            lyrics = h.synced
                                            hits = emptyList()
                                            lrcIsError = false
                                            lrcStatus = ctx.getString(R.string.newjob_lrc_applied, h.track, h.artist)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = h.track,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = h.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    val durStr = "${h.dur / 60}:${(h.dur % 60).toString().padStart(2, '0')}"
                                    StatusPill(text = "$durStr • LRC", tone = BadgeTone.ACTIVE)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Lyrics Editor Section
                SectionHeader(
                    title = stringResource(R.string.newjob_lyrics_label),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (nonBlankLines > 0) {
                                StatusPill(
                                    text = stringResource(R.string.newjob_lines_count, nonBlankLines),
                                    tone = BadgeTone.NEUTRAL,
                                )
                            }
                            OutlinedButton(
                                onClick = { txtPick.launch(arrayOf("text/plain")) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 36.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.newjob_btn_import_txt),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    },
                )
                Spacer(Modifier.height(6.dp))
                if (lyrics.isNotBlank()) {
                    StatusPill(
                        text = stringResource(
                            if (isLrc) R.string.newjob_lrc_detected else R.string.newjob_plain_detected
                        ),
                        tone = if (isLrc) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    placeholder = { Text(stringResource(R.string.newjob_lyrics_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 190.dp, max = 280.dp),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.newjob_lyrics_bilingual_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                Spacer(Modifier.height(18.dp))

                // Vocal Language Selector (localized display, invariant English persisted key)
                SectionHeader(title = stringResource(R.string.newjob_lang_section))
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.newjob_lang_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                val langOptions = listOf(
                    "Korean" to stringResource(R.string.lang_korean),
                    "Chinese" to stringResource(R.string.lang_chinese),
                    "English" to stringResource(R.string.lang_english),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    langOptions.forEach { (valueKey, displayLabel) ->
                        FilterChip(
                            selected = lang == valueKey,
                            onClick = { lang = valueKey },
                            label = { Text(displayLabel) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primaryContainer,
                                selectedLabelColor = cs.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Key Shift Stepper
                SectionHeader(title = stringResource(R.string.newjob_key_label))
                Spacer(Modifier.height(8.dp))
                KeyShiftStepper(key = key, onChange = { key = it })

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDiscardDialog) {
        ConfirmDialog(
            title = stringResource(R.string.newjob_discard_title),
            body = stringResource(R.string.newjob_discard_body),
            confirmText = stringResource(R.string.newjob_discard_confirm),
            dismissText = stringResource(R.string.newjob_discard_keep),
            destructive = true,
            onConfirm = {
                showDiscardDialog = false
                // Only delete if it's still an unstarted draft
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val jd = JobRepository.jobDir(ctx, jobId)
                        if (!File(jd, "state.json").exists()) jd.deleteRecursively()
                    }
                    go(Scr.Home)
                }
            },
            onDismiss = { showDiscardDialog = false },
        )
    }
}
