package com.parkpay.sms

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.parser.RawSmsInput
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import com.parkpay.notifications.TransactionNotifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class SmsMessageProcessorTest {

    private lateinit var context: Context
    private lateinit var database: ParkPayDatabase
    private lateinit var repository: ParkPayRepository
    private lateinit var preferencesRepository: AppPreferencesRepository
    private lateinit var processor: SmsMessageProcessor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        database = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ParkPayRepository(database, ZoneId.of("UTC"))
        preferencesRepository = AppPreferencesRepository(context)
        processor = SmsMessageProcessor(
            parser = SmsPurchaseParser(),
            preferencesRepository = preferencesRepository,
            repository = repository,
            notifier = TransactionNotifier(context)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `skips processing when user disabled sms capture`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = false,
            notificationsEnabled = false
        )

        val inserted = processor.processIncomingBatch(
            listOf(
                RawSmsInput(
                    senderAddress = "AX-CARD",
                    body = "Spent INR 3,000.00 on Credit Card xx4321 at STORE.",
                    receivedAtMs = 1_700_000_000_000L
                )
            )
        )

        assertThat(inserted).isEqualTo(0)
        assertThat(repository.transactionsFlow.first()).isEmpty()
    }

    @Test
    fun `captures valid card purchase, ignores otp, flags refund, and deduplicates`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = false
        )
        val card = repository.createCard(
            nickname = "Daily Card",
            networkTag = "Visa",
            last4Hint = "4321",
            statementDay = 4,
            dueDay = 19,
            colorArgb = 0xFF0F5C4D
        )

        val batch = listOf(
            RawSmsInput("AX-CARD", "Spent INR 3,000.00 on Credit Card xx4321 at AMAZON.IN.", 1_700_000_000_000L),
            RawSmsInput("AX-CARD", "Spent INR 3,000.00 on Credit Card xx4321 at AMAZON.IN.", 1_700_000_010_000L),
            RawSmsInput("AX-CARD", "123456 is your OTP for Credit Card xx4321. Do not share.", 1_700_000_020_000L),
            RawSmsInput("AX-CARD", "Refund of INR 500.00 credited to your Credit Card xx4321 from AMAZON.IN.", 1_700_000_030_000L)
        )

        val inserted = processor.processIncomingBatch(batch)
        assertThat(inserted).isEqualTo(2)

        val saved = repository.transactionsFlow.first()
        assertThat(saved).hasSize(2)
        val purchase = saved.first { it.kind == TransactionKind.PURCHASE }
        val refund = saved.first { it.kind == TransactionKind.REFUND }
        assertThat(purchase.cardId).isEqualTo(card.id)
        assertThat(purchase.status).isEqualTo(TransactionStatus.CONFIRMED)
        assertThat(refund.status).isEqualTo(TransactionStatus.NEEDS_REVIEW)
    }

    @Test
    fun `unassigned transaction sends one-time notification even when purchase alerts toggle is off`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = false
        )
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNotifications = Shadows.shadowOf(notificationManager)
        notificationManager.cancelAll()

        val unassignedSms = RawSmsInput(
            senderAddress = "AD-NEWBNK",
            body = "INR 1,299.00 spent at BOOK STORE on New Credit Card (9911) on 19-12-2026.",
            receivedAtMs = 1_700_000_000_000L
        )
        // First arrival posts 1 unassigned alert
        assertThat(processor.processIncomingBatch(listOf(unassignedSms))).isEqualTo(1)
        assertThat(shadowNotifications.allNotifications).hasSize(1)
        val posted = shadowNotifications.allNotifications.single()
        assertThat(posted.channelId).isEqualTo(TransactionNotifier.UNASSIGNED_CHANNEL_ID)
        assertThat(posted.extras.getCharSequence("android.title").toString())
            .isEqualTo("Unassigned transaction (••9911)")
        assertThat(posted.extras.getCharSequence("android.text").toString())
            .contains("Tap to assign the correct card.")

        // Duplicate SMS does NOT notify a second time
        assertThat(processor.processIncomingBatch(listOf(unassignedSms.copy(receivedAtMs = 1_700_000_005_000L)))).isEqualTo(0)
        assertThat(shadowNotifications.allNotifications).hasSize(1)
    }

    @Test
    fun `unassigned transaction does not double-notify when purchase alerts toggle is enabled`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = true
        )
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNotifications = Shadows.shadowOf(notificationManager)
        notificationManager.cancelAll()

        val inserted = processor.processIncomingBatch(
            listOf(
                RawSmsInput(
                    senderAddress = "AD-HSBCIN",
                    body = "INR 499.00 spent at CAFE on Unknown Credit Card (8822) on 19-12-2026.",
                    receivedAtMs = 1_700_000_000_000L
                )
            )
        )
        assertThat(inserted).isEqualTo(1)
        assertThat(shadowNotifications.allNotifications).hasSize(1)
        assertThat(shadowNotifications.allNotifications.single().channelId)
            .isEqualTo(TransactionNotifier.UNASSIGNED_CHANNEL_ID)
    }

    @Test
    fun `bundled HSBC transaction and OTP under same sender captures only the real purchase`() = runTest {
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = false
        )
        val hsbc = repository.createCard(
            nickname = "HSBC live+",
            networkTag = "Visa",
            last4Hint = "1364",
            statementDay = 4,
            dueDay = 24,
            colorArgb = 0xFF22262E
        )
        val combinedBody =
            "HSBC Credit Card xx1364 used at ZOMATO CYBS for INR 226.64 on 19/12/26. Avl limit INR 84732.39; due INR 15267.61. Call +914065118002 to report fraud.\n\n" +
                "OTP 370662 for INR 226.64 at ZOMATO CYBS on HSBC Credit Card ending with 1364 (Ref BSZX). Valid 5 mins. Don't share. Call 18002673456 if not you."

        val inserted = processor.processIncomingBatch(
            listOf(RawSmsInput("JM-HSBCIN-S", combinedBody, 1_700_000_000_000L))
        )
        assertThat(inserted).isEqualTo(1)
        val tx = repository.transactionsFlow.first().single()
        assertThat(tx.cardId).isEqualTo(hsbc.id)
        assertThat(tx.amountMinor).isEqualTo(22_664L)
        assertThat(tx.merchant).isEqualTo("ZOMATO CYBS")
        assertThat(tx.status).isEqualTo(TransactionStatus.CONFIRMED)
    }
}
