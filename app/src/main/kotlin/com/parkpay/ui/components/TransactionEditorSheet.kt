package com.parkpay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.validation.InputSanitizer
import com.parkpay.core.validation.ValidationResult
import com.parkpay.ui.theme.ObsidianColors
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorSheet(
    existing: CardTransaction?,
    defaultCurrencyCode: String,
    activeCards: List<Card>,
    allCycles: List<CardCycle> = emptyList(),
    coveredMinor: Long = 0L,
    coverage: TransactionCoverage? = null,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        cardId: String?,
        kind: TransactionKind,
        amountMinor: Long,
        currencyCode: String,
        merchant: String,
        note: String,
        status: TransactionStatus,
        occurredAtMs: Long,
        explicitCycleKey: String?
    ) -> Unit,
    onSetAsidePurchase: ((CardTransaction) -> Unit)? = null,
    onUnsetAsidePurchase: ((CardTransaction) -> Unit)? = null,
    onDelete: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currencyCode = existing?.currencyCode ?: defaultCurrencyCode
    var kind by remember { mutableStateOf(existing?.kind ?: TransactionKind.PURCHASE) }
    var amountText by remember {
        mutableStateOf(
            existing?.let { CurrencyCatalog.minorToEditableString(it.amountMinor, it.currencyCode) }
                .orEmpty()
        )
    }
    var merchant by remember { mutableStateOf(existing?.displayMerchant().orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var selectedCardId by remember {
        mutableStateOf(if (existing != null) existing.cardId else activeCards.firstOrNull()?.id)
    }
    var status by remember { mutableStateOf(existing?.status ?: TransactionStatus.CONFIRMED) }
    var occurredAtMs by remember { mutableLongStateOf(existing?.occurredAtMs ?: System.currentTimeMillis()) }
    val existingCycleKey = remember(existing?.cycleId, allCycles) {
        existing?.cycleId?.let { cid -> allCycles.firstOrNull { it.id == cid }?.cycleKey }
    }
    var selectedCycleKey by remember { mutableStateOf(existingCycleKey) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val selectedCard = activeCards.firstOrNull { it.id == selectedCardId }
    val candidateWindows = remember(selectedCard, occurredAtMs, existingCycleKey) {
        if (selectedCard == null) {
            emptyList()
        } else {
            val baseWindow = CycleResolver.resolveWindow(
                statementDay = selectedCard.statementDay,
                dueDay = selectedCard.dueDay,
                epochMs = occurredAtMs
            )
            val txDate = Instant.ofEpochMilli(occurredAtMs)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
            val daysUntilBill = ChronoUnit.DAYS.between(txDate, baseWindow.billDate)
            val daysSinceStart = ChronoUnit.DAYS.between(baseWindow.startDate, txDate)
            val existingWindow = existingCycleKey?.let { key ->
                runCatching { YearMonth.parse(key) }.getOrNull()?.let { ym ->
                    CycleResolver.windowForBillMonth(
                        statementDay = selectedCard.statementDay,
                        dueDay = selectedCard.dueDay,
                        billMonth = ym
                    )
                }
            }
            val nearCloseBoundary = daysUntilBill in 0L..3L
            val nearOpenBoundary = daysSinceStart in 0L..2L
            val hasExistingOverride = existingWindow != null && existingWindow.cycleKey != baseWindow.cycleKey

            if (!nearCloseBoundary && !nearOpenBoundary && !hasExistingOverride) {
                emptyList()
            } else {
                val baseMonth = YearMonth.parse(baseWindow.cycleKey)
                val nextWindow = if (nearCloseBoundary) {
                    CycleResolver.windowForBillMonth(
                        statementDay = selectedCard.statementDay,
                        dueDay = selectedCard.dueDay,
                        billMonth = baseMonth.plusMonths(1)
                    )
                } else {
                    null
                }
                val prevWindow = if (nearOpenBoundary) {
                    CycleResolver.windowForBillMonth(
                        statementDay = selectedCard.statementDay,
                        dueDay = selectedCard.dueDay,
                        billMonth = baseMonth.minusMonths(1)
                    )
                } else {
                    null
                }
                listOfNotNull(existingWindow, prevWindow, baseWindow, nextWindow)
                    .distinctBy { it.cycleKey }
                    .sortedBy { it.billDate }
            }
        }
    }
    val effectiveCycleKey = when {
        candidateWindows.isEmpty() -> selectedCard?.let {
            CycleResolver.resolveWindow(it.statementDay, it.dueDay, occurredAtMs).cycleKey
        }
        selectedCycleKey != null && candidateWindows.any { it.cycleKey == selectedCycleKey } -> selectedCycleKey
        else -> selectedCard?.let {
            CycleResolver.resolveWindow(it.statementDay, it.dueDay, occurredAtMs).cycleKey
        }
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
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Compact header with title and accessible close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existing == null) "Add transaction" else "Edit transaction",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ObsidianColors.Platinum,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.Muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 2. Purchase / Refund segmented control
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        TransactionKind.PURCHASE to "Purchase",
                        TransactionKind.REFUND to "Refund"
                    ).forEach { (item, label) ->
                        val selected = kind == item
                        Surface(
                            onClick = { kind = item },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) ObsidianColors.SurfaceHigh else Color.Transparent
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) ObsidianColors.Platinum else ObsidianColors.Muted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Prominent editable transaction amount
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceHigh
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Amount ($currencyCode)",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = ObsidianColors.Muted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = CurrencyCatalog.specFor(currencyCode).symbol,
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp),
                            color = ObsidianColors.Muted
                        )
                        BasicTextField(
                            value = amountText,
                            onValueChange = {
                                amountText = it
                                errorMessage = null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            cursorBrush = SolidColor(ObsidianColors.Platinum),
                            textStyle = tabularStyle(
                                MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ObsidianColors.Platinum
                                )
                            ),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (amountText.isEmpty()) {
                                    Text(
                                        text = "0",
                                        style = tabularStyle(
                                            MaterialTheme.typography.headlineMedium.copy(
                                                fontSize = 34.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ObsidianColors.Muted.copy(alpha = 0.45f)
                                            )
                                        )
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }
            }

            // 4. Merchant input
            ObsidianTextInputField(
                label = "Merchant",
                value = merchant,
                onValueChange = {
                    merchant = it
                    errorMessage = null
                },
                placeholder = "Store or description"
            )

            // 5. Credit card dropdown (scales cleanly across arbitrary card counts)
            val cardOptions = remember(activeCards) {
                activeCards.map { card ->
                    ObsidianDropdownOption<String?>(
                        value = card.id,
                        label = card.nickname,
                        trailingLabel = card.last4Hint?.takeIf { it.isNotBlank() }?.let { "•••• $it" },
                        dotColor = Color(card.colorArgb)
                    )
                } + ObsidianDropdownOption<String?>(
                    value = null,
                    label = "Unassigned"
                )
            }
            ObsidianDropdownField(
                label = "Credit card",
                selectedLabel = selectedCard?.nickname ?: "Unassigned",
                options = cardOptions,
                selectedValue = selectedCardId,
                onSelect = { chosenId ->
                    selectedCardId = chosenId
                    selectedCycleKey = null
                },
                leadingDotColor = selectedCard?.let { Color(it.colorArgb) },
                trailingBadge = selectedCard?.last4Hint?.takeIf { it.isNotBlank() }?.let { "•••• $it" }
            )

            if (candidateWindows.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Billing cycle",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = ObsidianColors.Muted
                    )
                    Text(
                        text = "Near statement cut-off · choose which bill includes this spend",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = ObsidianColors.Muted
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        candidateWindows.forEach { window ->
                            val selected = effectiveCycleKey == window.cycleKey
                            val rangeText = formatCycleRangeDayFirst(
                                window.startDate.toEpochDay(),
                                window.billDate.toEpochDay()
                            )
                            Surface(
                                onClick = { selectedCycleKey = window.cycleKey },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) ObsidianColors.Platinum else ObsidianColors.SurfaceHigh
                            ) {
                                Text(
                                    text = rangeText,
                                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                                    color = if (selected) ObsidianColors.OnPlatinum else ObsidianColors.Muted,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 6. Date and transaction status in a responsive two-column layout
            val statusOptions = remember {
                listOf(
                    ObsidianDropdownOption(TransactionStatus.CONFIRMED, "Confirmed"),
                    ObsidianDropdownOption(TransactionStatus.NEEDS_REVIEW, "Review"),
                    ObsidianDropdownOption(TransactionStatus.IGNORED, "Ignored")
                )
            }
            val effectiveStatus = if (existing == null) TransactionStatus.CONFIRMED else status
            val effectiveStatusLabel = statusOptions.firstOrNull { it.value == effectiveStatus }?.label ?: "Confirmed"
            val fontScale = LocalDensity.current.fontScale

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackFields = maxWidth < 300.dp || fontScale > 1.35f
                if (stackFields) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DatePickerField(
                            label = "Date",
                            selectedEpochMs = occurredAtMs,
                            onDateSelected = {
                                occurredAtMs = it
                                selectedCycleKey = null
                            }
                        )
                        ObsidianDropdownField(
                            label = "Status",
                            selectedLabel = effectiveStatusLabel,
                            options = statusOptions,
                            selectedValue = effectiveStatus,
                            onSelect = { status = it },
                            enabled = existing != null
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        DatePickerField(
                            label = "Date",
                            selectedEpochMs = occurredAtMs,
                            onDateSelected = {
                                occurredAtMs = it
                                selectedCycleKey = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ObsidianDropdownField(
                            label = "Status",
                            selectedLabel = effectiveStatusLabel,
                            options = statusOptions,
                            selectedValue = effectiveStatus,
                            onSelect = { status = it },
                            enabled = existing != null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 7. Optional note input
            ObsidianTextInputField(
                label = "Note",
                value = note,
                onValueChange = {
                    note = it
                    errorMessage = null
                },
                placeholder = "Optional note"
            )

            // 8. Dedicated compact allocation section (when editing existing entry)
            val isCyclePaid = remember(existing?.cycleId, allCycles) {
                existing?.cycleId?.let { cid -> allCycles.firstOrNull { it.id == cid }?.isPaid } == true
            }
            if (existing != null) {
                TransactionAllocationSection(
                    transaction = existing,
                    coveredMinor = coveredMinor,
                    coverage = coverage,
                    isCyclePaid = isCyclePaid,
                    onReleaseClick = if (coveredMinor > 0L && onUnsetAsidePurchase != null) {
                        {
                            onDismiss()
                            onUnsetAsidePurchase(existing)
                        }
                    } else {
                        null
                    },
                    onSetAsideClick = if (
                        onSetAsidePurchase != null &&
                        (existing.amountMinor - coveredMinor) > 0L
                    ) {
                        {
                            onDismiss()
                            onSetAsidePurchase(existing)
                        }
                    } else {
                        null
                    }
                )
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = ObsidianColors.Error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // 9. Primary Save action (prominent over secondary allocation actions)
            Button(
                onClick = {
                    val minor = CurrencyCatalog.parsePositiveMinor(amountText, currencyCode)
                    if (minor == null) {
                        errorMessage = "Enter a valid positive amount."
                        return@Button
                    }
                    val merchantCheck = InputSanitizer.sanitizeSafeLabel(merchant, "Merchant")
                    if (merchantCheck is ValidationResult.Invalid) {
                        errorMessage = merchantCheck.message
                        return@Button
                    }
                    val noteCheck = InputSanitizer.sanitizeSafeLabel(
                        note,
                        "Note",
                        allowEmpty = true,
                        maxLength = 120
                    )
                    if (noteCheck is ValidationResult.Invalid) {
                        errorMessage = noteCheck.message
                        return@Button
                    }

                    val finalStatus = if (existing == null) TransactionStatus.CONFIRMED else status
                    onSave(
                        existing?.id,
                        selectedCardId,
                        kind,
                        minor,
                        currencyCode,
                        (merchantCheck as ValidationResult.Valid).value,
                        (noteCheck as ValidationResult.Valid).value,
                        finalStatus,
                        occurredAtMs,
                        effectiveCycleKey
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianColors.Platinum,
                    contentColor = ObsidianColors.OnPlatinum
                ),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                Text(
                    text = if (existing == null) "Save transaction" else "Save changes",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1
                )
            }

            // 10. Secondary destructive Delete transaction action
            if (existing != null && onDelete != null) {
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = ObsidianColors.Error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Delete transaction",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianColors.Error
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = ObsidianColors.SurfaceCard,
            titleContentColor = ObsidianColors.Platinum,
            textContentColor = ObsidianColors.Muted,
            title = { Text("Delete transaction?") },
            text = {
                Text(
                    buildString {
                        append("Delete \"${existing.displayMerchant()}\" (${CurrencyCatalog.formatMinor(existing.amountMinor, existing.currencyCode)})?")
                        if (coveredMinor > 0L) {
                            append("\n\nExisting set-aside transfer records stay in your ledger and rebalance across your cycle.")
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existing.id)
                        onDismiss()
                    }
                ) {
                    Text("Delete", color = ObsidianColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = ObsidianColors.Muted)
                }
            }
        )
    }
}

@Composable
private fun TransactionAllocationSection(
    transaction: CardTransaction,
    coveredMinor: Long,
    coverage: TransactionCoverage?,
    isCyclePaid: Boolean,
    onReleaseClick: (() -> Unit)?,
    onSetAsideClick: (() -> Unit)?
) {
    val isRefund = transaction.kind == TransactionKind.REFUND || coverage == TransactionCoverage.ADJUSTED
    val parkedMinor = coveredMinor.coerceAtLeast(0L)
    val remainingMinor = (transaction.amountMinor - parkedMinor).coerceAtLeast(0L)
    val eligibleActivePurchase = !isCyclePaid &&
        !isRefund &&
        transaction.kind == TransactionKind.PURCHASE &&
        transaction.status == TransactionStatus.CONFIRMED &&
        transaction.cycleId != null

    val (badgeLabel, badgeColor) = when {
        isRefund -> "Adjusted" to ObsidianColors.Platinum
        isCyclePaid -> "Settled" to ObsidianColors.Muted
        !eligibleActivePurchase -> "Unavailable" to ObsidianColors.Muted
        remainingMinor == 0L -> "Set aside" to ObsidianColors.Success
        parkedMinor > 0L -> "Partially set aside" to ObsidianColors.Warning
        else -> "Pending" to ObsidianColors.Warning
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.SurfaceLow
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Allocation",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                    color = ObsidianColors.Muted
                )
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = badgeColor
                )
            }

            when {
                isRefund -> {
                    Text(
                        text = "Refund adjusts this cycle's net bill total by ${CurrencyCatalog.formatMinor(transaction.amountMinor, transaction.currencyCode)}.",
                        style = tabularStyle(MaterialTheme.typography.bodySmall),
                        color = ObsidianColors.Muted
                    )
                }

                isCyclePaid -> {
                    Text(
                        text = "Allocated: ${CurrencyCatalog.formatMinor(parkedMinor, transaction.currencyCode)} · Cycle marked paid (mark unpaid in Activity to modify).",
                        style = tabularStyle(MaterialTheme.typography.bodySmall),
                        color = ObsidianColors.Muted
                    )
                }

                !eligibleActivePurchase -> {
                    Text(
                        text = if (transaction.status == TransactionStatus.IGNORED) {
                            "Ignored transactions are excluded from set-aside allocations."
                        } else {
                            "Assign a card and set status to Confirmed to allocate funds for this purchase."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }

                else -> {
                    val fontScale = LocalDensity.current.fontScale
                    val progressFraction = (parkedMinor.toFloat() / transaction.amountMinor.coerceAtLeast(1L).toFloat())
                        .coerceIn(0f, 1f)

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackMetrics = maxWidth < 250.dp || fontScale > 1.35f
                        if (stackMetrics) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Allocated: ${CurrencyCatalog.formatMinor(parkedMinor, transaction.currencyCode)}",
                                    style = tabularStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)),
                                    color = if (parkedMinor > 0L) ObsidianColors.Success else ObsidianColors.Muted
                                )
                                Text(
                                    text = "Remaining: ${CurrencyCatalog.formatMinor(remainingMinor, transaction.currencyCode)}",
                                    style = tabularStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)),
                                    color = if (remainingMinor > 0L) ObsidianColors.Warning else ObsidianColors.Success
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Allocated: ${CurrencyCatalog.formatMinor(parkedMinor, transaction.currencyCode)}",
                                    style = tabularStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)),
                                    color = if (parkedMinor > 0L) ObsidianColors.Success else ObsidianColors.Muted
                                )
                                Text(
                                    text = "Remaining: ${CurrencyCatalog.formatMinor(remainingMinor, transaction.currencyCode)}",
                                    style = tabularStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)),
                                    color = if (remainingMinor > 0L) ObsidianColors.Warning else ObsidianColors.Success
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ObsidianColors.OutlineVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(ObsidianColors.Success)
                        )
                    }

                    val showRelease = parkedMinor > 0L && onReleaseClick != null
                    val showSetAside = remainingMinor > 0L && onSetAsideClick != null
                    if (showRelease || showSetAside) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val stackButtons = (showRelease && showSetAside) && (maxWidth < 290.dp || fontScale > 1.3f)
                            val setAsideLabel = "Set aside ${CurrencyCatalog.formatMinor(remainingMinor, transaction.currencyCode)}"
                            if (stackButtons) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (showRelease) {
                                        AllocationSecondaryButton(
                                            text = "Release",
                                            icon = Icons.AutoMirrored.Rounded.Undo,
                                            contentColor = ObsidianColors.Platinum,
                                            borderColor = ObsidianColors.OutlineVariant,
                                            onClick = onReleaseClick!!,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (showSetAside) {
                                        AllocationSecondaryButton(
                                            text = setAsideLabel,
                                            icon = Icons.Rounded.Savings,
                                            contentColor = ObsidianColors.Success,
                                            borderColor = ObsidianColors.Success.copy(alpha = 0.35f),
                                            onClick = onSetAsideClick!!,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (showRelease) {
                                        AllocationSecondaryButton(
                                            text = "Release",
                                            icon = Icons.AutoMirrored.Rounded.Undo,
                                            contentColor = ObsidianColors.Platinum,
                                            borderColor = ObsidianColors.OutlineVariant,
                                            onClick = onReleaseClick!!,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (showSetAside) {
                                        AllocationSecondaryButton(
                                            text = setAsideLabel,
                                            icon = Icons.Rounded.Savings,
                                            contentColor = ObsidianColors.Success,
                                            borderColor = ObsidianColors.Success.copy(alpha = 0.35f),
                                            onClick = onSetAsideClick!!,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllocationSecondaryButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.SurfaceHigh,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = tabularStyle(MaterialTheme.typography.labelLarge),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
