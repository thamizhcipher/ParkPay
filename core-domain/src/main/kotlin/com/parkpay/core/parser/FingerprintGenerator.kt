package com.parkpay.core.parser

import com.parkpay.core.model.TransactionKind
import java.security.MessageDigest
import java.util.Locale

/**
 * Computes a salted SHA-256 deduplication key from structured parsed attributes
 * so duplicate dual-SIM or carrier SMS deliveries can be ignored without saving raw SMS text.
 */
object FingerprintGenerator {

    private const val BUCKET_WINDOW_MS = 120_000L

    fun computeDedupHash(
        installSalt: String,
        kind: TransactionKind,
        amountMinor: Long,
        currencyCode: String,
        merchant: String,
        last4Hint: String?,
        occurredAtMs: Long
    ): String {
        val bucket = occurredAtMs / BUCKET_WINDOW_MS
        val normalizedMerchant = merchant.trim().lowercase(Locale.ROOT)
        val payload = listOf(
            installSalt,
            kind.name,
            amountMinor.toString(),
            currencyCode.uppercase(Locale.ROOT),
            normalizedMerchant,
            last4Hint.orEmpty(),
            bucket.toString()
        ).joinToString("|")

        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(Locale.US, byte) }
    }
}
