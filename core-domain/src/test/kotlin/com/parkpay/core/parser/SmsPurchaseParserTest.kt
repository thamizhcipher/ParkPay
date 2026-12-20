package com.parkpay.core.parser

import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import org.junit.Test

class SmsPurchaseParserTest {

    private val parser = SmsPurchaseParser()
    private val salt = "test-install-salt"

    private val cardTravel = Card(
        id = "c-travel",
        nickname = "Travel Card",
        last4Hint = "4321",
        statementDay = 4,
        dueDay = 19,
        createdAtMs = 1L
    )

    private val cardNoDigits = Card(
        id = "c-nodigits",
        nickname = "Dining Card",
        last4Hint = null,
        statementDay = 10,
        dueDay = 25,
        createdAtMs = 1L
    )

    private val rules = listOf(
        CardRule(id = "r1", cardId = cardTravel.id, last4Hint = "4321"),
        CardRule(id = "r2", cardId = cardNoDigits.id, last4Hint = null, senderToken = "DINCRD")
    )

    @Test
    fun `parses generic INR credit card alert while ignoring available limit`() {
        val result = parser.parse(
            input = RawSmsInput(
                senderAddress = "AX-ANYBNK",
                body = "Spent INR 3,000.00 on Credit Card xx4321 at AMAZON.IN on 14-12-26. Avl Lmt: INR 1,47,000.00.",
                receivedAtMs = 1_700_000_000_000L
            ),
            defaultCurrencyCode = "INR",
            cards = listOf(cardTravel),
            rules = rules,
            installSalt = salt
        )

        val detected = result as ParsedSmsResult.Detected
        assertThat(detected.kind).isEqualTo(TransactionKind.PURCHASE)
        assertThat(detected.amountMinor).isEqualTo(300_000L)
        assertThat(detected.currencyCode).isEqualTo("INR")
        assertThat(detected.merchant).isEqualTo("AMAZON.IN")
        assertThat(detected.capturedLast4Hint).isEqualTo("4321")
        assertThat(detected.matchedCardId).isEqualTo(cardTravel.id)
        assertThat(detected.recommendedStatus).isEqualTo(TransactionStatus.CONFIRMED)
    }

    @Test
    fun `parses USD, EUR, GBP, AED and JPY multi-currency card purchases`() {
        val samples = listOf(
            "Alert: Your Credit Card ending 8812 was charged \$42.99 at TRADER JOE'S #123." to Triple("USD", 4299L, "TRADER JOE'S #123"),
            "Transaction of EUR 19.50 on Visa card ending 1122 at SPOTIFY. Available balance EUR 2000." to Triple("EUR", 1950L, "SPOTIFY"),
            "You made a purchase of £24.00 with your Mastercard ending 3344 at PRET A MANGER." to Triple("GBP", 2400L, "PRET A MANGER"),
            "Purchase of AED 120.00 using Credit Card XXXX5544 at CARREFOUR." to Triple("AED", 12000L, "CARREFOUR"),
            "Spent ¥1500 on Credit Card *9988 at TOKYO STATION." to Triple("JPY", 1500L, "TOKYO STATION")
        )

        samples.forEach { (smsBody, expected) ->
            val result = parser.parse(
                RawSmsInput("BANK", smsBody, 1_700_000_000_000L),
                defaultCurrencyCode = "USD",
                cards = emptyList(),
                rules = emptyList(),
                installSalt = salt
            ) as ParsedSmsResult.Detected

            assertThat(result.currencyCode).isEqualTo(expected.first)
            assertThat(result.amountMinor).isEqualTo(expected.second)
            assertThat(result.merchant).isEqualTo(expected.third)
        }
    }

    @Test
    fun `matches card via optional senderToken when sms omits last 4 digits`() {
        val result = parser.parse(
            input = RawSmsInput(
                senderAddress = "VM-DINCRD",
                body = "Thank you for spending Rs. 450.00 on your Credit Card at CAFE ROAST.",
                receivedAtMs = 1_700_000_000_000L
            ),
            defaultCurrencyCode = "INR",
            cards = listOf(cardTravel, cardNoDigits),
            rules = rules,
            installSalt = salt
        ) as ParsedSmsResult.Detected

        assertThat(result.matchedCardId).isEqualTo(cardNoDigits.id)
        assertThat(result.capturedLast4Hint).isNull()
        assertThat(result.amountMinor).isEqualTo(45_000L)
        assertThat(result.merchant).isEqualTo("CAFE ROAST")
    }

    @Test
    fun `parses Rupay credit card UPI spend while rejecting plain bank account UPI debit`() {
        val rupayCc = parser.parse(
            RawSmsInput(
                senderAddress = "AD-CARD",
                body = "Rs 250.00 spent on RuPay Credit Card xx4321 via UPI at LOCAL BAKERY. Avl bal Rs 50000.",
                receivedAtMs = 1_700_000_000_000L
            ),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        )
        assertThat(rupayCc).isInstanceOf(ParsedSmsResult.Detected::class.java)

        val bankUpi = parser.parse(
            RawSmsInput(
                senderAddress = "AD-BANK",
                body = "Your A/c XX9988 is debited for Rs. 250.00 via UPI Ref 123456789012.",
                receivedAtMs = 1_700_000_000_000L
            ),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        )
        assertThat(bankUpi).isEqualTo(ParsedSmsResult.Ignored(IgnoreReason.NON_CREDIT_CARD_ALERT))
    }

    @Test
    fun `flags detected credit card refund as NEEDS_REVIEW`() {
        val result = parser.parse(
            RawSmsInput(
                senderAddress = "AX-CARD",
                body = "Refund of INR 1,500.00 credited to your Credit Card xx4321 from AMAZON.IN on 15-Dec.",
                receivedAtMs = 1_700_000_000_000L
            ),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        ) as ParsedSmsResult.Detected

        assertThat(result.kind).isEqualTo(TransactionKind.REFUND)
        assertThat(result.amountMinor).isEqualTo(150_000L)
        assertThat(result.recommendedStatus).isEqualTo(TransactionStatus.NEEDS_REVIEW)
        assertThat(result.matchedCardId).isEqualTo(cardTravel.id)
    }

    @Test
    fun `ignores OTP, declined, bill payment, statement due, debit card, and EMI promos`() {
        val ignoredSamples = listOf(
            "482910 is your OTP for Credit Card txn of INR 3,000 at Amazon. Do not share with anyone." to IgnoreReason.OTP_OR_SECURITY_MESSAGE,
            "Your Credit Card xx4321 txn of INR 2,000 at Flipkart was declined due to incorrect CVV." to IgnoreReason.OTP_OR_SECURITY_MESSAGE,
            "Your Credit Card xx4321 txn of INR 2,000 at Flipkart was declined." to IgnoreReason.DECLINED_OR_FAILED,
            "Thank you for your Credit Card payment of INR 3,000 towards card xx4321." to IgnoreReason.BILL_PAYMENT_OR_STATEMENT,
            "Your Credit Card xx4321 statement is ready. Total due INR 12,400, Min due INR 620, Due on 19-Jan." to IgnoreReason.BILL_PAYMENT_OR_STATEMENT,
            "Convert your Credit Card purchase of Rs 15,000 into Easy EMI today!" to IgnoreReason.BILL_PAYMENT_OR_STATEMENT,
            "Rs. 500 debited from your Debit Card xx1234 at ATM." to IgnoreReason.NON_CREDIT_CARD_ALERT,
            "Your Credit Card xx4321 has been temporarily locked per request." to IgnoreReason.NO_AMOUNT_OR_ACTION
        )

        ignoredSamples.forEach { (body, expectedReason) ->
            val res = parser.parse(
                RawSmsInput("BANK", body, 1_700_000_000_000L),
                "INR",
                listOf(cardTravel),
                rules,
                salt
            )
            assertThat(res).isEqualTo(ParsedSmsResult.Ignored(expectedReason))
        }
    }

    @Test
    fun `ambiguous generic card without rule is marked NEEDS_REVIEW and redacts long digit sequences`() {
        val res = parser.parse(
            RawSmsInput(
                senderAddress = "INFO",
                body = "Card xx7788 used for Rs 899 at MERCHANT 987654321098 using Card xx7788.",
                receivedAtMs = 1_700_000_000_000L
            ),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        ) as ParsedSmsResult.Detected

        assertThat(res.confidence).isEqualTo(ParseConfidence.MEDIUM)
        assertThat(res.recommendedStatus).isEqualTo(TransactionStatus.NEEDS_REVIEW)
        assertThat(res.merchant).doesNotContain("987654321098")
    }

    @Test
    fun `identical alerts within bucket generate identical dedupHash without storing raw sms`() {
        val body = "Spent INR 500.00 on Credit Card xx4321 at COFFEE SHOP."
        val first = parser.parse(
            RawSmsInput("AX-CARD", body, 1_700_000_010_000L),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        ) as ParsedSmsResult.Detected
        val second = parser.parse(
            RawSmsInput("AX-CARD", body, 1_700_000_020_000L),
            "INR",
            listOf(cardTravel),
            rules,
            salt
        ) as ParsedSmsResult.Detected

        assertThat(first.dedupHash).isEqualTo(second.dedupHash)
        assertThat(first.toString()).doesNotContain("Spent INR 500.00")
    }

    @Test
    fun `strips trailing amount clause from merchant name in card purchase alerts`() {
        val res = parser.parse(
            input = RawSmsInput(
                senderAddress = "AD-HSBCBK",
                body = "Your HSBC Credit Card xx4321 has been used at RELIANCE RETAIL LIMITE for INR 799.00 on 09-12-26.",
                receivedAtMs = 1_700_000_000_000L
            ),
            defaultCurrencyCode = "INR",
            cards = listOf(cardTravel),
            rules = rules,
            installSalt = salt
        ) as ParsedSmsResult.Detected

        assertThat(res.amountMinor).isEqualTo(79_900L)
        assertThat(res.merchant).isEqualTo("RELIANCE RETAIL LIMITE")
    }

    @Test
    fun `matches RBL credit card when last 4 digits are in parentheses and limit uses hyphen`() {
        val rblCard = Card(
            id = "c-rbl",
            nickname = "RBL Play",
            last4Hint = "6599",
            statementDay = 14,
            dueDay = 4,
            createdAtMs = 1L
        )
        val rblRule = CardRule(id = "r-rbl", cardId = rblCard.id, last4Hint = "6599")

        val res = parser.parse(
            input = RawSmsInput(
                senderAddress = "AD-RBLBNK",
                body = "INR9,350.00 spent at ALIGN PEAK PHYSIOTHERA on RBL Bank credit card (6599) on 18-12-2026.AVL limit-INR15,492.84. Not you? Call 02262327777",
                receivedAtMs = 1_700_000_000_000L
            ),
            defaultCurrencyCode = "INR",
            cards = listOf(cardTravel, rblCard),
            rules = rules + rblRule,
            installSalt = salt
        ) as ParsedSmsResult.Detected

        assertThat(res.kind).isEqualTo(TransactionKind.PURCHASE)
        assertThat(res.amountMinor).isEqualTo(935_000L)
        assertThat(res.currencyCode).isEqualTo("INR")
        assertThat(res.merchant).isEqualTo("ALIGN PEAK PHYSIOTHERA")
        assertThat(res.capturedLast4Hint).isEqualTo("6599")
        assertThat(res.matchedCardId).isEqualTo(rblCard.id)
    }

    @Test
    fun `detects HSBC purchase even when bundled with OTP under same sender header`() {
        val hsbcCard = Card(
            id = "c-hsbc",
            nickname = "HSBC live+",
            last4Hint = "1364",
            statementDay = 4,
            dueDay = 24,
            createdAtMs = 1L
        )
        val hsbcRule = CardRule(id = "r-hsbc", cardId = hsbcCard.id, last4Hint = "1364", senderToken = "HSBCIN")
        val txnSms = "HSBC Credit Card xx1364 used at ZOMATO CYBS for INR 226.64 on 19/12/26. Avl limit INR 84732.39; due INR 15267.61. Call +914065118002 to report fraud."
        val otpSms = "OTP 370662 for INR 226.64 at ZOMATO CYBS on HSBC Credit Card ending with 1364 (Ref BSZX). Valid 5 mins. Don't share. Call 18002673456 if not you."

        // OTP alone must stay strictly ignored
        val otpOnly = parser.parse(
            RawSmsInput("JM-HSBCIN-S", otpSms, 1_700_000_000_000L),
            "INR",
            listOf(hsbcCard),
            listOf(hsbcRule),
            salt
        )
        assertThat(otpOnly).isEqualTo(ParsedSmsResult.Ignored(IgnoreReason.OTP_OR_SECURITY_MESSAGE))

        // Real txn alone must be detected cleanly
        val txnOnly = parser.parse(
            RawSmsInput("JM-HSBCIN-S", txnSms, 1_700_000_000_000L),
            "INR",
            listOf(hsbcCard),
            listOf(hsbcRule),
            salt
        ) as ParsedSmsResult.Detected
        assertThat(txnOnly.amountMinor).isEqualTo(22_664L)
        assertThat(txnOnly.merchant).isEqualTo("ZOMATO CYBS")
        assertThat(txnOnly.capturedLast4Hint).isEqualTo("1364")
        assertThat(txnOnly.matchedCardId).isEqualTo(hsbcCard.id)

        // Bundled variants (blank line, glued after period, OTP-first) must all recover the real purchase
        val bundledSamples = listOf(
            "$txnSms\n\n$otpSms",
            "$otpSms\n\n$txnSms",
            "$txnSms$otpSms",
            "$otpSms$txnSms"
        )
        bundledSamples.forEach { combined ->
            val all = parser.parseAll(
                RawSmsInput("JM-HSBCIN-S", combined, 1_700_000_000_000L),
                "INR",
                listOf(hsbcCard),
                listOf(hsbcRule),
                salt
            )
            val detected = all.filterIsInstance<ParsedSmsResult.Detected>()
            assertThat(detected).hasSize(1)
            assertThat(detected.single().amountMinor).isEqualTo(22_664L)
            assertThat(detected.single().merchant).isEqualTo("ZOMATO CYBS")
            assertThat(detected.single().capturedLast4Hint).isEqualTo("1364")
            assertThat(detected.single().matchedCardId).isEqualTo(hsbcCard.id)
        }
    }

    @Test
    fun `extracts last4 across varied Indian bank formats without capturing phone numbers`() {
        val cases = listOf(
            "Rs.1,250.00 spent on HDFC Bank Card x4321 at SWIGGY. Call 18002026161." to "4321",
            "INR 2,499.00 spent on ICICI Bank Credit Card XX8812 at AMAZON. Avl Lmt INR 50,000." to "8812",
            "Rs.450.00 spent on SBI Credit Card ending 7721 at STARBUCKS on 19-12-26." to "7721",
            "Spent INR 899 on Axis Bank Credit Card no. XX3344 at ZOMATO." to "3344",
            "INR 500 spent at CAFE on Kotak Credit Card(6599). Not you? Call 02262327777." to "6599",
            "INR 700 spent at GROCERY on Credit Card - 9901 on 19-12-26." to "9901",
            "INR 300 spent at BAKERY on Credit Card #5511 on 19-12-26." to "5511",
            "INR 900 spent at STORE on Credit Card ending (1234) on 19-12-26." to "1234"
        )
        cases.forEach { (body, expectedLast4) ->
            val res = parser.parse(
                RawSmsInput("BANK", body, 1_700_000_000_000L),
                "INR",
                emptyList(),
                emptyList(),
                salt
            ) as ParsedSmsResult.Detected
            assertThat(res.capturedLast4Hint).isEqualTo(expectedLast4)
        }

        val debitRes = parser.parse(
            RawSmsInput("BANK", "Rs.1,250.00 spent on Debit Card x4321 at SWIGGY.", 1_700_000_000_000L),
            "INR",
            emptyList(),
            emptyList(),
            salt
        )
        assertThat(debitRes).isEqualTo(ParsedSmsResult.Ignored(IgnoreReason.NON_CREDIT_CARD_ALERT))
    }
}
