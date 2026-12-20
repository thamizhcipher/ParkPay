package com.parkpay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.core.model.Account
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.validation.InputSanitizer
import com.parkpay.core.validation.ValidationResult
import com.parkpay.ui.theme.ObsidianColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferEditorSheet(
    defaultCurrencyCode: String,
    sourceAccounts: List<Account>,
    setAsideAccounts: List<Account>,
    unpaidCycles: List<CycleSummary>,
    preselectedCycleId: String?,
    preselectedTransaction: CardTransaction? = null,
    preselectedRemainingMinor: Long? = null,
    existingTransfer: SetAsideTransfer? = null,
    allTransactions: List<CardTransaction> = emptyList(),
    onDismiss: () -> Unit,
    onCreateMissingAccount: () -> Unit,
    onSaveTransfer: (
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String?
    ) -> Unit,
    onUpdateTransfer: ((
        transferId: String,
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String?
    ) -> Unit)? = null,
    onDeleteTransfer: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = existingTransfer != null
    val effectiveCycleId = preselectedTransaction?.cycleId
        ?: preselectedCycleId
        ?: existingTransfer?.allocations?.firstOrNull()?.cardCycleId

    val anchorCardId = remember(effectiveCycleId, unpaidCycles) {
        unpaidCycles.firstOrNull { it.cycle.id == effectiveCycleId }?.card?.id
    }
    val scopedCycles = remember(unpaidCycles, anchorCardId) {
        val matching = if (anchorCardId != null) {
            unpaidCycles.filter { it.card.id == anchorCardId && !it.cycle.isPaid }
        } else {
            unpaidCycles.filter { !it.cycle.isPaid }
        }
        // Keep only the card's current active cycles (at most 2: billed + current), never stale old cycles.
        if (anchorCardId != null && matching.size > 2) {
            matching.sortedByDescending { it.cycle.billEpochDay }
                .take(2)
                .sortedBy { it.cycle.billEpochDay }
        } else {
            matching
        }
    }

    val initialCycle = scopedCycles.firstOrNull { it.cycle.id == effectiveCycleId }
        ?: scopedCycles.firstOrNull { summary ->
            summary.totalsByCurrency.any { it.remainingToSetAsideMinor > 0L }
        }
        ?: scopedCycles.firstOrNull()

    val currencyCode = existingTransfer?.currencyCode
        ?: preselectedTransaction?.currencyCode
        ?: defaultCurrencyCode

    var fromAccountId by remember {
        mutableStateOf(
            if (isEditing) existingTransfer?.fromAccountId else sourceAccounts.firstOrNull()?.id
        )
    }
    var toAccountId by remember {
        mutableStateOf(existingTransfer?.toAccountId ?: setAsideAccounts.firstOrNull()?.id)
    }
    var splitMode by remember {
        mutableStateOf((existingTransfer?.allocations?.size ?: 0) > 1)
    }

    var showDstMenu by remember { mutableStateOf(false) }
    var showSrcMenu by remember { mutableStateOf(false) }
    var showCycleMenu by remember { mutableStateOf(false) }
    var showTargetMenu by remember { mutableStateOf(false) }
    var showAutoInfo by remember { mutableStateOf(false) }

    var singleCycleId by remember { mutableStateOf(initialCycle?.cycle?.id) }
    var targetTransactionId by remember {
        mutableStateOf(
            preselectedTransaction?.id
                ?: existingTransfer?.allocations?.singleOrNull()?.targetTransactionId
        )
    }
    val initialSingleMinor = when {
        existingTransfer != null && existingTransfer.allocations.size <= 1 -> {
            existingTransfer.allocations.firstOrNull()?.allocatedAmountMinor
                ?: existingTransfer.totalAmountMinor
        }
        preselectedRemainingMinor != null && preselectedRemainingMinor > 0L -> preselectedRemainingMinor
        preselectedTransaction != null -> preselectedTransaction.amountMinor
        else -> initialCycle?.totalsByCurrency
            ?.firstOrNull { it.currencyCode == currencyCode }
            ?.remainingToSetAsideMinor
            ?.takeIf { it > 0L }
    }

    var singleAmountText by remember {
        mutableStateOf(
            initialSingleMinor?.let { CurrencyCatalog.minorToEditableString(it, currencyCode) }
                .orEmpty()
        )
    }

    val splitChecked = remember {
        mutableStateMapOf<String, Boolean>().apply {
            if (existingTransfer != null && existingTransfer.allocations.size > 1) {
                existingTransfer.allocations.forEach { put(it.cardCycleId, true) }
            } else if (initialCycle != null) {
                put(initialCycle.cycle.id, true)
            }
        }
    }
    val splitAmounts = remember {
        mutableStateMapOf<String, String>().apply {
            if (existingTransfer != null && existingTransfer.allocations.size > 1) {
                existingTransfer.allocations.forEach { alloc ->
                    put(
                        alloc.cardCycleId,
                        CurrencyCatalog.minorToEditableString(alloc.allocatedAmountMinor, currencyCode)
                    )
                }
            } else if (initialCycle != null && initialSingleMinor != null) {
                put(
                    initialCycle.cycle.id,
                    CurrencyCatalog.minorToEditableString(initialSingleMinor, currencyCode)
                )
            }
        }
    }

    var transferredAtMs by remember {
        mutableLongStateOf(existingTransfer?.transferredAtMs ?: System.currentTimeMillis())
    }
    var note by remember { mutableStateOf(existingTransfer?.note.orEmpty()) }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            isEditing -> "Edit set-aside transfer"
                            preselectedTransaction != null -> "Set aside purchase"
                            else -> "Set-aside transfer"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = ObsidianColors.Platinum
                    )
                    Text(
                        text = if (preselectedTransaction != null) {
                            val targetAmt = preselectedRemainingMinor?.takeIf { it > 0L && it < preselectedTransaction.amountMinor }
                                ?: preselectedTransaction.amountMinor
                            val suffix = if (targetAmt < preselectedTransaction.amountMinor) {
                                "remaining (${CurrencyCatalog.formatMinor(targetAmt, currencyCode)} of ${CurrencyCatalog.formatMinor(preselectedTransaction.amountMinor, currencyCode)})"
                            } else {
                                CurrencyCatalog.formatMinor(targetAmt, currencyCode)
                            }
                            "${preselectedTransaction.displayMerchant()} · $suffix"
                        } else if (isEditing) {
                            "Update amount, cycle, or covered entry"
                        } else {
                            "Reserve funds into your savings account"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (preselectedTransaction != null) ObsidianColors.Success else ObsidianColors.Muted
                    )
                }
                Surface(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianColors.SurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = ObsidianColors.Muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (setAsideAccounts.isEmpty() || scopedCycles.isEmpty()) {
                MinimalCard(containerColor = ObsidianColors.SurfaceLow) {
                    Text(
                        text = if (setAsideAccounts.isEmpty()) {
                            "Add a bank account and mark it as your Set-Aside account in the Cards tab first."
                        } else {
                            "Add an active card first so set-aside transfers can attach to a billing cycle."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.Muted
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ObsidianSecondaryButton(
                        text = "Close",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    PlatinumPrimaryButton(
                        text = "Open Cards",
                        onClick = {
                            onDismiss()
                            onCreateMissingAccount()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                return@Column
            }

            // 2-column Set-aside account & Source (optional) pickers
            val selectedDst = setAsideAccounts.firstOrNull { it.id == toAccountId } ?: setAsideAccounts.first()
            val selectedSrc = sourceAccounts.firstOrNull { it.id == fromAccountId }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { showDstMenu = true },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.SurfaceHigh,
                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Set-aside account",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.Muted
                                )
                                Text(
                                    text = selectedDst.nickname,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ObsidianColors.Platinum,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = ObsidianColors.Muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showDstMenu,
                        onDismissRequest = { showDstMenu = false },
                        containerColor = ObsidianColors.SurfaceHigh
                    ) {
                        setAsideAccounts.forEach { acc ->
                            DropdownMenuItem(
                                text = { Text(acc.nickname, color = ObsidianColors.Platinum) },
                                onClick = {
                                    toAccountId = acc.id
                                    showDstMenu = false
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { showSrcMenu = true },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.SurfaceHigh,
                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Source (optional)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.Muted
                                )
                                Text(
                                    text = selectedSrc?.nickname ?: "Any / Skip",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ObsidianColors.Platinum,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = ObsidianColors.Muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showSrcMenu,
                        onDismissRequest = { showSrcMenu = false },
                        containerColor = ObsidianColors.SurfaceHigh
                    ) {
                        sourceAccounts.forEach { acc ->
                            DropdownMenuItem(
                                text = { Text(acc.nickname, color = ObsidianColors.Platinum) },
                                onClick = {
                                    fromAccountId = acc.id
                                    showSrcMenu = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Any / Skip", color = ObsidianColors.Muted) },
                            onClick = {
                                fromAccountId = null
                                showSrcMenu = false
                            }
                        )
                    }
                }
            }

            if (!splitMode || scopedCycles.size < 2 || preselectedTransaction != null) {
                val selectedSummary = scopedCycles.firstOrNull { it.cycle.id == singleCycleId }
                    ?: scopedCycles.first()
                val selectedRem = selectedSummary.totalsByCurrency
                    .firstOrNull { it.currencyCode == currencyCode }
                    ?.remainingToSetAsideMinor ?: 0L
                val canSwitchCycle = scopedCycles.size > 1 && preselectedTransaction == null

                // Target cycle card (interactive switcher only when card has >1 active cycle)
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { if (canSwitchCycle) showCycleMenu = true },
                        enabled = canSwitchCycle,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.SurfaceHigh,
                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Target cycle",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.Muted
                                )
                                val shortLast4 = selectedSummary.card.last4Hint?.let { " ••$it" }.orEmpty()
                                val range = formatCycleRangeDayFirst(
                                    selectedSummary.cycle.startEpochDay,
                                    selectedSummary.cycle.billEpochDay
                                )
                                Text(
                                    text = "${selectedSummary.card.nickname}$shortLast4 ($range)",
                                    style = tabularStyle(MaterialTheme.typography.titleSmall),
                                    color = ObsidianColors.Platinum,
                                    maxLines = 1
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (selectedRem > 0L) {
                                        "${CurrencyCatalog.formatMinor(selectedRem, currencyCode)} left"
                                    } else {
                                        "Parked"
                                    },
                                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                                    color = if (selectedRem > 0L) ObsidianColors.Warning else ObsidianColors.Success
                                )
                                if (canSwitchCycle) {
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = ObsidianColors.Muted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (canSwitchCycle) {
                        DropdownMenu(
                            expanded = showCycleMenu,
                            onDismissRequest = { showCycleMenu = false },
                            containerColor = ObsidianColors.SurfaceHigh
                        ) {
                            scopedCycles.forEach { summary ->
                                val rem = summary.totalsByCurrency
                                    .firstOrNull { it.currencyCode == currencyCode }
                                    ?.remainingToSetAsideMinor ?: 0L
                                val last4 = summary.card.last4Hint?.let { " ••$it" }.orEmpty()
                                val range = formatCycleRangeDayFirst(
                                    summary.cycle.startEpochDay,
                                    summary.cycle.billEpochDay
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${summary.card.nickname}$last4 ($range)" +
                                                if (rem > 0L) " · ${CurrencyCatalog.formatMinor(rem, currencyCode)} left" else "",
                                            style = tabularStyle(MaterialTheme.typography.bodySmall),
                                            color = ObsidianColors.Platinum
                                        )
                                    },
                                    onClick = {
                                        singleCycleId = summary.cycle.id
                                        targetTransactionId = null
                                        if (rem > 0L && !isEditing) {
                                            singleAmountText = CurrencyCatalog.minorToEditableString(rem, currencyCode)
                                        }
                                        errorMessage = null
                                        showCycleMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Inset Amount Well (#101216) matching Stitch
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.SurfaceLow,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Amount ($currencyCode)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObsidianColors.Muted
                            )
                            val quickCapMinor = if (preselectedTransaction != null) {
                                preselectedRemainingMinor?.takeIf { it > 0L } ?: preselectedTransaction.amountMinor
                            } else {
                                selectedRem
                            }
                            if (quickCapMinor > 0L) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val halfMinor = (quickCapMinor + 1L) / 2L
                                    Surface(
                                        onClick = {
                                            singleAmountText = CurrencyCatalog.minorToEditableString(
                                                halfMinor,
                                                currencyCode
                                            )
                                            errorMessage = null
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianColors.SurfaceHigh,
                                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                                    ) {
                                        Text(
                                            text = "Half · ${CurrencyCatalog.formatMinor(halfMinor, currencyCode)}",
                                            style = tabularStyle(MaterialTheme.typography.labelSmall),
                                            color = ObsidianColors.Platinum,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            singleAmountText = CurrencyCatalog.minorToEditableString(
                                                quickCapMinor,
                                                currencyCode
                                            )
                                            errorMessage = null
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianColors.Platinum
                                    ) {
                                        Text(
                                            text = "Full · ${CurrencyCatalog.formatMinor(quickCapMinor, currencyCode)}",
                                            style = tabularStyle(MaterialTheme.typography.labelSmall),
                                            color = ObsidianColors.OnPlatinum,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = CurrencyCatalog.specFor(currencyCode).symbol,
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                                color = ObsidianColors.Muted
                            )
                            BasicTextField(
                                value = singleAmountText,
                                onValueChange = {
                                    singleAmountText = it
                                    errorMessage = null
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                cursorBrush = SolidColor(ObsidianColors.Platinum),
                                textStyle = tabularStyle(
                                    MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ObsidianColors.Platinum
                                    )
                                ),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (singleAmountText.isEmpty()) {
                                        Text(
                                            text = "0",
                                            style = tabularStyle(
                                                MaterialTheme.typography.headlineMedium.copy(
                                                    fontSize = 28.sp,
                                                    color = ObsidianColors.Muted.copy(alpha = 0.5f)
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
            } else {
                // Split allocation checklist
                MinimalCard(containerColor = ObsidianColors.SurfaceLow, contentPadding = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Allocate across cycles ($currencyCode)",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.Muted
                        )
                        scopedCycles.forEach { summary ->
                            val cycleId = summary.cycle.id
                            val checked = splitChecked[cycleId] == true
                            val rem = summary.totalsByCurrency
                                .firstOrNull { it.currencyCode == currencyCode }
                                ?.remainingToSetAsideMinor ?: 0L
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = !checked
                                        splitChecked[cycleId] = next
                                        if (next && splitAmounts[cycleId].isNullOrBlank() && rem > 0L) {
                                            splitAmounts[cycleId] =
                                                CurrencyCatalog.minorToEditableString(rem, currencyCode)
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        splitChecked[cycleId] = isChecked
                                        if (isChecked && splitAmounts[cycleId].isNullOrBlank() && rem > 0L) {
                                            splitAmounts[cycleId] =
                                                CurrencyCatalog.minorToEditableString(rem, currencyCode)
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ObsidianColors.Platinum,
                                        checkmarkColor = ObsidianColors.OnPlatinum,
                                        uncheckedColor = ObsidianColors.Muted
                                    ),
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${summary.card.nickname} · ${formatCycleRangeDayFirst(summary.cycle.startEpochDay, summary.cycle.billEpochDay)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = ObsidianColors.Platinum
                                    )
                                    Text(
                                        text = if (rem > 0L) "${CurrencyCatalog.formatMinor(rem, currencyCode)} left" else "Parked",
                                        style = tabularStyle(MaterialTheme.typography.labelSmall),
                                        color = if (rem > 0L) ObsidianColors.Warning else ObsidianColors.Success
                                    )
                                }
                                if (checked) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianColors.SurfaceHigh,
                                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant),
                                        modifier = Modifier.weight(0.55f)
                                    ) {
                                        BasicTextField(
                                            value = splitAmounts[cycleId].orEmpty(),
                                            onValueChange = { splitAmounts[cycleId] = it },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            cursorBrush = SolidColor(ObsidianColors.Platinum),
                                            textStyle = tabularStyle(
                                                MaterialTheme.typography.bodyMedium.copy(
                                                    color = ObsidianColors.Platinum
                                                )
                                            ),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Purchase coverage selector (plain language + (i) button, no technical acronyms)
            val cyclePurchases = remember(allTransactions, singleCycleId) {
                allTransactions.filter { tx ->
                    tx.cycleId == singleCycleId &&
                        tx.kind == TransactionKind.PURCHASE &&
                        tx.status == TransactionStatus.CONFIRMED
                }.sortedByDescending { it.occurredAtMs }
            }
            if ((!splitMode || scopedCycles.size < 2 || preselectedTransaction != null) &&
                cyclePurchases.isNotEmpty() &&
                preselectedTransaction == null
            ) {
                val linkedPurchase = targetTransactionId?.let { id ->
                    cyclePurchases.firstOrNull { it.id == id }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Applies to",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.Muted
                        )
                        Surface(
                            onClick = { showAutoInfo = !showAutoInfo },
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianColors.SurfaceHigh,
                            border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "How allocation works",
                                    tint = ObsidianColors.Muted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "How it works",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                        }
                    }

                    if (showAutoInfo) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianColors.SurfaceLow,
                            border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                        ) {
                            Text(
                                text = "When set to Auto (oldest purchases first), ParkPay applies this transfer to your oldest unpaid purchases in the cycle automatically. Pick a specific purchase below if this transfer covers just one item.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Muted,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            onClick = { showTargetMenu = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianColors.SurfaceHigh,
                            border = BorderStroke(
                                1.dp,
                                if (linkedPurchase != null) {
                                    ObsidianColors.Success.copy(alpha = 0.35f)
                                } else {
                                    ObsidianColors.OutlineVariant
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (linkedPurchase != null) {
                                        "Covers: ${linkedPurchase.displayMerchant()} (${CurrencyCatalog.formatMinor(linkedPurchase.amountMinor, linkedPurchase.currencyCode)})"
                                    } else {
                                        "Auto (oldest purchases first)"
                                    },
                                    style = tabularStyle(MaterialTheme.typography.labelLarge),
                                    color = if (linkedPurchase != null) ObsidianColors.Success else ObsidianColors.Platinum,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = ObsidianColors.Muted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showTargetMenu,
                            onDismissRequest = { showTargetMenu = false },
                            containerColor = ObsidianColors.SurfaceHigh
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Auto (oldest purchases first)",
                                        color = if (targetTransactionId == null) ObsidianColors.Platinum else ObsidianColors.Muted
                                    )
                                },
                                onClick = {
                                    targetTransactionId = null
                                    showTargetMenu = false
                                }
                            )
                            cyclePurchases.forEach { purchase ->
                                val selected = targetTransactionId == purchase.id
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${purchase.displayMerchant()} · ${CurrencyCatalog.formatMinor(purchase.amountMinor, purchase.currencyCode)}",
                                            style = tabularStyle(MaterialTheme.typography.bodySmall),
                                            color = if (selected) ObsidianColors.Success else ObsidianColors.Platinum
                                        )
                                    },
                                    onClick = {
                                        targetTransactionId = purchase.id
                                        showTargetMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Split across cycles toggle row (shown only when card has 2+ active cycles and not covering 1 purchase)
            if (scopedCycles.size >= 2 && preselectedTransaction == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Split across cycles",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.Platinum
                        )
                        Text(
                            text = "Allocate between this card's active cycles",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Muted
                        )
                    }
                    PlatinumSwitch(
                        checked = splitMode,
                        onCheckedChange = {
                            splitMode = it
                            errorMessage = null
                        }
                    )
                }
            }

            // 1/3 + 2/3 Date & Note row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DatePickerField(
                    label = "Date",
                    selectedEpochMs = transferredAtMs,
                    onDateSelected = { transferredAtMs = it },
                    modifier = Modifier.weight(0.36f)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianColors.SurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant),
                    modifier = Modifier.weight(0.64f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Note",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.Muted
                        )
                        BasicTextField(
                            value = note,
                            onValueChange = {
                                note = it
                                errorMessage = null
                            },
                            singleLine = true,
                            cursorBrush = SolidColor(ObsidianColors.Platinum),
                            textStyle = MaterialTheme.typography.labelLarge.copy(
                                color = ObsidianColors.Platinum
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (note.isEmpty()) {
                                    Text(
                                        text = "Optional note",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ObsidianColors.Muted.copy(alpha = 0.6f)
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = ObsidianColors.Error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            val previewMinor = if (!splitMode || scopedCycles.size < 2) {
                CurrencyCatalog.parsePositiveMinor(singleAmountText, currencyCode)
            } else {
                scopedCycles.sumOf { summary ->
                    if (splitChecked[summary.cycle.id] != true) 0L
                    else CurrencyCatalog.parsePositiveMinor(
                        splitAmounts[summary.cycle.id].orEmpty(),
                        currencyCode
                    ) ?: 0L
                }.takeIf { it > 0L }
            }
            val confirmLabel = previewMinor?.let {
                if (isEditing) {
                    "Save changes · ${CurrencyCatalog.formatMinor(it, currencyCode)}"
                } else {
                    "Confirm transfer ${CurrencyCatalog.formatMinor(it, currencyCode)}"
                }
            } ?: if (isEditing) "Save changes" else "Confirm transfer"

            Spacer(modifier = Modifier.height(2.dp))
            PlatinumPrimaryButton(
                text = confirmLabel,
                onClick = {
                    val dst = toAccountId
                    if (dst == null) {
                        errorMessage = "Choose a Set-Aside account."
                        return@PlatinumPrimaryButton
                    }
                    val noteCheck = InputSanitizer.sanitizeSafeLabel(
                        note,
                        "Note",
                        allowEmpty = true,
                        maxLength = 120
                    )
                    if (noteCheck is ValidationResult.Invalid) {
                        errorMessage = noteCheck.message
                        return@PlatinumPrimaryButton
                    }

                    val allocations = if (!splitMode || scopedCycles.size < 2 || preselectedTransaction != null) {
                        val cid = singleCycleId
                        val minor = CurrencyCatalog.parsePositiveMinor(singleAmountText, currencyCode)
                        if (cid == null || minor == null) {
                            errorMessage = "Select a cycle and enter a valid positive amount."
                            return@PlatinumPrimaryButton
                        }
                        val maxPreselectedMinor = preselectedTransaction?.let {
                            preselectedRemainingMinor?.takeIf { rem -> rem > 0L } ?: it.amountMinor
                        }
                        if (maxPreselectedMinor != null && minor > maxPreselectedMinor) {
                            errorMessage = "Maximum remaining for this purchase is ${CurrencyCatalog.formatMinor(maxPreselectedMinor, currencyCode)}."
                            return@PlatinumPrimaryButton
                        }
                        listOf(cid to minor)
                    } else {
                        val items = scopedCycles.mapNotNull { summary ->
                            val cid = summary.cycle.id
                            if (splitChecked[cid] != true) return@mapNotNull null
                            val minor = CurrencyCatalog.parsePositiveMinor(
                                splitAmounts[cid].orEmpty(),
                                currencyCode
                            ) ?: return@mapNotNull null
                            cid to minor
                        }
                        if (items.isEmpty()) {
                            errorMessage = "Enter a positive amount for at least one checked cycle."
                            return@PlatinumPrimaryButton
                        }
                        items
                    }

                    val effectiveTargetTxId = if (!splitMode || preselectedTransaction != null) {
                        targetTransactionId
                    } else {
                        null
                    }
                    if (existingTransfer != null && onUpdateTransfer != null) {
                        onUpdateTransfer(
                            existingTransfer.id,
                            fromAccountId,
                            dst,
                            currencyCode,
                            (noteCheck as ValidationResult.Valid).value,
                            transferredAtMs,
                            allocations,
                            effectiveTargetTxId
                        )
                    } else {
                        onSaveTransfer(
                            fromAccountId,
                            dst,
                            currencyCode,
                            (noteCheck as ValidationResult.Valid).value,
                            transferredAtMs,
                            allocations,
                            effectiveTargetTxId
                        )
                    }
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )

            if (existingTransfer != null && onDeleteTransfer != null) {
                TextButton(
                    onClick = {
                        onDeleteTransfer(existingTransfer.id)
                        onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Delete transfer", color = ObsidianColors.Error)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnsetAsideConfirmSheet(
    transaction: CardTransaction,
    coveredMinor: Long,
    pinnedTransfers: List<SetAsideTransfer>,
    hasAutoPoolCoverage: Boolean,
    canShiftAutoToOthers: Boolean,
    cycleTransfers: List<SetAsideTransfer>,
    onConfirmRemovePinned: () -> Unit,
    onConfirmShiftAutoToOthers: () -> Unit,
    onOpenTransferEditor: (SetAsideTransfer) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    tint = ObsidianColors.Platinum,
                    backgroundColor = ObsidianColors.SurfaceHigh,
                    size = 34.dp,
                    iconSize = 18.dp,
                    borderColor = ObsidianColors.OutlineVariant
                )
                Text(
                    text = "Release \"${transaction.displayMerchant()}\"",
                    style = MaterialTheme.typography.titleMedium,
                    color = ObsidianColors.Platinum,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Currently allocated: ${CurrencyCatalog.formatMinor(coveredMinor, transaction.currencyCode)} of ${CurrencyCatalog.formatMinor(transaction.amountMinor, transaction.currencyCode)}",
                style = tabularStyle(MaterialTheme.typography.bodySmall),
                color = ObsidianColors.Success
            )

            when {
                pinnedTransfers.isNotEmpty() && !hasAutoPoolCoverage -> {
                    val pinnedTotal = pinnedTransfers.sumOf { it.totalAmountMinor }
                    Text(
                        text = "This removes the pinned set-aside transfer (${CurrencyCatalog.formatMinor(pinnedTotal, transaction.currencyCode)}) and releases this purchase back to Pending.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                    PlatinumPrimaryButton(
                        text = "Remove transfer & release",
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        onClick = {
                            onConfirmRemovePinned()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        height = 46.dp
                    )
                    pinnedTransfers.firstOrNull()?.let { firstPinned ->
                        ObsidianSecondaryButton(
                            text = "Edit transfer instead",
                            onClick = {
                                onDismiss()
                                onOpenTransferEditor(firstPinned)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 42.dp
                        )
                    }
                }

                hasAutoPoolCoverage && canShiftAutoToOthers -> {
                    Text(
                        text = "This purchase is covered by an Auto (oldest first) transfer in the cycle. Release it to shift coverage to other unpaid purchases in this cycle, or edit/delete the transfer directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                    PlatinumPrimaryButton(
                        text = "Release (keep cycle money)",
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        onClick = {
                            onConfirmShiftAutoToOthers()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        height = 46.dp
                    )
                    cycleTransfers.firstOrNull()?.let { firstCycleTr ->
                        ObsidianSecondaryButton(
                            text = "Edit / remove cycle transfer",
                            onClick = {
                                onDismiss()
                                onOpenTransferEditor(firstCycleTr)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 42.dp
                        )
                    }
                }

                else -> {
                    Text(
                        text = "There are no other unpaid purchases in this cycle to absorb this transfer. Edit or delete the transfer below so your totals stay accurate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                    cycleTransfers.take(2).forEach { tr ->
                        PlatinumPrimaryButton(
                            text = "Edit transfer (${CurrencyCatalog.formatMinor(tr.totalAmountMinor, tr.currencyCode)})",
                            onClick = {
                                onDismiss()
                                onOpenTransferEditor(tr)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 46.dp
                        )
                    }
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Cancel", color = ObsidianColors.Muted)
            }
        }
    }
}
