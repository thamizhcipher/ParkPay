package com.parkpay.ui.onboarding

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.validation.InputSanitizer
import com.parkpay.core.validation.ValidationResult
import com.parkpay.data.backup.DetectedLocalBackup
import com.parkpay.sms.SmsPermissionMonitor
import com.parkpay.ui.LocalBackupCheckState
import com.parkpay.ui.components.IconBadge
import com.parkpay.ui.components.LocalBackupRestoreSheet
import com.parkpay.ui.components.MinimalCard
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.components.PlatinumSwitch
import com.parkpay.ui.components.tabularStyle
import com.parkpay.ui.theme.ObsidianColors

@Composable
fun OnboardingScreen(
    backupCheckState: LocalBackupCheckState,
    onCheckLocalBackup: () -> Unit,
    onPickBackupFile: (Uri) -> Unit,
    onConfirmRestoreBackup: (DetectedLocalBackup) -> Unit,
    onDismissRestoreBackup: () -> Unit,
    onFinish: (
        defaultCurrency: String,
        smsEnabled: Boolean,
        notificationsEnabled: Boolean,
        starterCardNickname: String?,
        starterCardLast4: String?,
        starterStatementDay: Int,
        starterDueDay: Int,
        starterSourceName: String?,
        starterSetAsideName: String?
    ) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var showRestoreSheet by remember { mutableStateOf(false) }
    val selectedCurrency = "INR"
    var smsEnabled by remember {
        mutableStateOf(SmsPermissionMonitor.hasReceiveSmsPermission(context))
    }
    var notificationsEnabled by remember { mutableStateOf(false) }

    var cardName by remember { mutableStateOf("Primary Card") }
    var cardLast4 by remember { mutableStateOf("") }
    var statementDayText by remember { mutableStateOf("4") }
    var dueDayText by remember { mutableStateOf("19") }
    var setAsideName by remember { mutableStateOf("Savings Account") }
    var sourceName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsEnabled = granted
        step = 2
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsEnabled = granted
    }

    Scaffold(containerColor = ObsidianColors.Background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Background)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (step > 0) {
                LinearProgressIndicator(
                    progress = { step / 2f },
                    color = ObsidianColors.Platinum,
                    trackColor = ObsidianColors.SurfaceHighest,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn() + slideInHorizontally { it / 8 }) togetherWith
                        (fadeOut() + slideOutHorizontally { -it / 8 })
                },
                label = "onboardingStep"
            ) { activeStep ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (activeStep) {
                        0 -> WelcomeHeroStep(
                            onGetStarted = { step = 1 },
                            onRestoreClick = {
                                showRestoreSheet = true
                                onCheckLocalBackup()
                            }
                        )

                        1 -> {
                            Text(
                                text = "Automatic SMS capture",
                                style = MaterialTheme.typography.headlineLarge,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "Allowing SMS receive access lets ParkPay automatically track credit-card alerts as they arrive.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObsidianColors.Muted
                            )

                            MinimalCard {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconBadge(
                                        icon = Icons.Rounded.Sms,
                                        tint = ObsidianColors.OnSuccessContainer,
                                        backgroundColor = ObsidianColors.SuccessContainer,
                                        borderColor = ObsidianColors.Success.copy(alpha = 0.25f)
                                    )
                                    Column {
                                        Text(
                                            text = "RECEIVE_SMS only",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ObsidianColors.Platinum
                                        )
                                        Text(
                                            text = "Not your default SMS app, never sends SMS, and falls back to manual entry anytime.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ObsidianColors.Muted
                                        )
                                    }
                                }
                            }

                            MinimalCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Local purchase alerts",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ObsidianColors.Platinum
                                        )
                                        Text(
                                            text = "Notify when a card SMS is tracked",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ObsidianColors.Muted
                                        )
                                    }
                                    PlatinumSwitch(
                                        checked = notificationsEnabled,
                                        onCheckedChange = { enable ->
                                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                !SmsPermissionMonitor.hasNotificationPermission(context)
                                            ) {
                                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                notificationsEnabled = enable
                                            }
                                        }
                                    )
                                }
                            }

                            PlatinumPrimaryButton(
                                text = "Enable automatic SMS tracking",
                                onClick = {
                                    if (SmsPermissionMonitor.hasReceiveSmsPermission(context)) {
                                        smsEnabled = true
                                        step = 2
                                    } else {
                                        smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp
                            )

                            ObsidianSecondaryButton(
                                text = "Continue with manual entry only",
                                onClick = {
                                    smsEnabled = false
                                    step = 2
                                },
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp
                            )

                            TextButton(onClick = { step = 0 }) {
                                Text("Back", color = ObsidianColors.Muted)
                            }
                        }

                        else -> {
                            Text(
                                text = "Your card & bank account",
                                style = MaterialTheme.typography.headlineLarge,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "Works with any bank or card name. Add your credit card and the bank account where you park set-aside cash.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObsidianColors.Muted
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Rounded.CreditCard,
                                    tint = ObsidianColors.Platinum,
                                    backgroundColor = ObsidianColors.SurfaceHigh,
                                    borderColor = ObsidianColors.OutlineVariant
                                )
                                Text(
                                    text = "Credit Card",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ObsidianColors.Platinum
                                )
                            }

                            OutlinedTextField(
                                value = cardName,
                                onValueChange = { cardName = it; errorMessage = null },
                                label = { Text("Card nickname *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = cardLast4,
                                onValueChange = {
                                    if (it.length <= 4 && it.all { ch -> ch.isDigit() }) {
                                        cardLast4 = it
                                        errorMessage = null
                                    }
                                },
                                label = { Text("Last 4 digits *") },
                                supportingText = { Text("Never enter full card numbers, CVV, PIN, or expiry.") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(
                                    value = statementDayText,
                                    onValueChange = { if (it.length <= 2 && it.all { ch -> ch.isDigit() }) statementDayText = it },
                                    label = { Text("Bill day (1–31)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = dueDayText,
                                    onValueChange = { if (it.length <= 2 && it.all { ch -> ch.isDigit() }) dueDayText = it },
                                    label = { Text("Due day (1–31)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val sDayPreview = statementDayText.toIntOrNull()?.coerceIn(1, 31) ?: 4
                            val dDayPreview = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 19
                            Text(
                                text = "Current cycle: ${CycleResolver.previewCurrentCycle(sDayPreview, dDayPreview)}",
                                style = tabularStyle(MaterialTheme.typography.labelMedium),
                                fontWeight = FontWeight.Medium,
                                color = ObsidianColors.Success
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Rounded.AccountBalance,
                                    tint = ObsidianColors.OnSuccessContainer,
                                    backgroundColor = ObsidianColors.SuccessContainer,
                                    borderColor = ObsidianColors.Success.copy(alpha = 0.25f)
                                )
                                Text(
                                    text = "Bank Account",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ObsidianColors.Platinum
                                )
                            }

                            OutlinedTextField(
                                value = setAsideName,
                                onValueChange = { setAsideName = it; errorMessage = null },
                                label = { Text("Set-Aside account name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = sourceName,
                                onValueChange = { sourceName = it; errorMessage = null },
                                label = { Text("From account (optional, e.g. Salary)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (errorMessage != null) {
                                Text(
                                    text = errorMessage!!,
                                    color = ObsidianColors.Error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            PlatinumPrimaryButton(
                                text = "Start tracking",
                                onClick = {
                                    val cardCheck = InputSanitizer.sanitizeSafeLabel(cardName, "Card nickname")
                                    if (cardCheck is ValidationResult.Invalid) {
                                        errorMessage = cardCheck.message
                                        return@PlatinumPrimaryButton
                                    }
                                    if (cardLast4.trim().isEmpty()) {
                                        errorMessage = "Enter the last 4 digits of your card."
                                        return@PlatinumPrimaryButton
                                    }
                                    val last4Check = InputSanitizer.sanitizeLast4Hint(cardLast4)
                                    if (last4Check is ValidationResult.Invalid) {
                                        errorMessage = last4Check.message
                                        return@PlatinumPrimaryButton
                                    }
                                    val sDay = statementDayText.toIntOrNull() ?: -1
                                    val dDay = dueDayText.toIntOrNull() ?: -1
                                    val daysCheck = InputSanitizer.validateBillingDays(sDay, dDay)
                                    if (daysCheck is ValidationResult.Invalid) {
                                        errorMessage = daysCheck.message
                                        return@PlatinumPrimaryButton
                                    }
                                    val dstCheck = InputSanitizer.sanitizeSafeLabel(
                                        setAsideName,
                                        "Set-Aside account"
                                    )
                                    if (dstCheck is ValidationResult.Invalid) {
                                        errorMessage = dstCheck.message
                                        return@PlatinumPrimaryButton
                                    }
                                    val srcCheck = InputSanitizer.sanitizeSafeLabel(
                                        sourceName,
                                        "From account",
                                        allowEmpty = true
                                    )
                                    if (srcCheck is ValidationResult.Invalid) {
                                        errorMessage = srcCheck.message
                                        return@PlatinumPrimaryButton
                                    }

                                    onFinish(
                                        selectedCurrency,
                                        smsEnabled,
                                        notificationsEnabled,
                                        (cardCheck as ValidationResult.Valid).value,
                                        (last4Check as ValidationResult.Valid).value,
                                        sDay,
                                        dDay,
                                        (srcCheck as ValidationResult.Valid).value.takeIf { it.isNotBlank() },
                                        (dstCheck as ValidationResult.Valid).value
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(onClick = { step = 1 }) {
                                    Text("Back", color = ObsidianColors.Muted)
                                }
                                TextButton(
                                    onClick = {
                                        onFinish(
                                            selectedCurrency,
                                            smsEnabled,
                                            notificationsEnabled,
                                            null,
                                            null,
                                            4,
                                            19,
                                            null,
                                            null
                                        )
                                    }
                                ) {
                                    Text("Skip setup", color = ObsidianColors.Muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRestoreSheet) {
        LocalBackupRestoreSheet(
            backupCheckState = backupCheckState,
            onRetryCheck = onCheckLocalBackup,
            onPickBackupFile = onPickBackupFile,
            onConfirmRestore = onConfirmRestoreBackup,
            onDismiss = {
                showRestoreSheet = false
                onDismissRestoreBackup()
            }
        )
    }
}

@Composable
private fun WelcomeHeroStep(
    onGetStarted: () -> Unit,
    onRestoreClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Rounded.CreditCard,
                    tint = ObsidianColors.Platinum,
                    backgroundColor = ObsidianColors.SurfaceCard,
                    size = 34.dp,
                    iconSize = 17.dp,
                    borderColor = ObsidianColors.OutlineVariant
                )
                Text(
                    text = "ParkPay",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.Platinum
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ObsidianColors.SurfaceCard,
                border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
            ) {
                Text(
                    text = "Offline · INR ₹",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.Muted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        WelcomeCardStackPreview()

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Park every rupee\nbefore the bill lands.",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ObsidianColors.Platinum
            )
            Text(
                text = "Track credit card spends and reserve cash into your savings account—privately on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = ObsidianColors.Muted
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WelcomeFeatureRow(
                icon = Icons.Rounded.Sms,
                iconTint = ObsidianColors.Platinum,
                iconBg = ObsidianColors.SurfaceHigh,
                iconBorder = ObsidianColors.OutlineVariant,
                title = "On-device SMS capture",
                subtitle = "Detects spends and refunds without bank logins"
            )
            HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant.copy(alpha = 0.6f))
            WelcomeFeatureRow(
                icon = Icons.Rounded.Savings,
                iconTint = ObsidianColors.OnSuccessContainer,
                iconBg = ObsidianColors.SuccessContainer,
                iconBorder = ObsidianColors.Success.copy(alpha = 0.3f),
                title = "Cycle-by-cycle clarity",
                subtitle = "See what is parked versus left to set aside"
            )
            HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant.copy(alpha = 0.6f))
            WelcomeFeatureRow(
                icon = Icons.Rounded.Lock,
                iconTint = ObsidianColors.Platinum,
                iconBg = ObsidianColors.SurfaceHigh,
                iconBorder = ObsidianColors.OutlineVariant,
                title = "100% offline & private",
                subtitle = "Your ledger never leaves your device"
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlatinumPrimaryButton(
                text = "Get started",
                onClick = onGetStarted,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp
            )
            ObsidianSecondaryButton(
                text = "Restore local backup",
                onClick = onRestoreClick,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp
            )
        }
    }
}

@Composable
private fun WelcomeCardStackPreview() {
    val glassBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF1D2028),
            ObsidianColors.SurfaceCard
        ),
        start = Offset(0f, 0f),
        end = Offset(700f, 360f)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(82.dp),
            shape = RoundedCornerShape(16.dp),
            color = ObsidianColors.SurfaceLow,
            border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "Everyday Card",
                    style = MaterialTheme.typography.titleSmall,
                    color = ObsidianColors.Muted
                )
                Text(
                    text = "••8812",
                    style = tabularStyle(MaterialTheme.typography.bodySmall),
                    color = ObsidianColors.Muted
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.16f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(glassBrush)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Travel Visa",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "••4321",
                                style = tabularStyle(MaterialTheme.typography.bodySmall),
                                color = ObsidianColors.Muted
                            )
                        }
                        Text(
                            text = "18 Oct – 17 Nov",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Muted
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.SuccessContainer,
                        border = BorderStroke(1.dp, ObsidianColors.Success.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "100% parked",
                            style = tabularStyle(MaterialTheme.typography.labelMedium),
                            color = ObsidianColors.OnSuccessContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                                append("Set aside ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = ObsidianColors.Platinum,
                                    fontWeight = FontWeight.SemiBold
                                )
                            ) {
                                append("₹31,200")
                            }
                        },
                        style = tabularStyle(MaterialTheme.typography.bodySmall)
                    )
                    Text(
                        text = "₹0 left",
                        style = tabularStyle(MaterialTheme.typography.labelLarge),
                        color = ObsidianColors.Success
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.Success)
                )
            }
        }
    }
}

@Composable
private fun WelcomeFeatureRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    iconBorder: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(
            icon = icon,
            tint = iconTint,
            backgroundColor = iconBg,
            size = 36.dp,
            iconSize = 18.dp,
            borderColor = iconBorder
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ObsidianColors.Platinum
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )
        }
    }
}
