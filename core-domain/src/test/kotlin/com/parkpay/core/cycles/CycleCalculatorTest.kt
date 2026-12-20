package com.parkpay.core.cycles

import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.model.TransferCycleAllocation
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CycleCalculatorTest {

    private val cardA = Card(
        id = "card-a",
        nickname = "Travel Card",
        last4Hint = "4321",
        statementDay = 4,
        dueDay = 19,
        createdAtMs = 1L
    )

    private val cardB = Card(
        id = "card-b",
        nickname = "Daily Card",
        last4Hint = "8812",
        statementDay = 15,
        dueDay = 2,
        createdAtMs = 1L
    )

    private val salaryAccount = Account(
        id = "acc-src",
        nickname = "Salary Account",
        kind = AccountKind.SOURCE,
        defaultCurrency = "INR",
        createdAtMs = 1L
    )

    private val savingsAccount = Account(
        id = "acc-save",
        nickname = "Savings Account",
        kind = AccountKind.SET_ASIDE,
        defaultCurrency = "INR",
        createdAtMs = 1L
    )

    private val decJanCycle = CardCycle(
        id = "cyc-a-jan",
        cardId = cardA.id,
        cycleKey = "2027-01",
        startEpochDay = LocalDate.of(2026, 12, 5).toEpochDay(),
        billEpochDay = LocalDate.of(2027, 1, 4).toEpochDay(),
        dueEpochDay = LocalDate.of(2027, 1, 19).toEpochDay()
    )

    private val janFebCycle = CardCycle(
        id = "cyc-a-feb",
        cardId = cardA.id,
        cycleKey = "2027-02",
        startEpochDay = LocalDate.of(2027, 1, 5).toEpochDay(),
        billEpochDay = LocalDate.of(2027, 2, 4).toEpochDay(),
        dueEpochDay = LocalDate.of(2027, 2, 19).toEpochDay()
    )

    @Test
    fun `partial set-asides across dec and jan accurately cover dec 14 purchase while concurrent jan cycle runs`() {
        val purchase3k = CardTransaction(
            id = "tx1",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 300_000L, // ₹3,000.00
            currencyCode = "INR",
            merchant = "Electronics Store",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 100L,
            createdAtMs = 100L
        )
        val janPurchase800 = CardTransaction(
            id = "tx2",
            cardId = cardA.id,
            cycleId = janFebCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 80_000L, // ₹800.00
            currencyCode = "INR",
            merchant = "Grocery",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 200L,
            createdAtMs = 200L
        )
        val decTransfer = SetAsideTransfer(
            id = "tr1",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 150_000L, // ₹1,500.00 in Dec
            currencyCode = "INR",
            transferredAtMs = 150L,
            createdAtMs = 150L,
            allocations = listOf(
                TransferCycleAllocation("al1", "tr1", decJanCycle.id, 150_000L)
            )
        )
        val janTransfer = SetAsideTransfer(
            id = "tr2",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 150_000L, // ₹1,500.00 in Jan
            currencyCode = "INR",
            transferredAtMs = 250L,
            createdAtMs = 250L,
            allocations = listOf(
                TransferCycleAllocation("al2", "tr2", decJanCycle.id, 150_000L)
            )
        )

        val today = LocalDate.of(2027, 1, 7).toEpochDay()
        val snapshotBeforeJanTransfer = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle, janFebCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(purchase3k, janPurchase800),
            transfers = listOf(decTransfer),
            todayEpochDay = today
        )

        assertThat(snapshotBeforeJanTransfer.billedDueCycles).hasSize(1)
        assertThat(snapshotBeforeJanTransfer.currentCycles).hasSize(1)
        val decCycleBefore = snapshotBeforeJanTransfer.billedDueCycles.first().totalsByCurrency.first()
        assertThat(decCycleBefore.netSpendMinor).isEqualTo(300_000L)
        assertThat(decCycleBefore.setAsideMinor).isEqualTo(150_000L)
        assertThat(decCycleBefore.remainingToSetAsideMinor).isEqualTo(150_000L)

        // Now add the second ₹1,500 transfer from Jan salary
        val snapshotAfterJanTransfer = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle, janFebCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(purchase3k, janPurchase800),
            transfers = listOf(decTransfer, janTransfer),
            todayEpochDay = today
        )

        val decCycleAfter = snapshotAfterJanTransfer.billedDueCycles.first().totalsByCurrency.first()
        assertThat(decCycleAfter.setAsideMinor).isEqualTo(300_000L)
        assertThat(decCycleAfter.remainingToSetAsideMinor).isEqualTo(0L)

        val activeTotals = snapshotAfterJanTransfer.activeCurrencyTotals.first()
        assertThat(activeTotals.totalSpendMinor).isEqualTo(380_000L)
        assertThat(activeTotals.totalSetAsideMinor).isEqualTo(300_000L)
        assertThat(activeTotals.totalRemainingToSetAsideMinor).isEqualTo(80_000L)
    }

    @Test
    fun `marking cycle paid clears it from active overview and parked balances while keeping history`() {
        val cardBCycle = CardCycle(
            id = "cyc-b-jan",
            cardId = cardB.id,
            cycleKey = "2027-01",
            startEpochDay = LocalDate.of(2026, 12, 16).toEpochDay(),
            billEpochDay = LocalDate.of(2027, 1, 15).toEpochDay(),
            dueEpochDay = LocalDate.of(2027, 2, 2).toEpochDay()
        )
        val tx = CardTransaction(
            id = "tx-paid",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 300_000L,
            currencyCode = "INR",
            merchant = "Store",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 100L,
            createdAtMs = 100L
        )
        val splitTransfer = SetAsideTransfer(
            id = "tr-split",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 400_000L,
            currencyCode = "INR",
            transferredAtMs = 120L,
            createdAtMs = 120L,
            allocations = listOf(
                TransferCycleAllocation("al1", "tr-split", decJanCycle.id, 300_000L),
                TransferCycleAllocation("al2", "tr-split", cardBCycle.id, 100_000L)
            )
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA, cardB),
            cycles = listOf(decJanCycle.copy(isPaid = true, paidAtMs = 999L), cardBCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(tx),
            transfers = listOf(splitTransfer),
            todayEpochDay = LocalDate.of(2027, 1, 20).toEpochDay()
        )

        assertThat(snapshot.paidCycles).hasSize(1)
        assertThat(snapshot.billedDueCycles).hasSize(1) // cardBCycle is unpaid & billed
        // Parked balance only counts unpaid cycle allocations (₹1,000 from cardBCycle)
        assertThat(snapshot.parkedByAccount.first().totalsByCurrency["INR"]).isEqualTo(100_000L)
    }

    @Test
    fun `unconfirmed refunds do not alter net spend until confirmed`() {
        val purchase = CardTransaction(
            id = "p1",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 200_000L,
            currencyCode = "INR",
            merchant = "Merchant",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 10L,
            createdAtMs = 10L
        )
        val pendingRefund = CardTransaction(
            id = "r1",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.REFUND,
            amountMinor = 50_000L,
            currencyCode = "INR",
            merchant = "Merchant",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.NEEDS_REVIEW,
            occurredAtMs = 20L,
            createdAtMs = 20L
        )

        val today = LocalDate.of(2026, 12, 20).toEpochDay()
        val beforeConfirm = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(purchase, pendingRefund),
            transfers = emptyList(),
            todayEpochDay = today
        )
        assertThat(beforeConfirm.currentCycles.first().totalsByCurrency.first().netSpendMinor)
            .isEqualTo(200_000L)
        assertThat(beforeConfirm.needsReviewTransactions).hasSize(1)

        val afterConfirm = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(purchase, pendingRefund.copy(status = TransactionStatus.CONFIRMED)),
            transfers = emptyList(),
            todayEpochDay = today
        )
        assertThat(afterConfirm.currentCycles.first().totalsByCurrency.first().netSpendMinor)
            .isEqualTo(150_000L)
        assertThat(afterConfirm.needsReviewTransactions).isEmpty()
        assertThat(afterConfirm.activityCoverage.adjustedCount).isEqualTo(1)
        assertThat(afterConfirm.activityCoverage.adjustedMinor).isEqualTo(50_000L)
    }

    @Test
    fun `fifo transaction coverage classifies earliest purchases set aside and newest pending`() {
        val olderPurchase = CardTransaction(
            id = "p-old",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 150_000L,
            currencyCode = "INR",
            merchant = "Coffee",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 100L,
            createdAtMs = 100L
        )
        val newerPurchase = CardTransaction(
            id = "p-new",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 150_000L,
            currencyCode = "INR",
            merchant = "Groceries",
            source = TransactionSource.MANUAL_FALLBACK,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 200L,
            createdAtMs = 200L
        )
        val transfer = SetAsideTransfer(
            id = "tr-half",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 150_000L,
            currencyCode = "INR",
            transferredAtMs = 250L,
            createdAtMs = 250L,
            allocations = listOf(TransferCycleAllocation("a1", "tr-half", decJanCycle.id, 150_000L))
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(olderPurchase, newerPurchase),
            transfers = listOf(transfer),
            todayEpochDay = LocalDate.of(2026, 12, 20).toEpochDay()
        )

        assertThat(snapshot.transactionCoverage["p-old"]).isEqualTo(TransactionCoverage.COVERED)
        assertThat(snapshot.transactionCoverage["p-new"]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(snapshot.activityCoverage.totalCount).isEqualTo(2)
        assertThat(snapshot.activityCoverage.coveredCount).isEqualTo(1)
        assertThat(snapshot.activityCoverage.coveredMinor).isEqualTo(150_000L)
        assertThat(snapshot.activityCoverage.pendingCount).isEqualTo(1)
        assertThat(snapshot.activityCoverage.pendingMinor).isEqualTo(150_000L)
    }

    @Test
    fun `targeted single-transaction set aside covers newer purchase without forcing fifo on older`() {
        val olderMyntra = CardTransaction(
            id = "tx-myntra",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 30_500L,
            currencyCode = "INR",
            merchant = "MYNTRA",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 100L,
            createdAtMs = 100L
        )
        val newerReliance = CardTransaction(
            id = "tx-reliance",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 79_900L,
            currencyCode = "INR",
            merchant = "RELIANCE",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 200L,
            createdAtMs = 200L
        )
        val targetedTransfer = SetAsideTransfer(
            id = "tr-reliance",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 79_900L,
            currencyCode = "INR",
            transferredAtMs = 250L,
            createdAtMs = 250L,
            allocations = listOf(
                TransferCycleAllocation(
                    id = "al-target",
                    transferId = "tr-reliance",
                    cardCycleId = decJanCycle.id,
                    allocatedAmountMinor = 79_900L,
                    targetTransactionId = newerReliance.id
                )
            )
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(olderMyntra, newerReliance),
            transfers = listOf(targetedTransfer),
            todayEpochDay = LocalDate.of(2026, 12, 20).toEpochDay()
        )

        assertThat(snapshot.transactionCoverage[newerReliance.id]).isEqualTo(TransactionCoverage.COVERED)
        assertThat(snapshot.transactionCoverage[olderMyntra.id]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(snapshot.activityCoverage.coveredMinor).isEqualTo(79_900L)
        assertThat(snapshot.activityCoverage.pendingMinor).isEqualTo(30_500L)
    }

    @Test
    fun `empty past billed cycle is excluded while empty current cycle stays visible`() {
        val emptyBilledCycle = CardCycle(
            id = "cyc-old-empty",
            cardId = cardA.id,
            cycleKey = "2026-12",
            startEpochDay = LocalDate.of(2026, 11, 5).toEpochDay(),
            billEpochDay = LocalDate.of(2026, 12, 4).toEpochDay(),
            dueEpochDay = LocalDate.of(2026, 12, 19).toEpochDay()
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(emptyBilledCycle, decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = emptyList(),
            transfers = emptyList(),
            todayEpochDay = LocalDate.of(2026, 12, 9).toEpochDay()
        )

        assertThat(snapshot.billedDueCycles).isEmpty()
        assertThat(snapshot.currentCycles.map { it.cycle.id }).containsExactly(decJanCycle.id)
    }

    @Test
    fun `strict fifo applies partial credit to older item without skipping ahead to smaller newer item`() {
        val t1 = CardTransaction(
            id = "tx-177",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 17_700L,
            currencyCode = "INR",
            merchant = "Zomato",
            source = TransactionSource.MANUAL_FALLBACK,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 100L,
            createdAtMs = 100L
        )
        val t2 = CardTransaction(
            id = "tx-885",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 88_500L,
            currencyCode = "INR",
            merchant = "PTM*MYNTRA",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 200L,
            createdAtMs = 200L
        )
        val t3 = CardTransaction(
            id = "tx-305",
            cardId = cardA.id,
            cycleId = decJanCycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 30_500L,
            currencyCode = "INR",
            merchant = "MYNTRA",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = 300L,
            createdAtMs = 300L
        )
        val transfer885 = SetAsideTransfer(
            id = "tr-885",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 88_500L,
            currencyCode = "INR",
            transferredAtMs = 400L,
            createdAtMs = 400L,
            allocations = listOf(TransferCycleAllocation("a885", "tr-885", decJanCycle.id, 88_500L))
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(decJanCycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(t1, t2, t3),
            transfers = listOf(transfer885),
            todayEpochDay = LocalDate.of(2026, 12, 9).toEpochDay()
        )

        // ₹885 covers ₹177 completely and partially covers ₹708 of ₹885 PTM*MYNTRA; ₹305 MYNTRA stays ₹0 covered.
        assertThat(snapshot.transactionCoverage[t1.id]).isEqualTo(TransactionCoverage.COVERED)
        assertThat(snapshot.transactionCoverage[t2.id]).isEqualTo(TransactionCoverage.PARTIAL)
        assertThat(snapshot.transactionCoverage[t3.id]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(snapshot.transactionCoveredMinor[t1.id]).isEqualTo(17_700L)
        assertThat(snapshot.transactionCoveredMinor[t2.id]).isEqualTo(70_800L)
        assertThat(snapshot.transactionCoveredMinor[t3.id]).isEqualTo(0L)

        // Activity summary totals match exact transferred cash vs remaining obligation (₹885 vs ₹482).
        assertThat(snapshot.activityCoverage.coveredCount).isEqualTo(1)
        assertThat(snapshot.activityCoverage.pendingCount).isEqualTo(2)
        assertThat(snapshot.activityCoverage.coveredMinor).isEqualTo(88_500L)
        assertThat(snapshot.activityCoverage.pendingMinor).isEqualTo(48_200L)
    }

    @Test
    fun `skipAutoCover shifts auto pool coverage to newer unpaid purchase first`() {
        val dec6Ms = LocalDate.of(2026, 12, 6).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val dec7Ms = LocalDate.of(2026, 12, 7).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val window = CycleResolver.resolveWindow(cardA.statementDay, cardA.dueDay, dec6Ms)
        val cycle = CardCycle(
            id = "cyc-skip",
            cardId = cardA.id,
            cycleKey = window.cycleKey,
            startEpochDay = window.startDate.toEpochDay(),
            billEpochDay = window.billDate.toEpochDay(),
            dueEpochDay = window.dueDate.toEpochDay()
        )
        val skippedOlder = CardTransaction(
            id = "t-skip",
            cardId = cardA.id,
            cycleId = cycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 88_500L,
            currencyCode = "INR",
            merchant = "PTM*MYNTRA",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            skipAutoCover = true,
            occurredAtMs = dec6Ms,
            createdAtMs = dec6Ms
        )
        val newerPending = CardTransaction(
            id = "t-newer",
            cardId = cardA.id,
            cycleId = cycle.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 30_500L,
            currencyCode = "INR",
            merchant = "MYNTRA",
            source = TransactionSource.SMS_AUTO,
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = dec7Ms,
            createdAtMs = dec7Ms
        )
        val autoPool = SetAsideTransfer(
            id = "tr-auto",
            fromAccountId = salaryAccount.id,
            toAccountId = savingsAccount.id,
            totalAmountMinor = 30_500L,
            currencyCode = "INR",
            transferredAtMs = dec7Ms,
            createdAtMs = dec7Ms,
            allocations = listOf(TransferCycleAllocation("a1", "tr-auto", cycle.id, 30_500L))
        )

        val snapshot = CycleCalculator.computeSnapshot(
            cards = listOf(cardA),
            cycles = listOf(cycle),
            accounts = listOf(salaryAccount, savingsAccount),
            transactions = listOf(skippedOlder, newerPending),
            transfers = listOf(autoPool),
            todayEpochDay = LocalDate.of(2026, 12, 9).toEpochDay()
        )

        assertThat(snapshot.transactionCoverage[skippedOlder.id]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(snapshot.transactionCoveredMinor[skippedOlder.id]).isEqualTo(0L)
        assertThat(snapshot.transactionCoverage[newerPending.id]).isEqualTo(TransactionCoverage.COVERED)
        assertThat(snapshot.transactionCoveredMinor[newerPending.id]).isEqualTo(30_500L)
    }
}
