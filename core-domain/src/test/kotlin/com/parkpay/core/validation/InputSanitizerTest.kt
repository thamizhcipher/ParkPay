package com.parkpay.core.validation

import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.CurrencyCatalog
import org.junit.Test

class InputSanitizerTest {

    @Test
    fun `last4 validation accepts empty or 4 digits and rejects full card numbers`() {
        assertThat(InputSanitizer.sanitizeLast4Hint("")).isEqualTo(ValidationResult.Valid(null))
        assertThat(InputSanitizer.sanitizeLast4Hint("4321")).isEqualTo(ValidationResult.Valid("4321"))
        assertThat(InputSanitizer.sanitizeLast4Hint("4111222233334444"))
            .isInstanceOf(ValidationResult.Invalid::class.java)
        assertThat(InputSanitizer.sanitizeLast4Hint("123"))
            .isInstanceOf(ValidationResult.Invalid::class.java)
    }

    @Test
    fun `safe label rejects 8 to 19 digit card or account numbers`() {
        assertThat(InputSanitizer.sanitizeSafeLabel("Salary Account", "Account"))
            .isEqualTo(ValidationResult.Valid("Salary Account"))
        assertThat(InputSanitizer.sanitizeSafeLabel("Card 4111 2222 3333 4444", "Nickname"))
            .isInstanceOf(ValidationResult.Invalid::class.java)
        assertThat(InputSanitizer.sanitizeSafeLabel("Acct 1234567890", "Nickname"))
            .isInstanceOf(ValidationResult.Invalid::class.java)
    }

    @Test
    fun `sender token rejects phone numbers and normalizes uppercase headers`() {
        assertThat(InputSanitizer.sanitizeSenderToken("xYzCrd"))
            .isEqualTo(ValidationResult.Valid("XYZCRD"))
        assertThat(InputSanitizer.sanitizeSenderToken("+919876543210"))
            .isInstanceOf(ValidationResult.Invalid::class.java)
    }

    @Test
    fun `currency catalog parses and formats exact minor units`() {
        val minor = CurrencyCatalog.parsePositiveMinor("1,500.50", "INR")
        assertThat(minor).isEqualTo(150_050L)
        assertThat(CurrencyCatalog.formatMinor(150_050L, "INR")).contains("1,500.50")
    }

    @Test
    fun `cleanMerchantName strips trailing currency amount clauses cleanly`() {
        assertThat(InputSanitizer.cleanMerchantName("RELIANCE RETAIL LIMITE for INR 799.00"))
            .isEqualTo("RELIANCE RETAIL LIMITE")
        assertThat(InputSanitizer.cleanMerchantName("PTM*MYNTRA for INR 885.00."))
            .isEqualTo("PTM*MYNTRA")
        assertThat(InputSanitizer.cleanMerchantName("SANTHOSH SUPER MARKET for Rs. 441"))
            .isEqualTo("SANTHOSH SUPER MARKET")
        assertThat(InputSanitizer.cleanMerchantName("Zomato"))
            .isEqualTo("Zomato")
    }
}
