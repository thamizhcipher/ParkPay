package com.parkpay.core.cycles

import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.AccountParkedSummary
import com.parkpay.core.model.ActivityCoverageSummary
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCycleTotals
import com.parkpay.core.model.CurrencyOverviewTotals
import com.parkpay.core.model.CycleStage
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.LedgerSnapshot
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.model.TransferCycleAllocation

/**
 * Pure accounting engine computing cycle-scoped obligations, partial/split set-aside
 * progress across salary months, and active overview totals.
 */
object CycleCalculator {

    fun computeSnapshot(
        cards: List<Card>,
        cycles: List<CardCycle>,
        accounts: List<Account>,
        transactions: List<CardTransaction>,
        transfers: List<SetAsideTransfer>,
        todayEpochDay: Long
    ): LedgerSnapshot {
        val cardsById = cards.associateBy { it.id }
        val cyclesById = cycles.associateBy { it.id }

        val activeTxs = transactions.filter { it.status != TransactionStatus.IGNORED }
        val unassigned = activeTxs
            .filter { it.cardId == null || it.cycleId == null }
            .sortedByDescending { it.occurredAtMs }
        val needsReview = activeTxs
            .filter { it.status == TransactionStatus.NEEDS_REVIEW }
            .sortedByDescending { it.occurredAtMs }

        val txsByCycle = activeTxs
            .filter { it.cycleId != null }
            .groupBy { it.cycleId!! }

        // Pair each cycle allocation with its parent transfer's currency and metadata.
        val allocationsByCycle = mutableMapOf<String, MutableList<Pair<SetAsideTransfer, TransferCycleAllocation>>>()
        for (transfer in transfers) {
            for (alloc in transfer.allocations) {
                allocationsByCycle
                    .getOrPut(alloc.cardCycleId) { mutableListOf() }
                    .add(transfer to alloc)
            }
        }

        val cycleSummaries = cycles.mapNotNull { cycle ->
            val card = cardsById[cycle.cardId] ?: return@mapNotNull null
            val cycleTxs = txsByCycle[cycle.id].orEmpty()
            val cycleAllocs = allocationsByCycle[cycle.id].orEmpty()
            val stage = CycleResolver.stageFor(cycle, todayEpochDay)

            // Hide archived cards or past billed cycles that carry zero transactions and zero transfers.
            if (cycleTxs.isEmpty() && cycleAllocs.isEmpty() &&
                (card.archived || stage == CycleStage.BILLED_DUE)
            ) {
                return@mapNotNull null
            }

            val totalsByCurrency = computeCurrencyTotalsForCycle(cycleTxs, cycleAllocs)
            CycleSummary(
                cycle = cycle,
                card = card,
                stage = stage,
                daysUntilDue = cycle.dueEpochDay - todayEpochDay,
                transactionCount = cycleTxs.count { it.status == TransactionStatus.CONFIRMED },
                pendingReviewCount = cycleTxs.count { it.status == TransactionStatus.NEEDS_REVIEW },
                totalsByCurrency = totalsByCurrency
            )
        }

        val billedDue = cycleSummaries
            .filter { it.stage == CycleStage.BILLED_DUE }
            .sortedWith(compareBy<CycleSummary> { it.cycle.dueEpochDay }.thenBy { it.card.nickname })

        val current = cycleSummaries
            .filter { it.stage == CycleStage.CURRENT }
            .sortedWith(compareBy<CycleSummary> { it.cycle.dueEpochDay }.thenBy { it.card.nickname })

        val paid = cycleSummaries
            .filter { it.stage == CycleStage.PAID }
            .sortedWith(
                compareByDescending<CycleSummary> { it.cycle.billEpochDay }
                    .thenBy { it.card.nickname }
            )

        val activeOverviewTotals = computeActiveOverviewTotals(
            unpaidSummaries = billedDue + current,
            unassignedConfirmedTxs = unassigned.filter { it.status == TransactionStatus.CONFIRMED }
        )

        val parkedByAccount = computeParkedByAccount(
            accounts = accounts,
            cyclesById = cyclesById,
            transfers = transfers
        )

        val (coverageMap, coveredMinorMap, activityCoverage) = computeTransactionCoverage(
            transactions = transactions,
            cyclesById = cyclesById,
            allocationsByCycle = allocationsByCycle
        )

        return LedgerSnapshot(
            activeCurrencyTotals = activeOverviewTotals,
            billedDueCycles = billedDue,
            currentCycles = current,
            paidCycles = paid,
            unassignedTransactions = unassigned,
            needsReviewTransactions = needsReview,
            parkedByAccount = parkedByAccount,
            transactionCoverage = coverageMap,
            transactionCoveredMinor = coveredMinorMap,
            activityCoverage = activityCoverage
        )
    }

    private fun computeCurrencyTotalsForCycle(
        cycleTxs: List<CardTransaction>,
        cycleAllocs: List<Pair<SetAsideTransfer, TransferCycleAllocation>>
    ): List<CurrencyCycleTotals> {
        val confirmedTxs = cycleTxs.filter { it.status == TransactionStatus.CONFIRMED }
        val currencies = (confirmedTxs.map { it.currencyCode } + cycleAllocs.map { it.first.currencyCode })
            .distinct()
            .sorted()

        return currencies.map { currency ->
            val purchases = confirmedTxs
                .filter { it.currencyCode == currency && it.kind == TransactionKind.PURCHASE }
                .sumOf { it.amountMinor }
            val refunds = confirmedTxs
                .filter { it.currencyCode == currency && it.kind == TransactionKind.REFUND }
                .sumOf { it.amountMinor }
            val netSpend = purchases - refunds
            val setAside = cycleAllocs
                .filter { it.first.currencyCode == currency }
                .sumOf { it.second.allocatedAmountMinor }

            val positiveSpend = netSpend.coerceAtLeast(0L)
            val remaining = (positiveSpend - setAside).coerceAtLeast(0L)
            val excess = (setAside - positiveSpend).coerceAtLeast(0L)

            CurrencyCycleTotals(
                currencyCode = currency,
                confirmedPurchasesMinor = purchases,
                confirmedRefundsMinor = refunds,
                netSpendMinor = netSpend,
                setAsideMinor = setAside,
                remainingToSetAsideMinor = remaining,
                excessBufferMinor = excess
            )
        }
    }

    private fun computeActiveOverviewTotals(
        unpaidSummaries: List<CycleSummary>,
        unassignedConfirmedTxs: List<CardTransaction>
    ): List<CurrencyOverviewTotals> {
        val spendMap = mutableMapOf<String, Long>()
        val setAsideMap = mutableMapOf<String, Long>()
        val remainingMap = mutableMapOf<String, Long>()
        val excessMap = mutableMapOf<String, Long>()

        for (summary in unpaidSummaries) {
            for (t in summary.totalsByCurrency) {
                spendMap[t.currencyCode] = (spendMap[t.currencyCode] ?: 0L) + t.netSpendMinor
                setAsideMap[t.currencyCode] = (setAsideMap[t.currencyCode] ?: 0L) + t.setAsideMinor
                remainingMap[t.currencyCode] = (remainingMap[t.currencyCode] ?: 0L) + t.remainingToSetAsideMinor
                excessMap[t.currencyCode] = (excessMap[t.currencyCode] ?: 0L) + t.excessBufferMinor
            }
        }

        // Unassigned confirmed card purchases still represent unpaid spend that needs setting aside.
        for (tx in unassignedConfirmedTxs) {
            val delta = if (tx.kind == TransactionKind.PURCHASE) tx.amountMinor else -tx.amountMinor
            spendMap[tx.currencyCode] = (spendMap[tx.currencyCode] ?: 0L) + delta
            if (delta > 0L) {
                remainingMap[tx.currencyCode] = (remainingMap[tx.currencyCode] ?: 0L) + delta
            }
        }

        val allCurrencies = (spendMap.keys + setAsideMap.keys).distinct().sorted()
        return allCurrencies.map { currency ->
            CurrencyOverviewTotals(
                currencyCode = currency,
                totalSpendMinor = spendMap[currency] ?: 0L,
                totalSetAsideMinor = setAsideMap[currency] ?: 0L,
                totalRemainingToSetAsideMinor = remainingMap[currency] ?: 0L,
                totalExcessBufferMinor = excessMap[currency] ?: 0L
            )
        }
    }

    private fun computeParkedByAccount(
        accounts: List<Account>,
        cyclesById: Map<String, CardCycle>,
        transfers: List<SetAsideTransfer>
    ): List<AccountParkedSummary> {
        val setAsideAccounts = accounts.filter { it.kind == AccountKind.SET_ASIDE }
        val parkedMaps = mutableMapOf<String, MutableMap<String, Long>>()

        for (transfer in transfers) {
            for (alloc in transfer.allocations) {
                val targetCycle = cyclesById[alloc.cardCycleId]
                if (targetCycle != null && !targetCycle.isPaid) {
                    val accountMap = parkedMaps.getOrPut(transfer.toAccountId) { mutableMapOf() }
                    accountMap[transfer.currencyCode] =
                        (accountMap[transfer.currencyCode] ?: 0L) + alloc.allocatedAmountMinor
                }
            }
        }

        return setAsideAccounts.mapNotNull { account ->
            val balances = parkedMaps[account.id]?.toMap().orEmpty()
            if (account.archived && balances.isEmpty()) {
                null
            } else {
                AccountParkedSummary(
                    account = account,
                    totalsByCurrency = balances
                )
            }
        }
    }

    private fun computeTransactionCoverage(
        transactions: List<CardTransaction>,
        cyclesById: Map<String, CardCycle>,
        allocationsByCycle: Map<String, List<Pair<SetAsideTransfer, TransferCycleAllocation>>>
    ): Triple<Map<String, TransactionCoverage>, Map<String, Long>, ActivityCoverageSummary> {
        val result = mutableMapOf<String, TransactionCoverage>()
        val coveredMinorMap = mutableMapOf<String, Long>()

        for (tx in transactions) {
            when {
                tx.status == TransactionStatus.IGNORED -> {
                    result[tx.id] = TransactionCoverage.IGNORED
                    coveredMinorMap[tx.id] = 0L
                }
                tx.status == TransactionStatus.NEEDS_REVIEW -> {
                    result[tx.id] = TransactionCoverage.PENDING
                    coveredMinorMap[tx.id] = 0L
                }
                tx.kind == TransactionKind.REFUND -> {
                    result[tx.id] = TransactionCoverage.ADJUSTED
                    coveredMinorMap[tx.id] = 0L
                }
                tx.cycleId == null -> {
                    result[tx.id] = TransactionCoverage.PENDING
                    coveredMinorMap[tx.id] = 0L
                }
            }
        }

        val confirmedPurchasesByCycleCurrency = transactions
            .filter {
                it.status == TransactionStatus.CONFIRMED &&
                    it.kind == TransactionKind.PURCHASE &&
                    it.cycleId != null
            }
            .groupBy { it.cycleId!! to it.currencyCode }

        val confirmedRefundsByCycleCurrency = transactions
            .filter {
                it.status == TransactionStatus.CONFIRMED &&
                    it.kind == TransactionKind.REFUND &&
                    it.cycleId != null
            }
            .groupBy { it.cycleId!! to it.currencyCode }

        for ((key, txs) in confirmedPurchasesByCycleCurrency) {
            val (cycleId, currency) = key
            val cycle = cyclesById[cycleId]
            if (cycle?.isPaid == true) {
                txs.forEach {
                    result[it.id] = TransactionCoverage.COVERED
                    coveredMinorMap[it.id] = it.amountMinor
                }
                continue
            }

            val txIdsInGroup = txs.map { it.id }.toHashSet()
            val currencyAllocs = allocationsByCycle[cycleId].orEmpty()
                .filter { it.first.currencyCode == currency }

            val directByTxId = mutableMapOf<String, Long>()
            var untargetedSetAsideMinor = 0L
            for ((_, alloc) in currencyAllocs) {
                val targetId = alloc.targetTransactionId
                if (targetId != null && targetId in txIdsInGroup) {
                    directByTxId[targetId] = (directByTxId[targetId] ?: 0L) + alloc.allocatedAmountMinor
                } else {
                    untargetedSetAsideMinor += alloc.allocatedAmountMinor
                }
            }

            // First cover purchases linked directly to single-transaction set-asides; any excess joins FIFO pool.
            var leftoverFromDirect = 0L
            val remainingForFifo = mutableListOf<CardTransaction>()
            for (tx in txs) {
                val direct = directByTxId[tx.id] ?: 0L
                if (direct >= tx.amountMinor) {
                    result[tx.id] = TransactionCoverage.COVERED
                    coveredMinorMap[tx.id] = tx.amountMinor
                    leftoverFromDirect += (direct - tx.amountMinor)
                } else {
                    remainingForFifo.add(tx)
                }
            }

            val refundCreditMinor = confirmedRefundsByCycleCurrency[key].orEmpty()
                .sumOf { it.amountMinor }

            // Apply unpinned pool strictly oldest-first across eligible (non-skipped) items first,
            // then apply any leftover surplus onto auto-skipped entries so total cycle pool always reconciles.
            var remainingPool = untargetedSetAsideMinor + leftoverFromDirect + refundCreditMinor
            val ordered = remainingForFifo.sortedWith(
                compareBy<CardTransaction> { it.skipAutoCover }
                    .thenBy { it.occurredAtMs }
                    .thenBy { it.createdAtMs }
            )
            for (tx in ordered) {
                val direct = directByTxId[tx.id] ?: 0L
                val stillNeeded = (tx.amountMinor - direct).coerceAtLeast(0L)
                val fromPool = minOf(stillNeeded, remainingPool)
                val coveredForTx = (direct + fromPool).coerceAtMost(tx.amountMinor)
                coveredMinorMap[tx.id] = coveredForTx
                remainingPool -= fromPool
                result[tx.id] = when {
                    coveredForTx >= tx.amountMinor -> TransactionCoverage.COVERED
                    coveredForTx > 0L -> TransactionCoverage.PARTIAL
                    else -> TransactionCoverage.PENDING
                }
            }
        }

        // Summarize active (unpaid cycle + unassigned) purchases & refunds for the Activity coverage bar.
        val activePurchases = transactions.filter {
            it.status == TransactionStatus.CONFIRMED &&
                it.kind == TransactionKind.PURCHASE &&
                (it.cycleId == null || cyclesById[it.cycleId]?.isPaid != true)
        }
        val activeRefunds = transactions.filter {
            it.status == TransactionStatus.CONFIRMED &&
                it.kind == TransactionKind.REFUND &&
                (it.cycleId == null || cyclesById[it.cycleId]?.isPaid != true)
        }
        val coveredCount = activePurchases.count { result[it.id] == TransactionCoverage.COVERED }
        val pendingCount = activePurchases.count {
            val status = result[it.id]
            status == TransactionCoverage.PENDING || status == TransactionCoverage.PARTIAL
        }
        val totalCoveredMinor = activePurchases.sumOf { coveredMinorMap[it.id] ?: 0L }
        val totalPendingMinor = activePurchases.sumOf { tx ->
            (tx.amountMinor - (coveredMinorMap[tx.id] ?: 0L)).coerceAtLeast(0L)
        }

        val summary = ActivityCoverageSummary(
            totalCount = activePurchases.size,
            totalMinor = activePurchases.sumOf { it.amountMinor },
            coveredCount = coveredCount,
            coveredMinor = totalCoveredMinor,
            pendingCount = pendingCount,
            pendingMinor = totalPendingMinor,
            adjustedCount = activeRefunds.size,
            adjustedMinor = activeRefunds.sumOf { it.amountMinor }
        )

        return Triple(result, coveredMinorMap, summary)
    }
}
