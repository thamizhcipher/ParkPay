package com.parkpay.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.TransactionKind
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class LocalBackupManagerTest {

    private lateinit var context: Context
    private lateinit var database: ParkPayDatabase
    private lateinit var repository: ParkPayRepository
    private lateinit var preferencesRepository: AppPreferencesRepository
    private lateinit var manager: LocalBackupManager
    private val zoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cleanupBackupDir()
        database = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ParkPayRepository(database, zoneId)
        preferencesRepository = AppPreferencesRepository(context)
        manager = LocalBackupManager(context, repository, preferencesRepository)
    }

    @After
    fun tearDown() {
        database.close()
        cleanupBackupDir()
    }

    @Test
    fun `detectExistingLocalBackup returns NotFound when storage and ledger are empty`() = runTest {
        val result = manager.detectExistingLocalBackup()
        assertThat(result).isInstanceOf(BackupDetectionResult.NotFound::class.java)
    }

    @Test
    fun `export and restore round trip preserves full ledger and settings`() = runTest {
        val nowMs = LocalDate.of(2026, 12, 6).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        preferencesRepository.completeOnboarding(
            defaultCurrencyCode = "INR",
            smsCaptureEnabled = true,
            notificationsEnabled = true
        )
        preferencesRepository.setGuidedTourCompleted(true)

        val card = repository.createCard(
            nickname = "Travel Visa",
            networkTag = "Visa",
            last4Hint = "4321",
            statementDay = 5,
            dueDay = 20,
            colorArgb = 0xFF22262E,
            optionalSenderToken = "HDFCBK",
            nowMs = nowMs
        )
        repository.saveCardRule(
            CardRule(
                id = "rule-extra",
                cardId = card.id,
                last4Hint = "9901",
                senderToken = "HDFCCARD",
                enabled = true
            )
        )
        val srcAccount = repository.createAccount("Salary Account", AccountKind.SOURCE, "INR", nowMs)
        val dstAccount = repository.createAccount("Savings Account", AccountKind.SET_ASIDE, "INR", nowMs)
        repository.createManualTransaction(
            cardId = card.id,
            kind = TransactionKind.PURCHASE,
            amountMinor = 250_000L,
            currencyCode = "INR",
            merchant = "Cloud Mart",
            note = "Groceries",
            occurredAtMs = nowMs
        )
        val cycleId = repository.getAllCycles().first().id
        repository.recordSetAsideTransfer(
            fromAccountId = srcAccount.id,
            toAccountId = dstAccount.id,
            currencyCode = "INR",
            note = "Monthly reserve",
            transferredAtMs = nowMs,
            cycleAllocations = listOf(cycleId to 150_000L)
        )

        val exported = manager.exportLocalBackup()
        assertThat(exported.cardCount).isEqualTo(1)
        assertThat(exported.accountCount).isEqualTo(2)
        assertThat(exported.transactionCount).isEqualTo(1)
        assertThat(exported.transferCount).isEqualTo(1)

        // Wipe SQLCipher/Room database to simulate clean slate while backup exists on device.
        repository.clearAllLedgerData()
        assertThat(repository.hasExistingLedgerData()).isFalse()

        val detection = manager.detectExistingLocalBackup()
        assertThat(detection).isInstanceOf(BackupDetectionResult.Found::class.java)
        val found = (detection as BackupDetectionResult.Found).backup
        assertThat(found.origin).isEqualTo(DetectedBackupOrigin.INTERNAL_FILE)
        assertThat(found.cardCount).isEqualTo(1)
        assertThat(found.transactionCount).isEqualTo(1)
        assertThat(found.transferCount).isEqualTo(1)

        manager.restoreBackup(found)

        val restoredSnapshot = repository.exportLedgerSnapshot()
        assertThat(restoredSnapshot.cards.map { it.nickname }).containsExactly("Travel Visa")
        assertThat(restoredSnapshot.cardRules).hasSize(2)
        assertThat(restoredSnapshot.accounts).hasSize(2)
        assertThat(restoredSnapshot.transactions).hasSize(1)
        assertThat(restoredSnapshot.transactions.first().merchant).isEqualTo("Cloud Mart")
        assertThat(restoredSnapshot.transfers).hasSize(1)
        assertThat(restoredSnapshot.transfers.first().allocations.first().allocatedAmountMinor)
            .isEqualTo(150_000L)

        val settings = preferencesRepository.settingsFlow.first()
        assertThat(settings.onboardingCompleted).isTrue()
        assertThat(settings.guidedTourCompleted).isTrue()
        assertThat(settings.defaultCurrencyCode).isEqualTo("INR")
        assertThat(settings.smsCaptureEnabled).isTrue()
    }

    @Test
    fun `detectExistingLocalBackup finds populated Room database even without backup file`() = runTest {
        val nowMs = LocalDate.of(2026, 12, 6).atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        repository.createCard(
            nickname = "Everyday Card",
            networkTag = "RuPay",
            last4Hint = "8812",
            statementDay = 10,
            dueDay = 25,
            colorArgb = 0xFF1C1F25,
            nowMs = nowMs
        )

        val detection = manager.detectExistingLocalBackup()
        assertThat(detection).isInstanceOf(BackupDetectionResult.Found::class.java)
        val found = (detection as BackupDetectionResult.Found).backup
        assertThat(found.origin).isEqualTo(DetectedBackupOrigin.ON_DEVICE_DATABASE)
        assertThat(found.cardCount).isEqualTo(1)
    }

    @Test
    fun `decodeJson rejects unsupported schema version`() {
        val badJson = """{"schemaVersion":99,"cards":[],"accounts":[]}"""
        val result = runCatching { manager.decodeJson(badJson) }
        assertThat(result.isFailure).isTrue()
    }

    @Test
    fun `restoring real backup json allows reassigning Dec 4 transaction to Jan 4 cycle and clearing empty due bill`() = runTest {
        val userBackupJson = """
            {
              "schemaVersion": 1,
              "appVersion": "1.0.0",
              "exportedAtMs": 1796838589464,
              "settings": {
                "defaultCurrencyCode": "INR",
                "smsCaptureEnabled": true,
                "notificationsEnabled": false,
                "guidedTourCompleted": true
              },
              "cards": [
                {
                  "id": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "nickname": "HSBC live+",
                  "last4Hint": "1364",
                  "statementDay": 4,
                  "dueDay": 19,
                  "colorArgb": 4282076362,
                  "archived": false,
                  "createdAtMs": 1796544997738
                },
                {
                  "id": "435ad047-85d4-4e5e-8c2e-bbc4f3544e84",
                  "nickname": "RBL Play",
                  "networkTag": "Mastercard",
                  "last4Hint": "6599",
                  "statementDay": 14,
                  "dueDay": 4,
                  "colorArgb": 4280428078,
                  "archived": false,
                  "createdAtMs": 1796545154795
                }
              ],
              "cardRules": [
                {
                  "id": "333c4487-f3da-4d64-84ab-8aaf785ada49",
                  "cardId": "435ad047-85d4-4e5e-8c2e-bbc4f3544e84",
                  "last4Hint": "6599",
                  "enabled": true
                },
                {
                  "id": "c93fc1dd-b8ef-4113-b080-d22a1dfe1253",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "last4Hint": "1364",
                  "enabled": true
                }
              ],
              "cardCycles": [
                {
                  "id": "c6918a02-4aab-4a33-8183-4ea4a03cbe16",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleKey": "2027-01",
                  "startEpochDay": 20792,
                  "billEpochDay": 20822,
                  "dueEpochDay": 20837,
                  "isPaid": false
                },
                {
                  "id": "0d84bf83-5539-4726-a7d8-02d7c86362e7",
                  "cardId": "435ad047-85d4-4e5e-8c2e-bbc4f3544e84",
                  "cycleKey": "2026-12",
                  "startEpochDay": 20772,
                  "billEpochDay": 20801,
                  "dueEpochDay": 20822,
                  "isPaid": false
                },
                {
                  "id": "82a0c5f7-9bc1-42c7-bc96-c3a0e7ca6f08",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleKey": "2026-12",
                  "startEpochDay": 20762,
                  "billEpochDay": 20791,
                  "dueEpochDay": 20806,
                  "isPaid": false
                }
              ],
              "accounts": [
                {
                  "id": "79dce42a-d6c6-41bd-9cb7-d3e5cca08cbe",
                  "nickname": "SBI",
                  "kind": "SET_ASIDE",
                  "defaultCurrency": "INR",
                  "archived": false,
                  "createdAtMs": 1796544997762
                },
                {
                  "id": "30c84643-caed-4a92-8b25-0161935aa892",
                  "nickname": "HSBC",
                  "kind": "SOURCE",
                  "defaultCurrency": "INR",
                  "archived": false,
                  "createdAtMs": 1796545035307
                }
              ],
              "transactions": [
                {
                  "id": "e031d251-04de-45f5-9ed7-ea59f08347bf",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleId": "c6918a02-4aab-4a33-8183-4ea4a03cbe16",
                  "kind": "PURCHASE",
                  "amountMinor": 79900,
                  "currencyCode": "INR",
                  "merchant": "RELIANCE RETAIL LIMITE",
                  "source": "SMS_AUTO",
                  "status": "CONFIRMED",
                  "capturedLast4Hint": "1364",
                  "dedupHash": "h-reliance",
                  "note": "",
                  "occurredAtMs": 1796809650000,
                  "createdAtMs": 1796809653624
                },
                {
                  "id": "0d337718-01c9-4592-8780-23142cb62163",
                  "cardId": "435ad047-85d4-4e5e-8c2e-bbc4f3544e84",
                  "cycleId": "0d84bf83-5539-4726-a7d8-02d7c86362e7",
                  "kind": "PURCHASE",
                  "amountMinor": 160500,
                  "currencyCode": "INR",
                  "merchant": "Blinkit - Jhasim headphones",
                  "source": "MANUAL_FALLBACK",
                  "status": "CONFIRMED",
                  "capturedLast4Hint": "6599",
                  "note": "",
                  "occurredAtMs": 1796627858857,
                  "createdAtMs": 1796627889973
                },
                {
                  "id": "7f7ef4c3-523e-4386-8ba5-e404df68b0cd",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleId": "c6918a02-4aab-4a33-8183-4ea4a03cbe16",
                  "kind": "PURCHASE",
                  "amountMinor": 30500,
                  "currencyCode": "INR",
                  "merchant": "MYNTRA",
                  "source": "SMS_AUTO",
                  "status": "CONFIRMED",
                  "capturedLast4Hint": "1364",
                  "dedupHash": "h-myntra",
                  "note": "",
                  "occurredAtMs": 1796625072000,
                  "createdAtMs": 1796625095967
                },
                {
                  "id": "db5743d0-85f7-4aea-9e9f-d56c82292565",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleId": "c6918a02-4aab-4a33-8183-4ea4a03cbe16",
                  "kind": "PURCHASE",
                  "amountMinor": 88500,
                  "currencyCode": "INR",
                  "merchant": "PTM*MYNTRA",
                  "source": "SMS_AUTO",
                  "status": "CONFIRMED",
                  "capturedLast4Hint": "1364",
                  "dedupHash": "h-ptm",
                  "note": "",
                  "occurredAtMs": 1796569708000,
                  "createdAtMs": 1796569720821
                },
                {
                  "id": "e3956a1a-5b7c-4897-a332-9f402f20f24b",
                  "cardId": "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
                  "cycleId": "82a0c5f7-9bc1-42c7-bc96-c3a0e7ca6f08",
                  "kind": "PURCHASE",
                  "amountMinor": 17700,
                  "currencyCode": "INR",
                  "merchant": "Zomato",
                  "source": "MANUAL_FALLBACK",
                  "status": "CONFIRMED",
                  "capturedLast4Hint": "1364",
                  "note": "Dinner sidish",
                  "occurredAtMs": 1796365800000,
                  "createdAtMs": 1796805602011
                }
              ],
              "transfers": [
                {
                  "id": "4044ef6b-c044-4d69-8d38-a0c3aa4c169b",
                  "fromAccountId": "30c84643-caed-4a92-8b25-0161935aa892",
                  "toAccountId": "79dce42a-d6c6-41bd-9cb7-d3e5cca08cbe",
                  "totalAmountMinor": 88500,
                  "currencyCode": "INR",
                  "note": "From kamal for Divya bag",
                  "transferredAtMs": 1796711400000,
                  "createdAtMs": 1796801845618,
                  "allocations": [
                    {
                      "id": "383a7bba-fc3b-4c27-aa9d-2258b1db552e",
                      "transferId": "4044ef6b-c044-4d69-8d38-a0c3aa4c169b",
                      "cardCycleId": "c6918a02-4aab-4a33-8183-4ea4a03cbe16",
                      "allocatedAmountMinor": 88500
                    }
                  ]
                },
                {
                  "id": "918271b4-654f-4142-a5a6-57cc34474c15",
                  "fromAccountId": "30c84643-caed-4a92-8b25-0161935aa892",
                  "toAccountId": "79dce42a-d6c6-41bd-9cb7-d3e5cca08cbe",
                  "totalAmountMinor": 160500,
                  "currencyCode": "INR",
                  "note": "",
                  "transferredAtMs": 1796628272501,
                  "createdAtMs": 1796628278965,
                  "allocations": [
                    {
                      "id": "c62d9862-bf1c-4b4e-be22-9e4ab7784d91",
                      "transferId": "918271b4-654f-4142-a5a6-57cc34474c15",
                      "cardCycleId": "0d84bf83-5539-4726-a7d8-02d7c86362e7",
                      "allocatedAmountMinor": 160500
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val doc = manager.decodeJson(userBackupJson)
        manager.restoreBackup(
            DetectedLocalBackup(
                origin = DetectedBackupOrigin.USER_PICKED_FILE,
                sourceLabel = "test.json",
                exportedAtMs = doc.exportedAtMs,
                cardCount = doc.snapshot.cards.size,
                accountCount = doc.snapshot.accounts.size,
                transactionCount = doc.snapshot.transactions.size,
                transferCount = doc.snapshot.transfers.size,
                document = doc
            )
        )

        val dec9 = LocalDate.of(2026, 12, 9)
        val beforeMove = repository.observeSnapshot { dec9 }.first()
        assertThat(beforeMove.billedDueCycles).hasSize(1)
        assertThat(beforeMove.billedDueCycles.single().cycle.cycleKey).isEqualTo("2026-12")
        assertThat(beforeMove.billedDueCycles.single().totalsByCurrency.single().remainingToSetAsideMinor)
            .isEqualTo(17_700L)

        // Move Dec 4 Zomato to the ongoing Dec 5 – Jan 4 cycle (2027-01)
        repository.updateTransaction(
            txId = "e3956a1a-5b7c-4897-a332-9f402f20f24b",
            cardId = "05f31b45-d7c9-4a6d-93e1-3dcf85f78340",
            kind = TransactionKind.PURCHASE,
            amountMinor = 17_700L,
            currencyCode = "INR",
            merchant = "Zomato",
            note = "Dinner sidish",
            status = com.parkpay.core.model.TransactionStatus.CONFIRMED,
            occurredAtMs = 1796365800000L,
            explicitCycleKey = "2027-01"
        )

        val afterMove = repository.observeSnapshot { dec9 }.first()
        assertThat(afterMove.billedDueCycles).isEmpty()
        val hsbcJan = afterMove.currentCycles.first { it.card.nickname == "HSBC live+" }
        assertThat(hsbcJan.totalsByCurrency.single().netSpendMinor).isEqualTo(216_600L)
        assertThat(hsbcJan.totalsByCurrency.single().remainingToSetAsideMinor).isEqualTo(128_100L)
        // Strict chronological FIFO puts ₹177 on Zomato and ₹708 partial on PTM*MYNTRA, matching Activity header totals.
        assertThat(afterMove.activityCoverage.coveredMinor).isEqualTo(249_000L)
        assertThat(afterMove.activityCoverage.pendingMinor).isEqualTo(128_100L)
        assertThat(afterMove.transactionCoverage["db5743d0-85f7-4aea-9e9f-d56c82292565"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.PARTIAL)
        assertThat(afterMove.transactionCoveredMinor["db5743d0-85f7-4aea-9e9f-d56c82292565"]).isEqualTo(70_800L)
        assertThat(afterMove.transactionCoveredMinor["7f7ef4c3-523e-4386-8ba5-e404df68b0cd"]).isEqualTo(0L)

        // Linking the existing ₹885 transfer directly back to PTM*MYNTRA restores Zomato as Pending cleanly.
        repository.updateTransferAllocationTarget(
            transferId = "4044ef6b-c044-4d69-8d38-a0c3aa4c169b",
            cycleId = hsbcJan.cycle.id,
            targetTransactionId = "db5743d0-85f7-4aea-9e9f-d56c82292565"
        )
        val afterRelink = repository.observeSnapshot { dec9 }.first()
        assertThat(afterRelink.transactionCoverage["db5743d0-85f7-4aea-9e9f-d56c82292565"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.COVERED)
        assertThat(afterRelink.transactionCoverage["e3956a1a-5b7c-4897-a332-9f402f20f24b"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.PENDING)

        // Single-transaction targeted set aside on RELIANCE keeps MYNTRA pending
        repository.recordSetAsideTransfer(
            fromAccountId = "30c84643-caed-4a92-8b25-0161935aa892",
            toAccountId = "79dce42a-d6c6-41bd-9cb7-d3e5cca08cbe",
            currencyCode = "INR",
            note = "Cover Reliance",
            transferredAtMs = 1796809655000L,
            cycleAllocations = listOf(hsbcJan.cycle.id to 79_900L),
            targetTransactionId = "e031d251-04de-45f5-9ed7-ea59f08347bf"
        )

        val afterSinglePark = repository.observeSnapshot { dec9 }.first()
        assertThat(afterSinglePark.transactionCoverage["e031d251-04de-45f5-9ed7-ea59f08347bf"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.COVERED)
        // Older Zomato (₹177) and MYNTRA (₹305) remain PENDING while RELIANCE & PTM*MYNTRA are covered directly.
        assertThat(afterSinglePark.transactionCoverage["e3956a1a-5b7c-4897-a332-9f402f20f24b"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.PENDING)
        assertThat(afterSinglePark.transactionCoverage["7f7ef4c3-523e-4386-8ba5-e404df68b0cd"])
            .isEqualTo(com.parkpay.core.model.TransactionCoverage.PENDING)

        // Exporting and decoding preserves targetTransactionId links.
        manager.exportLocalBackup()
        val reimported = manager.detectExistingLocalBackup() as BackupDetectionResult.Found
        assertThat(
            reimported.backup.document.snapshot.transfers
                .flatMap { it.allocations }
                .mapNotNull { it.targetTransactionId }
        ).containsExactly(
            "e031d251-04de-45f5-9ed7-ea59f08347bf",
            "db5743d0-85f7-4aea-9e9f-d56c82292565"
        )
    }

    private fun cleanupBackupDir() {
        File(context.filesDir, LocalBackupManager.BACKUP_DIR_NAME).deleteRecursively()
    }
}
