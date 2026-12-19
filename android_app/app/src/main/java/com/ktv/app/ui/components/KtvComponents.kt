package com.ktv.app.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ktv.app.R
import com.ktv.app.ui.theme.LocalKtvColors
import com.ktv.app.ui.theme.StageGold
import com.ktv.app.ui.theme.StageGoldBright
import com.ktv.app.ui.theme.StageMagenta

/** Stage spotlight backdrop card with soft amber-gold + magenta-violet glow. */
@Composable
fun StageSpotlightCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    accentBorder: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            cs.primary.copy(alpha = if (kc.isDark) 0.55f else 0.35f),
            cs.tertiary.copy(alpha = if (kc.isDark) 0.35f else 0.2f),
            cs.secondary.copy(alpha = if (kc.isDark) 0.25f else 0.15f),
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(cs.surfaceContainer)
            .drawBehind {
                // Top-left warm amber spotlight
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(kc.spotlightGold, Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.1f),
                        radius = size.maxDimension * 0.85f,
                    )
                )
                // Bottom-right stage magenta glow
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(kc.spotlightMagenta, Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.92f),
                        radius = size.maxDimension * 0.75f,
                    )
                )
            }
            .then(
                if (accentBorder) Modifier.border(1.dp, borderBrush, shape)
                else Modifier.border(1.dp, cs.outlineVariant, shape)
            )
            .padding(contentPadding),
        content = content,
    )
}

/** Standard rounded KTV card with subtle hairline border. */
@Composable
fun KtvCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    cornerRadius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Box(Modifier.padding(contentPadding)) {
            content()
        }
    }
}

/** Primary CTA button with subtle warm stage-gold glow halo. */
@Composable
fun StageGlowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconRes: Int? = null,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier.drawBehind {
            if (enabled && kc.isDark) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            StageGold.copy(alpha = 0.24f),
                            StageMagenta.copy(alpha = 0.16f),
                            StageGoldBright.copy(alpha = 0.24f),
                        )
                    ),
                    topLeft = Offset(-4.dp.toPx(), 2.dp.toPx()),
                    size = Size(size.width + 8.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                )
            }
        }
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Signature Karaoke Lyric-Sweep Progress Bar:
 * Sung portion sweeps bright white-to-gold over an unsung dark-gold track, echoing KTV \kf sweep subtitles.
 */
@Composable
fun KaraokeSweepProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false,
    paused: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val clamped = progress.coerceIn(0f, 1f)
    val inf = rememberInfiniteTransition(label = "sweep")
    val shimmer by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = EaseInOut),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        // Unsung track (subtle warm gold tint)
        drawRoundRect(
            color = if (paused) kc.warningContainer else cs.surfaceContainerHigh,
            cornerRadius = r,
        )
        val fillW = (size.width * clamped).coerceAtLeast(if (indeterminate) size.width * 0.14f else 0f)
        if (fillW > 0f) {
            val sweepColors = if (paused) {
                listOf(kc.warning.copy(alpha = 0.7f), kc.warning)
            } else {
                listOf(kc.sweepSung, kc.sweepUnsung, cs.tertiary.copy(alpha = 0.85f))
            }
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = sweepColors,
                    startX = 0f,
                    endX = fillW.coerceAtLeast(1f),
                ),
                size = Size(fillW, size.height),
                cornerRadius = r,
            )
        }
        if (indeterminate && !paused) {
            val headW = size.width * 0.24f
            val travel = size.width - headW
            val x = travel * shimmer
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, kc.sweepSung.copy(alpha = 0.75f), Color.Transparent),
                    startX = x,
                    endX = x + headW,
                ),
                topLeft = Offset(x, 0f),
                size = Size(headW, size.height),
                cornerRadius = r,
            )
        }
    }
}

/** Subtle ● ● ● karaoke countdown motif (animated when active). */
@Composable
fun KaraokeCountdownDots(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val inf = rememberInfiniteTransition(label = "dots")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOut),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dotPhase",
    )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0..2) {
            val lit = if (!active) 0.55f else {
                val d = kotlin.math.abs(phase - i)
                if (d < 0.7f) 1f else 0.28f
            }
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (lit > 0.8f) kc.sweepSung else cs.primary.copy(alpha = lit))
            )
        }
    }
}

enum class BadgeTone { SUCCESS, ACTIVE, WARNING, ERROR, NEUTRAL }

@Composable
fun StatusPill(
    text: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val kc = LocalKtvColors.current
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> kc.successContainer to kc.success
        BadgeTone.ACTIVE -> cs.primaryContainer to cs.primary
        BadgeTone.WARNING -> kc.warningContainer to kc.warning
        BadgeTone.ERROR -> cs.errorContainer to cs.error
        BadgeTone.NEUTRAL -> cs.surfaceContainerHigh to cs.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg,
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        trailing?.invoke()
    }
}

/** Shared -12..+12 semitone pitch stepper used in NewJob & Tune. */
@Composable
fun KeyShiftStepper(
    key: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val keyDisplay = when {
        key == 0 -> stringResource(R.string.newjob_key_original)
        key > 0 -> "+$key"
        else -> "$key"
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = {
                if (key > -12) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(key - 1)
                }
            },
            enabled = key > -12,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = if (compact) 40.dp else 48.dp),
        ) {
            Text("−1", style = MaterialTheme.typography.labelLarge)
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = if (compact) 40.dp else 48.dp),
            shape = RoundedCornerShape(10.dp),
            color = if (key != 0) cs.primaryContainer else cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, if (key != 0) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(
                    text = keyDisplay,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (key != 0) cs.onPrimaryContainer else cs.onSurface,
                )
            }
        }
        OutlinedButton(
            onClick = {
                if (key < 12) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(key + 1)
                }
            },
            enabled = key < 12,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = if (compact) 40.dp else 48.dp),
        ) {
            Text("+1", style = MaterialTheme.typography.labelLarge)
        }
        if (key != 0) {
            TextButton(
                onClick = { onChange(0) },
                modifier = Modifier.heightIn(min = if (compact) 40.dp else 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(stringResource(R.string.common_reset))
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    dismissText: String = stringResource(R.string.common_cancel),
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError)
                } else {
                    ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
                },
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissText)
            }
        },
    )
}
