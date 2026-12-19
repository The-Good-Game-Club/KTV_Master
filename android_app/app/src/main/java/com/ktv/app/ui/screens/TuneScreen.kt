package com.ktv.app.ui.screens

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ktv.app.JobOrchestrator
import com.ktv.app.LRow
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.WRow
import com.ktv.app.adjustVb
import com.ktv.app.loadVadBlocks
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KeyShiftStepper
import com.ktv.app.ui.components.KtvCard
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuneScreen(
    ctx: Context,
    jobId: String,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val activeGuardMsg = stringResource(R.string.home_job_active_guard)

    val jobDir = remember(jobId) { JobRepository.jobDir(ctx, jobId) }
    val words = remember { mutableStateListOf<WRow>() }
    val lines = remember { mutableStateListOf<LRow>() }
    var sel by remember { mutableIntStateOf(0) }
    var ripple by remember { mutableStateOf(false) }
    var posMs by remember { mutableIntStateOf(0) }
    var durMs by remember { mutableIntStateOf(0) }
    var audioReady by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var ver by remember { mutableIntStateOf(0) }
    var key by remember { mutableIntStateOf(0) }
    var initialKey by remember { mutableIntStateOf(0) }
    var vb by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
    var vadExpanded by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showRealignConfirm by remember { mutableStateOf(false) }

    val mp = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            try { if (mp.isPlaying) mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(jobId) {
        val loaded = withContext(Dispatchers.IO) {
            val wl = ArrayList<WRow>()
            val f = File(jobDir, "align_out.tsv")
            if (f.exists()) f.readLines().forEach { ln ->
                val p = ln.split("\t")
                if (p.size >= 4) wl.add(WRow(p[2].toInt(), p[3].toInt(), p.getOrElse(1) { "" }))
            }
            val ll = ArrayList<LRow>()
            val lf = File(jobDir, "lines.tsv")
            if (lf.exists()) lf.readLines().forEach { ln ->
                val p = ln.split("\t")
                if (p.size >= 6) ll.add(LRow(p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5]))
            }
            val savedKey = runCatching {
                File(jobDir, "key.txt").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
            }.getOrDefault(0)
            val vadList = loadVadBlocks(File(jobDir, "vad_blocks.txt"))
            listOf(wl, ll, savedKey, vadList)
        }
        @Suppress("UNCHECKED_CAST")
        val wl = loaded[0] as List<WRow>
        @Suppress("UNCHECKED_CAST")
        val ll = loaded[1] as List<LRow>
        val savedKey = loaded[2] as Int
        @Suppress("UNCHECKED_CAST")
        val vadList = loaded[3] as List<Pair<Int, Int>>

        words.clear(); words.addAll(wl)
        lines.clear(); lines.addAll(ll)
        key = savedKey.coerceIn(-12, 12)
        initialKey = key
        vb = vadList

        try {
            val mix = File(jobDir, "work/mix44.wav")
            if (mix.exists()) {
                mp.setDataSource(mix.absolutePath)
                mp.prepare()
                durMs = mp.duration
                audioReady = true
                mp.setOnCompletionListener { playing = false }
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(playing) {
        while (playing) {
            posMs = try { mp.currentPosition } catch (_: Exception) { 0 }
            delay(100)
        }
    }

    fun applyDelta(delta: Int) {
        if (lines.isEmpty()) return
        val idx = sel.coerceIn(0, lines.lastIndex)
        val i1 = if (ripple) lines.size - 1 else idx
        for (li in idx..i1) {
            if (li >= lines.size) break
            val L = lines[li]
            for (wi in L.w0 until L.w1) {
                if (wi >= words.size) break
                words[wi].s += delta; words[wi].e += delta
                if (words[wi].s < 0) words[wi].s = 0
                if (words[wi].e < words[wi].s) words[wi].e = words[wi].s
            }
            L.s += delta; L.e += delta
            if (L.s < 0) L.s = 0
            if (L.e < L.s) L.e = L.s
            if (li > 0) {
                val P = lines[li - 1]
                val lw = P.w1 - 1
                if (lw >= 0 && lw < words.size && words[lw].e > L.s) words[lw].e = L.s
            }
        }
        ver++
    }

    fun saveAndRerender() {
        if (JobRepository.isOrchestratorRunning(ctx)) {
            onShowMessage(activeGuardMsg)
            return
        }
        try { if (mp.isPlaying) { mp.pause(); playing = false } } catch (_: Exception) {}
        val sb = StringBuilder()
        words.forEachIndexed { i, w ->
            sb.append(i).append('\t').append(w.text).append('\t').append(w.s).append('\t').append(w.e).append('\n')
        }
        File(jobDir, "align_out.tsv").writeText(sb.toString())
        val lb = StringBuilder()
        lines.forEachIndexed { i, L ->
            lb.append(i).append('\t').append(L.w0).append('\t').append(L.w1).append('\t')
                .append(L.s).append('\t').append(L.e).append('\t').append(L.text).append('\n')
        }
        File(jobDir, "lines.tsv").writeText(lb.toString())
        File(jobDir, "key.txt").writeText(key.toString())
        ActiveJobTracker.markStarted(ctx, jobId)
        val oi = Intent(ctx, JobOrchestrator::class.java)
        oi.putExtra("job", jobId)
        ctx.startForegroundService(oi)
        go(Scr.Progress(jobId))
    }

    fun applyVadAndRealign() {
        if (JobRepository.isOrchestratorRunning(ctx)) {
            onShowMessage(activeGuardMsg)
            return
        }
        try { if (mp.isPlaying) { mp.pause(); playing = false } } catch (_: Exception) {}
        File(jobDir, "vad_blocks.txt").writeText(vb.joinToString("") { "${it.first} ${it.second}\n" })
        File(jobDir, "realign.txt").writeText("1")
        ActiveJobTracker.markStarted(ctx, jobId)
        val oi = Intent(ctx, JobOrchestrator::class.java)
        oi.putExtra("job", jobId)
        ctx.startForegroundService(oi)
        go(Scr.Progress(jobId))
    }

    val hasUnsaved = ver > 0 || key != initialKey
    fun handleBack() {
        if (hasUnsaved) showUnsavedDialog = true else go(Scr.Result(jobId))
    }
    BackHandler { handleBack() }

    // Trigger recomposition on ver changes for flagged calculation
    val flaggedIndices = remember(ver, lines.size) {
        lines.mapIndexedNotNull { idx, L ->
            val dur = L.e - L.s
            val cps = if (dur > 0) L.text.length * 1000.0 / dur else 999.0
            if (dur < 400 || cps > 10.0) idx else null
        }
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tune_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = { handleBack() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_back),
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                actions = {
                    if (flaggedIndices.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.errorContainer,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val next = flaggedIndices.firstOrNull { it > sel } ?: flaggedIndices.first()
                                    sel = next
                                    scope.launch { listState.animateScrollToItem(next) }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_warning),
                                    contentDescription = null,
                                    tint = cs.error,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.tune_warnings_pill, flaggedIndices.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onErrorContainer,
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
        bottomBar = {
            // Sticky Bottom Studio Control Deck
            Surface(
                color = cs.surface,
                border = BorderStroke(1.dp, cs.outlineVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Primary Tap-as-Sung Button (big ergonomic target)
                        Button(
                            onClick = {
                                if (lines.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val idx = sel.coerceIn(0, lines.lastIndex)
                                    applyDelta((posMs - 150) - lines[idx].s)
                                }
                            },
                            enabled = lines.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.secondary,
                                contentColor = cs.onSecondary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_mic),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tune_btn_tap_sync, sel + 1),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        // Fine nudge row: -0.2s | +0.2s | Ripple
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (lines.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        applyDelta(-200)
                                    }
                                },
                                enabled = lines.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp),
                            ) {
                                Text(stringResource(R.string.tune_nudge_minus))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (lines.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        applyDelta(200)
                                    }
                                },
                                enabled = lines.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp),
                            ) {
                                Text(stringResource(R.string.tune_nudge_plus))
                            }
                            FilterChip(
                                selected = ripple,
                                onClick = { ripple = !ripple },
                                label = { Text(stringResource(R.string.tune_ripple)) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = cs.tertiaryContainer,
                                    selectedLabelColor = cs.onTertiaryContainer,
                                ),
                                modifier = Modifier.heightIn(min = 42.dp),
                            )
                        }

                        // Compact Key shift row
                        KeyShiftStepper(
                            key = key,
                            onChange = { key = it },
                            compact = true,
                        )

                        // Save & Re-render CTA
                        StageGlowButton(
                            text = stringResource(R.string.tune_btn_save_render),
                            iconRes = R.drawable.ic_check,
                            enabled = lines.isNotEmpty(),
                            onClick = { saveAndRerender() },
                        )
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
                    .fillMaxSize(),
            ) {
                // Sticky Audio Scrubber Bar
                Surface(
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (audioReady) cs.primary else cs.surfaceContainerHigh)
                                    .clickable(enabled = audioReady) {
                                        try {
                                            if (mp.isPlaying) {
                                                mp.pause(); playing = false
                                            } else {
                                                mp.start(); playing = true
                                            }
                                        } catch (_: Exception) {}
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                                    contentDescription = stringResource(if (playing) R.string.tune_pause else R.string.tune_play),
                                    tint = if (audioReady) cs.onPrimary else cs.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = JobRepository.formatTimecodeDeci(posMs),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = cs.primary,
                                    )
                                    Text(
                                        text = JobRepository.formatTimecodeDeci(durMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                Slider(
                                    value = if (durMs > 0) posMs.toFloat().coerceIn(0f, durMs.toFloat()) else 0f,
                                    onValueChange = { v ->
                                        posMs = v.toInt()
                                        try { if (audioReady) mp.seekTo(posMs) } catch (_: Exception) {}
                                    },
                                    valueRange = 0f..(durMs.coerceAtLeast(1).toFloat()),
                                    enabled = audioReady,
                                    colors = SliderDefaults.colors(
                                        thumbColor = cs.primary,
                                        activeTrackColor = cs.primary,
                                        inactiveTrackColor = cs.surfaceContainerHigh,
                                    ),
                                    modifier = Modifier.height(28.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalButton(
                                onClick = {
                                    if (audioReady && lines.isNotEmpty()) {
                                        val idx = sel.coerceIn(0, lines.lastIndex)
                                        val target = (lines[idx].s - 800).coerceAtLeast(0)
                                        try {
                                            mp.seekTo(target)
                                            posMs = target
                                            if (!mp.isPlaying) {
                                                mp.start(); playing = true
                                            }
                                        } catch (_: Exception) {}
                                    }
                                },
                                enabled = audioReady && lines.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.tune_seek_line),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                // Scrollable Lyric Lines + Optional VAD Cut Points Accordion
                if (lines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.tune_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    // Read ver so Compose tracks in-place LRow mutations
                    val currentVer = ver
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(lines, key = { idx, _ -> "line_${idx}_$currentVer" }) { idx, L ->
                            val dur = L.e - L.s
                            val cps = if (dur > 0) L.text.length * 1000.0 / dur else 999.0
                            val flagged = dur < 400 || cps > 10.0
                            val isSelected = idx == sel
                            val isCurrentlyPlaying = playing && posMs in L.s..L.e

                            val bgColor = when {
                                isSelected -> cs.primaryContainer.copy(alpha = if (kc.isDark) 0.55f else 0.7f)
                                flagged -> cs.errorContainer.copy(alpha = 0.55f)
                                else -> cs.surfaceContainer
                            }
                            val borderColor = when {
                                isSelected -> cs.primary
                                isCurrentlyPlaying -> cs.secondary
                                flagged -> cs.error.copy(alpha = 0.6f)
                                else -> cs.outlineVariant
                            }

                            KtvCard(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = bgColor,
                                borderColor = borderColor,
                                cornerRadius = 12.dp,
                                onClick = { sel = idx },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${(idx + 1).toString().padStart(2, '0')}  ${JobRepository.formatTimecodeDeci(L.s)} – ${JobRepository.formatTimecodeDeci(L.e)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (isSelected) cs.primary else cs.onSurfaceVariant,
                                        )
                                        if (flagged) {
                                            StatusPill(
                                                text = stringResource(R.string.tune_flag_short),
                                                tone = BadgeTone.ERROR,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = L.text,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (isSelected || isCurrentlyPlaying) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (isSelected) kc.sweepSung else cs.onSurface,
                                    )
                                }
                            }
                        }

                        // Optional Collapsible VAD Cut Points Card
                        if (vb.size >= 2) {
                            item(key = "vad_accordion") {
                                Spacer(Modifier.height(8.dp))
                                KtvCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = cs.surfaceContainerLow,
                                    contentPadding = PaddingValues(14.dp),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { vadExpanded = !vadExpanded },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = "${if (vadExpanded) "▾" else "▸"} ${stringResource(R.string.tune_vad_title)} (${vb.size - 1})",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = cs.onSurface,
                                                )
                                                Text(
                                                    text = stringResource(R.string.tune_vad_desc),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = cs.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        AnimatedVisibility(visible = vadExpanded) {
                                            Column(
                                                modifier = Modifier.padding(top = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                HorizontalDivider(color = cs.outlineVariant)
                                                for (i in 0 until vb.size - 1) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.tune_vad_cut_label, i + 1, vb[i].second / 1000.0),
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                                            color = cs.onSurface,
                                                        )
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            OutlinedButton(
                                                                onClick = { vb = adjustVb(vb, i, -500) },
                                                                shape = RoundedCornerShape(8.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp),
                                                                modifier = Modifier.heightIn(min = 38.dp),
                                                            ) { Text("−0.5s") }
                                                            OutlinedButton(
                                                                onClick = { vb = adjustVb(vb, i, 500) },
                                                                shape = RoundedCornerShape(8.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp),
                                                                modifier = Modifier.heightIn(min = 38.dp),
                                                            ) { Text("+0.5s") }
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                FilledTonalButton(
                                                    onClick = { showRealignConfirm = true },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 44.dp),
                                                ) {
                                                    Text(stringResource(R.string.tune_btn_realign))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUnsavedDialog) {
        ConfirmDialog(
            title = stringResource(R.string.tune_unsaved_title),
            body = stringResource(R.string.tune_unsaved_body),
            confirmText = stringResource(R.string.tune_btn_save_render),
            dismissText = stringResource(R.string.tune_unsaved_discard),
            onConfirm = {
                showUnsavedDialog = false
                saveAndRerender()
            },
            onDismiss = {
                showUnsavedDialog = false
                go(Scr.Result(jobId))
            },
        )
    }

    if (showRealignConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.tune_realign_confirm_title),
            body = stringResource(R.string.tune_realign_confirm_body),
            confirmText = stringResource(R.string.tune_btn_realign),
            onConfirm = {
                showRealignConfirm = false
                applyVadAndRealign()
            },
            onDismiss = { showRealignConfirm = false },
        )
    }
}
