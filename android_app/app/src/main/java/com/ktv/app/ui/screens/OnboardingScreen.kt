package com.ktv.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ktv.app.R
import com.ktv.app.ui.components.KaraokeCountdownDots
import com.ktv.app.ui.components.KtvCard
import com.ktv.app.ui.components.StageGlowButton
import com.ktv.app.ui.components.StageSpotlightCard
import com.ktv.app.ui.state.AppLanguage
import com.ktv.app.ui.state.AppPrefs
import com.ktv.app.ui.theme.LocalKtvColors

@Composable
fun OnboardingScreen(
    ctx: Context,
    onDone: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val curLang = AppPrefs.getAppLanguage(ctx)

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        AppPrefs.setOnboardingDone(ctx, true)
        onDone()
    }

    fun finishOnboarding(requestNotif: Boolean) {
        if (requestNotif && Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        AppPrefs.setOnboardingDone(ctx, true)
        onDone()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // Top bar: quick language switch + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LanguageQuickPill(
                    selected = curLang,
                    onSelect = { AppPrefs.setAppLanguage(ctx, it) },
                )
                TextButton(onClick = { finishOnboarding(requestNotif = false) }) {
                    Text(stringResource(R.string.common_skip), color = cs.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(16.dp))

            // Hero KTV stage card
            StageSpotlightCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(22.dp),
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(cs.primary, cs.tertiary)
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_mic),
                                contentDescription = null,
                                tint = cs.onPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.onboard_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            KaraokeCountdownDots(active = true)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.onboard_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.onboard_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // 3 concise workflow steps
            OnboardStepRow(
                num = "1",
                title = stringResource(R.string.onboard_step1_title),
                desc = stringResource(R.string.onboard_step1_desc),
            )
            Spacer(Modifier.height(12.dp))
            OnboardStepRow(
                num = "2",
                title = stringResource(R.string.onboard_step2_title),
                desc = stringResource(R.string.onboard_step2_desc),
            )
            Spacer(Modifier.height(12.dp))
            OnboardStepRow(
                num = "3",
                title = stringResource(R.string.onboard_step3_title),
                desc = stringResource(R.string.onboard_step3_desc),
            )

            Spacer(Modifier.height(20.dp))

            // Notification rationale card
            KtvCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = cs.surfaceContainerLow,
                borderColor = cs.secondary.copy(alpha = if (kc.isDark) 0.35f else 0.25f),
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.onboard_notif_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.secondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.onboard_notif_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            StageGlowButton(
                text = stringResource(R.string.onboard_cta_start),
                iconRes = R.drawable.ic_mic,
                onClick = { finishOnboarding(requestNotif = true) },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LanguageQuickPill(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isZh = selected == AppLanguage.ZH_HANT ||
        (selected == AppLanguage.SYSTEM && java.util.Locale.getDefault().language == "zh")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LangSegment(label = "EN", active = !isZh) { onSelect(AppLanguage.ENGLISH) }
            LangSegment(label = "繁體中文", active = isZh) { onSelect(AppLanguage.ZH_HANT) }
        }
    }
}

@Composable
private fun LangSegment(label: String, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun OnboardStepRow(num: String, title: String, desc: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(cs.primaryContainer)
                .border(1.dp, cs.primary.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = num,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = cs.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}
