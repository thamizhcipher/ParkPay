package com.parkpay.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.ui.theme.ObsidianColors

/**
 * Stitch-aligned Obsidian Platinum startup screen where concentric rectangle borders around
 * the ParkPay emblem progressively trace clockwise and complete in emerald green (#2EBD85).
 */
@Composable
fun ObsidianLoadingScreen(
    onMinimumSweepCompleted: () -> Unit
) {
    val sweepProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        sweepProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing)
        )
        onMinimumSweepCompleted()
    }

    val pulseTransition = rememberInfiniteTransition(label = "vaultPulse")
    val pulseGlow by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    val p = sweepProgress.value
    val activeStep = when {
        p < 0.42f -> 0
        p < 0.85f -> 1
        else -> 2
    }
    val statusText = when (activeStep) {
        0 -> "Unlocking on-device vault..."
        1 -> "Checking local SMS rules..."
        else -> "Sync complete"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        // Top privacy badge pill
        Surface(
            modifier = Modifier.align(Alignment.TopCenter),
            shape = RoundedCornerShape(999.dp),
            color = ObsidianColors.SurfaceCard,
            border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.Success)
                )
                Text(
                    text = "INR ₹ · OFFLINE LEDGER",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 0.9.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ObsidianColors.Muted
                )
            }
        }

        // Center emblem + concentric green-completing rectangle lines + wordmark + progress
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center
            ) {
                ConcentricGreenTraceFrames(
                    progress = p,
                    glowAlpha = if (p >= 0.99f) pulseGlow else 1f,
                    modifier = Modifier.fillMaxSize()
                )

                val centerBorderColor = lerp(
                    ObsidianColors.OutlineVariant,
                    ObsidianColors.Success.copy(alpha = 0.75f),
                    p
                )
                Surface(
                    modifier = Modifier.size(72.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianColors.SurfaceCard,
                    border = BorderStroke(1.dp, centerBorderColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        ObsidianColors.SurfaceHigh,
                                        ObsidianColors.SurfaceCard
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(140f, 140f)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Icon(
                                imageVector = Icons.Rounded.CreditCard,
                                contentDescription = "ParkPay",
                                tint = ObsidianColors.Platinum,
                                modifier = Modifier.size(30.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(bottom = 4.dp, end = 2.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianColors.Success)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "ParkPay",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                ),
                color = ObsidianColors.Platinum
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Syncing local card cycles",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Slim horizontal progress track matching Stitch
            Box(
                modifier = Modifier
                    .width(164.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(ObsidianColors.SurfaceHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(p.coerceIn(0.06f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (p >= 0.95f) ObsidianColors.Success else ObsidianColors.Platinum
                        )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = statusText,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "loadingStatusText"
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (p >= 0.95f) ObsidianColors.Success else ObsidianColors.Muted
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3 progress indicator dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0..2) {
                    val active = i == activeStep
                    Box(
                        modifier = Modifier
                            .height(4.dp)
                            .width(if (active) 16.dp else 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (active) ObsidianColors.Platinum else ObsidianColors.OutlineVariant
                            )
                    )
                }
            }
        }

        // Bottom zero-cloud footer
        Row(
            modifier = Modifier.align(Alignment.BottomCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = ObsidianColors.Muted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "On-device storage · Zero cloud sync",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.Muted
            )
        }
    }
}

@Composable
private fun ConcentricGreenTraceFrames(
    progress: Float,
    glowAlpha: Float,
    modifier: Modifier = Modifier
) {
    val outerPath = remember { Path() }
    val outerSegment = remember { Path() }
    val innerPath = remember { Path() }
    val innerSegment = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val outerInset = 4.dp.toPx()
        val outerRadius = 24.dp.toPx()
        val outerRect = Rect(outerInset, outerInset, w - outerInset, h - outerInset)

        outerPath.reset()
        outerPath.addRoundRect(RoundRect(outerRect, CornerRadius(outerRadius, outerRadius)))

        // Base dim track for outer rectangle
        drawPath(
            path = outerPath,
            color = ObsidianColors.SurfaceBright.copy(alpha = 0.65f),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Progressive clockwise green line that sweeps & completes the outer rectangle
        pathMeasure.setPath(outerPath, false)
        val outerLength = pathMeasure.length
        outerSegment.reset()
        val outerEnd = (outerLength * progress).coerceIn(0f, outerLength)
        if (outerEnd > 0f) {
            pathMeasure.getSegment(0f, outerEnd, outerSegment, true)
            // Soft outer emerald glow
            drawPath(
                path = outerSegment,
                color = ObsidianColors.Success.copy(alpha = 0.25f * glowAlpha),
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Crisp green trace
            drawPath(
                path = outerSegment,
                color = ObsidianColors.Success.copy(alpha = glowAlpha),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Inner concentric rectangle
        val innerInset = 14.dp.toPx()
        val innerRadius = 20.dp.toPx()
        val innerRect = Rect(innerInset, innerInset, w - innerInset, h - innerInset)

        innerPath.reset()
        innerPath.addRoundRect(RoundRect(innerRect, CornerRadius(innerRadius, innerRadius)))

        drawPath(
            path = innerPath,
            color = ObsidianColors.SurfaceBright.copy(alpha = 0.55f),
            style = Stroke(width = 1.dp.toPx())
        )

        pathMeasure.setPath(innerPath, false)
        val innerLength = pathMeasure.length
        innerSegment.reset()
        val innerFraction = ((progress - 0.1f) / 0.9f).coerceIn(0f, 1f)
        val innerEnd = (innerLength * innerFraction).coerceIn(0f, innerLength)
        if (innerEnd > 0f) {
            pathMeasure.getSegment(0f, innerEnd, innerSegment, true)
            drawPath(
                path = innerSegment,
                color = ObsidianColors.OnSuccessContainer.copy(alpha = 0.85f * glowAlpha),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
