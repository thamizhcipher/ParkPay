package com.parkpay.ui.overview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.BuildConfig
import com.parkpay.core.model.Account
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleStage
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.ui.ParkPayUiState
import com.parkpay.ui.components.AnimatedSetAsideProgress
import com.parkpay.ui.components.CardDotTitle
import com.parkpay.ui.components.ChevronToggleButton
import com.parkpay.ui.components.EmptyPlaceholder
import com.parkpay.ui.components.GlossyPrimaryButton
import com.parkpay.ui.components.IconBadge
import com.parkpay.ui.components.MinimalCard
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.components.StatusPill
import com.parkpay.ui.components.StickyScreenHeader
import com.parkpay.ui.components.formatCycleLabel
import com.parkpay.ui.components.formatCycleRangeDayFirst
import com.parkpay.ui.components.formatEpochMsShort
import com.parkpay.ui.components.tabularStyle
import com.parkpay.ui.onboarding.GuidedTourStep
import com.parkpay.ui.onboarding.TourTargetIds
import com.parkpay.ui.onboarding.tourTarget
import com.parkpay.ui.theme.ObsidianColors
import java.time.LocalDate

@Composable
fun OverviewScreen(
    state: ParkPayUiState,
    activeTourStep: GuidedTourStep? = null,
    onOpenAddPurchase: () -> Unit,
    onOpenSetAsideForCycle: (String?) -> Unit,
    onMarkCyclePaid: (String) -> Unit,
    onEditTransfer: (SetAsideTransfer) -> Unit,
    onAssignTransaction: (txId: String, cardId: String, rememberLast4: Boolean) -> Unit,
    onConfirmTransaction: (String) -> Unit,
    onIgnoreTransaction: (String) -> Unit,
    onEditTransaction: (CardTransaction) -> Unit,
    onOpenActivityForCard: (cardId: String) -> Unit,
    onOpenCardsTab: () -> Unit,
    onLoadSampleData: () -> Unit
) {
    var cycleForConfirmPaid by remember { mutableStateOf<CycleSummary?>(null) }
    var cycleForDetail by remember { mutableStateOf<CycleSummary?>(null) }

    val snapshot = state.snapshot
    val currencyCode = state.settings.defaultCurrencyCode
    val todayEpochDay = remember { LocalDate.now().toEpochDay() }
    val coverageMap = snapshot.transactionCoverage
    val coveredMinorMap = snapshot.transactionCoveredMinor

    val headerTotals = remember(snapshot.activeCurrencyTotals, currencyCode) {
        snapshot.activeCurrencyTotals.firstOrNull { it.currencyCode == currencyCode }
            ?: snapshot.activeCurrencyTotals.firstOrNull()
    }
    val parkedMinor = headerTotals?.totalSetAsideMinor ?: 0L
    val remainingMinor = headerTotals?.totalRemainingToSetAsideMinor ?: 0L

    val actionQueue = remember(snapshot.unassignedTransactions, snapshot.needsReviewTransactions) {
        (snapshot.unassignedTransactions + snapshot.needsReviewTransactions)
            .distinctBy { it.id }
    }
    val needsAttentionItems = remember(actionQueue) {
        actionQueue.filter { it.kind != TransactionKind.REFUND }
    }
    val refundItems = remember(actionQueue) {
        actionQueue.filter { it.kind == TransactionKind.REFUND }
    }

    // Group active unpaid cycles card-wise (max 2: BILLED_DUE + non-empty CURRENT).
    // Empty CURRENT cycles are only kept when there is no BILLED_DUE cycle on that card.
    val cardGroups = remember(snapshot.billedDueCycles, snapshot.currentCycles) {
        (snapshot.billedDueCycles + snapshot.currentCycles)
            .filter { !it.cycle.isPaid && !it.card.archived }
            .groupBy { it.card.id }
            .values
            .mapNotNull { list ->
                val billed = list
                    .filter { it.stage == CycleStage.BILLED_DUE }
                    .sortedBy { it.cycle.billEpochDay }
                val current = list
                    .filter { it.stage == CycleStage.CURRENT }
                    .sortedBy { it.cycle.billEpochDay }

                val visibleCycles = if (billed.isNotEmpty()) {
                    val activeCurrent = current.filter { summary ->
                        summary.transactionCount > 0 ||
                            summary.pendingReviewCount > 0 ||
                            summary.totalsByCurrency.isNotEmpty()
                    }
                    (billed + activeCurrent).take(2)
                } else {
                    current.take(2)
                }
                visibleCycles.takeIf { it.isNotEmpty() }
            }
            .sortedWith(
                compareBy<List<CycleSummary>>(
                    { if (it.first().stage == CycleStage.BILLED_DUE) 0 else 1 },
                    { it.first().cycle.dueEpochDay }
                )
            )
    }

    val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
    val listState = rememberLazyListState()
    val hasDebugSeedCard = BuildConfig.DEBUG &&
        cardGroups.isEmpty() &&
        needsAttentionItems.isEmpty() &&
        refundItems.isEmpty()

    LaunchedEffect(activeTourStep, cardGroups.size, hasDebugSeedCard) {
        when (activeTourStep) {
            GuidedTourStep.STEP_1_SET_ASIDE,
            GuidedTourStep.STEP_2_PENDING_AND_PAID -> listState.scrollToItem(0)
            GuidedTourStep.STEP_3_ATTENTION_AND_REFUNDS -> {
                val attentionIndex = (if (hasDebugSeedCard) 1 else 0) +
                    1 +
                    cardGroups.size.coerceAtLeast(1)
                listState.scrollToItem(attentionIndex)
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.Background)
    ) {
        StickyScreenHeader(
            title = "ParkPay",
            parkedMinor = parkedMinor,
            remainingMinor = remainingMinor,
            currencyCode = currencyCode,
            onAddEntryClick = onOpenAddPurchase
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (hasDebugSeedCard) {
                item("debug_seed_prompt") {
                    MinimalCard(containerColor = ObsidianColors.SurfaceLow) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.AutoAwesome,
                                tint = ObsidianColors.Platinum,
                                backgroundColor = ObsidianColors.SurfaceHigh,
                                borderColor = ObsidianColors.OutlineVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Preview ParkPay with sample INR data",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ObsidianColors.Platinum
                                )
                                Text(
                                    text = "Temporary testing helper in debug builds.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Muted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        GlossyPrimaryButton(
                            text = "Load sample data",
                            onClick = onLoadSampleData,
                            icon = Icons.Rounded.AutoAwesome,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Section 1: Active card cycles — 1 primary rectangular card per card
            item("section_cycles") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreditCard,
                            contentDescription = null,
                            tint = ObsidianColors.Muted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Active card cycles",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.Platinum
                        )
                    }
                    Text(
                        text = "${cardGroups.size} ${if (cardGroups.size == 1) "card" else "cards"}",
                        style = tabularStyle(MaterialTheme.typography.bodySmall),
                        color = ObsidianColors.Muted
                    )
                }
            }

            if (cardGroups.isEmpty()) {
                item("empty_cycles") {
                    Box(modifier = Modifier.tourTarget(TourTargetIds.OVERVIEW_PRIMARY_CARD)) {
                        EmptyPlaceholder(
                            title = "No active cycles",
                            subtitle = "Add a card or log a purchase with + Entry to track set-asides.",
                            actionLabel = "Go to Cards",
                            onAction = onOpenCardsTab
                        )
                    }
                }
            } else {
                itemsIndexed(cardGroups, key = { _, list -> list.first().card.id }) { idx, cyclesForCard ->
                    val card = cyclesForCard.first().card
                    val activeCycleIds = remember(cyclesForCard) {
                        cyclesForCard.map { it.cycle.id }.toSet()
                    }
                    val cardPendingTransactions = remember(state.transactions, coverageMap, activeCycleIds) {
                        state.transactions
                            .filter { tx ->
                                val cov = coverageMap[tx.id]
                                tx.cardId == card.id &&
                                    tx.kind == TransactionKind.PURCHASE &&
                                    tx.status != TransactionStatus.IGNORED &&
                                    tx.cycleId in activeCycleIds &&
                                    (cov == TransactionCoverage.PENDING || cov == TransactionCoverage.PARTIAL)
                            }
                            .sortedByDescending { it.occurredAtMs }
                    }
                    val tourForcedExpanded = if (idx == 0) {
                        when (activeTourStep) {
                            GuidedTourStep.STEP_1_SET_ASIDE -> false
                            GuidedTourStep.STEP_2_PENDING_AND_PAID -> true
                            else -> null
                        }
                    } else {
                        null
                    }
                    ActiveCardCycleItem(
                        cycles = cyclesForCard,
                        cardPendingTransactions = cardPendingTransactions,
                        coveredMinorMap = coveredMinorMap,
                        currencyCode = currencyCode,
                        todayEpochDay = todayEpochDay,
                        tourForcedExpanded = tourForcedExpanded,
                        cardModifier = if (idx == 0) {
                            Modifier.tourTarget(TourTargetIds.OVERVIEW_PRIMARY_CARD)
                        } else {
                            Modifier
                        },
                        onOpenCycleDetail = { cycleForDetail = it },
                        onSetAsideClick = { onOpenSetAsideForCycle(it.cycle.id) },
                        onMarkPaidClick = { cycleForConfirmPaid = it },
                        onEditTransaction = onEditTransaction,
                        onViewMoreInActivity = { onOpenActivityForCard(card.id) }
                    )
                }
            }

            // Section 2 & 3 grouped cleanly so Step 3 spotlights Needs attention + Refunds together
            item("attention_refunds_block") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .tourTarget(TourTargetIds.OVERVIEW_ATTENTION_AND_REFUNDS),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (needsAttentionItems.isNotEmpty()) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.DoneAll
                                },
                                contentDescription = null,
                                tint = if (needsAttentionItems.isNotEmpty()) {
                                    ObsidianColors.Warning
                                } else {
                                    ObsidianColors.Success
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Needs attention",
                                style = MaterialTheme.typography.titleMedium,
                                color = ObsidianColors.Platinum
                            )
                        }
                        if (needsAttentionItems.isNotEmpty()) {
                            StatusPill(
                                text = "${needsAttentionItems.size} ${if (needsAttentionItems.size == 1) "item" else "items"}",
                                containerColor = ObsidianColors.WarningContainer,
                                contentColor = ObsidianColors.OnWarningContainer,
                                borderColor = ObsidianColors.Warning.copy(alpha = 0.25f)
                            )
                        } else {
                            StatusPill(
                                text = "All clear",
                                containerColor = ObsidianColors.SuccessContainer,
                                contentColor = ObsidianColors.OnSuccessContainer,
                                borderColor = ObsidianColors.Success.copy(alpha = 0.25f),
                                leadingIcon = Icons.Rounded.CheckCircle
                            )
                        }
                    }

                    if (needsAttentionItems.isEmpty()) {
                        MinimalCard(contentPadding = 14.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Rounded.CheckCircleOutline,
                                    tint = ObsidianColors.OnSuccessContainer,
                                    backgroundColor = ObsidianColors.SuccessContainer,
                                    borderColor = ObsidianColors.Success.copy(alpha = 0.25f)
                                )
                                Column {
                                    Text(
                                        text = "Nothing waiting right now",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ObsidianColors.Platinum
                                    )
                                    Text(
                                        text = "Unassigned card SMS alerts will appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianColors.Muted
                                    )
                                }
                            }
                        }
                    } else {
                        needsAttentionItems.forEach { tx ->
                            val linkedCard = tx.cardId?.let { cardsById[it] }
                            AttentionItemCard(
                                tx = tx,
                                linkedCard = linkedCard,
                                activeCards = state.activeCards,
                                onAssign = onAssignTransaction,
                                onConfirm = { onConfirmTransaction(tx.id) },
                                onIgnore = { onIgnoreTransaction(tx.id) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                tint = ObsidianColors.Success,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Refunds",
                                style = MaterialTheme.typography.titleMedium,
                                color = ObsidianColors.Platinum
                            )
                        }
                        StatusPill(
                            text = if (refundItems.isNotEmpty()) {
                                "${refundItems.size} ${if (refundItems.size == 1) "item" else "items"}"
                            } else {
                                "All applied"
                            },
                            containerColor = ObsidianColors.SuccessContainer,
                            contentColor = ObsidianColors.OnSuccessContainer,
                            borderColor = ObsidianColors.Success.copy(alpha = 0.25f),
                            leadingIcon = if (refundItems.isEmpty()) Icons.Rounded.CheckCircle else null
                        )
                    }

                    if (refundItems.isEmpty()) {
                        MinimalCard(contentPadding = 14.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Rounded.Replay,
                                    tint = ObsidianColors.Muted,
                                    backgroundColor = ObsidianColors.SurfaceHigh,
                                    borderColor = ObsidianColors.OutlineVariant
                                )
                                Column {
                                    Text(
                                        text = "No pending refunds",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ObsidianColors.Platinum
                                    )
                                    Text(
                                        text = "Detected card refund SMS alerts appear here to offset your cycle balance.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianColors.Muted
                                    )
                                }
                            }
                        }
                    } else {
                        refundItems.forEach { tx ->
                            val linkedCard = tx.cardId?.let { cardsById[it] }
                            AttentionItemCard(
                                tx = tx,
                                linkedCard = linkedCard,
                                activeCards = state.activeCards,
                                onAssign = onAssignTransaction,
                                onConfirm = { onConfirmTransaction(tx.id) },
                                onIgnore = { onIgnoreTransaction(tx.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    cycleForConfirmPaid?.let { summary ->
        val totals = summary.totalsByCurrency.firstOrNull { it.currencyCode == currencyCode }
            ?: summary.totalsByCurrency.firstOrNull()
        val remaining = totals?.remainingToSetAsideMinor ?: 0L
        AlertDialog(
            onDismissRequest = { cycleForConfirmPaid = null },
            containerColor = ObsidianColors.SurfaceCard,
            titleContentColor = ObsidianColors.Platinum,
            textContentColor = ObsidianColors.Muted,
            title = { Text("Mark ${summary.card.nickname} bill paid?") },
            text = {
                Text(
                    buildString {
                        append("Cycle ${formatCycleRangeDayFirst(summary.cycle.startEpochDay, summary.cycle.billEpochDay)} will move to Paid cycles in Activity.")
                        if (remaining > 0L) {
                            append("\n\nNote: ${CurrencyCatalog.formatMinor(remaining, totals?.currencyCode ?: currencyCode)} had not been marked set aside yet.")
                        }
                    }
                )
            },
            confirmButton = {
                PlatinumPrimaryButton(
                    text = "Mark paid",
                    onClick = {
                        onMarkCyclePaid(summary.cycle.id)
                        cycleForConfirmPaid = null
                    },
                    icon = Icons.Rounded.TaskAlt,
                    height = 36.dp
                )
            },
            dismissButton = {
                TextButton(onClick = { cycleForConfirmPaid = null }) {
                    Text("Cancel", color = ObsidianColors.Muted)
                }
            }
        )
    }

    cycleForDetail?.let { summary ->
        val cycleTxs = state.transactions.filter { it.cycleId == summary.cycle.id }
        val cycleTransfers = state.transfers.filter { tr ->
            tr.allocations.any { it.cardCycleId == summary.cycle.id }
        }
        val accountsById = remember(state.accounts) { state.accounts.associateBy { it.id } }

        CycleDetailSheet(
            summary = summary,
            transactions = cycleTxs,
            transfers = cycleTransfers,
            accountsById = accountsById,
            coverageMap = coverageMap,
            coveredMinorMap = coveredMinorMap,
            onDismiss = { cycleForDetail = null },
            onSelectTransaction = {
                cycleForDetail = null
                onEditTransaction(it)
            },
            onEditTransfer = { transfer ->
                cycleForDetail = null
                onEditTransfer(transfer)
            },
            onSetAside = {
                cycleForDetail = null
                onOpenSetAsideForCycle(summary.cycle.id)
            },
            onMarkPaid = if (summary.stage == CycleStage.BILLED_DUE) {
                {
                    cycleForDetail = null
                    cycleForConfirmPaid = summary
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun ActiveCardCycleItem(
    cycles: List<CycleSummary>,
    cardPendingTransactions: List<CardTransaction>,
    coveredMinorMap: Map<String, Long>,
    currencyCode: String,
    todayEpochDay: Long,
    tourForcedExpanded: Boolean? = null,
    cardModifier: Modifier = Modifier,
    onOpenCycleDetail: (CycleSummary) -> Unit,
    onSetAsideClick: (CycleSummary) -> Unit,
    onMarkPaidClick: (CycleSummary) -> Unit,
    onEditTransaction: (CardTransaction) -> Unit,
    onViewMoreInActivity: () -> Unit
) {
    val card = cycles.first().card
    var selectedCycleId by rememberSaveable(card.id) { mutableStateOf(cycles.first().cycle.id) }
    val selected = cycles.firstOrNull { it.cycle.id == selectedCycleId } ?: cycles.first()
    val hasSwitcher = cycles.size > 1

    var expanded by rememberSaveable(card.id) { mutableStateOf(false) }
    val effectiveExpanded = tourForcedExpanded ?: expanded

    val pendingTransactions = remember(cardPendingTransactions, selected.cycle.id) {
        cardPendingTransactions.filter { it.cycleId == selected.cycle.id }
    }

    val totals = selected.totalsByCurrency.firstOrNull { it.currencyCode == currencyCode }
        ?: selected.totalsByCurrency.firstOrNull()
    val effectiveCurrency = totals?.currencyCode ?: currencyCode
    val setAsideMinor = totals?.setAsideMinor ?: 0L
    val spendMinor = totals?.netSpendMinor?.coerceAtLeast(0L) ?: 0L
    val remainingMinor = totals?.remainingToSetAsideMinor ?: 0L
    val excessMinor = totals?.excessBufferMinor ?: 0L

    val isBilledDue = selected.stage == CycleStage.BILLED_DUE
    val isCovered = totals != null && remainingMinor == 0L
    val daysUntilBill = (selected.cycle.billEpochDay - todayEpochDay).coerceAtLeast(0L)

    val pillStyle = when {
        isBilledDue && selected.daysUntilDue < 0L -> PillSpec(
            text = if (hasSwitcher) "Late ${-selected.daysUntilDue} days" else "Late ${-selected.daysUntilDue}d",
            bg = ObsidianColors.WarningContainer,
            fg = ObsidianColors.OnWarningContainer,
            border = ObsidianColors.Warning.copy(alpha = 0.28f),
            icon = Icons.Rounded.Schedule
        )
        isBilledDue && selected.daysUntilDue == 0L -> PillSpec(
            text = "Due today",
            bg = ObsidianColors.WarningContainer,
            fg = ObsidianColors.OnWarningContainer,
            border = ObsidianColors.Warning.copy(alpha = 0.28f),
            icon = Icons.Rounded.Schedule
        )
        isBilledDue && selected.daysUntilDue == 1L && hasSwitcher -> PillSpec(
            text = "Due tomorrow",
            bg = ObsidianColors.WarningContainer,
            fg = ObsidianColors.OnWarningContainer,
            border = ObsidianColors.Warning.copy(alpha = 0.28f),
            icon = Icons.Rounded.Schedule
        )
        isBilledDue -> PillSpec(
            text = if (hasSwitcher) "Due in ${selected.daysUntilDue} days" else "Due ${selected.daysUntilDue}d",
            bg = ObsidianColors.WarningContainer,
            fg = ObsidianColors.OnWarningContainer,
            border = ObsidianColors.Warning.copy(alpha = 0.28f),
            icon = Icons.Rounded.Schedule
        )
        isCovered -> PillSpec(
            text = "Parked",
            bg = ObsidianColors.SuccessContainer,
            fg = ObsidianColors.OnSuccessContainer,
            border = ObsidianColors.Success.copy(alpha = 0.25f),
            icon = Icons.Rounded.CheckCircle
        )
        else -> PillSpec(
            text = if (hasSwitcher) "Closes in ${daysUntilBill}d" else "Open · ${daysUntilBill}d",
            bg = ObsidianColors.SurfaceHigh,
            fg = ObsidianColors.Muted,
            border = ObsidianColors.OutlineVariant,
            icon = Icons.Rounded.CalendarToday
        )
    }

    val remainingText = when {
        totals == null -> "₹0 left"
        excessMinor > 0L -> "+${CurrencyCatalog.formatMinor(excessMinor, effectiveCurrency)} extra"
        isCovered -> "${CurrencyCatalog.formatMinor(0L, effectiveCurrency)} left"
        else -> "${CurrencyCatalog.formatMinor(remainingMinor, effectiveCurrency)} left"
    }
    val remainingColor = when {
        isCovered -> ObsidianColors.Success
        isBilledDue -> ObsidianColors.Warning
        else -> ObsidianColors.Platinum
    }

    MinimalCard(
        modifier = cardModifier,
        contentPadding = 16.dp,
        cornerRadius = 12.dp,
        animateSize = tourForcedExpanded == null,
        onClick = { onOpenCycleDetail(selected) }
    ) {
        // Row 1: Card name + last4, optional cycle date (when single cycle), status pill + chevron
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = card.nickname,
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.Platinum,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!card.last4Hint.isNullOrBlank()) {
                        Text(
                            text = "••${card.last4Hint}",
                            style = tabularStyle(MaterialTheme.typography.bodySmall),
                            color = ObsidianColors.Muted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (!hasSwitcher) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DateRange,
                            contentDescription = null,
                            tint = ObsidianColors.Muted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = formatCycleRangeDayFirst(
                                selected.cycle.startEpochDay,
                                selected.cycle.billEpochDay
                            ),
                            style = tabularStyle(MaterialTheme.typography.labelMedium),
                            color = ObsidianColors.Muted
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!hasSwitcher) {
                    StatusPill(
                        text = pillStyle.text,
                        containerColor = pillStyle.bg,
                        contentColor = pillStyle.fg,
                        borderColor = pillStyle.border,
                        leadingIcon = pillStyle.icon
                    )
                }
                ChevronToggleButton(
                    expanded = effectiveExpanded,
                    onClick = { expanded = !expanded }
                )
            }
        }

        if (hasSwitcher) {
            Spacer(modifier = Modifier.height(10.dp))
            CycleSwitchBar(
                cycles = cycles,
                selectedCycleId = selected.cycle.id,
                currencyCode = currencyCode,
                onSelectCycle = { selectedCycleId = it }
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBilledDue) "Statement generated" else "Ongoing cycle",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Muted
                )
                StatusPill(
                    text = pillStyle.text,
                    containerColor = pillStyle.bg,
                    contentColor = pillStyle.fg,
                    borderColor = pillStyle.border
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Row 2: Parked X of Y / Remaining left
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                        append("Parked ")
                    }
                    withStyle(
                        SpanStyle(
                            color = ObsidianColors.Platinum,
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append(CurrencyCatalog.formatMinor(setAsideMinor, effectiveCurrency))
                    }
                    withStyle(SpanStyle(color = ObsidianColors.Muted)) {
                        append(" of ${CurrencyCatalog.formatMinor(spendMinor, effectiveCurrency)}")
                    }
                },
                style = tabularStyle(MaterialTheme.typography.bodySmall)
            )

            Text(
                text = remainingText,
                style = tabularStyle(MaterialTheme.typography.labelLarge),
                color = remainingColor
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        AnimatedSetAsideProgress(
            setAsideMinor = setAsideMinor,
            spendMinor = spendMinor,
            barColor = ObsidianColors.Success
        )

        // Row 4: Equal-width action buttons with glossy Set aside button
        val showSetAsideBtn = !isCovered
        val showMarkPaidBtn = isBilledDue

        if (showSetAsideBtn || showMarkPaidBtn) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showSetAsideBtn && showMarkPaidBtn) {
                    GlossyPrimaryButton(
                        text = "Set aside",
                        onClick = { onSetAsideClick(selected) },
                        icon = Icons.Rounded.Savings,
                        modifier = Modifier.weight(1f),
                        height = 40.dp
                    )
                    ObsidianSecondaryButton(
                        text = "Mark paid",
                        onClick = { onMarkPaidClick(selected) },
                        icon = Icons.Rounded.TaskAlt,
                        modifier = Modifier.weight(1f),
                        height = 40.dp
                    )
                } else if (showSetAsideBtn) {
                    GlossyPrimaryButton(
                        text = "Set aside",
                        onClick = { onSetAsideClick(selected) },
                        icon = Icons.Rounded.Savings,
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp
                    )
                } else if (showMarkPaidBtn) {
                    ObsidianSecondaryButton(
                        text = "Mark paid",
                        onClick = { onMarkPaidClick(selected) },
                        icon = Icons.Rounded.TaskAlt,
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp
                    )
                }
            }
        }

        // Expandable dropdown: instant during tour step transitions so spotlight glides cleanly in 1 step
        if (tourForcedExpanded != null) {
            if (effectiveExpanded) {
                PendingPreviewDrawer(
                    cardNickname = card.nickname,
                    pendingTransactions = pendingTransactions,
                    coveredMinorMap = coveredMinorMap,
                    onEditTransaction = onEditTransaction,
                    onViewMoreInActivity = onViewMoreInActivity
                )
            }
        } else {
            AnimatedVisibility(
                visible = effectiveExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                PendingPreviewDrawer(
                    cardNickname = card.nickname,
                    pendingTransactions = pendingTransactions,
                    coveredMinorMap = coveredMinorMap,
                    onEditTransaction = onEditTransaction,
                    onViewMoreInActivity = onViewMoreInActivity
                )
            }
        }
    }
}

@Composable
private fun CycleSwitchBar(
    cycles: List<CycleSummary>,
    selectedCycleId: String,
    currencyCode: String,
    onSelectCycle: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ObsidianColors.SurfaceLow,
        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            cycles.forEach { cycleSummary ->
                val selected = cycleSummary.cycle.id == selectedCycleId
                val isBilled = cycleSummary.stage == CycleStage.BILLED_DUE
                val totals = cycleSummary.totalsByCurrency.firstOrNull { it.currencyCode == currencyCode }
                    ?: cycleSummary.totalsByCurrency.firstOrNull()
                val effCurrency = totals?.currencyCode ?: currencyCode
                val remMinor = totals?.remainingToSetAsideMinor ?: 0L
                val isParked = totals != null && remMinor == 0L

                val tabStatusText = when {
                    isParked -> "Parked"
                    remMinor > 0L -> "${CurrencyCatalog.formatMinor(remMinor, effCurrency)} left"
                    else -> CurrencyCatalog.formatMinor(0L, effCurrency)
                }
                val tabStatusColor = when {
                    isParked -> ObsidianColors.Success
                    isBilled && remMinor > 0L -> ObsidianColors.Warning
                    else -> ObsidianColors.Platinum.copy(alpha = 0.85f)
                }

                Surface(
                    onClick = { onSelectCycle(cycleSummary.cycle.id) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) ObsidianColors.SurfaceHigh else Color.Transparent,
                    border = if (selected) {
                        BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.25f))
                    } else {
                        null
                    }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isParked -> ObsidianColors.Success
                                            isBilled -> Color(0xFFA5B4FC)
                                            else -> ObsidianColors.Warning
                                        }
                                    )
                            )
                            Text(
                                text = if (isBilled) "Billed" else "Ongoing",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) ObsidianColors.Platinum else ObsidianColors.Muted,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = formatCycleRangeDayFirst(
                                cycleSummary.cycle.startEpochDay,
                                cycleSummary.cycle.billEpochDay
                            ),
                            style = tabularStyle(MaterialTheme.typography.labelSmall),
                            color = ObsidianColors.Muted,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = tabStatusText,
                            style = tabularStyle(MaterialTheme.typography.labelMedium),
                            fontWeight = FontWeight.SemiBold,
                            color = tabStatusColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingPreviewDrawer(
    cardNickname: String,
    pendingTransactions: List<CardTransaction>,
    coveredMinorMap: Map<String, Long>,
    onEditTransaction: (CardTransaction) -> Unit,
    onViewMoreInActivity: () -> Unit
) {
            val previewPending = pendingTransactions.take(4)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (pendingTransactions.isNotEmpty()) {
                                Icons.Rounded.PendingActions
                            } else {
                                Icons.Rounded.CheckCircleOutline
                            },
                            contentDescription = null,
                            tint = if (pendingTransactions.isNotEmpty()) {
                                ObsidianColors.Warning
                            } else {
                                ObsidianColors.Success
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (pendingTransactions.isNotEmpty()) {
                                "Needs set aside (${pendingTransactions.size})"
                            } else {
                                "All entries set aside"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.Platinum
                        )
                    }
                    if (pendingTransactions.size > 4) {
                        Text(
                            text = "Showing latest 4",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.Muted
                        )
                    }
                }

                if (previewPending.isEmpty()) {
                    Text(
                        text = "No unpaid purchases waiting in this cycle for $cardNickname.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.SurfaceLow,
                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Column {
                            previewPending.forEachIndexed { idx, tx ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = ObsidianColors.OutlineVariant
                                    )
                                }
                                val isManual = tx.source == TransactionSource.MANUAL_FALLBACK
                                val parkedForTx = coveredMinorMap[tx.id] ?: 0L
                                val remainingForTx = (tx.amountMinor - parkedForTx).coerceAtLeast(0L)
                                val isPartial = parkedForTx > 0L && remainingForTx > 0L
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onEditTransaction(tx) }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconBadge(
                                        icon = if (isManual) Icons.Rounded.EditNote else Icons.Rounded.Sms,
                                        tint = ObsidianColors.OnWarningContainer,
                                        backgroundColor = ObsidianColors.WarningContainer,
                                        size = 28.dp,
                                        iconSize = 15.dp,
                                        borderColor = ObsidianColors.Warning.copy(alpha = 0.25f)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = tx.displayMerchant(),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = ObsidianColors.Platinum,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isPartial) {
                                                "${formatEpochMsShort(tx.occurredAtMs)} · Part set aside (${CurrencyCatalog.formatMinor(parkedForTx, tx.currencyCode)} of ${CurrencyCatalog.formatMinor(tx.amountMinor, tx.currencyCode)})"
                                            } else {
                                                "${formatEpochMsShort(tx.occurredAtMs)} · ${if (isManual) "Manual" else "SMS"} · Not set aside"
                                            },
                                            style = tabularStyle(MaterialTheme.typography.labelSmall),
                                            color = if (isPartial) ObsidianColors.Warning else ObsidianColors.Muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isPartial) {
                                            val frac = (parkedForTx.toFloat() / tx.amountMinor.toFloat()).coerceIn(0f, 1f)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(2.5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(ObsidianColors.SurfaceHighest)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(frac)
                                                        .height(2.5.dp)
                                                        .background(ObsidianColors.Success)
                                                )
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = CurrencyCatalog.formatMinor(
                                                if (isPartial) remainingForTx else tx.amountMinor,
                                                tx.currencyCode
                                            ),
                                            style = tabularStyle(MaterialTheme.typography.labelLarge),
                                            color = ObsidianColors.Warning
                                        )
                                        if (isPartial) {
                                            Text(
                                                text = "left",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = ObsidianColors.Muted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    onClick = onViewMoreInActivity,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianColors.SurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (pendingTransactions.size > 4) {
                                "View all ${pendingTransactions.size} in Activity"
                            } else {
                                "View more in Activity"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.Platinum
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = ObsidianColors.Platinum,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
}

private data class PillSpec(
    val text: String,
    val bg: Color,
    val fg: Color,
    val border: Color,
    val icon: ImageVector
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttentionItemCard(
    tx: CardTransaction,
    linkedCard: Card?,
    activeCards: List<Card>,
    onAssign: (txId: String, cardId: String, rememberLast4: Boolean) -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit
) {
    var rememberRule by remember(tx.id) { mutableStateOf(tx.capturedLast4Hint != null) }
    val isRefund = tx.kind == TransactionKind.REFUND

    MinimalCard(contentPadding = 16.dp, cornerRadius = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(
                icon = if (isRefund) Icons.Rounded.Replay else Icons.Rounded.Sms,
                tint = if (isRefund) ObsidianColors.OnSuccessContainer else ObsidianColors.OnWarningContainer,
                backgroundColor = if (isRefund) ObsidianColors.SuccessContainer else ObsidianColors.WarningContainer,
                borderColor = if (isRefund) {
                    ObsidianColors.Success.copy(alpha = 0.25f)
                } else {
                    ObsidianColors.Warning.copy(alpha = 0.25f)
                }
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tx.displayMerchant(),
                    style = MaterialTheme.typography.titleSmall,
                    color = ObsidianColors.Platinum,
                    maxLines = 1
                )
                Text(
                    text = if (isRefund) {
                        buildString {
                            append("Detected refund")
                            if (linkedCard != null) {
                                val shortName = linkedCard.nickname.substringBefore(" ")
                                append(" · $shortName")
                                if (!linkedCard.last4Hint.isNullOrBlank()) {
                                    append(" ••${linkedCard.last4Hint}")
                                }
                            } else if (!tx.capturedLast4Hint.isNullOrBlank()) {
                                append(" · Ending ••${tx.capturedLast4Hint}")
                            }
                        }
                    } else {
                        buildString {
                            append("Unassigned SMS")
                            if (!tx.capturedLast4Hint.isNullOrBlank()) {
                                append(" · Ending ••${tx.capturedLast4Hint}")
                            } else {
                                append(" · ${formatEpochMsShort(tx.occurredAtMs)}")
                            }
                        }
                    },
                    style = tabularStyle(MaterialTheme.typography.bodySmall),
                    color = ObsidianColors.Muted,
                    maxLines = 1
                )
            }
            Text(
                text = (if (isRefund) "+" else "") +
                    CurrencyCatalog.formatMinor(tx.amountMinor, tx.currencyCode),
                style = tabularStyle(MaterialTheme.typography.titleSmall),
                color = if (isRefund) ObsidianColors.Success else ObsidianColors.Platinum
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (tx.cardId == null && activeCards.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeCards.forEach { card ->
                    val shortName = card.nickname.substringBefore(" ")
                    val chipText = if (!card.last4Hint.isNullOrBlank()) {
                        "$shortName ••${card.last4Hint}"
                    } else {
                        card.nickname
                    }
                    Surface(
                        onClick = { onAssign(tx.id, card.id, rememberRule) },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianColors.SurfaceHigh,
                        border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreditCard,
                                contentDescription = null,
                                tint = ObsidianColors.Muted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = chipText,
                                style = tabularStyle(MaterialTheme.typography.labelMedium),
                                color = ObsidianColors.Platinum
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!tx.capturedLast4Hint.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { rememberRule = !rememberRule },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = rememberRule,
                            onCheckedChange = { rememberRule = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = ObsidianColors.Platinum,
                                checkmarkColor = ObsidianColors.OnPlatinum,
                                uncheckedColor = ObsidianColors.Muted
                            ),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Always match ••${tx.capturedLast4Hint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.Muted
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                TextButton(
                    onClick = onIgnore,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = ObsidianColors.Muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.Muted
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ObsidianSecondaryButton(
                    text = if (isRefund) "Apply refund" else "Confirm",
                    onClick = onConfirm,
                    icon = Icons.Rounded.Check,
                    modifier = Modifier.weight(1f),
                    height = 38.dp
                )
                TextButton(
                    onClick = onIgnore,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = ObsidianColors.Muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.Muted
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CycleDetailSheet(
    summary: CycleSummary,
    transactions: List<CardTransaction>,
    transfers: List<SetAsideTransfer>,
    accountsById: Map<String, Account>,
    coverageMap: Map<String, TransactionCoverage>,
    coveredMinorMap: Map<String, Long>,
    onDismiss: () -> Unit,
    onSelectTransaction: (CardTransaction) -> Unit,
    onEditTransfer: (SetAsideTransfer) -> Unit,
    onSetAside: () -> Unit,
    onMarkPaid: (() -> Unit)?
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val txById = remember(transactions) { transactions.associateBy { it.id } }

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
            CardDotTitle(
                nickname = summary.card.nickname,
                last4Hint = summary.card.last4Hint,
                colorArgb = summary.card.colorArgb
            )
            Text(
                text = formatCycleLabel(summary),
                style = tabularStyle(MaterialTheme.typography.bodySmall),
                color = ObsidianColors.Muted
            )
            HorizontalDivider(color = ObsidianColors.OutlineVariant)

            Text(
                text = "Transactions (${transactions.size})",
                style = MaterialTheme.typography.labelLarge,
                color = ObsidianColors.Platinum
            )
            if (transactions.isEmpty()) {
                Text(
                    text = "No transactions in this cycle yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObsidianColors.Muted
                )
            } else {
                transactions.take(8).forEach { tx ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTransaction(tx) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tx.displayMerchant(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = ObsidianColors.Platinum,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val cov = coverageMap[tx.id]
                            val parked = coveredMinorMap[tx.id] ?: 0L
                            val statusSuffix = when {
                                tx.kind == TransactionKind.REFUND || cov == TransactionCoverage.ADJUSTED -> " · Refund offset"
                                cov == TransactionCoverage.COVERED -> " · Set aside"
                                cov == TransactionCoverage.PARTIAL -> " · Part set aside (${CurrencyCatalog.formatMinor(parked, tx.currencyCode)})"
                                tx.status == TransactionStatus.CONFIRMED -> " · Not set aside"
                                else -> ""
                            }
                            Text(
                                text = formatEpochMsShort(tx.occurredAtMs) + statusSuffix,
                                style = tabularStyle(MaterialTheme.typography.labelMedium),
                                color = when (cov) {
                                    TransactionCoverage.COVERED -> ObsidianColors.Success
                                    TransactionCoverage.PARTIAL -> ObsidianColors.Warning
                                    else -> ObsidianColors.Muted
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = (if (tx.kind == TransactionKind.REFUND) "−" else "") +
                                CurrencyCatalog.formatMinor(tx.amountMinor, tx.currencyCode),
                            style = tabularStyle(MaterialTheme.typography.bodyMedium),
                            color = ObsidianColors.Platinum
                        )
                    }
                }
            }

            if (transfers.isNotEmpty()) {
                HorizontalDivider(color = ObsidianColors.OutlineVariant)
                Text(
                    text = "Set-aside transfers (${transfers.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.Platinum
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.SurfaceLow,
                    border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                ) {
                    Column {
                        transfers.forEachIndexed { idx, transfer ->
                            if (idx > 0) {
                                HorizontalDivider(color = ObsidianColors.OutlineVariant)
                            }
                            val cycleAlloc = transfer.allocations.firstOrNull { it.cardCycleId == summary.cycle.id }
                            val allocMinor = transfer.allocations
                                .filter { it.cardCycleId == summary.cycle.id }
                                .sumOf { it.allocatedAmountMinor }
                            val fromName = transfer.fromAccountId?.let { accountsById[it]?.nickname }
                            val toName = accountsById[transfer.toAccountId]?.nickname ?: "Set-Aside"
                            val linkedTx = cycleAlloc?.targetTransactionId?.let { txById[it] }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onEditTransfer(transfer) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (fromName != null) "$fromName → $toName" else "To $toName",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = ObsidianColors.Platinum,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildString {
                                        append(formatEpochMsShort(transfer.transferredAtMs))
                                        if (linkedTx != null) {
                                            append(" · Covers ${linkedTx.displayMerchant()}")
                                        } else {
                                            append(" · Auto (oldest first)")
                                        }
                                        if (transfer.note.isNotBlank()) {
                                            append(" · ${transfer.note}")
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = tabularStyle(MaterialTheme.typography.labelSmall),
                                        color = if (linkedTx != null) ObsidianColors.Success else ObsidianColors.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = CurrencyCatalog.formatMinor(allocMinor, transfer.currencyCode),
                                    style = tabularStyle(MaterialTheme.typography.bodyMedium),
                                    fontWeight = FontWeight.Medium,
                                    color = ObsidianColors.Success
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Edit transfer",
                                    tint = ObsidianColors.Muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlossyPrimaryButton(
                    text = "Set aside",
                    onClick = onSetAside,
                    icon = Icons.Rounded.Savings,
                    modifier = Modifier.weight(1f)
                )
                if (onMarkPaid != null) {
                    ObsidianSecondaryButton(
                        text = "Mark paid",
                        onClick = onMarkPaid,
                        icon = Icons.Rounded.TaskAlt,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
