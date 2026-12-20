package com.parkpay.core.model

import com.parkpay.core.validation.InputSanitizer

/**
 * Distinguishes whether an account is money coming from (e.g., Salary Account)
 * or where money is parked for credit-card obligations (e.g., Savings Account).
 */
enum class AccountKind {
    SOURCE,
    SET_ASIDE
}

/** Whether a card ledger entry increases spend obligation or reduces it. */
enum class TransactionKind {
    PURCHASE,
    REFUND
}

/** Origin of a transaction so fallback manual entries stay distinct from SMS captures. */
enum class TransactionSource {
    SMS_AUTO,
    MANUAL_FALLBACK
}

/** Lifecycle status of a captured or entered card transaction. */
enum class TransactionStatus {
    /** Included in active cycle spend calculations. */
    CONFIRMED,

    /** Held for user confirmation (e.g., detected refund or uncertain card match). */
    NEEDS_REVIEW,

    /** Dismissed by the user; excluded from spend totals while preserving dedup hash. */
    IGNORED
}

/** Stage of a card billing cycle from the user's tracking perspective. */
enum class CycleStage {
    /** Before or on bill generation day; still collecting new purchases. */
    CURRENT,

    /** Bill generated and awaiting due date; remains actionable until marked paid. */
    BILLED_DUE,

    /** User tapped Mark Paid after paying the card bill. */
    PAID
}

/** User-defined credit card profile (never stores full card numbers, CVV, PIN, or expiry). */
data class Card(
    val id: String,
    val nickname: String,
    val networkTag: String? = null,
    val last4Hint: String? = null,
    val statementDay: Int,
    val dueDay: Int,
    val colorArgb: Long = 0xFF0F5C4D,
    val archived: Boolean = false,
    val createdAtMs: Long
)

/**
 * Local user-defined matching rule associating incoming card alerts to a [Card].
 * Both [last4Hint] and [senderToken] are optional user-supplied fields; no bank names are hardcoded.
 */
data class CardRule(
    val id: String,
    val cardId: String,
    val last4Hint: String? = null,
    val senderToken: String? = null,
    val enabled: Boolean = true
)

/** Billing cycle window for a specific [Card], resolved from its statement and due days. */
data class CardCycle(
    val id: String,
    val cardId: String,
    val cycleKey: String,
    val startEpochDay: Long,
    val billEpochDay: Long,
    val dueEpochDay: Long,
    val isPaid: Boolean = false,
    val paidAtMs: Long? = null
)

/** User-defined Source or Set-Aside account (never stores bank account numbers or logins). */
data class Account(
    val id: String,
    val nickname: String,
    val kind: AccountKind,
    val defaultCurrency: String,
    val archived: Boolean = false,
    val createdAtMs: Long
)

/**
 * Credit-card purchase or refund entry.
 * Monetary amounts use [amountMinor] (exact integer paise/cents) to prevent floating-point drift.
 */
data class CardTransaction(
    val id: String,
    val cardId: String?,
    val cycleId: String?,
    val kind: TransactionKind,
    val amountMinor: Long,
    val currencyCode: String,
    val merchant: String,
    val source: TransactionSource,
    val status: TransactionStatus,
    val capturedLast4Hint: String? = null,
    val dedupHash: String? = null,
    val note: String = "",
    val occurredAtMs: Long,
    val createdAtMs: Long,
    val skipAutoCover: Boolean = false
) {
    fun displayMerchant(): String = InputSanitizer.cleanMerchantName(merchant)
}

/** Portion of a [SetAsideTransfer] allocated toward a specific [CardCycle] (optionally linked to one transaction). */
data class TransferCycleAllocation(
    val id: String,
    val transferId: String,
    val cardCycleId: String,
    val allocatedAmountMinor: Long,
    val targetTransactionId: String? = null
)

/**
 * Money moved from a Source Account into a Set-Aside Account, allocated to one or more
 * card billing cycles (supporting partial transfers across multiple salary months).
 */
data class SetAsideTransfer(
    val id: String,
    val fromAccountId: String?,
    val toAccountId: String,
    val totalAmountMinor: Long,
    val currencyCode: String,
    val note: String = "",
    val transferredAtMs: Long,
    val createdAtMs: Long,
    val allocations: List<TransferCycleAllocation>
)

/** Currency-scoped spend vs set-aside totals inside a single billing cycle. */
data class CurrencyCycleTotals(
    val currencyCode: String,
    val confirmedPurchasesMinor: Long,
    val confirmedRefundsMinor: Long,
    val netSpendMinor: Long,
    val setAsideMinor: Long,
    val remainingToSetAsideMinor: Long,
    val excessBufferMinor: Long
)

/** Computed display summary for a single [CardCycle]. */
data class CycleSummary(
    val cycle: CardCycle,
    val card: Card,
    val stage: CycleStage,
    val daysUntilDue: Long,
    val transactionCount: Int,
    val pendingReviewCount: Int,
    val totalsByCurrency: List<CurrencyCycleTotals>
)

/** Aggregated active totals across all unpaid cycles for one currency. */
data class CurrencyOverviewTotals(
    val currencyCode: String,
    val totalSpendMinor: Long,
    val totalSetAsideMinor: Long,
    val totalRemainingToSetAsideMinor: Long,
    val totalExcessBufferMinor: Long
)

/** Parked balance sitting in an active [AccountKind.SET_ASIDE] account for unpaid cycles. */
data class AccountParkedSummary(
    val account: Account,
    val totalsByCurrency: Map<String, Long>
)

/** Whether a confirmed transaction has been covered by set-aside transfers in its cycle. */
enum class TransactionCoverage {
    COVERED,
    PARTIAL,
    PENDING,
    ADJUSTED,
    IGNORED
}

/** Aggregated coverage totals for the Activity screen summary bar. */
data class ActivityCoverageSummary(
    val totalCount: Int,
    val totalMinor: Long,
    val coveredCount: Int,
    val coveredMinor: Long,
    val pendingCount: Int,
    val pendingMinor: Long,
    val adjustedCount: Int = 0,
    val adjustedMinor: Long = 0L
)

/** Complete reactive snapshot rendered on Overview and Activity screens. */
data class LedgerSnapshot(
    val activeCurrencyTotals: List<CurrencyOverviewTotals>,
    val billedDueCycles: List<CycleSummary>,
    val currentCycles: List<CycleSummary>,
    val paidCycles: List<CycleSummary>,
    val unassignedTransactions: List<CardTransaction>,
    val needsReviewTransactions: List<CardTransaction>,
    val parkedByAccount: List<AccountParkedSummary>,
    val transactionCoverage: Map<String, TransactionCoverage> = emptyMap(),
    val transactionCoveredMinor: Map<String, Long> = emptyMap(),
    val activityCoverage: ActivityCoverageSummary = ActivityCoverageSummary(0, 0L, 0, 0L, 0, 0L)
)
