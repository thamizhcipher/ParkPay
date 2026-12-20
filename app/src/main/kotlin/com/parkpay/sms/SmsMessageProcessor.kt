package com.parkpay.sms

import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.core.parser.RawSmsInput
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import com.parkpay.notifications.TransactionNotifier
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates in-memory SMS parsing and persistence without ever storing raw SMS text.
 */
@Singleton
class SmsMessageProcessor @Inject constructor(
    private val parser: SmsPurchaseParser,
    private val preferencesRepository: AppPreferencesRepository,
    private val repository: ParkPayRepository,
    private val notifier: TransactionNotifier
) {
    suspend fun processIncomingBatch(inputs: List<RawSmsInput>): Int {
        if (inputs.isEmpty()) return 0

        val settings = preferencesRepository.settingsFlow.first()
        if (!settings.smsCaptureEnabled) return 0

        val installSalt = preferencesRepository.getOrCreateInstallSalt()
        val (cards, rules) = repository.getActiveCardsAndRules()
        val cardsById = cards.associateBy { it.id }

        var insertedCount = 0
        for (sms in inputs) {
            val parsedResults = parser.parseAll(
                input = sms,
                defaultCurrencyCode = settings.defaultCurrencyCode,
                cards = cards,
                rules = rules,
                installSalt = installSalt
            )
            for (parsed in parsedResults) {
                if (parsed is ParsedSmsResult.Detected) {
                    val inserted = repository.recordParsedSmsIfNew(
                        detected = parsed,
                        nowMs = System.currentTimeMillis()
                    )
                    if (inserted) {
                        insertedCount++
                        if (parsed.matchedCardId == null) {
                            notifier.notifyUnassigned(parsed)
                        } else if (settings.notificationsEnabled) {
                            notifier.notifyDetected(
                                detected = parsed,
                                cardLabel = cardsById[parsed.matchedCardId]?.nickname
                            )
                        }
                    }
                }
            }
        }
        return insertedCount
    }
}
