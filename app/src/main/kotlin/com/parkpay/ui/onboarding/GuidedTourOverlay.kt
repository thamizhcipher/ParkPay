package com.parkpay.ui.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.parkpay.ui.components.IconBadge
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.theme.ObsidianColors
import kotlin.math.roundToInt

enum class GuidedTourStep(val stepNumber: Int) {
    STEP_1_SET_ASIDE(1),
    STEP_2_PENDING_AND_PAID(2),
    STEP_3_ATTENTION_AND_REFUNDS(3),
    STEP_4_ACTIVITY_FIFO(4),
    STEP_5_CARDS_PRIVACY(5)
}

object TourTargetIds {
    const val OVERVIEW_PRIMARY_CARD = "tour_overview_primary_card"
    const val OVERVIEW_ATTENTION_AND_REFUNDS = "tour_overview_attention_refunds"
    const val ACTIVITY_FIFO_SPOTLIGHT = "tour_activity_fifo"
    const val CARDS_ACCOUNTS_PRIVACY = "tour_cards_accounts_privacy"
}

/**
 * Callback provided by [ParkPayRoot] only while the guided tour is active so normal
 * scrolling incurs zero global-position bookkeeping.
 */
val LocalTourTargetRegistrar = compositionLocalOf<((String, Rect) -> Unit)?> { null }

fun Modifier.tourTarget(targetId: String): Modifier = composed {
    val registrar = LocalTourTargetRegistrar.current
    if (registrar == null) {
        this
    } else {
        this.onGloballyPositioned { coordinates ->
            if (coordinates.isAttached) {
                registrar(targetId, coordinates.boundsInRoot())
            }
        }
    }
}

private data class TourStepSpec(
    val targetId: String,
    val preferAbove: Boolean,
    val title: String,
    val body: String,
    val icon: ImageVector,
    val iconTint: Color,
    val iconBg: Color,
    val iconBorder: Color,
    val nextLabel: String
)

private fun specFor(step: GuidedTourStep): TourStepSpec = when (step) {
    GuidedTourStep.STEP_1_SET_ASIDE -> TourStepSpec(
        targetId = TourTargetIds.OVERVIEW_PRIMARY_CARD,
        preferAbove = false,
        title = "Park money per cycle, not per coffee",
        body = "Instead of transferring after every swipe, move one lump sum into your Set-Aside account on payday or bill close. Tap Set aside here to cover what's left for this cycle.",
        icon = Icons.Rounded.Savings,
        iconTint = ObsidianColors.OnSuccessContainer,
        iconBg = ObsidianColors.SuccessContainer,
        iconBorder = ObsidianColors.Success.copy(alpha = 0.28f),
        nextLabel = "Next →"
    )
    GuidedTourStep.STEP_2_PENDING_AND_PAID -> TourStepSpec(
        targetId = TourTargetIds.OVERVIEW_PRIMARY_CARD,
        preferAbove = false,
        title = "Check what's pending & settle bills",
        body = "Expand any card to see recent unparked purchases or jump straight to its Activity ledger. Once you actually pay your credit card bill, tap Mark paid to clear it from Overview.",
        icon = Icons.Rounded.PendingActions,
        iconTint = ObsidianColors.Platinum,
        iconBg = ObsidianColors.SurfaceHigh,
        iconBorder = ObsidianColors.OutlineVariant,
        nextLabel = "Next →"
    )
    GuidedTourStep.STEP_3_ATTENTION_AND_REFUNDS -> TourStepSpec(
        targetId = TourTargetIds.OVERVIEW_ATTENTION_AND_REFUNDS,
        preferAbove = true,
        title = "Approve unknown SMS & refunds",
        body = "Alerts from new card numbers or detected refunds wait here safely. Assign a card once (with 'Always match') or apply refunds before they offset your bill.",
        icon = Icons.Rounded.NotificationsActive,
        iconTint = ObsidianColors.OnWarningContainer,
        iconBg = ObsidianColors.WarningContainer,
        iconBorder = ObsidianColors.Warning.copy(alpha = 0.28f),
        nextLabel = "Next →"
    )
    GuidedTourStep.STEP_4_ACTIVITY_FIFO -> TourStepSpec(
        targetId = TourTargetIds.ACTIVITY_FIFO_SPOTLIGHT,
        preferAbove = false,
        title = "Oldest spends get covered first",
        body = "Each lump-sum Set aside automatically covers your oldest purchases first in green, while refunds offset in silver. Tap Paid cycles anytime to review or mark settled bills as unpaid.",
        icon = Icons.AutoMirrored.Rounded.ReceiptLong,
        iconTint = ObsidianColors.OnSuccessContainer,
        iconBg = ObsidianColors.SuccessContainer,
        iconBorder = ObsidianColors.Success.copy(alpha = 0.28f),
        nextLabel = "Next →"
    )
    GuidedTourStep.STEP_5_CARDS_PRIVACY -> TourStepSpec(
        targetId = TourTargetIds.CARDS_ACCOUNTS_PRIVACY,
        preferAbove = true,
        title = "100% offline & under your control",
        body = "No internet permission, no bank logins, and SMS text never leaves RAM. Adjust SMS rules, pause capture, or replay this guide here anytime.",
        icon = Icons.Rounded.Shield,
        iconTint = ObsidianColors.Platinum,
        iconBg = ObsidianColors.SurfaceHigh,
        iconBorder = ObsidianColors.OutlineVariant,
        nextLabel = "Got it, start tracking"
    )
}

@Composable
fun GuidedTourOverlay(
    step: GuidedTourStep,
    targets: Map<String, Rect>,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    val spec = specFor(step)
    val density = LocalDensity.current
    val rawRect = targets[spec.targetId]

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { /* Intercept taps cleanly while tour is open */ }
            }
    ) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val fullHeightPx = with(density) { maxHeight.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val edgeMarginPx = with(density) { 12.dp.toPx() }

        val desiredRect = remember(rawRect, fullWidthPx, fullHeightPx, padPx, edgeMarginPx) {
            if (rawRect != null && !rawRect.isEmpty) {
                Rect(
                    left = (rawRect.left - padPx).coerceAtLeast(edgeMarginPx),
                    top = (rawRect.top - padPx).coerceAtLeast(edgeMarginPx),
                    right = (rawRect.right + padPx).coerceAtMost(fullWidthPx - edgeMarginPx),
                    bottom = (rawRect.bottom + padPx).coerceAtMost(fullHeightPx - edgeMarginPx)
                )
            } else {
                Rect(
                    left = edgeMarginPx,
                    top = fullHeightPx * 0.20f,
                    right = fullWidthPx - edgeMarginPx,
                    bottom = fullHeightPx * 0.44f
                )
            }
        }

        // State objects read strictly in Draw / Layout lambdas -> zero per-frame recompositions!
        val animatedRectState = animateRectAsState(
            targetValue = desiredRect,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "tourSpotlightRect"
        )

        var measuredCardHeightPx by remember {
            mutableFloatStateOf(with(density) { 215.dp.toPx() })
        }

        val gapPx = with(density) { 10.dp.toPx() }
        val topSafePx = with(density) { 74.dp.toPx() }
        val bottomSafePx = fullHeightPx - with(density) { 78.dp.toPx() }

        val spaceAbove = desiredRect.top - topSafePx
        val spaceBelow = bottomSafePx - desiredRect.bottom

        val placeAbove = when {
            spec.preferAbove && spaceAbove >= measuredCardHeightPx -> true
            !spec.preferAbove && spaceBelow >= measuredCardHeightPx -> false
            spaceAbove >= measuredCardHeightPx -> true
            spaceBelow >= measuredCardHeightPx -> false
            else -> null
        }

        val targetY = when (placeAbove) {
            true -> (desiredRect.top - measuredCardHeightPx - gapPx)
                .coerceIn(topSafePx, (bottomSafePx - measuredCardHeightPx).coerceAtLeast(topSafePx))
            false -> (desiredRect.bottom + gapPx)
                .coerceIn(topSafePx, (bottomSafePx - measuredCardHeightPx).coerceAtLeast(topSafePx))
            null -> (bottomSafePx - measuredCardHeightPx).coerceAtLeast(topSafePx)
        }

        val animatedYState = animateFloatAsState(
            targetValue = targetY,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "tourCoachmarkY"
        )

        // Single-pass EvenOdd path fill -> no expensive offscreen layer / BlendMode.Clear
        val cutoutPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }
        val radiusPx = with(density) { 14.dp.toPx() }
        val strokePx = with(density) { 1.4.dp.toPx() }
        val scrimColor = ObsidianColors.Background.copy(alpha = 0.80f)
        val ringColor = ObsidianColors.Warning.copy(alpha = 0.45f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val rect = animatedRectState.value
            cutoutPath.reset()
            cutoutPath.addRect(Rect(0f, 0f, size.width, size.height))
            cutoutPath.addRoundRect(
                RoundRect(rect, CornerRadius(radiusPx, radiusPx))
            )
            drawPath(path = cutoutPath, color = scrimColor)

            drawRoundRect(
                color = ringColor,
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx)
            )
        }

        val horizontalPaddingPx = with(density) { 16.dp.toPx() }

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, animatedYState.value.roundToInt()) }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .onSizeChanged { size ->
                        val h = size.height.toFloat()
                        if (h > 0f) measuredCardHeightPx = h
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (placeAbove == false) {
                    CoachmarkPointerArrow(
                        pointingUp = true,
                        rectState = animatedRectState,
                        horizontalPaddingPx = horizontalPaddingPx
                    )
                }

                CoachmarkCard(
                    step = step,
                    spec = spec,
                    onBack = onBack,
                    onNext = onNext,
                    onSkip = onSkip
                )

                if (placeAbove == true) {
                    CoachmarkPointerArrow(
                        pointingUp = false,
                        rectState = animatedRectState,
                        horizontalPaddingPx = horizontalPaddingPx
                    )
                }
            }
        }
    }
}

@Composable
private fun CoachmarkPointerArrow(
    pointingUp: Boolean,
    rectState: State<Rect>,
    horizontalPaddingPx: Float
) {
    val arrowPath = remember { Path() }
    val borderPath = remember { Path() }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
    ) {
        val x = (rectState.value.center.x - horizontalPaddingPx)
            .coerceIn(24.dp.toPx(), size.width - 24.dp.toPx())
        val halfW = 8.dp.toPx()
        arrowPath.reset()
        borderPath.reset()
        if (pointingUp) {
            arrowPath.moveTo(x - halfW, size.height)
            arrowPath.lineTo(x, 0f)
            arrowPath.lineTo(x + halfW, size.height)
            arrowPath.close()

            borderPath.moveTo(x - halfW, size.height)
            borderPath.lineTo(x, 0f)
            borderPath.lineTo(x + halfW, size.height)
        } else {
            arrowPath.moveTo(x - halfW, 0f)
            arrowPath.lineTo(x, size.height)
            arrowPath.lineTo(x + halfW, 0f)
            arrowPath.close()

            borderPath.moveTo(x - halfW, 0f)
            borderPath.lineTo(x, size.height)
            borderPath.lineTo(x + halfW, 0f)
        }
        drawPath(path = arrowPath, color = ObsidianColors.SurfaceCard)
        drawPath(
            path = borderPath,
            color = ObsidianColors.OutlineVariant,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
private fun CoachmarkCard(
    step: GuidedTourStep,
    spec: TourStepSpec,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.SurfaceCard,
        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianColors.SurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                ) {
                    Text(
                        text = "Step ${step.stepNumber} of 5",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.Platinum,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "Skip tour",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.Muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSkip)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                IconBadge(
                    icon = spec.icon,
                    tint = spec.iconTint,
                    backgroundColor = spec.iconBg,
                    size = 34.dp,
                    iconSize = 18.dp,
                    borderColor = spec.iconBorder
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = ObsidianColors.Platinum
                    )
                    Text(
                        text = spec.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GuidedTourStep.entries.forEach { dotStep ->
                        val selected = dotStep == step
                        Box(
                            modifier = Modifier
                                .height(4.dp)
                                .width(if (selected) 16.dp else 4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) ObsidianColors.Platinum else ObsidianColors.OutlineVariant
                                )
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step.stepNumber > 1) {
                        ObsidianSecondaryButton(
                            text = "Back",
                            onClick = onBack,
                            height = 36.dp
                        )
                    }
                    Button(
                        onClick = onNext,
                        modifier = Modifier.height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianColors.Platinum,
                            contentColor = ObsidianColors.OnPlatinum
                        )
                    ) {
                        Text(
                            text = spec.nextLabel,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
