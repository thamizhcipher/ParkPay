package com.parkpay.debug

import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.core.parser.RawSmsInput
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TEMPORARY DEBUG STUB — DELETE THIS FILE (and its BuildConfig.DEBUG hooks) BEFORE MVP RELEASE.
 *
 * Feeds realistic bank-agnostic sample SMS messages through the real [SmsPurchaseParser]
 * plus sample accounts and partial/full set-aside transfers so every UI state (billed, current,
 * parked, paid, refund, unassigned SMS) can be verified immediately on a phone.
 */
@Singleton
class DebugSampleDataSeeder @Inject constructor(
    private val repository: ParkPayRepository,
    private val preferencesRepository: AppPreferencesRepository,
    private val smsParser: SmsPurchaseParser,
    private val zoneId: ZoneId
) {
    suspend fun resetAndSeedSampleData() {
        repository.clearAllLedgerData()

        val today = LocalDate.now(zoneId)
        val salt = preferencesRepository.getOrCreateInstallSalt()

        // Card 1: Billed ~3 days ago, due ~11 days from now (produces PAID + BILLED_DUE + CURRENT cycles)
        val billedDate1 = today.minusDays(3)
        val dueDate1 = today.plusDays(11)
        val stmtDay1 = billedDate1.dayOfMonth.coerceIn(1, 28)
        val dueDay1 = dueDate1.dayOfMonth.coerceIn(1, 28)
        val safeDueDay1 = if (dueDay1 == stmtDay1) ((dueDay1 % 28) + 1) else dueDay1

        val cardTravel = repository.createCard(
            nickname = "Travel Visa",
            networkTag = "Visa",
            last4Hint = "4321",
            statementDay = stmtDay1,
            dueDay = safeDueDay1,
            colorArgb = 0xFF2D3748
        )

        // Card 2: Open current cycle billing ~12 days from now
        val stmtDay2 = today.plusDays(12).dayOfMonth.coerceIn(1, 28)
        val dueDay2 = today.plusDays(27).dayOfMonth.coerceIn(1, 28)
        val safeDueDay2 = if (dueDay2 == stmtDay2) ((dueDay2 % 28) + 1) else dueDay2

        val cardEveryday = repository.createCard(
            nickname = "Everyday Card",
            networkTag = "RuPay",
            last4Hint = "8812",
            statementDay = stmtDay2,
            dueDay = safeDueDay2,
            colorArgb = 0xFF1F3A3D
        )

        // Card 3: Open current cycle fully parked (₹0 left -> emerald Parked pill)
        val stmtDay3 = today.plusDays(18).dayOfMonth.coerceIn(1, 28)
        val dueDay3 = today.plusDays(3).dayOfMonth.coerceIn(1, 28)
        val safeDueDay3 = if (dueDay3 == stmtDay3) ((dueDay3 % 28) + 1) else dueDay3

        val cardCashback = repository.createCard(
            nickname = "Cashback Card",
            networkTag = "Mastercard",
            last4Hint = "1042",
            statementDay = stmtDay3,
            dueDay = safeDueDay3,
            colorArgb = 0xFF2E3A59
        )

        // Optional sender-token matching rule to showcase SMS matching pills on Card 1
        repository.saveCardRule(
            CardRule(
                id = UUID.randomUUID().toString(),
                cardId = cardTravel.id,
                last4Hint = null,
                senderToken = "TRAVELCARD",
                enabled = true
            )
        )

        val salaryAccount = repository.createAccount(
            nickname = "Salary Account",
            kind = AccountKind.SOURCE,
            defaultCurrency = "INR"
        )
        val savingsAccount = repository.createAccount(
            nickname = "Savings Account",
            kind = AccountKind.SET_ASIDE,
            defaultCurrency = "INR"
        )

        val (cards, rules) = repository.getActiveCardsAndRules()

        fun epochAt(date: LocalDate, hour: Int = 14): Long =
            date.atTime(hour, 15).atZone(zoneId).toInstant().toEpochMilli()

        val billedWindow1 = CycleResolver.resolveWindow(stmtDay1, safeDueDay1, today.minusDays(4))
        val pastPaidWindow1 = CycleResolver.resolveWindow(
            stmtDay1,
            safeDueDay1,
            billedWindow1.startDate.minusDays(5)
        )
        val currentWindow2 = CycleResolver.resolveWindow(stmtDay2, safeDueDay2, today)
        val currentWindow3 = CycleResolver.resolveWindow(stmtDay3, safeDueDay3, today)

        val sampleSmsMessages = listOf(
            // Past cycle purchase (will be marked PAID)
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Spent INR 2,200.00 on Credit Card xx4321 at CITY METRO RAIL. Avl Lmt: INR 95,000.",
                receivedAtMs = epochAt(pastPaidWindow1.billDate.minusDays(4), 11)
            ),
            // Billed cycle purchases on Card 1 (due soon)
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Spent INR 3,000.00 on Credit Card xx4321 at CLOUD MART on 14-Dec. Avl Lmt: INR 92,000.",
                receivedAtMs = epochAt(billedWindow1.billDate.minusDays(6), 13)
            ),
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Your Credit Card ending 4321 was charged INR 600.00 at CORNER BAKERY.",
                receivedAtMs = epochAt(billedWindow1.billDate.minusDays(2), 18)
            ),
            // Next current cycle purchase on Card 1 (viewable inside Overview card dropdown)
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Spent INR 1,450.00 on Credit Card xx4321 at FRESH GROCERS. Avl bal INR 90,550.",
                receivedAtMs = epochAt(today.minusDays(1), 19)
            ),
            // Current open cycle purchases on Card 2 (partially set aside)
            RawSmsInput(
                senderAddress = "VM-CARD",
                body = "Rs 840.00 spent on RuPay Credit Card xx8812 via UPI at DAILY COFFEE.",
                receivedAtMs = epochAt(today.minusDays(2), 10)
            ),
            RawSmsInput(
                senderAddress = "VM-CARD",
                body = "Transaction of INR 1,999.00 on Credit Card ending 8812 at CLOUD HOSTING.",
                receivedAtMs = epochAt(today, 12)
            ),
            // Current cycle purchase on Card 3 (100% parked)
            RawSmsInput(
                senderAddress = "BK-CARD",
                body = "Spent INR 2,500.00 on Credit Card xx1042 at CITY ELECTRONICS.",
                receivedAtMs = epochAt(today.minusDays(3), 15)
            ),
            // Detected Refund on Card 2 (lands in Needs attention -> Apply refund)
            RawSmsInput(
                senderAddress = "VM-CARD",
                body = "Refund of INR 420.00 credited to your Credit Card xx8812 from DAILY COFFEE.",
                receivedAtMs = epochAt(today, 16)
            ),
            // Unassigned card SMS (unknown last-4 9901 -> lands in Needs attention -> Assign card)
            RawSmsInput(
                senderAddress = "JK-CARD",
                body = "Spent INR 1,199.00 on Credit Card xx9901 at ONLINE BOOKS.",
                receivedAtMs = epochAt(today, 17)
            ),
            // OTP & Debit Card alerts (ignored silently by the real parser)
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "482910 is your OTP for Credit Card xx4321. Do not share with anyone.",
                receivedAtMs = epochAt(today, 17)
            ),
            RawSmsInput(
                senderAddress = "AD-BANK",
                body = "Rs. 500 debited from your Debit Card xx5544 at ATM.",
                receivedAtMs = epochAt(today, 17)
            )
        )

        for (sms in sampleSmsMessages) {
            val parsed = smsParser.parse(
                input = sms,
                defaultCurrencyCode = "INR",
                cards = cards,
                rules = rules,
                installSalt = salt
            )
            if (parsed is ParsedSmsResult.Detected) {
                repository.recordParsedSmsIfNew(parsed)
            }
        }

        // Manual fallback entry on Card 2 for contrast in Activity tab
        repository.createManualTransaction(
            cardId = cardEveryday.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 35_000L,
            currencyCode = "INR",
            merchant = "Parking Pass",
            note = "Manual sample entry",
            occurredAtMs = epochAt(today.minusDays(1), 9)
        )

        // Resolve created cycle IDs to seed realistic partial, full, and paid set-asides
        val cycles = repository.getAllCycles()
        val pastCycle = cycles.firstOrNull {
            it.cardId == cardTravel.id && it.cycleKey == pastPaidWindow1.cycleKey
        }
        val billedCycle = cycles.firstOrNull {
            it.cardId == cardTravel.id && it.cycleKey == billedWindow1.cycleKey
        }
        val currentCycle2 = cycles.firstOrNull {
            it.cardId == cardEveryday.id && it.cycleKey == currentWindow2.cycleKey
        }
        val currentCycle3 = cycles.firstOrNull {
            it.cardId == cardCashback.id && it.cycleKey == currentWindow3.cycleKey
        }

        if (pastCycle != null) {
            repository.recordSetAsideTransfer(
                fromAccountId = salaryAccount.id,
                toAccountId = savingsAccount.id,
                currencyCode = "INR",
                note = "Settled previous cycle",
                transferredAtMs = epochAt(pastPaidWindow1.dueDate.minusDays(2), 10),
                cycleAllocations = listOf(pastCycle.id to 220_000L)
            )
            repository.setCyclePaid(pastCycle.id, paid = true)
        }

        if (billedCycle != null) {
            // Partial transfer (₹3,000 out of ₹3,600) -> FIFO covers ₹3,000 CLOUD MART & leaves ₹600 pending
            repository.recordSetAsideTransfer(
                fromAccountId = salaryAccount.id,
                toAccountId = savingsAccount.id,
                currencyCode = "INR",
                note = "First transfer from salary",
                transferredAtMs = epochAt(billedWindow1.billDate.minusDays(1), 15),
                cycleAllocations = listOf(billedCycle.id to 300_000L)
            )
        }

        if (currentCycle2 != null) {
            // Partial transfer (₹1,200 out of ₹3,189) -> FIFO covers ₹840 + ₹350, leaves ₹1,999 pending
            repository.recordSetAsideTransfer(
                fromAccountId = salaryAccount.id,
                toAccountId = savingsAccount.id,
                currencyCode = "INR",
                note = "Mid-month park",
                transferredAtMs = epochAt(today, 11),
                cycleAllocations = listOf(currentCycle2.id to 120_000L)
            )
        }

        if (currentCycle3 != null) {
            // Full transfer (₹2,500 out of ₹2,500) -> shows emerald Parked badge
            repository.recordSetAsideTransfer(
                fromAccountId = salaryAccount.id,
                toAccountId = savingsAccount.id,
                currencyCode = "INR",
                note = "Fully parked",
                transferredAtMs = epochAt(today.minusDays(1), 14),
                cycleAllocations = listOf(currentCycle3.id to 250_000L)
            )
        }
    }

    suspend fun clearAllData() {
        repository.clearAllLedgerData()
    }
}
