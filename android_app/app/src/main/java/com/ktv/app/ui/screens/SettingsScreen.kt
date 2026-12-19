package com.ktv.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ktv.app.FlavorInfo
import com.ktv.app.LICENSES_LIST
import com.ktv.app.R
import com.ktv.app.dirSize
import com.ktv.app.fmtSize
import com.ktv.app.readStage
import com.ktv.app.ui.components.ConfirmDialog
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.SectionHeader
import com.ktv.app.ui.state.AppLanguage
import com.ktv.app.ui.state.AppPrefs
import com.ktv.app.ui.theme.LocalKtvColors
import com.ktv.app.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    ctx: Context,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    var jobsBytes by remember { mutableLongStateOf(0L) }
    var exportsBytes by remember { mutableLongStateOf(0L) }
    var modelsBytes by remember { mutableLongStateOf(0L) }
    var freeBytes by remember { mutableLongStateOf(ctx.filesDir.usableSpace) }
    var jobsCount by remember { mutableIntStateOf(0) }
    var finishedCount by remember { mutableIntStateOf(0) }

    var keepScreenOn by remember { mutableStateOf(AppPrefs.isKeepScreenOn(ctx)) }
    var showLangSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showDeleteFinishedConfirm by remember { mutableStateOf(false) }

    val currentLang = AppPrefs.getAppLanguage(ctx)
    val notifAllowed = if (Build.VERSION.SDK_INT >= 33) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true

    val jobsDir = remember { File(ctx.filesDir, "jobs") }
    val expDir = remember { File(ctx.filesDir, "exports") }
    val modDir = remember { File(ctx.filesDir, "models") }

    LaunchedEffect(refresh) {
        val stats = withContext(Dispatchers.IO) {
            val jSz = dirSize(jobsDir)
            val eSz = dirSize(expDir)
            val mSz = dirSize(modDir)
            val dirs = jobsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
            val fin = dirs.count { d ->
                val st = readStage(d)
                st == "RENDERED" || st?.startsWith("FAILED") == true
            }
            listOf(jSz, eSz, mSz, ctx.filesDir.usableSpace, dirs.size.toLong(), fin.toLong())
        }
        jobsBytes = stats[0]
        exportsBytes = stats[1]
        modelsBytes = stats[2]
        freeBytes = stats[3]
        jobsCount = stats[4].toInt()
        finishedCount = stats[5].toInt()
    }

    val langLabel = when (currentLang) {
        AppLanguage.SYSTEM -> stringResource(R.string.settings_lang_system)
        AppLanguage.ENGLISH -> stringResource(R.string.settings_lang_en)
        AppLanguage.ZH_HANT -> stringResource(R.string.settings_lang_zh)
    }

    val themeLabel = when (themeMode) {
        ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
        ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
        ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
    }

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
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = cs.onBackground,
            )

            Spacer(Modifier.height(16.dp))

            // GENERAL
            SectionHeader(title = stringResource(R.string.settings_sec_general))
            Spacer(Modifier.height(8.dp))
            KtvCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column {
                    SettingsNavRow(
                        title = stringResource(R.string.settings_language),
                        value = langLabel,
                        iconRes = R.drawable.ic_language,
                        onClick = { showLangSheet = true },
                    )
                    HorizontalDivider(color = cs.outlineVariant)
                    SettingsNavRow(
                        title = stringResource(R.string.settings_appearance),
                        value = themeLabel,
                        onClick = { showThemeSheet = true },
                    )
                    HorizontalDivider(color = cs.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = keepScreenOn,
                            onCheckedChange = {
                                keepScreenOn = it
                                AppPrefs.setKeepScreenOn(ctx, it)
                            },
                        )
                    }
                    HorizontalDivider(color = cs.outlineVariant)
                    SettingsNavRow(
                        title = stringResource(R.string.settings_notifications),
                        value = stringResource(
                            if (notifAllowed) R.string.settings_notif_allowed else R.string.settings_notif_off
                        ),
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                }
                                ctx.startActivity(intent)
                            } catch (_: Throwable) {}
                        },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // STORAGE & CLEANUP
            SectionHeader(title = stringResource(R.string.settings_sec_storage))
            Spacer(Modifier.height(8.dp))
            KtvCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Segmented storage bar
                    val total = (jobsBytes + modelsBytes + exportsBytes + freeBytes).coerceAtLeast(1L).toFloat()
                    val jobsRatio = (jobsBytes / total).coerceIn(0f, 1f)
                    val modelsRatio = (modelsBytes / total).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(cs.surfaceContainerHigh),
                    ) {
                        if (jobsRatio > 0.005f) {
                            Box(
                                Modifier
                                    .weight(jobsRatio)
                                    .fillMaxSize()
                                    .background(cs.primary)
                            )
                        }
                        if (modelsRatio > 0.005f) {
                            Box(
                                Modifier
                                    .weight(modelsRatio)
                                    .fillMaxSize()
                                    .background(cs.secondary)
                            )
                        }
                        val rest = (1f - jobsRatio - modelsRatio).coerceAtLeast(0.01f)
                        Spacer(Modifier.weight(rest))
                    }

                    Spacer(Modifier.height(14.dp))

                    StorageStatRow(
                        label = stringResource(R.string.settings_storage_projects, jobsCount),
                        value = fmtSize(jobsBytes),
                        dotColor = cs.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    StorageStatRow(
                        label = stringResource(R.string.settings_storage_models),
                        sublabel = stringResource(R.string.settings_storage_models_note),
                        value = fmtSize(modelsBytes),
                        dotColor = cs.secondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    StorageStatRow(
                        label = stringResource(R.string.settings_storage_exports),
                        value = fmtSize(exportsBytes),
                        dotColor = cs.tertiary,
                    )
                    Spacer(Modifier.height(8.dp))
                    StorageStatRow(
                        label = stringResource(R.string.settings_storage_free),
                        value = fmtSize(freeBytes),
                        dotColor = cs.outline,
                    )

                    if (freeBytes < 1500L * 1024L * 1024L) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.settings_storage_low_warn),
                            style = MaterialTheme.typography.bodySmall,
                            color = kc.warning,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val n = withContext(Dispatchers.IO) {
                                    var c = 0
                                    expDir.listFiles()?.forEach { if (it.delete()) c++ }
                                    c
                                }
                                onShowMessage(ctx.getString(R.string.settings_cleared_exports_toast, n))
                                refresh++
                            }
                        },
                        enabled = exportsBytes > 0L,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(R.string.settings_clear_exports))
                    }

                    Spacer(Modifier.height(8.dp))

                    FilledTonalButton(
                        onClick = { showDeleteFinishedConfirm = true },
                        enabled = finishedCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                    ) {
                        Text("${stringResource(R.string.settings_delete_finished)} ($finishedCount)")
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // ABOUT
            SectionHeader(title = stringResource(R.string.settings_sec_about))
            Spacer(Modifier.height(8.dp))
            KtvCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_version),
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                        )
                        Text(
                            text = "0.1.0 (${FlavorInfo.DIST})",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider(color = cs.outlineVariant)
                    SettingsNavRow(
                        title = stringResource(R.string.settings_licenses),
                        value = "",
                        onClick = { showLicensesDialog = true },
                    )
                    HorizontalDivider(color = cs.outlineVariant)
                    SettingsNavRow(
                        title = stringResource(R.string.settings_privacy),
                        value = "",
                        onClick = { showPrivacyDialog = true },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    // Language Bottom Sheet (immediate API 35 per-app locale switch)
    if (showLangSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLangSheet = false },
            containerColor = cs.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                RadioOptionRow(
                    label = stringResource(R.string.settings_lang_system),
                    selected = currentLang == AppLanguage.SYSTEM,
                    onClick = {
                        showLangSheet = false
                        AppPrefs.setAppLanguage(ctx, AppLanguage.SYSTEM)
                    },
                )
                RadioOptionRow(
                    label = stringResource(R.string.settings_lang_en),
                    selected = currentLang == AppLanguage.ENGLISH,
                    onClick = {
                        showLangSheet = false
                        AppPrefs.setAppLanguage(ctx, AppLanguage.ENGLISH)
                    },
                )
                RadioOptionRow(
                    label = stringResource(R.string.settings_lang_zh),
                    selected = currentLang == AppLanguage.ZH_HANT,
                    onClick = {
                        showLangSheet = false
                        AppPrefs.setAppLanguage(ctx, AppLanguage.ZH_HANT)
                    },
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Theme Bottom Sheet (immediate Compose re-theme)
    if (showThemeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            containerColor = cs.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_appearance),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                RadioOptionRow(
                    label = stringResource(R.string.settings_theme_dark),
                    selected = themeMode == ThemeMode.DARK,
                    onClick = {
                        showThemeSheet = false
                        onThemeModeChange(ThemeMode.DARK)
                    },
                )
                RadioOptionRow(
                    label = stringResource(R.string.settings_theme_system),
                    selected = themeMode == ThemeMode.SYSTEM,
                    onClick = {
                        showThemeSheet = false
                        onThemeModeChange(ThemeMode.SYSTEM)
                    },
                )
                RadioOptionRow(
                    label = stringResource(R.string.settings_theme_light),
                    selected = themeMode == ThemeMode.LIGHT,
                    onClick = {
                        showThemeSheet = false
                        onThemeModeChange(ThemeMode.LIGHT)
                    },
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showDeleteFinishedConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.delete_finished_title),
            body = stringResource(R.string.delete_finished_body),
            confirmText = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = {
                showDeleteFinishedConfirm = false
                scope.launch {
                    val n = withContext(Dispatchers.IO) {
                        var c = 0
                        jobsDir.listFiles()?.forEach { d ->
                            val st = readStage(d)
                            if (d.isDirectory && (st == "RENDERED" || st?.startsWith("FAILED") == true)) {
                                if (d.deleteRecursively()) c++
                            }
                        }
                        c
                    }
                    onShowMessage(ctx.getString(R.string.delete_finished_toast, n))
                    refresh++
                }
            },
            onDismiss = { showDeleteFinishedConfirm = false },
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(stringResource(R.string.settings_licenses), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_licenses_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = LICENSES_LIST,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_licenses_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = stringResource(R.string.settings_privacy_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    value: String,
    iconRes: Int? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotEmpty()) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StorageStatRow(
    label: String,
    value: String,
    dotColor: androidx.compose.ui.graphics.Color,
    sublabel: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
            if (sublabel != null) {
                Text(text = sublabel, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = cs.onSurface,
        )
    }
}

@Composable
private fun RadioOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
