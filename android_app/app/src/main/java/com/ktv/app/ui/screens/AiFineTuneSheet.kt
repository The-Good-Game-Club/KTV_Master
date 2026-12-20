package com.ktv.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ktv.app.JobOrchestrator
import com.ktv.app.R
import com.ktv.app.Scr
import com.ktv.app.ui.ai.AiPatchEngine
import com.ktv.app.ui.ai.AiPrefs
import com.ktv.app.ui.ai.AiProviderMode
import com.ktv.app.ui.ai.AiSkillLoader
import com.ktv.app.ui.ai.ConfigIssue
import com.ktv.app.ui.ai.ConfigResolution
import com.ktv.app.ui.ai.DiffKind
import com.ktv.app.ui.ai.LlmCallResult
import com.ktv.app.ui.ai.LlmClient
import com.ktv.app.ui.ai.LlmErrorKind
import com.ktv.app.ui.ai.PatchDiffItem
import com.ktv.app.ui.ai.PatchPrepareResult
import com.ktv.app.ui.ai.PreparedPatch
import com.ktv.app.ui.ai.ResolvedLlmConfig
import com.ktv.app.ui.components.BadgeTone
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StatusPill
import com.ktv.app.ui.state.ActiveJobTracker
import com.ktv.app.ui.state.JobRepository
import com.ktv.app.ui.theme.LocalKtvColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiFineTuneSheet(
    ctx: Context,
    jobId: String,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    go: (Scr) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val untitled = stringResource(R.string.common_untitled)
    val activeGuardMsg = stringResource(R.string.home_job_active_guard)

    var feedback by remember { mutableStateOf("") }
    var analyzing by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var clarificationMsg by remember { mutableStateOf<String?>(null) }
    var preparedPatch by remember { mutableStateOf<PreparedPatch?>(null) }
    var showConsentDialog by remember { mutableStateOf(false) }
    var quotaVersion by remember { mutableIntStateOf(0) }

    val resolution = remember(quotaVersion) { AiPrefs.resolveActiveConfig(ctx, checkQuota = true) }
    val officialRem = remember(quotaVersion) { AiPrefs.getOfficialRemaining(ctx) }
    val mode = remember(quotaVersion) { AiPrefs.getMode(ctx) }

    fun executeAnalyze(config: ResolvedLlmConfig) {
        val text = feedback.trim()
        if (text.isEmpty() || analyzing) return
        analyzing = true
        errorMsg = null
        clarificationMsg = null

        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val jobCtx = AiPatchEngine.loadJobAiContext(ctx, jobId, untitled)
                    ?: return@withContext AnalyzeOutcome.Err(ctx.getString(R.string.ai_err_no_context))
                val skill = try {
                    AiSkillLoader.load(ctx)
                } catch (_: Throwable) {
                    return@withContext AnalyzeOutcome.Err(ctx.getString(R.string.ai_err_malformed))
                }
                val userMsg = AiSkillLoader.buildUserMessage(jobCtx, text, skill.limits)
                when (val resp = LlmClient.chatCompletion(config, skill.systemPrompt, userMsg)) {
                    is LlmCallResult.Failure -> {
                        val msg = when (resp.kind) {
                            LlmErrorKind.AUTH -> ctx.getString(R.string.ai_err_auth, resp.httpCode)
                            LlmErrorKind.RATE_LIMIT -> ctx.getString(R.string.ai_err_rate_limit)
                            LlmErrorKind.HTTP_OTHER -> ctx.getString(R.string.ai_err_http, resp.httpCode)
                            LlmErrorKind.NETWORK -> ctx.getString(R.string.ai_err_network)
                            LlmErrorKind.MALFORMED_RESPONSE -> ctx.getString(R.string.ai_err_malformed)
                        }
                        AnalyzeOutcome.Err(msg)
                    }
                    is LlmCallResult.Success -> {
                        val parsed = AiPatchEngine.parseLlmResponse(resp.content, skill.limits)
                            ?: return@withContext AnalyzeOutcome.Err(ctx.getString(R.string.ai_err_malformed))

                        // Decrement Official free quota ONLY on HTTP 200 + parseable JSON output
                        if (config.mode == AiProviderMode.OFFICIAL) {
                            AiPrefs.incrementOfficialUsed(ctx)
                        }

                        when (val sim = AiPatchEngine.validateAndSimulate(ctx, jobCtx, parsed, skill.limits)) {
                            is PatchPrepareResult.Ready -> AnalyzeOutcome.PatchReady(sim.patch)
                            is PatchPrepareResult.Clarification -> AnalyzeOutcome.Clarify(sim.message)
                            is PatchPrepareResult.Invalid -> AnalyzeOutcome.Err(
                                ctx.getString(R.string.ai_err_unsafe, sim.reason)
                            )
                        }
                    }
                }
            }

            analyzing = false
            quotaVersion++
            when (outcome) {
                is AnalyzeOutcome.PatchReady -> preparedPatch = outcome.patch
                is AnalyzeOutcome.Clarify -> clarificationMsg = outcome.msg
                is AnalyzeOutcome.Err -> errorMsg = outcome.msg
            }
        }
    }

    fun onAnalyzeClick() {
        val ready = (resolution as? ConfigResolution.Ready)?.config ?: return
        if (!AiPrefs.hasAiConsent(ctx)) {
            showConsentDialog = true
        } else {
            executeAnalyze(ready)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!analyzing && !applying) onDismiss() },
        sheetState = sheetState,
        containerColor = cs.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            // Sheet Title + Provider Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    val badgeText = if (mode == AiProviderMode.OFFICIAL) {
                        stringResource(R.string.ai_provider_official_badge, officialRem, AiPrefs.OFFICIAL_FREE_QUOTA)
                    } else {
                        stringResource(R.string.ai_provider_self_badge, AiPrefs.getSelfModel(ctx))
                    }
                    val badgeTone = when {
                        resolution is ConfigResolution.Blocked -> BadgeTone.WARNING
                        mode == AiProviderMode.OFFICIAL -> BadgeTone.ACTIVE
                        else -> BadgeTone.SUCCESS
                    }
                    StatusPill(text = badgeText, tone = badgeTone)
                }
                IconButton(
                    onClick = { if (!analyzing && !applying) onDismiss() },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.common_close),
                        tint = cs.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            val patch = preparedPatch
            if (patch != null) {
                // ---------------- Diff Review Stage ----------------
                Text(
                    text = stringResource(R.string.ai_diff_title, patch.diffs.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.primary,
                )
                if (patch.explanation.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.surfaceContainerLow,
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Text(
                            text = patch.explanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurface,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    patch.diffs.forEach { diff ->
                        DiffItemCard(diff)
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ai_diff_fast_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))

                StageGlowButton(
                    text = stringResource(R.string.ai_diff_apply),
                    iconRes = R.drawable.ic_check,
                    enabled = !applying,
                    onClick = {
                        if (JobRepository.isOrchestratorRunning(ctx)) {
                            onShowMessage(activeGuardMsg)
                            return@StageGlowButton
                        }
                        applying = true
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AiPatchEngine.backupAndApply(ctx, jobId, patch, feedback)
                            }
                            ActiveJobTracker.markStarted(ctx, jobId)
                            val oi = Intent(ctx, JobOrchestrator::class.java)
                            oi.putExtra("job", jobId)
                            ctx.startForegroundService(oi)
                            applying = false
                            onDismiss()
                            go(Scr.Progress(jobId))
                        }
                    },
                )

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { preparedPatch = null },
                        enabled = !applying,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text(stringResource(R.string.ai_diff_edit))
                    }
                    TextButton(
                        onClick = { onDismiss() },
                        enabled = !applying,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text(stringResource(R.string.ai_diff_discard), color = cs.onSurfaceVariant)
                    }
                }
            } else {
                // ---------------- Feedback Input Stage ----------------
                Text(
                    text = stringResource(R.string.ai_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                // Blocked config notice (quota == 0, missing key, etc.)
                if (resolution is ConfigResolution.Blocked) {
                    Spacer(Modifier.height(10.dp))
                    val blockMsg = when (resolution.issue) {
                        ConfigIssue.OFFICIAL_NOT_IN_BUILD -> stringResource(R.string.ai_err_official_missing)
                        ConfigIssue.OFFICIAL_QUOTA_EXHAUSTED -> stringResource(R.string.ai_err_quota_exhausted)
                        ConfigIssue.SELF_MISSING_KEY -> stringResource(R.string.ai_err_self_no_key)
                        ConfigIssue.SELF_INVALID_URL -> stringResource(R.string.ai_err_self_bad_url)
                        ConfigIssue.SELF_MISSING_MODEL -> stringResource(R.string.ai_err_self_no_model)
                    }
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = kc.warningContainer,
                        borderColor = kc.warning.copy(alpha = 0.6f),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Column {
                            Text(
                                text = blockMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = {
                                    onDismiss()
                                    go(Scr.Settings)
                                },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(stringResource(R.string.ai_open_settings))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Optional quick-issue chips
                val chips = listOf(
                    stringResource(R.string.ai_chip_early) to stringResource(R.string.ai_chip_early_insert),
                    stringResource(R.string.ai_chip_late) to stringResource(R.string.ai_chip_late_insert),
                    stringResource(R.string.ai_chip_typo) to stringResource(R.string.ai_chip_typo_insert),
                    stringResource(R.string.ai_chip_offset) to stringResource(R.string.ai_chip_offset_insert),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chips.forEach { (label, insertText) ->
                        AssistChip(
                            onClick = {
                                feedback = if (feedback.isBlank()) insertText else "$feedback\n$insertText"
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = feedback,
                    onValueChange = { feedback = it },
                    label = { Text(stringResource(R.string.ai_input_label)) },
                    placeholder = { Text(stringResource(R.string.ai_input_placeholder)) },
                    enabled = !analyzing,
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.ai_privacy_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                if (clarificationMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.secondaryContainer,
                        borderColor = cs.secondary.copy(alpha = 0.5f),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Text(
                            text = clarificationMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSecondaryContainer,
                        )
                    }
                }

                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    KtvCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = cs.errorContainer,
                        borderColor = cs.error.copy(alpha = 0.5f),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onErrorContainer,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (analyzing) {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.ai_analyzing))
                    }
                } else {
                    StageGlowButton(
                        text = stringResource(R.string.ai_btn_analyze),
                        iconRes = R.drawable.ic_tune,
                        enabled = resolution is ConfigResolution.Ready && feedback.isNotBlank(),
                        onClick = { onAnalyzeClick() },
                    )
                }

                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        onDismiss()
                        go(Scr.Tune(jobId))
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(stringResource(R.string.ai_manual_link), color = cs.secondary)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showConsentDialog) {
        val ready = (resolution as? ConfigResolution.Ready)?.config
        val hostLabel = remember(ready) {
            if (ready == null) ""
            else if (ready.mode == AiProviderMode.OFFICIAL) "Official AI"
            else runCatching { URL(ready.baseUrl).host }.getOrDefault(ready.baseUrl)
        }
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = { Text(stringResource(R.string.ai_consent_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = stringResource(R.string.ai_consent_body, hostLabel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConsentDialog = false
                        AiPrefs.setAiConsent(ctx, true)
                        if (ready != null) executeAnalyze(ready)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                ) {
                    Text(stringResource(R.string.ai_consent_agree))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

private sealed class AnalyzeOutcome {
    data class PatchReady(val patch: PreparedPatch) : AnalyzeOutcome()
    data class Clarify(val msg: String) : AnalyzeOutcome()
    data class Err(val msg: String) : AnalyzeOutcome()
}

@Composable
private fun DiffItemCard(diff: PatchDiffItem) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val kindLabel = when (diff.kind) {
        DiffKind.TIMING -> stringResource(R.string.ai_diff_timing)
        DiffKind.TEXT -> stringResource(R.string.ai_diff_text)
        DiffKind.TRANSLATION -> stringResource(R.string.ai_diff_trans)
    }
    KtvCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.surfaceContainerLow,
        borderColor = cs.outlineVariant,
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ai_diff_line, diff.lineNumber),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.primary,
                )
                StatusPill(
                    text = kindLabel,
                    tone = if (diff.kind == DiffKind.TIMING) BadgeTone.ACTIVE else BadgeTone.SUCCESS,
                )
            }
            Spacer(Modifier.height(6.dp))
            when (diff.kind) {
                DiffKind.TIMING -> {
                    val oldRange = "${JobRepository.formatTimecodeDeci(diff.oldStartMs)}–${JobRepository.formatTimecodeDeci(diff.oldEndMs)}"
                    val newRange = "${JobRepository.formatTimecodeDeci(diff.newStartMs)}–${JobRepository.formatTimecodeDeci(diff.newEndMs)}"
                    Text(
                        text = "$oldRange  →  $newRange",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.secondary,
                    )
                    if (diff.newText.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = diff.newText,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                DiffKind.TEXT, DiffKind.TRANSLATION -> {
                    if (diff.oldText.isNotBlank()) {
                        Text(
                            text = "− ${diff.oldText}",
                            style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.LineThrough),
                            color = cs.error,
                        )
                    }
                    Text(
                        text = "+ ${diff.newText}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = kc.success,
                    )
                }
            }
        }
    }
}
