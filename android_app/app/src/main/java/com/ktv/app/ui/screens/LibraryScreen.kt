package com.ktv.app.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.exportLibrary
import com.ktv.app.shareLibFile
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.state.JobSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LibraryFilter { ALL, DONE, ACTIVE, FAILED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    ctx: Context,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val untitled = stringResource(R.string.common_untitled)

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var refresh by remember { mutableIntStateOf(0) }
    var allJobs by remember { mutableStateOf<List<JobSummary>>(emptyList()) }
    var orchRunning by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<JobSummary?>(null) }

    LaunchedEffect(refresh) {
        val loaded = withContext(Dispatchers.IO) {
            JobRepository.listSummaries(ctx, untitled) to JobRepository.isOrchestratorRunning(ctx)
        }
        allJobs = loaded.first
        orchRunning = loaded.second
    }

    val filtered = remember(allJobs, query, filter) {
        allJobs.filter { j ->
            val matchesQuery = query.isBlank() ||
                j.displayName.contains(query, ignoreCase = true) ||
                j.jobId.contains(query, ignoreCase = true)
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.DONE -> j.isDone
                LibraryFilter.ACTIVE -> j.isInProgressOrPaused || j.isDraft
                LibraryFilter.FAILED -> j.isFailed
            }
            matchesQuery && matchesFilter
        }
    }

    val doneCount = remember(allJobs) { allJobs.count { it.isDone } }
    val activeCount = remember(allJobs) { allJobs.count { it.isInProgressOrPaused || it.isDraft } }
    val failedCount = remember(allJobs) { allJobs.count { it.isFailed } }

    fun runExport(ext: String, mime: String) {
        showExportSheet = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { exportLibrary(ctx, ext) } }
            r.onSuccess { f ->
                onShowMessage(ctx.getString(R.string.library_exported_toast, f.name))
                try {
                    shareLibFile(ctx, f, mime)
                } catch (e: Exception) {
                    onShowMessage(ctx.getString(R.string.result_share_failed, e.message ?: ""))
                }
            }.onFailure {
                onShowMessage(ctx.getString(R.string.library_export_failed, it.message ?: ""))
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = cs.onBackground,
                    )
                    if (allJobs.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.library_count, filtered.size, allJobs.size),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }
                if (allJobs.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { showExportSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.library_export))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Search bar
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.library_search_hint)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.library_clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(Modifier.height(10.dp))

            // Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChipItem(
                    selected = filter == LibraryFilter.ALL,
                    label = "${stringResource(R.string.library_filter_all)} (${allJobs.size})",
                    onClick = { filter = LibraryFilter.ALL },
                )
                FilterChipItem(
                    selected = filter == LibraryFilter.DONE,
                    label = "${stringResource(R.string.library_filter_done)} ($doneCount)",
                    onClick = { filter = LibraryFilter.DONE },
                )
                FilterChipItem(
                    selected = filter == LibraryFilter.ACTIVE,
                    label = "${stringResource(R.string.library_filter_active)} ($activeCount)",
                    onClick = { filter = LibraryFilter.ACTIVE },
                )
                if (failedCount > 0 || filter == LibraryFilter.FAILED) {
                    FilterChipItem(
                        selected = filter == LibraryFilter.FAILED,
                        label = "${stringResource(R.string.library_filter_failed)} ($failedCount)",
                        onClick = { filter = LibraryFilter.FAILED },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // List / Empty States
            when {
                allJobs.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        KtvCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = cs.surfaceContainerLow,
                            contentPadding = PaddingValues(28.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_library),
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(36.dp),
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.library_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.library_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(14.dp))
                                FilledTonalButton(
                                    onClick = { go(Scr.Home) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(stringResource(R.string.library_empty_cta))
                                }
                            }
                        }
                    }
                }
                filtered.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.library_no_match),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { query = ""; filter = LibraryFilter.ALL }) {
                                Text(stringResource(R.string.library_clear_search))
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.jobId }) { job ->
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
            }
        }
    }

    if (showExportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            containerColor = cs.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_export_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(14.dp))
                ExportOptionRow(
                    title = stringResource(R.string.library_export_csv),
                    subtitle = stringResource(R.string.library_export_csv_desc),
                    onClick = { runExport("csv", "text/csv") },
                )
                HorizontalDivider(color = cs.outlineVariant)
                ExportOptionRow(
                    title = stringResource(R.string.library_export_html),
                    subtitle = stringResource(R.string.library_export_html_desc),
                    onClick = { runExport("html", "text/html") },
                )
                Spacer(Modifier.height(20.dp))
            }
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
private fun FilterChipItem(selected: Boolean, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = cs.primaryContainer,
            selectedLabelColor = cs.onPrimaryContainer,
        ),
    )
}

@Composable
private fun ExportOptionRow(title: String, subtitle: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
