package com.parkpay.core.parser

import com.parkpay.core.model.Card
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.validation.InputSanitizer
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Bank-agnostic, multi-currency, on-device credit-card SMS parser.
 *
 * Design rules:
 * - Zero hardcoded bank names (works via generic card markers + user-configured [CardRule]s).
 * - Drops OTPs, declined/failed alerts, bill-due/payment alerts, and debit/account transfers.
 * - Flags detected refunds as [TransactionStatus.NEEDS_REVIEW] for user confirmation.
 * - Never retains raw SMS body or numbers >4 digits.
 */
class SmsPurchaseParser {

    // Stage 0: Exclusions
    private val otpOrAuthRegex = Regex(
        """\b(?:otp|one[- ]time[- ]?(?:password|passcode|pin)|verification\s+code|passcode|security\s+code|cvv|mpin|ipin)\b|do\s+not\s+share|valid\s+for\s+\d+\s*min""",
        RegexOption.IGNORE_CASE
    )
    private val declinedOrFailedRegex = Regex(
        """\b(?:declined|failed|unsuccessful|rejected|cannot\s+be\s+processed|insufficient\s+(?:funds|limit|balance)|exceeded\s+(?:your\s+)?credit\s+limit|blocked)\b""",
        RegexOption.IGNORE_CASE
    )
    private val billOrPaymentRegex = Regex(
        """\b(?:bill\s+payment|payment\s+(?:of\s+.{1,25}\s+)?(?:received|credited|processed|towards)|thank\s+you\s+for\s+(?:your\s+)?(?:credit\s+)?(?:card\s+)?payment|towards\s+(?:your\s+)?credit\s+card|statement\s+(?:is\s+)?(?:generated|ready)|minimum\s+(?:amount\s+)?due|min\s+due|total\s+(?:amount\s+)?due|payment\s+due\s+date|due\s+(?:on|by)\b|convert\s+(?:into|to)\s+emi|easy\s+emi|pre-?approved|credit\s+limit\s+increase|cash\s+withdrawal|atm\s+withdrawal|balance\s+enquiry|autopay\s+.*?(?:processed|scheduled))\b""",
        RegexOption.IGNORE_CASE
    )
    private val nonCreditInstrumentRegex = Regex(
        """\b(?:debit\s*card|prepaid\s*card|forex\s*card|gift\s*card|savings\s+a/?c|checking\s+a/?c|bank\s+a/?c|a/?c\s+(?:no\.?|ending|(?:xx+|x{2,}|\*+)\d*))\b""",
        RegexOption.IGNORE_CASE
    )

    // Stage 1: Credit-card & action markers
    private val explicitCreditCardRegex = Regex(
        """\b(?:credit\s*card|creditcard|cc\b|visa|mastercard|master\s+card|amex|american\s+express|rupay|discover|diners)\b""",
        RegexOption.IGNORE_CASE
    )
    private val genericCardMarkerRegex = Regex(
        """\bcard\s*(?:no\.?|ending|with|[#\-:(]|(?:x{1,}|\*{1,})\d{0,4})""",
        RegexOption.IGNORE_CASE
    )
    private val purchaseVerbRegex = Regex(
        """\b(?:spend|spending|spent|charged|debited|purchase|purchased|used\s+(?:at|for|on|in)|swiped|authorized|authorised|auth|txn\s+(?:of|for)|transaction\s+(?:of|for)|paid\s+at)\b""",
        RegexOption.IGNORE_CASE
    )
    private val refundVerbRegex = Regex(
        """\b(?:refund|refunded|reversed|reversal|credited\s+back|cashback\s+credited|credit\s+adjustment|return\s+credited)\b""",
        RegexOption.IGNORE_CASE
    )
    private val genericAccountDebitRegex = Regex(
        """\b(?:a/?c|acct|account)\b.*\bdebited\b""",
        RegexOption.IGNORE_CASE
    )

    // Stage 2: Extractors
    private val last4Regex = Regex(
        """(?:xx+|X+|\*{2,}|ending(?:\s+(?:with|in))?|card(?:\s+(?:no\.?|ending(?:\s+(?:with|in))?))?\s*[xX*]*)\s*[-#:(\s]?\s*(\d{4})(?!\d)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyPrefixRegex = Regex(
        """(?<![A-Za-z0-9])(INR|Rs\.?|₹|USD|US\$|\$|EUR|€|GBP|£|AED|SGD|S\$|CAD|CA\$|AUD|A\$|JPY|¥)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val currencySuffixRegex = Regex(
        """\b([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(INR|Rs\.?|USD|EUR|GBP|AED|SGD|CAD|AUD|JPY)\b""",
        RegexOption.IGNORE_CASE
    )
    private val balanceContextRegex = Regex(
        """\b(?:avl|avail|available|limit|lmt|bal|balance|outstanding|o/s|total\s+due|min\s+due|minimum\s+due|due|rem(?:aining)?)\s*[:.\-]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val blankLineSplitRegex = Regex("""\r?\n\s*\r?\n+""")
    private val gluedAlertBoundaryRegex = Regex(
        """(?<=\.)\s*(?=(?:OTP\b|One[- ]time\s+(?:password|passcode|pin)\b|[A-Za-z]{2,14}\s+Credit\s+Card\b|Your\s+[A-Za-z]{2,14}\s+Credit\s+Card\b|Alert\s*:))""",
        RegexOption.IGNORE_CASE
    )
    private val verbContextRegex = Regex(
        """\b(?:spend|spending|spent|charged|debited|purchase|purchased|used|swiped|authorized|authorised|txn|transaction|refund|refunded|reversed|reversal|credited|adjustment|of|for|with|by)\s*[:.]?\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val merchantPatterns = listOf(
        Regex(
            """\b(?:at|merchant\s*:|info\s*:|used\s+at|spent\s+at|paid\s+at)\s+([A-Za-z0-9&'._*/#+ -]{2,64}?)(?=\s+(?:for\s+(?:INR|Rs\.?|₹|USD|US\$|\$|EUR|€|GBP|£|AED|SGD|S\$|CAD|CA\$|AUD|A\$|JPY|¥)\b|on\s+\d|on\s+[A-Za-z]{3}\b|using\b|avl\b|avail|available\b|bal\b|balance\b|lmt\b|limit\b|not\s+you\b|if\s+not\b|call\b|ref\b|utr\b|via\b|card\b|ending\b)|(?:\.\s|\.$|[,;\n]|$))""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\b(?:from|for|to)\s+([A-Za-z0-9&'._*/#+ -]{2,64}?)(?=\s+(?:for\s+(?:INR|Rs\.?|₹|USD|US\$|\$|EUR|€|GBP|£|AED|SGD|S\$|CAD|CA\$|AUD|A\$|JPY|¥)\b|on\s+\d|on\s+[A-Za-z]{3}\b|using\b|avl\b|avail|available\b|bal\b|balance\b|lmt\b|limit\b|not\s+you\b|if\s+not\b|call\b|ref\b|utr\b|via\b|card\b|ending\b)|(?:\.\s|\.$|[,;\n]|$))""",
            RegexOption.IGNORE_CASE
        )
    )

    /**
     * Parses one or more SMS alerts that may be bundled together under the same sender header
     * (for example, an OTP alert concatenated with a real credit-card transaction alert).
     */
    fun parseAll(
        input: RawSmsInput,
        defaultCurrencyCode: String,
        cards: List<Card>,
        rules: List<CardRule>,
        installSalt: String
    ): List<ParsedSmsResult> {
        val rawBody = input.body.trim()
        if (rawBody.isEmpty()) {
            return listOf(ParsedSmsResult.Ignored(IgnoreReason.EMPTY_BODY))
        }
        val blocks = splitIntoAlertBlocks(rawBody)
        if (blocks.isEmpty()) {
            return listOf(ParsedSmsResult.Ignored(IgnoreReason.EMPTY_BODY))
        }
        return blocks.map { block ->
            parseSingleBlock(
                body = block,
                senderAddress = input.senderAddress,
                receivedAtMs = input.receivedAtMs,
                defaultCurrencyCode = defaultCurrencyCode,
                cards = cards,
                rules = rules,
                installSalt = installSalt
            )
        }
    }

    fun parse(
        input: RawSmsInput,
        defaultCurrencyCode: String,
        cards: List<Card>,
        rules: List<CardRule>,
        installSalt: String
    ): ParsedSmsResult {
        val results = parseAll(
            input = input,
            defaultCurrencyCode = defaultCurrencyCode,
            cards = cards,
            rules = rules,
            installSalt = installSalt
        )
        return results.firstOrNull { it is ParsedSmsResult.Detected } ?: results.first()
    }

    private fun splitIntoAlertBlocks(rawBody: String): List<String> {
        val chunks = rawBody.split(blankLineSplitRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        for (chunk in chunks) {
            if (otpOrAuthRegex.containsMatchIn(chunk)) {
                val subBlocks = chunk.split(gluedAlertBoundaryRegex)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (subBlocks.size > 1) {
                    result.addAll(subBlocks)
                } else {
                    result.add(chunk)
                }
            } else {
                result.add(chunk)
            }
        }
        return result
    }

    private fun parseSingleBlock(
        body: String,
        senderAddress: String,
        receivedAtMs: Long,
        defaultCurrencyCode: String,
        cards: List<Card>,
        rules: List<CardRule>,
        installSalt: String
    ): ParsedSmsResult {
        if (body.isEmpty()) {
            return ParsedSmsResult.Ignored(IgnoreReason.EMPTY_BODY)
        }

        // 1. Privacy & hard exclusion checks
        if (otpOrAuthRegex.containsMatchIn(body)) {
            return ParsedSmsResult.Ignored(IgnoreReason.OTP_OR_SECURITY_MESSAGE)
        }
        if (declinedOrFailedRegex.containsMatchIn(body)) {
            return ParsedSmsResult.Ignored(IgnoreReason.DECLINED_OR_FAILED)
        }
        if (billOrPaymentRegex.containsMatchIn(body)) {
            return ParsedSmsResult.Ignored(IgnoreReason.BILL_PAYMENT_OR_STATEMENT)
        }

        val last4Hint = extractLast4Hint(body)
        val matchedCardId = matchCard(
            last4Hint = last4Hint,
            senderAddress = senderAddress,
            cards = cards,
            rules = rules
        )

        val hasExplicitCreditCard = explicitCreditCardRegex.containsMatchIn(body)
        val hasGenericCardMarker = genericCardMarkerRegex.containsMatchIn(body)

        // Reject explicit debit/prepaid/bank-account alerts when not explicitly tied to a credit card
        if (!hasExplicitCreditCard && matchedCardId == null) {
            if (nonCreditInstrumentRegex.containsMatchIn(body) || genericAccountDebitRegex.containsMatchIn(body)) {
                return ParsedSmsResult.Ignored(IgnoreReason.NON_CREDIT_CARD_ALERT)
            }
        }
        if (nonCreditInstrumentRegex.containsMatchIn(body) && !hasExplicitCreditCard) {
            return ParsedSmsResult.Ignored(IgnoreReason.NON_CREDIT_CARD_ALERT)
        }

        if (!hasExplicitCreditCard && !hasGenericCardMarker && matchedCardId == null) {
            return ParsedSmsResult.Ignored(IgnoreReason.NON_CREDIT_CARD_ALERT)
        }

        // 2. Action classification
        val isRefund = refundVerbRegex.containsMatchIn(body)
        val isPurchase = purchaseVerbRegex.containsMatchIn(body)
        val kind = when {
            isRefund -> TransactionKind.REFUND
            isPurchase -> TransactionKind.PURCHASE
            else -> return ParsedSmsResult.Ignored(IgnoreReason.NO_AMOUNT_OR_ACTION)
        }

        // 3. Amount & currency extraction (skipping available balance/limit fields)
        val (amountMinor, currencyCode) = extractAmountAndCurrency(body, defaultCurrencyCode)
            ?: return ParsedSmsResult.Ignored(IgnoreReason.NO_AMOUNT_OR_ACTION)

        // 4. Merchant extraction & >4-digit redaction
        val merchant = extractMerchant(body, kind)

        // 5. Confidence & status
        val confidence = if (hasExplicitCreditCard || matchedCardId != null) {
            ParseConfidence.HIGH
        } else {
            ParseConfidence.MEDIUM
        }
        val recommendedStatus = when {
            kind == TransactionKind.REFUND -> TransactionStatus.NEEDS_REVIEW
            confidence == ParseConfidence.HIGH -> TransactionStatus.CONFIRMED
            else -> TransactionStatus.NEEDS_REVIEW
        }

        val dedupHash = FingerprintGenerator.computeDedupHash(
            installSalt = installSalt,
            kind = kind,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            merchant = merchant,
            last4Hint = last4Hint,
            occurredAtMs = receivedAtMs
        )

        return ParsedSmsResult.Detected(
            kind = kind,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            merchant = merchant,
            capturedLast4Hint = last4Hint,
            matchedCardId = matchedCardId,
            confidence = confidence,
            recommendedStatus = recommendedStatus,
            occurredAtMs = receivedAtMs,
            dedupHash = dedupHash
        )
    }

    private fun extractLast4Hint(body: String): String? {
        val match = last4Regex.find(body) ?: return null
        val digits = match.groupValues.getOrNull(1)?.trim().orEmpty()
        return if (digits.length == 4 && digits.all { it.isDigit() }) digits else null
    }

    private fun matchCard(
        last4Hint: String?,
        senderAddress: String,
        cards: List<Card>,
        rules: List<CardRule>
    ): String? {
        val activeCards = cards.filter { !it.archived }
        val activeCardIds = activeCards.map { it.id }.toSet()
        val normalizedSender = senderAddress.trim().uppercase(Locale.ROOT)

        // 1. Check enabled custom rules matching both last4 + senderToken first (most specific)
        val enabledRules = rules.filter { it.enabled && it.cardId in activeCardIds }
        if (last4Hint != null) {
            enabledRules.firstOrNull { rule ->
                rule.last4Hint == last4Hint &&
                    !rule.senderToken.isNullOrBlank() &&
                    normalizedSender.contains(rule.senderToken)
            }?.let { return it.cardId }

            // 2. Rule matching last4Hint
            enabledRules.firstOrNull { it.last4Hint == last4Hint }?.let { return it.cardId }

            // 3. Direct Card.last4Hint match
            val directMatches = activeCards.filter { it.last4Hint == last4Hint }
            if (directMatches.size == 1) return directMatches.first().id
        }

        // 4. Rule matching optional advanced senderToken when last4 is absent or unmatched
        if (normalizedSender.isNotEmpty()) {
            val senderMatches = enabledRules.filter { rule ->
                !rule.senderToken.isNullOrBlank() && normalizedSender.contains(rule.senderToken)
            }
            if (senderMatches.size == 1) {
                return senderMatches.first().cardId
            }
        }
        return null
    }

    private data class AmountCandidate(
        val index: Int,
        val currencyCode: String,
        val amountMinor: Long,
        val nearVerb: Boolean
    )

    private fun extractAmountAndCurrency(
        body: String,
        defaultCurrencyCode: String
    ): Pair<Long, String>? {
        val candidates = mutableListOf<AmountCandidate>()

        fun considerMatch(startIndex: Int, rawToken: String, rawNumber: String) {
            val prefixWindow = body.substring((startIndex - 36).coerceAtLeast(0), startIndex)
            if (balanceContextRegex.containsMatchIn(prefixWindow)) {
                return
            }
            val currency = mapCurrencyToken(rawToken, defaultCurrencyCode)
            val minor = parseNumberToMinor(rawNumber, currency) ?: return
            val nearVerb = verbContextRegex.containsMatchIn(prefixWindow)
            candidates.add(
                AmountCandidate(
                    index = startIndex,
                    currencyCode = currency,
                    amountMinor = minor,
                    nearVerb = nearVerb
                )
            )
        }

        for (match in currencyPrefixRegex.findAll(body)) {
            considerMatch(match.range.first, match.groupValues[1], match.groupValues[2])
        }
        for (match in currencySuffixRegex.findAll(body)) {
            considerMatch(match.range.first, match.groupValues[2], match.groupValues[1])
        }

        val best = candidates.firstOrNull { it.nearVerb } ?: candidates.firstOrNull() ?: return null
        return best.amountMinor to best.currencyCode
    }

    private fun mapCurrencyToken(token: String, fallback: String): String {
        return when (token.trim().uppercase(Locale.ROOT).removeSuffix(".")) {
            "INR", "RS", "₹" -> "INR"
            "USD", "US$" -> "USD"
            "EUR", "€" -> "EUR"
            "GBP", "£" -> "GBP"
            "AED" -> "AED"
            "SGD", "S$" -> "SGD"
            "CAD", "CA$" -> "CAD"
            "AUD", "A$" -> "AUD"
            "JPY", "¥" -> "JPY"
            "$" -> if (fallback in setOf("USD", "CAD", "AUD", "SGD")) fallback else "USD"
            else -> fallback
        }
    }

    private fun parseNumberToMinor(rawNumber: String, currencyCode: String): Long? {
        val cleaned = rawNumber.replace(",", "").trim()
        val decimal = cleaned.toBigDecimalOrNull() ?: return null
        if (decimal <= BigDecimal.ZERO) return null
        val scale = CurrencyCatalog.specFor(currencyCode).fractionDigits
        return runCatching {
            decimal.setScale(scale, RoundingMode.HALF_UP)
                .movePointRight(scale)
                .longValueExact()
        }.getOrNull()?.takeIf { it > 0L }
    }

    private fun extractMerchant(body: String, kind: TransactionKind): String {
        val fallback = if (kind == TransactionKind.REFUND) "Card Refund" else "Card Purchase"
        for (pattern in merchantPatterns) {
            for (match in pattern.findAll(body)) {
                val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (raw.isEmpty()) continue
                val lower = raw.lowercase(Locale.ROOT)
                // Skip false captures like "for INR 500" or "to your credit card"
                if (lower.startsWith("your ") ||
                    lower.startsWith("inr") ||
                    lower.startsWith("rs") ||
                    lower.startsWith("usd") ||
                    lower.startsWith("credit card") ||
                    lower.startsWith("card ")
                ) {
                    continue
                }
                val sanitized = InputSanitizer.cleanMerchantName(raw)
                if (sanitized.length >= 2) {
                    return sanitized.take(48)
                }
            }
        }
        return fallback
    }
}
