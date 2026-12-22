package com.parkpay.e2e

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.notifications.DueReminderMilestone
import com.parkpay.core.notifications.DueReminderPlanner
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.core.parser.RawSmsInput
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.backup.BackupDetectionResult
import com.parkpay.data.backup.LocalBackupManager
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * End-to-end JVM/Robolectric user-journey integration tests running against a real SQLite Room
 * database (foreign keys enabled), SmsPurchaseParser, LocalBackupManager, and DueReminderPlanner.
 */
@RunWith(RobolectricTestRunner::class)
class UserJourneyIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: ParkPayDatabase
    private lateinit var repository: ParkPayRepository
    private lateinit var preferencesRepository: AppPreferencesRepository
    private lateinit var backupManager: LocalBackupManager
    private val parser = SmsPurchaseParser()
    private val zoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cleanupBackupDir()
        database = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ParkPayRepository(database, zoneId)
        preferencesRepository = AppPreferencesRepository(context)
        backupManager = LocalBackupManager(context, repository, preferencesRepository)
    }

    @After
    fun tearDown() {
        database.close()
        cleanupBackupDir()
    }

    @Test
    fun `complete lifecycle journey preserves accounting integrity across edits, reminders, paid cycles, and backup restore`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = true
        )
        preferencesRepository.setGuidedTourCompleted(true)

        val nov20Ms = LocalDate.of(2026, 11, 20).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val nov25Ms = LocalDate.of(2026, 11, 25).atTime(14, 0).atZone(zoneId).toInstant().toEpochMilli()
        val dec1Ms = LocalDate.of(2026, 12, 1).atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli()
        val dec10Ms = LocalDate.of(2026, 12, 10).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()

        // 1. Create two cards and Source / Set-Aside accounts
        val hsbc = repository.createCard(
            nickname = "HSBC live+",
            networkTag = "Visa",
            last4Hint = "1364",
            statementDay = 4,
            dueDay = 19,
            colorArgb = 0xFF22262E,
            optionalSenderToken = "HSBCBK",
            nowMs = nov20Ms
        )
        val rbl = repository.createCard(
            nickname = "RBL Play",
            networkTag = "Mastercard",
            last4Hint = "6599",
            statementDay = 4,
            dueDay = 19,
            colorArgb = 0xFF2B303A,
            nowMs = nov20Ms
        )
        val salary = repository.createAccount("Salary Account", AccountKind.SOURCE, "INR", nov20Ms)
        val vault = repository.createAccount("Savings Vault", AccountKind.SET_ASIDE, "INR", nov20Ms)

        // 2. Capture SMS purchases (matched + unassigned) and a refund
        val cards = repository.cardsFlow.first()
        val rules = repository.cardRulesFlow.first()
        val salt = preferencesRepository.getOrCreateInstallSalt()

        val hsbcSms = parser.parse(
            RawSmsInput(
                senderAddress = "AD-HSBCBK",
                body = "Your HSBC Credit Card xx1364 has been used at RELIANCE RETAIL LIMITE for INR 799.00 on 20-11-26.",
                receivedAtMs = nov20Ms
            ),
            defaultCurrencyCode = "INR",
            cards = cards,
            rules = rules,
            installSalt = salt
        ) as ParsedSmsResult.Detected
        assertThat(hsbcSms.merchant).isEqualTo("RELIANCE RETAIL LIMITE")
        assertThat(repository.recordParsedSmsIfNew(hsbcSms, nov20Ms)).isTrue()
        // Duplicate SMS must be deduplicated cleanly
        assertThat(repository.recordParsedSmsIfNew(hsbcSms, nov20Ms + 500)).isFalse()

        val unassignedSms = parser.parse(
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Spent INR 1,000.00 on Credit Card xx7788 at BOOKSTORE on 25-11-26.",
                receivedAtMs = nov25Ms
            ),
            defaultCurrencyCode = "INR",
            cards = cards,
            rules = rules,
            installSalt = salt
        ) as ParsedSmsResult.Detected
        assertThat(unassignedSms.matchedCardId).isNull()
        assertThat(repository.recordParsedSmsIfNew(unassignedSms, nov25Ms)).isTrue()

        val refundSms = parser.parse(
            RawSmsInput(
                senderAddress = "AD-HSBCBK",
                body = "Refund of INR 200.00 credited to your Credit Card xx1364 from RELIANCE on 01-12-26.",
                receivedAtMs = dec1Ms
            ),
            defaultCurrencyCode = "INR",
            cards = cards,
            rules = rules,
            installSalt = salt
        ) as ParsedSmsResult.Detected
        assertThat(refundSms.kind).isEqualTo(TransactionKind.REFUND)
        assertThat(repository.recordParsedSmsIfNew(refundSms, dec1Ms)).isTrue()

        // Also add a manual entry on RBL
        repository.createManualTransaction(
            cardId = rbl.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 150_000L,
            currencyCode = "INR",
            merchant = "Movie Tickets",
            note = "Weekend",
            occurredAtMs = nov25Ms,
            nowMs = nov25Ms
        )

        // 3. Verify Needs Attention queue, assign unknown SMS to HSBC (remember rule), confirm refund
        val dec10 = LocalDate.of(2026, 12, 10)
        val initialBundle = repository.observeUiBundle { dec10 }.first()
        val unassignedTx = initialBundle.snapshot.unassignedTransactions.single()
        val refundTx = initialBundle.transactions.first { it.kind == TransactionKind.REFUND }
        val relianceTx = initialBundle.transactions.first { it.merchant == "RELIANCE RETAIL LIMITE" }

        repository.assignAndConfirmTransaction(unassignedTx.id, hsbc.id, rememberLast4Rule = true)
        repository.updateTransactionStatus(refundTx.id, TransactionStatus.CONFIRMED)

        // Net HSBC billed cycle (due Dec 19): ₹799 + ₹1,000 - ₹200 refund = ₹1,599
        val afterQueueBundle = repository.observeUiBundle { dec10 }.first()
        val hsbcBilled = afterQueueBundle.snapshot.billedDueCycles.single { it.card.id == hsbc.id }
        val rblBilled = afterQueueBundle.snapshot.billedDueCycles.single { it.card.id == rbl.id }
        assertThat(hsbcBilled.totalsByCurrency.single().netSpendMinor).isEqualTo(159_900L)
        assertThat(afterQueueBundle.snapshot.transactionCoverage[refundTx.id])
            .isEqualTo(TransactionCoverage.ADJUSTED)

        // 4. Partial set-aside (₹400) on RELIANCE (₹799) alongside ₹200 confirmed refund -> ₹600 covered (PARTIAL)
        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = vault.id,
            currencyCode = "INR",
            note = "Partial park",
            transferredAtMs = dec10Ms,
            cycleAllocations = listOf(hsbcBilled.cycle.id to 40_000L),
            targetTransactionId = relianceTx.id,
            nowMs = dec10Ms
        )
        val afterPartial = repository.observeUiBundle { dec10 }.first()
        assertThat(afterPartial.snapshot.transactionCoverage[relianceTx.id])
            .isEqualTo(TransactionCoverage.PARTIAL)
        assertThat(afterPartial.snapshot.transactionCoveredMinor[relianceTx.id]).isEqualTo(60_000L)
        assertThat(afterPartial.snapshot.billedDueCycles.single { it.card.id == hsbc.id }.totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(119_900L)

        // 5. Edit card color, networkTag (Visa -> Mastercard), nickname, last4Hint AND rename accounts
        // Regression check: MUST preserve all transactions, cycles, rules, and transfers!
        repository.updateCard(
            hsbc.copy(
                nickname = "HSBC Live Plus",
                networkTag = "Mastercard",
                last4Hint = "4444",
                colorArgb = 0xFF19222B
            )
        )
        repository.updateAccount(salary.copy(nickname = "Main Salary"))
        repository.updateAccount(vault.copy(nickname = "Emergency Reserve"))

        val afterCardEdit = repository.observeUiBundle { dec10 }.first()
        assertThat(afterCardEdit.cards.first { it.id == hsbc.id }.networkTag).isEqualTo("Mastercard")
        assertThat(afterCardEdit.cards.first { it.id == hsbc.id }.colorArgb).isEqualTo(0xFF19222B)
        assertThat(afterCardEdit.snapshot.unassignedTransactions).isEmpty()
        assertThat(afterCardEdit.transactions.count { it.cardId == hsbc.id }).isEqualTo(3)
        assertThat(afterCardEdit.rules.count { it.cardId == hsbc.id }).isEqualTo(2)
        assertThat(afterCardEdit.transfers.single().fromAccountId).isEqualTo(salary.id)
        assertThat(afterCardEdit.transfers.single().toAccountId).isEqualTo(vault.id)
        assertThat(afterCardEdit.snapshot.transactionCoveredMinor[relianceTx.id]).isEqualTo(60_000L)

        // 6. Edit transaction metadata without duplicating allocations
        repository.updateTransaction(
            txId = relianceTx.id,
            cardId = hsbc.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 79_900L,
            currencyCode = "INR",
            merchant = "Reliance Fresh",
            note = "Updated note",
            status = TransactionStatus.CONFIRMED,
            occurredAtMs = nov20Ms,
            explicitCycleKey = hsbcBilled.cycle.cycleKey
        )
        val afterTxEdit = repository.observeUiBundle { dec10 }.first()
        assertThat(afterTxEdit.transfers).hasSize(1)
        assertThat(afterTxEdit.snapshot.transactionCoveredMinor[relianceTx.id]).isEqualTo(60_000L)
        assertThat(afterTxEdit.transactions.first { it.id == relianceTx.id }.merchant).isEqualTo("Reliance Fresh")

        // 7. Allocate remaining ₹199 -> COVERED, then release -> PARTIAL (₹200 refund credit remains)
        repository.recordSetAsideTransfer(
            fromAccountId = salary.id,
            toAccountId = vault.id,
            currencyCode = "INR",
            note = "Top up remaining",
            transferredAtMs = dec10Ms + 1000L,
            cycleAllocations = listOf(hsbcBilled.cycle.id to 19_900L),
            targetTransactionId = relianceTx.id,
            nowMs = dec10Ms + 1000L
        )
        assertThat(
            repository.observeUiBundle { dec10 }.first().snapshot.transactionCoverage[relianceTx.id]
        ).isEqualTo(TransactionCoverage.COVERED)

        repository.unSetAsideTransaction(relianceTx.id, shiftAutoPoolToOthers = false)
        val afterRelease = repository.observeUiBundle { dec10 }.first()
        assertThat(afterRelease.snapshot.transactionCoverage[relianceTx.id])
            .isEqualTo(TransactionCoverage.PARTIAL)
        assertThat(afterRelease.snapshot.transactionCoveredMinor[relianceTx.id])
            .isEqualTo(20_000L)
        assertThat(afterRelease.transfers).isEmpty()

        // 8. Verify due-date reminder batching & auto-silence after Mark paid
        val dec12 = LocalDate.of(2026, 12, 12) // D-7 for due Dec 19
        val dueItems = DueReminderPlanner.dueItemsForSlot(
            billedDueCycles = afterRelease.snapshot.billedDueCycles,
            todayEpochDay = dec12.toEpochDay(),
            slot = DueReminderMilestone.MORNING_SLOT,
            defaultCurrencyCode = "INR",
            alreadySentKeys = emptySet()
        )
        assertThat(dueItems).hasSize(2)
        val batched = DueReminderPlanner.buildPayload(dueItems, dec12.toEpochDay())!!
        assertThat(batched.title).isEqualTo("2 card bills need attention")
        assertThat(batched.body).contains("₹3,099 total left to set aside.")

        // Mark both cycles paid -> reminders go completely silent AND active totals drop to zero while paidCycles holds both
        repository.setCyclePaid(hsbcBilled.cycle.id, true)
        repository.setCyclePaid(rblBilled.cycle.id, true)
        val paidBundle = repository.observeUiBundle { dec12 }.first()
        assertThat(paidBundle.snapshot.paidCycles.map { it.cycle.id })
            .containsExactly(hsbcBilled.cycle.id, rblBilled.cycle.id)
        assertThat(paidBundle.snapshot.activeCurrencyTotals).isEmpty()
        assertThat(paidBundle.transactions.count { it.cycleId == hsbcBilled.cycle.id }).isEqualTo(3)
        assertThat(paidBundle.transactions.count { it.cycleId == rblBilled.cycle.id }).isEqualTo(1)
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                billedDueCycles = paidBundle.snapshot.billedDueCycles,
                todayEpochDay = dec12.toEpochDay(),
                slot = DueReminderMilestone.MORNING_SLOT,
                defaultCurrencyCode = "INR",
                alreadySentKeys = emptySet()
            )
        ).isEmpty()

        // Mark HSBC unpaid -> moves back from paidCycles to active cycles with reminders & totals restored
        repository.setCyclePaid(hsbcBilled.cycle.id, false)
        val reopenedBundle = repository.observeUiBundle { dec12 }.first()
        assertThat(reopenedBundle.snapshot.paidCycles.map { it.cycle.id })
            .containsExactly(rblBilled.cycle.id)
        assertThat(reopenedBundle.snapshot.activeCurrencyTotals.single().totalRemainingToSetAsideMinor)
            .isEqualTo(159_900L)
        val singleReminder = DueReminderPlanner.dueItemsForSlot(
            billedDueCycles = reopenedBundle.snapshot.billedDueCycles,
            todayEpochDay = dec12.toEpochDay(),
            slot = DueReminderMilestone.MORNING_SLOT,
            defaultCurrencyCode = "INR",
            alreadySentKeys = emptySet()
        )
        assertThat(singleReminder).hasSize(1)
        assertThat(DueReminderPlanner.buildPayload(singleReminder, dec12.toEpochDay())!!.title)
            .isEqualTo("HSBC Live Plus due in 7 days")

        // 9. Export backup -> wipe DB -> restore -> verify exact parity
        backupManager.exportLocalBackup()
        val detected = backupManager.detectExistingLocalBackup() as BackupDetectionResult.Found
        database.clearAllTables()
        assertThat(repository.cardsFlow.first()).isEmpty()

        backupManager.restoreBackup(detected.backup)
        val restored = repository.observeUiBundle { dec12 }.first()
        assertThat(restored.cards).hasSize(2)
        assertThat(restored.cards.first { it.id == hsbc.id }.networkTag).isEqualTo("Mastercard")
        assertThat(restored.accounts.first { it.id == salary.id }.nickname).isEqualTo("Main Salary")
        assertThat(restored.transactions).hasSize(4)
        assertThat(restored.snapshot.billedDueCycles.single().totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(159_900L)
    }

    @Test
    fun `ignoring and deleting transactions reconciles totals and keeps unrelated cards untouched`() = runTest {
        val dec5Ms = LocalDate.of(2026, 12, 5).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val cardA = repository.createCard("Card A", "Visa", "1111", 4, 19, 0xFF22262E, nowMs = dec5Ms)
        val cardB = repository.createCard("Card B", "RuPay", "2222", 15, 30, 0xFF2B303A, nowMs = dec5Ms)
        val vault = repository.createAccount("Vault", AccountKind.SET_ASIDE, "INR", dec5Ms)

        repository.createManualTransaction(cardA.id, TransactionKind.PURCHASE, 50_000L, "INR", "Coffee", "", dec5Ms, nowMs = dec5Ms)
        repository.createManualTransaction(cardA.id, TransactionKind.PURCHASE, 100_000L, "INR", "Dinner", "", dec5Ms + 1000, nowMs = dec5Ms + 1000)
        repository.createManualTransaction(cardB.id, TransactionKind.PURCHASE, 80_000L, "INR", "Fuel", "", dec5Ms, nowMs = dec5Ms)

        val txsA = repository.transactionsFlow.first().filter { it.cardId == cardA.id }.sortedBy { it.occurredAtMs }
        val cycleA = repository.cyclesFlow.first().first { it.cardId == cardA.id }

        // Ignore Dinner -> net spend drops to ₹500
        repository.updateTransactionStatus(txsA[1].id, TransactionStatus.IGNORED)
        val dec10 = LocalDate.of(2026, 12, 10)
        assertThat(
            repository.observeUiBundle { dec10 }.first().snapshot.currentCycles
                .first { it.card.id == cardA.id }.totalsByCurrency.single().netSpendMinor
        ).isEqualTo(50_000L)

        // Pin ₹500 transfer to Coffee, then delete Coffee -> transfer stays intact and Card B is untouched
        repository.recordSetAsideTransfer(null, vault.id, "INR", "Park", dec5Ms, listOf(cycleA.id to 50_000L), txsA[0].id, dec5Ms)
        repository.deleteTransaction(txsA[0].id)

        val afterDelete = repository.observeUiBundle { dec10 }.first()
        assertThat(afterDelete.transfers.single().allocations.single().targetTransactionId).isNull()
        assertThat(afterDelete.snapshot.currentCycles.first { it.card.id == cardB.id }.totalsByCurrency.single().netSpendMinor)
            .isEqualTo(80_000L)
    }

    private fun cleanupBackupDir() {
        File(context.filesDir, LocalBackupManager.BACKUP_DIR_NAME).deleteRecursively()
    }
}
