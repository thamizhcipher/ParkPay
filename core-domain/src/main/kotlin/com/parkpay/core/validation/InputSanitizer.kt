package com.parkpay.core.validation

/** Result wrapper avoiding exceptions for predictable form validation feedback. */
sealed interface ValidationResult<out T> {
    data class Valid<T>(val value: T) : ValidationResult<T>
    data class Invalid(val message: String) : ValidationResult<Nothing>
}

/**
 * Enforces ParkPay's non-negotiable data hygiene rules:
 * never store full card numbers, bank account numbers, CVVs, PINs, or raw phone numbers.
 */
object InputSanitizer {

    // Detects digit groups (optionally separated by spaces/hyphens) with 8 to 19 total digits.
    private val longNumberSequenceRegex = Regex("""(?:\d[\s-]?){8,19}""")
    private val exactLast4Regex = Regex("""^\d{4}$""")
    private val phoneLikeRegex = Regex("""^\+?\d{7,15}$""")
    private val validSenderTokenRegex = Regex("""^[A-Z0-9_-]{2,16}$""")

    /** Accepts blank/null or exactly 4 ASCII digits; rejects longer card numbers. */
    fun sanitizeLast4Hint(raw: String?): ValidationResult<String?> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ValidationResult.Valid(null)
        if (!exactLast4Regex.matches(trimmed)) {
            return ValidationResult.Invalid(
                "Enter only the last 4 digits — never enter a full card or account number."
            )
        }
        return ValidationResult.Valid(trimmed)
    }

    /**
     * Validates optional user-defined SMS sender header token (e.g., "XYZCRD").
     * Rejects personal phone numbers or overly long strings.
     */
    fun sanitizeSenderToken(raw: String?): ValidationResult<String?> {
        val normalized = raw?.trim()?.uppercase().orEmpty()
        if (normalized.isEmpty()) return ValidationResult.Valid(null)
        if (phoneLikeRegex.matches(normalized)) {
            return ValidationResult.Invalid(
                "Use an alphabetic sender header token (like bank alert ID), not a phone number."
            )
        }
        if (!validSenderTokenRegex.matches(normalized)) {
            return ValidationResult.Invalid(
                "Sender token must be 2–16 characters (letters, digits, '-' or '_')."
            )
        }
        return ValidationResult.Valid(normalized)
    }

    /** Validates free-text labels (card nickname, account name, merchant, notes) against full numbers. */
    fun sanitizeSafeLabel(
        raw: String,
        fieldLabel: String,
        allowEmpty: Boolean = false,
        maxLength: Int = 64
    ): ValidationResult<String> {
        val collapsed = raw.trim().replace(Regex("""\s+"""), " ")
        if (!allowEmpty && collapsed.isEmpty()) {
            return ValidationResult.Invalid("$fieldLabel cannot be empty.")
        }
        if (containsSensitiveNumberSequence(collapsed)) {
            return ValidationResult.Invalid(
                "$fieldLabel must not contain full card or bank account numbers."
            )
        }
        return ValidationResult.Valid(collapsed.take(maxLength))
    }

    /** Returns true if text contains an 8–19 digit card/account number sequence. */
    fun containsSensitiveNumberSequence(text: String): Boolean {
        return longNumberSequenceRegex.findAll(text).any { match ->
            val digitsOnly = match.value.count { it.isDigit() }
            digitsOnly in 8..19
        }
    }

    /** Redacts any >=6 digit sequence from extracted strings such as SMS merchant names. */
    fun redactLongDigitSequences(text: String): String {
        return text.replace(Regex("""(?:\d[\s-]?){6,}"""), " ").replace(Regex("""\s+"""), " ").trim()
    }

    private val trailingAmountPhraseRegex = Regex(
        """\s+(?:for|of)\s+(?:INR|Rs\.?|₹|USD|US\$|\$|EUR|€|GBP|£|AED|SGD|S\$|CAD|CA\$|AUD|A\$|JPY|¥)(?:[\s0-9,.]*)$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Strips trailing currency/amount fragments (e.g., "for INR 799.00") and long digit sequences
     * from SMS-derived merchant titles cleanly for display and storage.
     */
    fun cleanMerchantName(raw: String): String {
        val stripped = raw.trim().replace(trailingAmountPhraseRegex, "").trim()
        val redacted = redactLongDigitSequences(stripped)
            .trim('*', '-', ':', '.', ' ')
        return redacted.ifBlank { raw.trim() }
    }

    fun validateBillingDays(statementDay: Int, dueDay: Int): ValidationResult<Pair<Int, Int>> {
        if (statementDay !in 1..31) {
            return ValidationResult.Invalid("Bill generation day must be between 1 and 31.")
        }
        if (dueDay !in 1..31) {
            return ValidationResult.Invalid("Due day must be between 1 and 31.")
        }
        return ValidationResult.Valid(statementDay to dueDay)
    }
}
