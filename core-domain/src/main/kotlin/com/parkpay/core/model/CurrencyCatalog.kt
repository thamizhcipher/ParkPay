package com.parkpay.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Metadata for currencies supported out of the box without any hardcoded bank ties. */
data class CurrencySpec(
    val code: String,
    val symbol: String,
    val displayName: String,
    val fractionDigits: Int = 2
) {
    fun chipLabel(): String = if (symbol == code) code else "$symbol $code"
}

object CurrencyCatalog {
    val supported: List<CurrencySpec> = listOf(
        CurrencySpec("INR", "₹", "Indian Rupee", 2),
        CurrencySpec("USD", "$", "US Dollar", 2),
        CurrencySpec("EUR", "€", "Euro", 2),
        CurrencySpec("GBP", "£", "British Pound", 2),
        CurrencySpec("AED", "AED", "UAE Dirham", 2),
        CurrencySpec("SGD", "S$", "Singapore Dollar", 2),
        CurrencySpec("CAD", "CA$", "Canadian Dollar", 2),
        CurrencySpec("AUD", "A$", "Australian Dollar", 2),
        CurrencySpec("JPY", "¥", "Japanese Yen", 0)
    )

    private val byCode = supported.associateBy { it.code }

    fun specFor(code: String): CurrencySpec {
        val normalized = code.trim().uppercase(Locale.ROOT)
        return byCode[normalized] ?: runCatching {
            val jdkCurrency = Currency.getInstance(normalized)
            CurrencySpec(
                code = normalized,
                symbol = jdkCurrency.getSymbol(Locale.US),
                displayName = jdkCurrency.displayName,
                fractionDigits = jdkCurrency.defaultFractionDigits.coerceAtLeast(0)
            )
        }.getOrElse {
            CurrencySpec(normalized, normalized, normalized, 2)
        }
    }

    /** Formats exact [amountMinor] (paise/cents) into readable currency text. */
    fun formatMinor(amountMinor: Long, currencyCode: String): String {
        val spec = specFor(currencyCode)
        val scale = spec.fractionDigits
        val value = BigDecimal.valueOf(amountMinor).movePointLeft(scale)
        val hasFraction = scale > 0 && value.stripTrailingZeros().scale() > 0
        val locale = if (spec.code == "INR") Locale.forLanguageTag("en-IN") else Locale.US
        val formatter = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = if (hasFraction) scale else 0
            maximumFractionDigits = if (hasFraction) scale else 0
        }
        val formattedNumber = formatter.format(value)
        val prefix = if (spec.symbol.length > 2) "${spec.symbol} " else spec.symbol
        return "$prefix$formattedNumber"
    }

    /**
     * Parses user-typed decimal amount text (e.g. "1,500.50") into exact minor units.
     * Returns null if input is empty, invalid, or <= 0.
     */
    fun parsePositiveMinor(rawAmount: String, currencyCode: String): Long? {
        val cleaned = rawAmount.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val decimal = cleaned.toBigDecimalOrNull() ?: return null
        if (decimal <= BigDecimal.ZERO) return null
        val scale = specFor(currencyCode).fractionDigits
        return runCatching {
            decimal.setScale(scale, RoundingMode.HALF_UP)
                .movePointRight(scale)
                .longValueExact()
        }.getOrNull()?.takeIf { it > 0L }
    }

    /** Converts [amountMinor] back to plain editable decimal string without grouping commas. */
    fun minorToEditableString(amountMinor: Long, currencyCode: String): String {
        val scale = specFor(currencyCode).fractionDigits
        val bd = BigDecimal.valueOf(amountMinor).movePointLeft(scale)
        return bd.stripTrailingZeros().let {
            if (it.scale() < 0) it.setScale(0) else it
        }.toPlainString()
    }
}
