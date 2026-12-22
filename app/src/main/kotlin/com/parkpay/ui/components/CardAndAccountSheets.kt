package com.parkpay.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.validation.InputSanitizer
import com.parkpay.core.validation.ValidationResult
import com.parkpay.ui.theme.ObsidianColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CardEditorSheet(
    existing: Card?,
    onDismiss: () -> Unit,
    onCreate: (
        nickname: String,
        networkTag: String?,
        last4Hint: String?,
        statementDay: Int,
        dueDay: Int,
        colorArgb: Long,
        optionalSenderToken: String?
    ) -> Unit,
    onUpdate: (Card) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nickname by remember { mutableStateOf(existing?.nickname.orEmpty()) }
    var last4 by remember { mutableStateOf(existing?.last4Hint.orEmpty()) }
    var networkTag by remember { mutableStateOf(existing?.networkTag.orEmpty()) }
    var statementDayText by remember { mutableStateOf((existing?.statementDay ?: 4).toString()) }
    var dueDayText by remember { mutableStateOf((existing?.dueDay ?: 19).toString()) }
    var colorArgb by remember {
        mutableLongStateOf(existing?.colorArgb ?: ObsidianColors.CardAccentPalette.first())
    }
    var showAdvanced by remember { mutableStateOf(false) }
    var senderToken by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val parsedStmt = statementDayText.toIntOrNull()?.coerceIn(1, 31) ?: 4
    val parsedDue = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 19
    val livePreview = remember(parsedStmt, parsedDue) {
        CycleResolver.previewCurrentCycle(parsedStmt, parsedDue)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum,
        scrimColor = ObsidianColors.Scrim,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(ObsidianColors.SurfaceBright, RoundedCornerShape(999.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            Text(
                text = if (existing == null) "Add credit card" else "Edit credit card",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )

            OutlinedTextField(
                value = nickname,
                onValueChange = {
                    nickname = it
                    errorMessage = null
                },
                label = { Text("Card nickname * (e.g. Travel Visa)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = last4,
                onValueChange = { input ->
                    if (input.length <= 4 && input.all { it.isDigit() }) {
                        last4 = input
                        errorMessage = null
                    }
                },
                label = { Text("Last 4 digits * (for SMS matching)") },
                supportingText = { Text("Never enter full card numbers, CVV, PIN, or expiry.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = statementDayText,
                    onValueChange = { v ->
                        if (v.length <= 2 && v.all { it.isDigit() }) {
                            statementDayText = v
                            errorMessage = null
                        }
                    },
                    label = { Text("Bill day (1–31)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dueDayText,
                    onValueChange = { v ->
                        if (v.length <= 2 && v.all { it.isDigit() }) {
                            dueDayText = v
                            errorMessage = null
                        }
                    },
                    label = { Text("Due day (1–31)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            MinimalCard(containerColor = ObsidianColors.SurfaceLow, contentPadding = 12.dp) {
                Text(
                    text = "Cycle preview",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.Muted
                )
                Text(
                    text = livePreview,
                    style = tabularStyle(MaterialTheme.typography.bodyMedium),
                    fontWeight = FontWeight.Medium,
                    color = ObsidianColors.Platinum
                )
            }

            Text(
                text = "Network (optional)",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.Muted
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Visa", "Mastercard", "RuPay", "Amex", "Other").forEach { tag ->
                    val selected = networkTag == tag
                    Surface(
                        onClick = { networkTag = if (networkTag == tag) "" else tag },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) ObsidianColors.Platinum else ObsidianColors.SurfaceHigh,
                        border = if (selected) null else BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) ObsidianColors.OnPlatinum else ObsidianColors.Muted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Text(
                text = "Card finish",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.Muted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ObsidianColors.CardAccentPalette.forEach { color ->
                    val selected = colorArgb == color
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, ObsidianColors.Platinum, CircleShape)
                                } else {
                                    Modifier.border(1.dp, ObsidianColors.OutlineVariant, CircleShape)
                                }
                            )
                            .clickable { colorArgb = color }
                    )
                }
            }

            if (existing == null) {
                TextButton(onClick = { showAdvanced = !showAdvanced }) {
                    Text(
                        text = if (showAdvanced) "Hide advanced matching" else "Advanced SMS matching (optional)",
                        color = ObsidianColors.Platinum
                    )
                }
                AnimatedVisibility(visible = showAdvanced) {
                    OutlinedTextField(
                        value = senderToken,
                        onValueChange = {
                            senderToken = it.uppercase()
                            errorMessage = null
                        },
                        label = { Text("Sender header token (optional)") },
                        supportingText = {
                            Text("Only needed if your card SMS omits last-4 digits (e.g. XYZCRD).")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = ObsidianColors.Error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ObsidianSecondaryButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.4f)
                )
                PlatinumPrimaryButton(
                    text = "Save card",
                    onClick = {
                        val nameRes = InputSanitizer.sanitizeSafeLabel(nickname, "Card nickname")
                        if (nameRes is ValidationResult.Invalid) {
                            errorMessage = nameRes.message
                            return@PlatinumPrimaryButton
                        }
                        if (last4.trim().isEmpty()) {
                            errorMessage = "Enter the last 4 digits of your card."
                            return@PlatinumPrimaryButton
                        }
                        val last4Res = InputSanitizer.sanitizeLast4Hint(last4)
                        if (last4Res is ValidationResult.Invalid) {
                            errorMessage = last4Res.message
                            return@PlatinumPrimaryButton
                        }
                        val sDay = statementDayText.toIntOrNull() ?: -1
                        val dDay = dueDayText.toIntOrNull() ?: -1
                        val daysRes = InputSanitizer.validateBillingDays(sDay, dDay)
                        if (daysRes is ValidationResult.Invalid) {
                            errorMessage = daysRes.message
                            return@PlatinumPrimaryButton
                        }
                        val tokenRes = InputSanitizer.sanitizeSenderToken(senderToken)
                        if (tokenRes is ValidationResult.Invalid) {
                            errorMessage = tokenRes.message
                            return@PlatinumPrimaryButton
                        }

                        val validName = (nameRes as ValidationResult.Valid).value
                        val validLast4 = (last4Res as ValidationResult.Valid).value
                        val validToken = (tokenRes as ValidationResult.Valid).value
                        val cleanTag = networkTag.trim().takeIf { it.isNotEmpty() }

                        if (existing == null) {
                            onCreate(validName, cleanTag, validLast4, sDay, dDay, colorArgb, validToken)
                        } else {
                            onUpdate(
                                existing.copy(
                                    nickname = validName,
                                    networkTag = cleanTag,
                                    last4Hint = validLast4,
                                    statementDay = sDay,
                                    dueDay = dDay,
                                    colorArgb = colorArgb
                                )
                            )
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(0.6f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountEditorSheet(
    existing: Account?,
    defaultCurrencyCode: String,
    onDismiss: () -> Unit,
    onCreate: (nickname: String, kind: AccountKind, currency: String) -> Unit,
    onUpdate: (Account) -> Unit,
    onToggleArchived: ((Account) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nickname by remember { mutableStateOf(existing?.nickname.orEmpty()) }
    var isSetAsideAccount by remember {
        mutableStateOf(existing?.kind?.let { it == AccountKind.SET_ASIDE } ?: true)
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum,
        scrimColor = ObsidianColors.Scrim,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(ObsidianColors.SurfaceBright, RoundedCornerShape(999.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (existing == null) "Add bank account" else "Edit bank account",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )

            OutlinedTextField(
                value = nickname,
                onValueChange = {
                    nickname = it
                    errorMessage = null
                },
                label = {
                    Text(
                        if (isSetAsideAccount) {
                            "Account name (e.g. Savings Account)"
                        } else {
                            "Account name (e.g. Salary Account)"
                        }
                    )
                },
                supportingText = { Text("Never enter account numbers or logins.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            MinimalCard(containerColor = ObsidianColors.SurfaceLow, contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Use as Set-Aside account",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.Platinum
                        )
                        Text(
                            text = if (isSetAsideAccount) {
                                "Money you park for card bills goes here"
                            } else {
                                "Optional source account where money moves from"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.Muted
                        )
                    }
                    PlatinumSwitch(
                        checked = isSetAsideAccount,
                        onCheckedChange = { isSetAsideAccount = it }
                    )
                }
            }

            if (errorMessage != null) {
                Text(errorMessage!!, color = ObsidianColors.Error, style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ObsidianSecondaryButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.4f)
                )
                PlatinumPrimaryButton(
                    text = "Save account",
                    onClick = {
                        val nameRes = InputSanitizer.sanitizeSafeLabel(nickname, "Account name")
                        if (nameRes is ValidationResult.Invalid) {
                            errorMessage = nameRes.message
                            return@PlatinumPrimaryButton
                        }
                        val validName = (nameRes as ValidationResult.Valid).value
                        val kind = if (isSetAsideAccount) AccountKind.SET_ASIDE else AccountKind.SOURCE
                        if (existing == null) {
                            onCreate(validName, kind, defaultCurrencyCode)
                        } else {
                            onUpdate(
                                existing.copy(
                                    nickname = validName,
                                    kind = kind,
                                    defaultCurrency = defaultCurrencyCode
                                )
                            )
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(0.6f)
                )
            }

            if (existing != null && onToggleArchived != null) {
                TextButton(
                    onClick = {
                        onToggleArchived(existing)
                        onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = if (existing.archived) "Restore account" else "Archive account",
                        color = ObsidianColors.Muted
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CardRuleEditorSheet(
    activeCards: List<Card>,
    initialCardId: String?,
    onDismiss: () -> Unit,
    onSave: (cardId: String, last4Hint: String?, senderToken: String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCardId by remember {
        mutableStateOf(initialCardId ?: activeCards.firstOrNull()?.id)
    }
    var last4 by remember { mutableStateOf("") }
    var senderToken by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum,
        scrimColor = ObsidianColors.Scrim,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(ObsidianColors.SurfaceBright, RoundedCornerShape(999.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Add card matching rule",
                style = MaterialTheme.typography.headlineMedium,
                color = ObsidianColors.Platinum
            )

            Text(
                text = "Target card",
                style = MaterialTheme.typography.labelMedium,
                color = ObsidianColors.Muted
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeCards.forEach { card ->
                    val selected = selectedCardId == card.id
                    Surface(
                        onClick = { selectedCardId = card.id },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) ObsidianColors.Platinum else ObsidianColors.SurfaceHigh,
                        border = if (selected) null else BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Text(
                            text = card.nickname,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) ObsidianColors.OnPlatinum else ObsidianColors.Muted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = last4,
                onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) last4 = it },
                label = { Text("Last 4 digits (e.g. 4321)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = senderToken,
                onValueChange = { senderToken = it.uppercase() },
                label = { Text("Advanced (optional): Sender header token") },
                supportingText = {
                    Text("Use if your bank omits last-4 digits in SMS (e.g. XYZCRD).")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Text(errorMessage!!, color = ObsidianColors.Error, style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ObsidianSecondaryButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.4f)
                )
                PlatinumPrimaryButton(
                    text = "Save rule",
                    onClick = {
                        val cid = selectedCardId
                        if (cid == null) {
                            errorMessage = "Create a card first."
                            return@PlatinumPrimaryButton
                        }
                        val last4Res = InputSanitizer.sanitizeLast4Hint(last4)
                        if (last4Res is ValidationResult.Invalid) {
                            errorMessage = last4Res.message
                            return@PlatinumPrimaryButton
                        }
                        val tokenRes = InputSanitizer.sanitizeSenderToken(senderToken)
                        if (tokenRes is ValidationResult.Invalid) {
                            errorMessage = tokenRes.message
                            return@PlatinumPrimaryButton
                        }
                        val validLast4 = (last4Res as ValidationResult.Valid).value
                        val validToken = (tokenRes as ValidationResult.Valid).value
                        if (validLast4 == null && validToken == null) {
                            errorMessage = "Enter last 4 digits, a sender token, or both."
                            return@PlatinumPrimaryButton
                        }
                        onSave(cid, validLast4, validToken)
                        onDismiss()
                    },
                    modifier = Modifier.weight(0.6f)
                )
            }
        }
    }
}
