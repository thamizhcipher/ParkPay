package com.parkpay.core.parser

import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus

/**
 * Transient in-memory SMS payload passed to [SmsPurchaseParser].
 * Never persisted to disk or included inside [ParsedSmsResult].
 */
data class RawSmsInput(
    val senderAddress: String,
    val body: String,
    val receivedAtMs: Long
)

enum class ParseConfidence {
    HIGH,
    MEDIUM
}

enum class IgnoreReason {
    EMPTY_BODY,
    OTP_OR_SECURITY_MESSAGE,
    DECLINED_OR_FAILED,
    BILL_PAYMENT_OR_STATEMENT,
    NON_CREDIT_CARD_ALERT,
    NO_AMOUNT_OR_ACTION
}

/**
 * Structured output of on-device SMS parsing.
 * Intentionally omits raw SMS body and raw sender phone number to enforce zero raw retention.
 */
sealed interface ParsedSmsResult {
    data class Ignored(val reason: IgnoreReason) : ParsedSmsResult

    data class Detected(
        val kind: TransactionKind,
        val amountMinor: Long,
        val currencyCode: String,
        val merchant: String,
        val capturedLast4Hint: String?,
        val matchedCardId: String?,
        val confidence: ParseConfidence,
        val recommendedStatus: TransactionStatus,
        val occurredAtMs: Long,
        val dedupHash: String
    ) : ParsedSmsResult
}
