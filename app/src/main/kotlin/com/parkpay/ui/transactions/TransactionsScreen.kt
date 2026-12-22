package com.parkpay.ui.transactions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parkpay.core.model.ActivityCoverageSummary
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.ui.ParkPayUiState
import com.parkpay.ui.components.EmptyPlaceholder
import com.parkpay.ui.components.MinimalCard
import com.parkpay.ui.components.NetworkBadgePill
import com.parkpay.ui.components.ObsidianSecondaryButton
import com.parkpay.ui.components.PlatinumPrimaryButton
import com.parkpay.ui.components.StickyScreenHeader
import com.parkpay.ui.components.formatCycleRangeDayFirst
import com.parkpay.ui.components.formatEpochMsShort
import com.parkpay.ui.components.tabularStyle
import com.parkpay.ui.onboarding.GuidedTourStep
import com.parkpay.ui.onboarding.TourTargetIds
import com.parkpay.ui.onboarding.tourTarget
import com.parkpay.ui.theme.ObsidianColors

private enum class ActivityFilter(val label: String) {
    ALL("All"),
    NOT_SET_ASIDE("Not set aside"),
    SET_ASIDE("Set aside"),
    ADJUSTED("Adjusted"),
    SMS("SMS"),
    MANUAL("Manual"),
    PAID_CYCLES("Paid cycles")
}

private data class CardActivityGroup(
    val key: String,
    val card: Card?,
    val entries: List<CardTransaction>,
    val netTotalMinor: Long,
    val coveredPurchaseMinor: Long,
    val pendingPurchaseMinor: Long
)

@Composable
fun TransactionsScreen(
    state: ParkPayUiState,
    selectedCardFilterId: String?,
    activeTourStep: GuidedTourStep? = null,
    onClearCardFilter: () -> Unit,
    onAddManualClick: () -> Unit,
    onEditTransaction: (CardTransaction) -> Unit,
    onSetAsideTransaction: (CardTransaction) -> Unit = {},
    onUnsetAsideTransaction: (CardTransaction) -> Unit = {},
    onReopenCycle: (String) -> Unit
) {
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }
    // Cards start collapsed by default; only Unassigned SMS opens expanded by default.
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }
    val expandedPaidCycles = remember { mutableStateMapOf<String, Boolean>() }
    var cycleForConfirmUnpaid by remember { mutableStateOf<CycleSummary?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(activeTourStep) {
        if (activeTourStep == GuidedTourStep.STEP_4_ACTIVITY_FIFO) {
            filter = ActivityFilter.ALL
            listState.scrollToItem(0)
        }
    }

    val snapshot = state.snapshot
    val currencyCode = state.settings.defaultCurrencyCode
    val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
    val coverageMap = snapshot.transactionCoverage
    val coveredMinorMap = snapshot.transactionCoveredMinor
    val paidCycleIds = remember(snapshot.paidCycles) {
        snapshot.paidCycles.map { it.cycle.id }.toSet()
    }
    val filteredCard = selectedCardFilterId?.let { cardsById[it] }

    val headerTotals = remember(snapshot.activeCurrencyTotals, currencyCode) {
        snapshot.activeCurrencyTotals.firstOrNull { it.currencyCode == currencyCode }
            ?: snapshot.activeCurrencyTotals.firstOrNull()
    }
    val parkedMinor = headerTotals?.totalSetAsideMinor ?: 0L
    val remainingMinor = headerTotals?.totalRemainingToSetAsideMinor ?: 0L

    val groupedByCard = remember(
        state.transactions,
        state.cards,
        coverageMap,
        coveredMinorMap,
        paidCycleIds,
        filter,
        selectedCardFilterId
    ) {
        if (filter == ActivityFilter.PAID_CYCLES) return@remember emptyList()

        val filtered = state.transactions.filter { tx ->
            if (tx.status == TransactionStatus.IGNORED) return@filter false
            if (tx.cycleId != null && tx.cycleId in paidCycleIds) return@filter false
            if (selectedCardFilterId != null && tx.cardId != selectedCardFilterId) return@filter false
            val coverage = coverageMap[tx.id] ?: TransactionCoverage.PENDING
            when (filter) {
                ActivityFilter.ALL -> true
                ActivityFilter.NOT_SET_ASIDE ->
                    tx.kind == TransactionKind.PURCHASE &&
                        (coverage == TransactionCoverage.PENDING || coverage == TransactionCoverage.PARTIAL)
                ActivityFilter.SET_ASIDE ->
                    tx.kind == TransactionKind.PURCHASE && coverage == TransactionCoverage.COVERED
                ActivityFilter.ADJUSTED ->
                    tx.kind == TransactionKind.REFUND || coverage == TransactionCoverage.ADJUSTED
                ActivityFilter.SMS -> tx.source == TransactionSource.SMS_AUTO
                ActivityFilter.MANUAL -> tx.source == TransactionSource.MANUAL_FALLBACK
                ActivityFilter.PAID_CYCLES -> false
            }
        }

        filtered
            .groupBy { it.cardId ?: "__unassigned__" }
            .entries
            .map { (key, list) ->
                val card = if (key == "__unassigned__") null else cardsById[key]
                val netMinor = list.sumOf {
                    if (it.kind == TransactionKind.PURCHASE) it.amountMinor else -it.amountMinor
                }
                val coveredPurchases = list
                    .filter { it.kind == TransactionKind.PURCHASE }
                    .sumOf { coveredMinorMap[it.id] ?: 0L }
                val pendingPurchases = list
                    .filter {
                        val cov = coverageMap[it.id]
                        it.kind == TransactionKind.PURCHASE &&
                            (cov == TransactionCoverage.PENDING || cov == TransactionCoverage.PARTIAL)
                    }
                    .sumOf { (it.amountMinor - (coveredMinorMap[it.id] ?: 0L)).coerceAtLeast(0L) }

                CardActivityGroup(
                    key = key,
                    card = card,
                    entries = list.sortedByDescending { it.occurredAtMs },
                    netTotalMinor = netMinor,
                    coveredPurchaseMinor = coveredPurchases,
                    pendingPurchaseMinor = pendingPurchases
                )
            }
            .sortedWith(
                compareBy<CardActivityGroup> { it.card != null }
                    .thenByDescending { it.entries.maxOfOrNull { tx -> tx.occurredAtMs } ?: 0L }
            )
    }

    val filteredPaidCycles = remember(snapshot.paidCycles, selectedCardFilterId) {
        if (selectedCardFilterId == null) {
            snapshot.paidCycles
        } else {
            snapshot.paidCycles.filter { it.card.id == selectedCardFilterId }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.Background)
    ) {
        StickyScreenHeader(
            title = "Activity",
            parkedMinor = parkedMinor,
            remainingMinor = remainingMinor,
            currencyCode = currencyCode,
            onAddEntryClick = onAddManualClick
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Background),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("filters") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredCard != null) {
                        item("card_scope_chip") {
                            Surface(
                                onClick = onClearCardFilter,
                                shape = RoundedCornerShape(999.dp),
                                color = ObsidianColors.SurfaceHigh,
                                border = BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CreditCard,
                                        contentDescription = null,
                                        tint = ObsidianColors.Platinum,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = filteredCard.nickname,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ObsidianColors.Platinum
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear card filter",
                                        tint = ObsidianColors.Muted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    items(ActivityFilter.entries) { item ->
                        val selected = filter == item
                        Surface(
                            onClick = { filter = item },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) ObsidianColors.Platinum else ObsidianColors.SurfaceHigh,
                            border = if (selected) null else BorderStroke(1.dp, ObsidianColors.OutlineVariant)
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) ObsidianColors.OnPlatinum else ObsidianColors.Muted,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            if (filter == ActivityFilter.PAID_CYCLES) {
                item("coverage_bar") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CoverageSummaryBar(
                            summary = snapshot.activityCoverage,
                            currencyCode = currencyCode
                        )
                    }
                }
                if (filteredPaidCycles.isEmpty()) {
                    item("empty_paid") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            EmptyPlaceholder(
                                title = "No paid cycles yet",
                                subtitle = "When you tap Mark paid on a billed cycle in Overview, its settled summary moves here."
                            )
                        }
                    }
                } else {
                    items(filteredPaidCycles, key = { "paid_${it.cycle.id}" }) { paid ->
                        val totals = paid.totalsByCurrency.firstOrNull { it.currencyCode == currencyCode }
                            ?: paid.totalsByCurrency.firstOrNull()
                        val effectiveCurrency = totals?.currencyCode ?: currencyCode
                        val cycleTransactions = remember(state.transactions, paid.cycle.id) {
                            state.transactions
                                .filter { it.cycleId == paid.cycle.id && it.status != TransactionStatus.IGNORED }
                                .sortedByDescending { it.occurredAtMs }
                        }
                        val isCycleExpanded = expandedPaidCycles[paid.cycle.id] ?: false
                        val cycleChevronRotation by animateFloatAsState(
                            targetValue = if (isCycleExpanded) 0f else -90f,
                            animationSpec = tween(200),
                            label = "paidCycleChevron"
                        )

                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            MinimalCard(contentPadding = 16.dp, cornerRadius = 12.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            NetworkBadgePill(networkTag = paid.card.networkTag)
                                            Text(
                                                text = paid.card.nickname,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = ObsidianColors.Platinum,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (!paid.card.last4Hint.isNullOrBlank()) {
                                                Text(
                                                    text = "••${paid.card.last4Hint}",
                                                    style = tabularStyle(MaterialTheme.typography.bodySmall),
                                                    color = ObsidianColors.Muted,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Text(
                                            text = buildString {
                                                append(
                                                    formatCycleRangeDayFirst(
                                                        paid.cycle.startEpochDay,
                                                        paid.cycle.billEpochDay
                                                    )
                                                )
                                                append(" · Settled")
                                                paid.cycle.paidAtMs?.let {
                                                    append(" ${formatEpochMsShort(it)}")
                                                }
                                            },
                                            style = tabularStyle(MaterialTheme.typography.labelMedium),
                                            color = ObsidianColors.Muted
                                        )
                                    }

                                    ObsidianSecondaryButton(
                                        text = "Mark unpaid",
                                        onClick = { cycleForConfirmUnpaid = paid },
                                        icon = Icons.Rounded.History,
                                        height = 36.dp
                                    )
                                }

                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = ObsidianColors.OutlineVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Total spend",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ObsidianColors.Muted
                                        )
                                        Text(
                                            text = CurrencyCatalog.formatMinor(
                                                totals?.netSpendMinor ?: 0L,
                                                effectiveCurrency
                                            ),
                                            style = tabularStyle(MaterialTheme.typography.titleSmall),
                                            color = ObsidianColors.Platinum
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = ObsidianColors.Success,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Parked & paid",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ObsidianColors.Muted
                                            )
                                        }
                                        Text(
                                            text = CurrencyCatalog.formatMinor(
                                                totals?.setAsideMinor ?: 0L,
                                                effectiveCurrency
                                            ),
                                            style = tabularStyle(MaterialTheme.typography.titleSmall),
                                            color = ObsidianColors.Success
                                        )
                                    }
                                }

                                if (cycleTransactions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = ObsidianColors.OutlineVariant
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { expandedPaidCycles[paid.cycle.id] = !isCycleExpanded }
                                            .padding(top = 10.dp, bottom = if (isCycleExpanded) 6.dp else 0.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${cycleTransactions.size} ${if (cycleTransactions.size == 1) "transaction" else "transactions"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ObsidianColors.Muted
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = if (isCycleExpanded) "Hide transactions" else "Show transactions",
                                            tint = ObsidianColors.Muted,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .rotate(cycleChevronRotation)
                                        )
                                    }

                                    AnimatedVisibility(visible = isCycleExpanded) {
                                        Column {
                                            cycleTransactions.forEach { tx ->
                                                HorizontalDivider(
                                                    thickness = 1.dp,
                                                    color = ObsidianColors.OutlineVariant
                                                )
                                                TransactionRowItem(
                                                    tx = tx,
                                                    coverage = coverageMap[tx.id] ?: TransactionCoverage.PENDING,
                                                    coveredMinor = coveredMinorMap[tx.id] ?: 0L,
                                                    isCyclePaid = true,
                                                    onClick = { onEditTransaction(tx) },
                                                    onSetAsideClick = {},
                                                    onReleaseClick = {}
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (groupedByCard.isEmpty()) {
                item("tour_fifo_empty_block") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .tourTarget(TourTargetIds.ACTIVITY_FIFO_SPOTLIGHT),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CoverageSummaryBar(
                            summary = snapshot.activityCoverage,
                            currencyCode = currencyCode
                        )
                        EmptyPlaceholder(
                            title = "No matching entries",
                            subtitle = if (filteredCard != null) {
                                "No matching entries found for ${filteredCard.nickname}."
                            } else {
                                "Incoming credit-card SMS alerts appear grouped by card here, or add a manual entry anytime."
                            },
                            actionLabel = if (filteredCard != null) "Show all cards" else "Add purchase",
                            onAction = if (filteredCard != null) onClearCardFilter else onAddManualClick
                        )
                    }
                }
            } else {
                item("tour_fifo_spotlight_block") {
                    val firstGroup = groupedByCard.first()
                    val firstDefaultExpanded = firstGroup.card == null ||
                        activeTourStep == GuidedTourStep.STEP_4_ACTIVITY_FIFO ||
                        (selectedCardFilterId != null && firstGroup.card.id == selectedCardFilterId)
                    val firstExpanded = if (activeTourStep == GuidedTourStep.STEP_4_ACTIVITY_FIFO) {
                        true
                    } else {
                        expandedGroups[firstGroup.key] ?: firstDefaultExpanded
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .tourTarget(TourTargetIds.ACTIVITY_FIFO_SPOTLIGHT),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CoverageSummaryBar(
                            summary = snapshot.activityCoverage,
                            currencyCode = currencyCode
                        )
                        GlossyActivityCardGroup(
                            group = firstGroup,
                            isExpanded = firstExpanded,
                            coverageMap = coverageMap,
                            coveredMinorMap = coveredMinorMap,
                            paidCycleIds = paidCycleIds,
                            currencyCode = currencyCode,
                            onToggleExpand = { expandedGroups[firstGroup.key] = !firstExpanded },
                            onEditTransaction = onEditTransaction,
                            onSetAsideTransaction = onSetAsideTransaction,
                            onUnsetAsideTransaction = onUnsetAsideTransaction
                        )
                    }
                }

                items(groupedByCard.drop(1), key = { it.key }) { group ->
                    val defaultExpanded = group.card == null ||
                        (selectedCardFilterId != null && group.card.id == selectedCardFilterId)
                    val isExpanded = expandedGroups[group.key] ?: defaultExpanded

                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        GlossyActivityCardGroup(
                            group = group,
                            isExpanded = isExpanded,
                            coverageMap = coverageMap,
                            coveredMinorMap = coveredMinorMap,
                            paidCycleIds = paidCycleIds,
                            currencyCode = currencyCode,
                            onToggleExpand = { expandedGroups[group.key] = !isExpanded },
                            onEditTransaction = onEditTransaction,
                            onSetAsideTransaction = onSetAsideTransaction,
                            onUnsetAsideTransaction = onUnsetAsideTransaction
                        )
                    }
                }
            }
        }
    }

    cycleForConfirmUnpaid?.let { summary ->
        AlertDialog(
            onDismissRequest = { cycleForConfirmUnpaid = null },
            containerColor = ObsidianColors.SurfaceCard,
            titleContentColor = ObsidianColors.Platinum,
            textContentColor = ObsidianColors.Muted,
            title = { Text("Mark ${summary.card.nickname} bill unpaid?") },
            text = {
                Text(
                    "Cycle ${formatCycleRangeDayFirst(summary.cycle.startEpochDay, summary.cycle.billEpochDay)} will move back to active cycles in Overview and Activity, and its transactions will reappear in your active totals."
                )
            },
            confirmButton = {
                PlatinumPrimaryButton(
                    text = "Mark unpaid",
                    onClick = {
                        onReopenCycle(summary.cycle.id)
                        cycleForConfirmUnpaid = null
                    },
                    icon = Icons.Rounded.History,
                    height = 36.dp
                )
            },
            dismissButton = {
                TextButton(onClick = { cycleForConfirmUnpaid = null }) {
                    Text("Cancel", color = ObsidianColors.Muted)
                }
            }
        )
    }
}

@Composable
private fun CoverageSummaryBar(
    summary: ActivityCoverageSummary,
    currencyCode: String
) {
    MinimalCard(contentPadding = 12.dp, cornerRadius = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Set aside (${summary.coveredCount})",
                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                    color = ObsidianColors.Muted
                )
                Text(
                    text = CurrencyCatalog.formatMinor(summary.coveredMinor, currencyCode),
                    style = tabularStyle(MaterialTheme.typography.titleSmall),
                    color = ObsidianColors.Success
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(1.dp)
                    .height(30.dp)
                    .background(ObsidianColors.OutlineVariant)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Adjusted (${summary.adjustedCount})",
                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                    color = ObsidianColors.Muted
                )
                Text(
                    text = if (summary.adjustedMinor > 0L) {
                        "−${CurrencyCatalog.formatMinor(summary.adjustedMinor, currencyCode)}"
                    } else {
                        CurrencyCatalog.formatMinor(0L, currencyCode)
                    },
                    style = tabularStyle(MaterialTheme.typography.titleSmall),
                    color = ObsidianColors.Platinum
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(1.dp)
                    .height(30.dp)
                    .background(ObsidianColors.OutlineVariant)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Pending (${summary.pendingCount})",
                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                    color = ObsidianColors.Muted
                )
                Text(
                    text = CurrencyCatalog.formatMinor(summary.pendingMinor, currencyCode),
                    style = tabularStyle(MaterialTheme.typography.titleSmall),
                    color = ObsidianColors.Warning
                )
            }
        }
    }
}

@Composable
private fun GlossyActivityCardGroup(
    group: CardActivityGroup,
    isExpanded: Boolean,
    coverageMap: Map<String, TransactionCoverage>,
    coveredMinorMap: Map<String, Long>,
    paidCycleIds: Set<String>,
    currencyCode: String,
    onToggleExpand: () -> Unit,
    onEditTransaction: (CardTransaction) -> Unit,
    onSetAsideTransaction: (CardTransaction) -> Unit,
    onUnsetAsideTransaction: (CardTransaction) -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 0f else -90f,
        animationSpec = tween(200),
        label = "chevronRotation"
    )

    val cardAccent = group.card?.let { Color(it.colorArgb) } ?: ObsidianColors.SurfaceHighest
    val glossyHeaderBg = Brush.linearGradient(
        colors = listOf(
            lerp(ObsidianColors.SurfaceHighest, cardAccent, 0.28f),
            lerp(ObsidianColors.SurfaceHigh, cardAccent, 0.16f),
            ObsidianColors.SurfaceCard
        ),
        start = Offset(0f, 0f),
        end = Offset(900f, 380f)
    )
    val glassSheen = Brush.linearGradient(
        colors = listOf(
            ObsidianColors.Platinum.copy(alpha = 0.08f),
            ObsidianColors.Platinum.copy(alpha = 0.02f),
            Color.Transparent
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, 240f)
    )

    val purchaseDenominator = (group.coveredPurchaseMinor + group.pendingPurchaseMinor).coerceAtLeast(1L)
    val targetProgress = when {
        group.coveredPurchaseMinor <= 0L && group.pendingPurchaseMinor <= 0L -> 1f
        else -> (group.coveredPurchaseMinor.toFloat() / purchaseDenominator.toFloat()).coerceIn(0f, 1f)
    }
    val animatedBarProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(420),
        label = "cardActivityBar"
    )
    val barColor = if (group.pendingPurchaseMinor == 0L || group.coveredPurchaseMinor >= group.pendingPurchaseMinor) {
        ObsidianColors.Success
    } else {
        ObsidianColors.Warning
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.SurfaceCard,
        border = BorderStroke(1.dp, ObsidianColors.Platinum.copy(alpha = 0.13f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Glossy Mini-Card Header matching Stitch redesigned Activity tab
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(glossyHeaderBg)
                    .background(glassSheen)
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (group.card != null) {
                            NetworkBadgePill(networkTag = group.card.networkTag)
                            Text(
                                text = group.card.nickname,
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Platinum,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!group.card.last4Hint.isNullOrBlank()) {
                                Text(
                                    text = "••${group.card.last4Hint}",
                                    style = tabularStyle(MaterialTheme.typography.labelMedium),
                                    color = ObsidianColors.Muted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sms,
                                contentDescription = null,
                                tint = ObsidianColors.Warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Unassigned SMS",
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Warning
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = ObsidianColors.Muted,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildString {
                            append("${group.entries.size} ${if (group.entries.size == 1) "transaction" else "transactions"}")
                            if (group.pendingPurchaseMinor > 0L) {
                                append(" · ${CurrencyCatalog.formatMinor(group.pendingPurchaseMinor, currencyCode)} pending")
                            }
                        },
                        style = tabularStyle(MaterialTheme.typography.labelMedium),
                        color = ObsidianColors.Muted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = CurrencyCatalog.formatMinor(group.netTotalMinor, currencyCode),
                        style = tabularStyle(MaterialTheme.typography.titleSmall),
                        color = ObsidianColors.Platinum
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(ObsidianColors.OutlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedBarProgress)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column {
                    group.entries.forEach { tx ->
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = ObsidianColors.OutlineVariant
                        )
                        TransactionRowItem(
                            tx = tx,
                            coverage = coverageMap[tx.id] ?: TransactionCoverage.PENDING,
                            coveredMinor = coveredMinorMap[tx.id] ?: 0L,
                            isCyclePaid = tx.cycleId != null && tx.cycleId in paidCycleIds,
                            onClick = { onEditTransaction(tx) },
                            onSetAsideClick = { onSetAsideTransaction(tx) },
                            onReleaseClick = { onUnsetAsideTransaction(tx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionRowItem(
    tx: CardTransaction,
    coverage: TransactionCoverage,
    coveredMinor: Long,
    isCyclePaid: Boolean,
    onClick: () -> Unit,
    onSetAsideClick: () -> Unit,
    onReleaseClick: () -> Unit
) {
    val isRefund = tx.kind == TransactionKind.REFUND || coverage == TransactionCoverage.ADJUSTED
    val isManual = tx.source == TransactionSource.MANUAL_FALLBACK
    val remainingForTx = (tx.amountMinor - coveredMinor).coerceAtLeast(0L)
    val isPartial = !isRefund && (coverage == TransactionCoverage.PARTIAL || (coveredMinor > 0L && remainingForTx > 0L))
    val isCovered = !isRefund && coverage == TransactionCoverage.COVERED
    val eligibleActivePurchase = !isCyclePaid &&
        tx.kind == TransactionKind.PURCHASE &&
        tx.status == TransactionStatus.CONFIRMED &&
        tx.cycleId != null
    val canSetAsideSingle = eligibleActivePurchase &&
        (coverage == TransactionCoverage.PENDING || isPartial) &&
        remainingForTx > 0L
    val canReleaseSingle = eligibleActivePurchase &&
        (isCovered || isPartial || coveredMinor > 0L)

    val sourceTag = when {
        isRefund -> "Refund"
        isManual -> "Manual"
        else -> "SMS"
    }
    val metadataLine = buildString {
        append(formatEpochMsShort(tx.occurredAtMs))
        append(" · ")
        append(sourceTag)
        when (tx.status) {
            TransactionStatus.NEEDS_REVIEW -> append(" · Review")
            TransactionStatus.IGNORED -> append(" · Ignored")
            TransactionStatus.CONFIRMED -> Unit
        }
    }
    val (allocationLabel, allocationColor) = when {
        isRefund -> "Adjusted" to ObsidianColors.Platinum.copy(alpha = 0.85f)
        isCovered -> "Set aside" to ObsidianColors.Success
        coverage == TransactionCoverage.IGNORED -> "Dismissed" to ObsidianColors.Muted
        isPartial -> "${CurrencyCatalog.formatMinor(remainingForTx, tx.currencyCode)} left" to ObsidianColors.Warning
        else -> "Pending" to ObsidianColors.Warning
    }

    val hasIndependentQuickAction = canSetAsideSingle || canReleaseSingle

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Region 1: Independent clickable content opening the Edit Transaction sheet
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
                .padding(
                    start = 16.dp,
                    top = 12.dp,
                    bottom = 12.dp,
                    end = if (hasIndependentQuickAction) 4.dp else 6.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = tx.displayMerchant(),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ObsidianColors.Platinum,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metadataLine,
                    style = tabularStyle(MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp)),
                    color = ObsidianColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = (if (isRefund) "−" else "") +
                        CurrencyCatalog.formatMinor(tx.amountMinor, tx.currencyCode),
                    style = tabularStyle(
                        MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    ),
                    color = ObsidianColors.Platinum,
                    maxLines = 1
                )
                Text(
                    text = allocationLabel,
                    style = tabularStyle(
                        MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    ),
                    color = allocationColor,
                    maxLines = 1
                )
            }

            if (!hasIndependentQuickAction) {
                TransactionPassiveIndicator(
                    isRefund = isRefund,
                    isCyclePaid = isCyclePaid,
                    isCovered = isCovered
                )
            }
        }

        // Region 2: Independent trailing 48dp quick-action target (never propagates tap to parent row)
        if (hasIndependentQuickAction) {
            Box(
                modifier = Modifier.padding(end = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                TransactionQuickActionButton(
                    merchantName = tx.displayMerchant(),
                    isPartial = isPartial,
                    canSetAside = canSetAsideSingle,
                    coveredMinor = coveredMinor,
                    amountMinor = tx.amountMinor,
                    remainingLabel = CurrencyCatalog.formatMinor(remainingForTx, tx.currencyCode),
                    onSetAsideClick = onSetAsideClick,
                    onReleaseClick = onReleaseClick
                )
            }
        }
    }
}

@Composable
private fun TransactionQuickActionButton(
    merchantName: String,
    isPartial: Boolean,
    canSetAside: Boolean,
    coveredMinor: Long,
    amountMinor: Long,
    remainingLabel: String,
    onSetAsideClick: () -> Unit,
    onReleaseClick: () -> Unit
) {
    when {
        canSetAside && isPartial -> {
            val fraction = (coveredMinor.toFloat() / amountMinor.coerceAtLeast(1L).toFloat())
                .coerceIn(0.08f, 0.94f)
            IconButton(
                onClick = onSetAsideClick,
                modifier = Modifier.size(48.dp)
            ) {
                PartialAllocationIcon(
                    fraction = fraction,
                    contentDescription = "Set aside remaining $remainingLabel for $merchantName"
                )
            }
        }

        canSetAside -> {
            IconButton(
                onClick = onSetAsideClick,
                modifier = Modifier.size(48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.SurfaceHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Set aside $merchantName",
                        tint = ObsidianColors.Platinum,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        else -> {
            IconButton(
                onClick = onReleaseClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Release allocation for $merchantName",
                    tint = ObsidianColors.Success,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun TransactionPassiveIndicator(
    isRefund: Boolean,
    isCyclePaid: Boolean,
    isCovered: Boolean
) {
    when {
        isRefund -> {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Adjusted transaction" },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.SurfaceLow),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        tint = ObsidianColors.Muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        isCyclePaid && isCovered -> {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Settled in paid cycle" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = ObsidianColors.Muted.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        else -> {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = ObsidianColors.Muted.copy(alpha = 0.5f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PartialAllocationIcon(
    fraction: Float,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val trackColor = ObsidianColors.Warning.copy(alpha = 0.42f)
    val arcColor = ObsidianColors.Warning
    Canvas(
        modifier = modifier
            .size(22.dp)
            .semantics { this.contentDescription = contentDescription }
    ) {
        val strokeWidth = 2.4.dp.toPx()
        val inset = strokeWidth / 2f
        val diameter = size.minDimension - strokeWidth
        drawCircle(
            color = trackColor,
            radius = diameter / 2f,
            style = Stroke(
                width = strokeWidth,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
            )
        )
        drawArc(
            color = arcColor,
            startAngle = -90f,
            sweepAngle = 360f * fraction,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(diameter, diameter),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}
