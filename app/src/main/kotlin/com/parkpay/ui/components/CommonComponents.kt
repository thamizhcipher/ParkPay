package com.parkpay.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleSummary
import com.parkpay.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDateFmt = DateTimeFormatter.ofPattern("dd MMM", Locale.US)

fun tabularStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = "tnum")

fun formatEpochMsShort(epochMs: Long): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    return date.format(shortDateFmt)
}

fun formatEpochDayShort(epochDay: Long): String {
    return LocalDate.ofEpochDay(epochDay).format(shortDateFmt)
}

fun formatCycleRangeDayFirst(startEpochDay: Long, billEpochDay: Long): String {
    return "${formatEpochDayShort(startEpochDay)} – ${formatEpochDayShort(billEpochDay)}"
}

/**
 * Sticky top header shared across Overview, Activity, and Cards screens.
 */
@Composable
fun StickyScreenHeader(
    title: String,
    parkedMinor: Long,
    remainingMinor: Long,
    currencyCode: String,
    onAddEntryClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = ObsidianColors.Platinum
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                            append("Parked ")
                        }
                        withStyle(
                            SpanStyle(
                                color = ObsidianColors.Success,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(CurrencyCatalog.formatMinor(parkedMinor, currencyCode))
                        }
                        withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                            append(" · ")
                        }
                        withStyle(
                            SpanStyle(
                                color = ObsidianColors.Platinum,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(CurrencyCatalog.formatMinor(remainingMinor, currencyCode))
                        }
                        withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                            append(" left")
                        }
                    },
                    style = tabularStyle(MaterialTheme.typography.bodySmall)
                )
            }

            Surface(
                onClick = onAddEntryClick,
                shape = RoundedCornerShape(10.dp),
                color = ObsidianColors.Platinum
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = ObsidianColors.OnPlatinum,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Entry",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianColors.OnPlatinum
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant)
    }
}

@Composable
fun MinimalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = ObsidianColors.SurfaceCard,
    contentPadding: Dp = 16.dp,
    cornerRadius: Dp = 12.dp,
    animateSize: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (animateSize) {
                    Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                } else {
                    Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    tint: Color,
    backgroundColor: Color,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    borderColor: Color? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun ChevronToggleButton(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "chevron"
    )
    Surface(
        onClick = onClick,
        modifier = modifier.size(28.dp),
        shape = RoundedCornerShape(10.dp),
        color = ObsidianColors.SurfaceHigh,
        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = ObsidianColors.Muted,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(rotation)
            )
        }
    }
}

/**
 * Custom 44×24dp Obsidian Platinum pill switch matching Stitch design tokens.
 */
@Composable
fun PlatinumSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) ObsidianColors.Platinum else ObsidianColors.SurfaceHighest,
        animationSpec = tween(120),
        label = "switchTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) ObsidianColors.Platinum else ObsidianColors.OutlineVariant,
        animationSpec = tween(120),
        label = "switchBorder"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) ObsidianColors.OnPlatinum else ObsidianColors.Muted,
        animationSpec = tween(120),
        label = "switchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = tween(140),
        label = "switchOffset"
    )

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(CircleShape)
            .background(if (enabled) trackColor else trackColor.copy(alpha = 0.5f))
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(16.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun PlatinumPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 40.dp
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ObsidianColors.Platinum,
            contentColor = ObsidianColors.OnPlatinum
        )
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = tabularStyle(MaterialTheme.typography.labelLarge),
            maxLines = 1
        )
    }
}

/**
 * Frosted platinum-metallic glossy action button with subtle top specular sheen.
 */
@Composable
fun GlossyPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 40.dp
) {
    val metallicBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFFFFFFF),
            Color(0xFFE7ECF4),
            Color(0xFFD2D8E4)
        )
    )
    val glassSheen = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.55f),
            Color.White.copy(alpha = 0.10f),
            Color.Transparent
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, 120f)
    )

    Surface(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.72f))
    ) {
        Box(
            modifier = Modifier
                .height(height)
                .background(metallicBrush)
                .background(glassSheen)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = ObsidianColors.OnPlatinum,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    style = tabularStyle(MaterialTheme.typography.labelLarge),
                    color = ObsidianColors.OnPlatinum,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ObsidianSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 40.dp
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = ObsidianColors.SurfaceHigh,
            contentColor = ObsidianColors.Platinum
        )
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = tabularStyle(MaterialTheme.typography.labelLarge),
            maxLines = 1
        )
    }
}

/**
 * Compact frosted mini-badge matching Stitch's [VISA] / [MC] / [RUPAY] card header tags.
 */
@Composable
fun NetworkBadgePill(
    networkTag: String?,
    modifier: Modifier = Modifier
) {
    val shortLabel = when (networkTag?.trim()?.lowercase(Locale.US)) {
        null, "" -> null
        "visa" -> "VISA"
        "mastercard" -> "MC"
        "rupay" -> "RUPAY"
        "amex", "american express" -> "AMEX"
        else -> networkTag.trim().uppercase(Locale.US).take(5)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = ObsidianColors.SurfaceLow.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.20f))
    ) {
        if (shortLabel != null) {
            Text(
                text = shortLabel,
                style = tabularStyle(
                    MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                ),
                color = ObsidianColors.Platinum,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.CreditCard,
                contentDescription = null,
                tint = ObsidianColors.Platinum,
                modifier = Modifier
                    .padding(horizontal = 5.dp, vertical = 3.dp)
                    .size(13.dp)
            )
        }
    }
}

/**
 * Smoked obsidian glass credit card for the swipeable Cards carousel.
 */
@Composable
fun GlossyCreditCardVisual(
    card: Card,
    remainingMinor: Long,
    remainingColor: Color,
    currencyCode: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(card.colorArgb)
    val startStop = lerp(ObsidianColors.SurfaceHighest, accent, 0.35f)
    val midStop = lerp(ObsidianColors.SurfaceHigh, accent, 0.25f)
    val endStop = ObsidianColors.SurfaceCard

    val cardBrush = Brush.linearGradient(
        colors = listOf(startStop, midStop, endStop),
        start = Offset(0f, 0f),
        end = Offset(800f, 500f)
    )
    val sheen = Brush.linearGradient(
        colors = listOf(
            Color.Transparent,
            ObsidianColors.Platinum.copy(alpha = 0.04f),
            ObsidianColors.Platinum.copy(alpha = 0.09f)
        ),
        start = Offset(0f, 500f),
        end = Offset(700f, 0f)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBrush)
            .background(sheen)
            .border(1.dp, ObsidianColors.Platinum.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = card.nickname + if (card.archived) " · Archived" else "",
                    style = MaterialTheme.typography.titleMedium,
                    color = ObsidianColors.Platinum
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianColors.Background.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.15f))
                ) {
                    Text(
                        text = card.networkTag?.uppercase(Locale.US) ?: "CREDIT",
                        style = tabularStyle(MaterialTheme.typography.labelMedium),
                        color = ObsidianColors.Platinum,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (card.last4Hint != null) "•••• ${card.last4Hint}" else "No last-4",
                    style = tabularStyle(
                        MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            letterSpacing = 0.8.sp
                        )
                    ),
                    color = ObsidianColors.Platinum
                )
                Text(
                    text = "Bill ${ordinalDay(card.statementDay)} · Due ${ordinalDay(card.dueDay)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Muted
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = ObsidianColors.Platinum.copy(alpha = 0.10f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remaining to set aside",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                    Text(
                        text = CurrencyCatalog.formatMinor(remainingMinor, currencyCode),
                        style = tabularStyle(
                            MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp)
                        ),
                        color = remainingColor
                    )
                }
            }
        }
    }
}

private fun ordinalDay(day: Int): String {
    val suffix = when {
        day in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$day$suffix"
}

@Composable
fun AnimatedSetAsideProgress(
    setAsideMinor: Long,
    spendMinor: Long,
    barColor: Color = ObsidianColors.Success,
    modifier: Modifier = Modifier
) {
    val targetFraction = when {
        spendMinor <= 0L && setAsideMinor <= 0L -> 0f
        spendMinor <= 0L -> 1f
        else -> (setAsideMinor.toFloat() / spendMinor.toFloat()).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 480),
        label = "cycleProgress"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(ObsidianColors.SurfaceHighest)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(barColor)
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color? = null,
    leadingIcon: ImageVector? = null
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = borderColor?.let { BorderStroke(1.dp, it) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = tabularStyle(MaterialTheme.typography.labelMedium),
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun CardDotTitle(
    nickname: String,
    last4Hint: String?,
    colorArgb: Long,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(colorArgb))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (last4Hint != null) "$nickname ••$last4Hint" else nickname,
            style = MaterialTheme.typography.titleSmall,
            color = ObsidianColors.Platinum
        )
    }
}

fun formatCycleLabel(summary: CycleSummary): String {
    val range = formatCycleRangeDayFirst(summary.cycle.startEpochDay, summary.cycle.billEpochDay)
    val due = CycleResolver.formatDueDate(summary.cycle.dueEpochDay)
    return "$range · Due $due"
}

fun formatCycleShortLabel(cycle: CardCycle): String {
    val range = formatCycleRangeDayFirst(cycle.startEpochDay, cycle.billEpochDay)
    val due = CycleResolver.formatDueDate(cycle.dueEpochDay)
    return "$range (Due $due)"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerField(
    label: String,
    selectedEpochMs: Long,
    onDateSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showBorder: Boolean = false
) {
    var open by remember { mutableStateOf(false) }

    Surface(
        onClick = { open = true },
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.SurfaceHigh,
        border = if (showBorder) BorderStroke(1.dp, ObsidianColors.OutlineVariant) else null
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = ObsidianColors.Muted
            )
            Text(
                text = formatEpochMsShort(selectedEpochMs),
                style = tabularStyle(
                    MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                ),
                color = ObsidianColors.Platinum,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (open) {
        val initialDate = Instant.ofEpochMilli(selectedEpochMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initialDate
                .atStartOfDay(ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { utcMillis ->
                            val pickedDate = Instant.ofEpochMilli(utcMillis)
                                .atZone(ZoneId.of("UTC"))
                                .toLocalDate()
                            val localEpochMs = pickedDate
                                .atTime(12, 0)
                                .atZone(ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli()
                            onDateSelected(localEpochMs)
                        }
                        open = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
fun EmptyPlaceholder(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    MinimalCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ObsidianColors.Platinum)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                ObsidianSecondaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

/**
 * Reusable standardized borderless input surface (#202227, 12dp radius) for modal forms.
 */
@Composable
fun ObsidianTextInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.SurfaceHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = ObsidianColors.Muted
            )
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                keyboardOptions = keyboardOptions,
                cursorBrush = SolidColor(ObsidianColors.Platinum),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    color = ObsidianColors.Platinum
                ),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                            color = ObsidianColors.Muted.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            )
        }
    }
}

data class ObsidianDropdownOption<T>(
    val value: T,
    val label: String,
    val trailingLabel: String? = null,
    val dotColor: Color? = null
)

/**
 * Reusable dropdown selector styled consistently with borderless Obsidian input surfaces.
 */
@Composable
fun <T> ObsidianDropdownField(
    label: String,
    selectedLabel: String,
    options: List<ObsidianDropdownOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingDotColor: Color? = null,
    trailingBadge: String? = null
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (enabled) expanded = true },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
            shape = RoundedCornerShape(12.dp),
            color = ObsidianColors.SurfaceHigh
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = ObsidianColors.Muted
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (leadingDotColor != null) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(leadingDotColor)
                            )
                        }
                        Text(
                            text = selectedLabel,
                            style = tabularStyle(
                                MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            ),
                            color = ObsidianColors.Platinum,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!trailingBadge.isNullOrBlank()) {
                        Text(
                            text = trailingBadge,
                            style = tabularStyle(MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp)),
                            color = ObsidianColors.Muted,
                            maxLines = 1
                        )
                    }
                    if (enabled) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = "Choose $label",
                            tint = ObsidianColors.Muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (enabled) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = ObsidianColors.SurfaceHigh
            ) {
                options.forEach { option ->
                    val isSelected = option.value == selectedValue
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (option.dotColor != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(option.dotColor)
                                    )
                                }
                                Text(
                                    text = option.label,
                                    style = tabularStyle(
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    ),
                                    color = ObsidianColors.Platinum,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!option.trailingLabel.isNullOrBlank()) {
                                    Text(
                                        text = option.trailingLabel,
                                        style = tabularStyle(MaterialTheme.typography.labelMedium),
                                        color = ObsidianColors.Muted,
                                        maxLines = 1
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = ObsidianColors.Success,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            onSelect(option.value)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
