package com.parkpay.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.parkpay.MainActivity
import com.parkpay.R
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.sms.SmsPermissionMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts optional local notifications when an incoming SMS alert is tracked.
 * Never includes raw SMS bodies or full card/account numbers.
 */
@Singleton
class TransactionNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    fun notifyDetected(
        detected: ParsedSmsResult.Detected,
        cardLabel: String?
    ) {
        if (!SmsPermissionMonitor.hasNotificationPermission(context)) return

        ensureChannel()
        val formattedAmount = CurrencyCatalog.formatMinor(detected.amountMinor, detected.currencyCode)
        val suffix = detected.capturedLast4Hint?.let { " · ••$it" }.orEmpty()
        val cardPart = cardLabel?.let { " ($it)" } ?: suffix

        val title = when {
            detected.kind == TransactionKind.REFUND -> "Card refund detected — confirm$cardPart"
            detected.recommendedStatus == TransactionStatus.NEEDS_REVIEW ->
                "Review card alert$cardPart"
            else -> "Tracked purchase$cardPart"
        }
        val body = "$formattedAmount at ${detected.merchant}"

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postIfPermitted(detected.dedupHash.hashCode(), notification)
    }

    /**
     * Posts an immediate, one-time local notification asking the user to assign an unassigned transaction.
     * Fires regardless of the general purchase-alert toggle (still respects OS POST_NOTIFICATIONS permission).
     */
    fun notifyUnassigned(detected: ParsedSmsResult.Detected) {
        if (!SmsPermissionMonitor.hasNotificationPermission(context)) return

        ensureChannel(
            channelId = UNASSIGNED_CHANNEL_ID,
            name = "Unassigned transactions",
            description = "One-time alert when a tracked SMS transaction could not be matched to a card."
        )
        val formattedAmount = CurrencyCatalog.formatMinor(detected.amountMinor, detected.currencyCode)
        val title = detected.capturedLast4Hint?.let { "Unassigned transaction (••$it)" }
            ?: "Unassigned card transaction"
        val body = "$formattedAmount at ${detected.merchant}. Tap to assign the correct card."
        val notificationId = ("unassigned|" + detected.dedupHash).hashCode()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, UNASSIGNED_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postIfPermitted(notificationId, notification)
    }

    private fun postIfPermitted(notificationId: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore cleanly without crashing.
        }
    }

    private fun ensureChannel(
        channelId: String = CHANNEL_ID,
        name: String = "Credit-card alerts",
        description: String = "Local alerts when ParkPay captures a new credit-card SMS purchase."
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(channelId) != null) return

        val channel = NotificationChannel(
            channelId,
            name,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            this.description = description
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "parkpay_card_alerts"
        const val UNASSIGNED_CHANNEL_ID = "parkpay_unassigned_alerts"
    }
}
