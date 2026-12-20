package com.parkpay.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.parkpay.core.parser.RawSmsInput
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Listens exclusively to newly arriving SMS broadcasts (`SMS_RECEIVED_ACTION`).
 *
 * Security & privacy design:
 * - Never queries historical SMS (`content://sms`).
 * - Never writes raw SMS text to WorkManager or SQLite.
 * - Reassembles multipart PDUs strictly in RAM, parses, persists structured fields only,
 *   and discards the raw text before finishing `goAsync()`.
 */
class SmsBroadcastReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun processor(): SmsMessageProcessor
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!SmsPermissionMonitor.hasReceiveSmsPermission(context)) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Reassemble multipart SMS messages per originating address in RAM.
        val groupedBodies = linkedMapOf<String, StringBuilder>()
        var latestTimestamp = System.currentTimeMillis()
        for (part in messages) {
            val sender = part.displayOriginatingAddress ?: part.originatingAddress.orEmpty()
            val bodyPart = part.displayMessageBody ?: part.messageBody.orEmpty()
            groupedBodies.getOrPut(sender) { StringBuilder() }.append(bodyPart)
            if (part.timestampMillis > 0L) {
                latestTimestamp = part.timestampMillis
            }
        }

        val inputs = groupedBodies.map { (sender, sb) ->
            RawSmsInput(
                senderAddress = sender,
                body = sb.toString(),
                receivedAtMs = latestTimestamp
            )
        }
        groupedBodies.clear()

        val pendingResult = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        )
        val processor = entryPoint.processor()

        receiverScope.launch {
            try {
                withTimeout(RECEIVER_TIMEOUT_MS) {
                    processor.processIncomingBatch(inputs)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val RECEIVER_TIMEOUT_MS = 8_000L
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
