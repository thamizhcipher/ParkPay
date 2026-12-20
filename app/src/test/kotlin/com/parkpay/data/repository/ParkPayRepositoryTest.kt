package com.parkpay.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.parser.ParseConfidence
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.data.local.ParkPayDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class ParkPayRepositoryTest {

    private lateinit var database: ParkPayDatabase
    private lateinit var repository: ParkPayRepository
    private val zoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ParkPayRepository(database, zoneId)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `recordParsedSmsIfNew deduplicates same hash and assigns cycle accurately`() = runTest {
        val dec14Ms = LocalDate.of(2026, 12, 14).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard(
            nickname = "Travel Card",
            networkTag = "Visa",
            last4Hint = "4321",
            statementDay = 4,
            dueDay = 19,
            colorArgb = 0xFF0F5C4D,
            nowMs = dec14Ms
        )

        val detected = ParsedSmsResult.Detected(
            kind = TransactionKind.PURCHASE,
            amountMinor = 300_000L,
            currencyCode = "INR",
            merchant = "Store",
            capturedLast4Hint = "4321",
            matchedCardId = card.id,
            confidence = ParseConfidence.HIGH,
            recommendedStatus = TransactionStatus.CONFIRMED,
            occurredAtMs = dec14Ms,
            dedupHash = "hash-123"
        )

        assertThat(repository.recordParsedSmsIfNew(detected, dec14Ms)).isTrue()
        // Duplicate SMS with identical dedupHash must be ignored
        assertThat(repository.recordParsedSmsIfNew(detected, dec14Ms + 1000)).isFalse()

        val txs = repository.transactionsFlow.first()
        assertThat(txs).hasSize(1)
        assertThat(txs.first().cycleId).isNotNull()
    }

    @Test
    fun `assignAndConfirmTransaction links cycle and optionally creates CardRule`() = runTest {
        val dec14Ms = LocalDate.of(2026, 12, 14).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard("Everyday", null, null, 4, 19, 0xFF0F5C4D, nowMs = dec14Ms)

        val unassigned = ParsedSmsResult.Detected(
            kind = TransactionKind.PURCHASE,
            amountMinor = 89_900L,
            currencyCode = "INR",
            merchant = "Cafe",
            capturedLast4Hint = "7788",
            matchedCardId = null,
            confidence = ParseConfidence.MEDIUM,
            recommendedStatus = TransactionStatus.NEEDS_REVIEW,
            occurredAtMs = dec14Ms,
            dedupHash = "hash-unassigned"
        )
        repository.recordParsedSmsIfNew(unassigned, dec14Ms)

        val txId = repository.transactionsFlow.first().single().id
        repository.assignAndConfirmTransaction(txId, card.id, rememberLast4Rule = true)

        val updated = repository.transactionsFlow.first().single()
        assertThat(updated.cardId).isEqualTo(card.id)
        assertThat(updated.cycleId).isNotNull()
        assertThat(updated.status).isEqualTo(TransactionStatus.CONFIRMED)

        val rules = repository.cardRulesFlow.first()
        assertThat(rules).hasSize(1)
        assertThat(rules.single().last4Hint).isEqualTo("7788")
    }

    @Test
    fun `partial set aside transfers and mark paid flow update snapshot accurately`() = runTest {
        val dec14Ms = LocalDate.of(2026, 12, 14).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard("Main", null, "4321", 4, 19, 0xFF0F5C4D, nowMs = dec14Ms)
        val salary = repository.createAccount("Salary", AccountKind.SOURCE, "INR", dec14Ms)
        val savings = repository.createAccount("Savings", AccountKind.SET_ASIDE, "INR", dec14Ms)

        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 300_000L,
            currencyCode = "INR",
            merchant = "Electronics",
            note = "",
            occurredAtMs = dec14Ms,
            nowMs = dec14Ms
        )

        val cycleId = repository.cyclesFlow.first().single().id

        // Dec transfer ₹1,500
        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "Dec salary portion",
            transferredAtMs = dec14Ms,
            cycleAllocations = listOf(cycleId to 150_000L),
            nowMs = dec14Ms
        )

        val jan5 = LocalDate.of(2027, 1, 5)
        val jan5Snapshot = repository.observeSnapshot { jan5 }.first()
        assertThat(jan5Snapshot.billedDueCycles).hasSize(1)
        assertThat(jan5Snapshot.billedDueCycles.single().totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(150_000L)

        // Jan transfer ₹1,500
        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "Jan salary portion",
            transferredAtMs = jan5.atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli(),
            cycleAllocations = listOf(cycleId to 150_000L)
        )

        val fullyCovered = repository.observeSnapshot { jan5 }.first()
        assertThat(fullyCovered.billedDueCycles.single().totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(0L)

        // Mark paid
        repository.setCyclePaid(cycleId, paid = true)
        val settled = repository.observeSnapshot { jan5 }.first()
        assertThat(settled.billedDueCycles).isEmpty()
        assertThat(settled.paidCycles).hasSize(1)
    }

    @Test
    fun `set aside transfer works cleanly when optional source account is omitted`() = runTest {
        val dec14Ms = LocalDate.of(2026, 12, 14).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard("Main", null, "4321", 4, 19, 0xFF3B4CCA, nowMs = dec14Ms)
        val savings = repository.createAccount("Savings", AccountKind.SET_ASIDE, "INR", dec14Ms)

        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 100_000L,
            currencyCode = "INR",
            merchant = "Store",
            note = "",
            occurredAtMs = dec14Ms,
            nowMs = dec14Ms
        )
        val cycleId = repository.cyclesFlow.first().single().id

        repository.recordSetAsideTransfer(
            fromAccountId = null,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "",
            transferredAtMs = dec14Ms,
            cycleAllocations = listOf(cycleId to 100_000L),
            nowMs = dec14Ms
        )

        val snapshot = repository.observeSnapshot { LocalDate.of(2026, 12, 20) }.first()
        assertThat(snapshot.currentCycles.single().totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(0L)
    }

    @Test
    fun `updateSetAsideTransfer and unSetAsideTransaction handle pinned and auto pool transfers cleanly`() = runTest {
        val dec6Ms = LocalDate.of(2026, 12, 6).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val dec7Ms = LocalDate.of(2026, 12, 7).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard("Main", null, "1364", 4, 19, 0xFF3B4CCA, nowMs = dec6Ms)
        val salary = repository.createAccount("Salary", AccountKind.SOURCE, "INR", dec6Ms)
        val savings = repository.createAccount("Savings", AccountKind.SET_ASIDE, "INR", dec6Ms)

        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 88_500L,
            currencyCode = "INR",
            merchant = "PTM*MYNTRA",
            note = "",
            occurredAtMs = dec6Ms,
            nowMs = dec6Ms
        )
        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 30_500L,
            currencyCode = "INR",
            merchant = "MYNTRA",
            note = "",
            occurredAtMs = dec7Ms,
            nowMs = dec7Ms
        )

        val cycleId = repository.cyclesFlow.first().single().id
        val txs = repository.transactionsFlow.first().sortedBy { it.occurredAtMs }
        val olderTx = txs[0]
        val newerTx = txs[1]

        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "Auto batch",
            transferredAtMs = dec7Ms,
            cycleAllocations = listOf(cycleId to 30_500L),
            nowMs = dec7Ms
        )

        // Shift auto pool coverage from older PARTIAL tx to newer unpaid purchase
        repository.unSetAsideTransaction(olderTx.id, shiftAutoPoolToOthers = true)
        val afterShift = repository.observeSnapshot { LocalDate.of(2026, 12, 9) }.first()
        assertThat(afterShift.transactionCoverage[olderTx.id]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(afterShift.transactionCoverage[newerTx.id]).isEqualTo(TransactionCoverage.COVERED)

        // Pin transfer explicitly back to olderTx via updateSetAsideTransfer (clears skipAutoCover)
        val transferId = repository.transfersFlow.first().single().id
        repository.updateSetAsideTransfer(
            transferId = transferId,
            fromAccountId = salary.id,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "Pinned to older",
            transferredAtMs = dec7Ms,
            cycleAllocations = listOf(cycleId to 88_500L),
            targetTransactionId = olderTx.id
        )
        val afterUpdate = repository.observeSnapshot { LocalDate.of(2026, 12, 9) }.first()
        assertThat(afterUpdate.transactionCoverage[olderTx.id]).isEqualTo(TransactionCoverage.COVERED)
        assertThat(afterUpdate.transactionCoverage[newerTx.id]).isEqualTo(TransactionCoverage.PENDING)

        // Un-set aside pinned transfer removes it and returns olderTx to PENDING
        repository.unSetAsideTransaction(olderTx.id, shiftAutoPoolToOthers = false)
        val afterPinnedUnset = repository.observeSnapshot { LocalDate.of(2026, 12, 9) }.first()
        assertThat(afterPinnedUnset.transactionCoverage[olderTx.id]).isEqualTo(TransactionCoverage.PENDING)
        assertThat(repository.transfersFlow.first()).isEmpty()
    }

    @Test
    fun `updating card and account details preserves linked transactions, cycles, rules, and transfers`() = runTest {
        val dec10Ms = LocalDate.of(2026, 12, 10).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val card = repository.createCard(
            nickname = "HSBC live+",
            networkTag = "Visa",
            last4Hint = "1364",
            statementDay = 4,
            dueDay = 19,
            colorArgb = 0xFF22262E,
            nowMs = dec10Ms
        )
        val salary = repository.createAccount("Salary", AccountKind.SOURCE, "INR", dec10Ms)
        val savings = repository.createAccount("Savings", AccountKind.SET_ASIDE, "INR", dec10Ms)

        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 88_500L,
            currencyCode = "INR",
            merchant = "MYNTRA",
            note = "",
            occurredAtMs = dec10Ms,
            nowMs = dec10Ms
        )
        val originalCycle = repository.cyclesFlow.first().single()
        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = savings.id,
            currencyCode = "INR",
            note = "Parked",
            transferredAtMs = dec10Ms,
            cycleAllocations = listOf(originalCycle.id to 88_500L),
            nowMs = dec10Ms
        )

        // Edit card color, networkTag (Visa -> Mastercard), nickname, and last4Hint
        repository.updateCard(
            card.copy(
                nickname = "HSBC Live Plus",
                networkTag = "Mastercard",
                last4Hint = "9999",
                colorArgb = 0xFF2B303A
            )
        )

        // Edit both source and set-aside accounts (previously wiped fromAccountId or threw FK error on toAccountId)
        repository.updateAccount(salary.copy(nickname = "Primary Salary"))
        repository.updateAccount(savings.copy(nickname = "ParkPay Vault"))

        val updatedCard = repository.cardsFlow.first().single()
        assertThat(updatedCard.networkTag).isEqualTo("Mastercard")
        assertThat(updatedCard.colorArgb).isEqualTo(0xFF2B303A)

        val txAfter = repository.transactionsFlow.first().single()
        assertThat(txAfter.cardId).isEqualTo(card.id)
        assertThat(txAfter.cycleId).isEqualTo(originalCycle.id)

        val rulesAfter = repository.cardRulesFlow.first()
        assertThat(rulesAfter).hasSize(1)
        assertThat(rulesAfter.single().cardId).isEqualTo(card.id)

        val transferAfter = repository.transfersFlow.first().single()
        assertThat(transferAfter.fromAccountId).isEqualTo(salary.id)
        assertThat(transferAfter.toAccountId).isEqualTo(savings.id)
        assertThat(transferAfter.allocations).hasSize(1)
        assertThat(transferAfter.allocations.single().cardCycleId).isEqualTo(originalCycle.id)
        assertThat(transferAfter.allocations.single().allocatedAmountMinor).isEqualTo(88_500L)
    }
}
