package com.parkpay.e2e

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleStage
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.CurrencyCycleTotals
import com.parkpay.core.model.CurrencyOverviewTotals
import com.parkpay.core.model.LedgerSnapshot
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.preferences.AppSettings
import com.parkpay.data.repository.ParkPayRepository
import com.parkpay.ui.ParkPayUiState
import com.parkpay.ui.components.TransactionEditorSheet
import com.parkpay.ui.components.TransferEditorSheet
import com.parkpay.ui.components.UnsetAsideConfirmSheet
import com.parkpay.ui.overview.OverviewScreen
import com.parkpay.ui.theme.ParkPayTheme
import com.parkpay.ui.transactions.TransactionsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Isolated on-device Compose UI E2E tests. Never touches the user's real installed database.
 */
@RunWith(AndroidJUnit4::class)
class ParkPayUiE2eTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val card = Card(
        id = "c-hsbc",
        nickname = "HSBC live+",
        networkTag = "Visa",
        last4Hint = "1364",
        statementDay = 4,
        dueDay = 19,
        colorArgb = 0xFF22262E,
        createdAtMs = 1_000L
    )
    private val secondCard = Card(
        id = "c-rbl",
        nickname = "RBL Play",
        networkTag = "Mastercard",
        last4Hint = "6599",
        statementDay = 14,
        dueDay = 30,
        colorArgb = 0xFF2B303A,
        createdAtMs = 2_000L
    )
    private val cycle = CardCycle(
        id = "cyc-1",
        cardId = card.id,
        cycleKey = "2026-12",
        startEpochDay = LocalDate.of(2026, 11, 5).toEpochDay(),
        billEpochDay = LocalDate.of(2026, 12, 4).toEpochDay(),
        dueEpochDay = LocalDate.of(2026, 12, 19).toEpochDay()
    )
    private val pendingTx = CardTransaction(
        id = "tx-pending",
        cardId = card.id,
        cycleId = cycle.id,
        kind = TransactionKind.PURCHASE,
        amountMinor = 30_500L,
        currencyCode = "INR",
        merchant = "MYNTRA",
        source = TransactionSource.SMS_AUTO,
        status = TransactionStatus.CONFIRMED,
        occurredAtMs = LocalDate.of(2026, 12, 2).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        createdAtMs = 10L
    )
    private val partialTx = pendingTx.copy(
        id = "tx-partial",
        amountMinor = 79_900L,
        merchant = "RELIANCE RETAIL"
    )
    private val coveredTx = pendingTx.copy(
        id = "tx-covered",
        amountMinor = 88_500L,
        merchant = "ZOMATO"
    )
    private val refundTx = pendingTx.copy(
        id = "tx-refund",
        kind = TransactionKind.REFUND,
        amountMinor = 20_000L,
        merchant = "AMAZON REFUND"
    )

    private fun buildUiState(): ParkPayUiState {
        val summary = CycleSummary(
            cycle = cycle,
            card = card,
            stage = CycleStage.BILLED_DUE,
            daysUntilDue = 3L,
            transactionCount = 4,
            pendingReviewCount = 0,
            totalsByCurrency = listOf(
                CurrencyCycleTotals(
                    currencyCode = "INR",
                    confirmedPurchasesMinor = 198_900L,
                    confirmedRefundsMinor = 20_000L,
                    netSpendMinor = 178_900L,
                    setAsideMinor = 128_500L,
                    remainingToSetAsideMinor = 50_400L,
                    excessBufferMinor = 0L
                )
            )
        )
        return ParkPayUiState(
            isReady = true,
            settings = AppSettings(onboardingCompleted = true, guidedTourCompleted = true),
            snapshot = LedgerSnapshot(
                activeCurrencyTotals = emptyList(),
                billedDueCycles = listOf(summary),
                currentCycles = emptyList(),
                paidCycles = emptyList(),
                unassignedTransactions = emptyList(),
                needsReviewTransactions = emptyList(),
                parkedByAccount = emptyList(),
                transactionCoverage = mapOf(
                    pendingTx.id to TransactionCoverage.PENDING,
                    partialTx.id to TransactionCoverage.PARTIAL,
                    coveredTx.id to TransactionCoverage.COVERED,
                    refundTx.id to TransactionCoverage.ADJUSTED
                ),
                transactionCoveredMinor = mapOf(
                    pendingTx.id to 0L,
                    partialTx.id to 40_000L,
                    coveredTx.id to 88_500L,
                    refundTx.id to 0L
                )
            ),
            cards = listOf(card, secondCard),
            transactions = listOf(pendingTx, partialTx, coveredTx, refundTx)
        )
    }

    @Test
    fun activityRowTapOpensEditorAndTrailingQuickActionsDoNotPropagate() {
        val edited = mutableListOf<String>()
        val setAside = mutableListOf<String>()
        val released = mutableListOf<String>()

        composeRule.setContent {
            ParkPayTheme {
                TransactionsScreen(
                    state = buildUiState(),
                    selectedCardFilterId = card.id,
                    onClearCardFilter = {},
                    onAddManualClick = {},
                    onEditTransaction = { edited.add(it.id) },
                    onSetAsideTransaction = { setAside.add(it.id) },
                    onUnsetAsideTransaction = { released.add(it.id) },
                    onReopenCycle = {}
                )
            }
        }

        // Verify compact statuses rendered cleanly (filter chip + ZOMATO row both show "Set aside")
        composeRule.onNodeWithText("Pending").assertIsDisplayed()
        composeRule.onNodeWithText("₹399 left").assertIsDisplayed()
        composeRule.onAllNodesWithText("Set aside").assertCountEquals(2)
        composeRule.onNodeWithText("Adjusted").assertIsDisplayed()

        // Tap trailing quick-action '+' for Pending -> triggers setAside ONLY (never edit)
        composeRule.onNodeWithContentDescription("Set aside MYNTRA").performClick()
        assertEquals(listOf(pendingTx.id), setAside)
        assertTrue(edited.isEmpty())

        // Tap trailing partial ring -> triggers setAside ONLY (never edit)
        composeRule.onNodeWithContentDescription("Set aside remaining ₹399 for RELIANCE RETAIL").performClick()
        assertEquals(listOf(pendingTx.id, partialTx.id), setAside)
        assertTrue(edited.isEmpty())

        // Tap trailing green check -> triggers release ONLY (never edit)
        composeRule.onNodeWithContentDescription("Release allocation for ZOMATO").performClick()
        assertEquals(listOf(coveredTx.id), released)
        assertTrue(edited.isEmpty())

        // Tap main row text -> opens Edit Transaction
        composeRule.onNodeWithText("MYNTRA").performClick()
        composeRule.onNodeWithText("AMAZON REFUND").performClick()
        assertEquals(listOf(pendingTx.id, refundTx.id), edited)
    }

    @Test
    fun editTransactionSheetSupportsDropdownsAllocationActionsAndDeleteConfirmation() {
        var savedCardId: String? = null
        var savedStatus: TransactionStatus? = null
        var deletedId: String? = null
        var releasedTxId: String? = null
        var setAsideTxId: String? = null

        composeRule.setContent {
            ParkPayTheme {
                TransactionEditorSheet(
                    existing = partialTx,
                    defaultCurrencyCode = "INR",
                    activeCards = listOf(card, secondCard),
                    allCycles = listOf(cycle),
                    coveredMinor = 40_000L,
                    coverage = TransactionCoverage.PARTIAL,
                    onDismiss = {},
                    onSave = { _, cid, _, _, _, _, _, st, _, _ ->
                        savedCardId = cid
                        savedStatus = st
                    },
                    onSetAsidePurchase = { setAsideTxId = it.id },
                    onUnsetAsidePurchase = { releasedTxId = it.id },
                    onDelete = { deletedId = it }
                )
            }
        }

        // Dedicated allocation section displays exact partial breakdown + Release & Set aside ₹399
        composeRule.onNodeWithText("Allocated: ₹400").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Remaining: ₹399").assertIsDisplayed()
        composeRule.onNodeWithText("Release").assertIsDisplayed()
        composeRule.onNodeWithText("Set aside ₹399").assertIsDisplayed()

        // Change card via dropdown and status via dropdown, then Save changes
        composeRule.onNodeWithText("Credit card").performScrollTo().performClick()
        composeRule.onNodeWithText("RBL Play").performClick()
        composeRule.onNodeWithText("Status").performScrollTo().performClick()
        composeRule.onNodeWithText("Review").performClick()
        composeRule.onNodeWithText("Save changes").performScrollTo().performClick()

        assertEquals(secondCard.id, savedCardId)
        assertEquals(TransactionStatus.NEEDS_REVIEW, savedStatus)
        assertNull(setAsideTxId)
        assertNull(releasedTxId)

        // Delete requires confirmation
        composeRule.onNodeWithText("Delete transaction").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete transaction?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        assertEquals(partialTx.id, deletedId)
    }

    @Test
    fun transferSheetEnforcesMaxRemainingAndReleaseConfirmUsesReleaseTerminology() {
        var saveCalled = false
        val src = Account("acc-src", "Salary", AccountKind.SOURCE, "INR", false, 1L)
        val dst = Account("acc-dst", "Vault", AccountKind.SET_ASIDE, "INR", false, 1L)
        val summary = buildUiState().snapshot.billedDueCycles.single()

        composeRule.setContent {
            ParkPayTheme {
                TransferEditorSheet(
                    defaultCurrencyCode = "INR",
                    sourceAccounts = listOf(src),
                    setAsideAccounts = listOf(dst),
                    unpaidCycles = listOf(summary),
                    preselectedCycleId = cycle.id,
                    preselectedTransaction = partialTx,
                    preselectedRemainingMinor = 39_900L,
                    onDismiss = {},
                    onCreateMissingAccount = {},
                    onSaveTransfer = { _, _, _, _, _, _, _ -> saveCalled = true }
                )
            }
        }

        // Entering more than ₹399 remaining must show validation error and block save
        composeRule.onNodeWithText("399").performTextReplacement("500")
        composeRule.onNodeWithText("Confirm transfer ₹500").performScrollTo().performClick()
        composeRule.onNodeWithText("Maximum remaining for this purchase is ₹399.").assertIsDisplayed()
        assertFalse(saveCalled)
    }

    @Test
    fun releaseConfirmSheetDisplaysReleaseCopyAndRequiresConfirmation() {
        var released = false
        composeRule.setContent {
            ParkPayTheme {
                UnsetAsideConfirmSheet(
                    transaction = coveredTx,
                    coveredMinor = 88_500L,
                    pinnedTransfers = emptyList(),
                    hasAutoPoolCoverage = true,
                    canShiftAutoToOthers = true,
                    cycleTransfers = emptyList(),
                    onConfirmRemovePinned = {},
                    onConfirmShiftAutoToOthers = { released = true },
                    onOpenTransferEditor = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Release \"ZOMATO\"").assertIsDisplayed()
        assertFalse(released)
        composeRule.onNodeWithText("Release (keep cycle money)").performClick()
        assertTrue(released)
    }

    @Test
    fun realInMemoryRoomCardEditKeepsTransactionsVisibleOnOverviewAndActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ParkPayRepository(db, ZoneId.systemDefault())
        val today = LocalDate.now()
        val nowMs = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val initialBundle = runBlocking {
            val created = repo.createCard("HSBC live+", "Visa", "1364", 4, 19, 0xFF22262E, nowMs = nowMs)
            repo.createManualTransaction(created.id, TransactionKind.PURCHASE, 55_000L, "INR", "Coffee House", "", nowMs, nowMs = nowMs)
            repo.updateCard(created.copy(networkTag = "Mastercard", colorArgb = 0xFF19222B))
            repo.observeUiBundle { today }.first()
        }

        try {
            composeRule.setContent {
                val bundle by repo.observeUiBundle { today }.collectAsState(initial = initialBundle)
                val uiState = ParkPayUiState(
                    isReady = true,
                    settings = AppSettings(onboardingCompleted = true, guidedTourCompleted = true),
                    snapshot = bundle.snapshot,
                    cards = bundle.cards,
                    cardRules = bundle.rules,
                    accounts = bundle.accounts,
                    transactions = bundle.transactions,
                    transfers = bundle.transfers
                )
                ParkPayTheme {
                    OverviewScreen(
                        state = uiState,
                        onOpenAddPurchase = {},
                        onOpenSetAsideForCycle = {},
                        onMarkCyclePaid = {},
                        onEditTransfer = {},
                        onAssignTransaction = { _, _, _ -> },
                        onConfirmTransaction = {},
                        onIgnoreTransaction = {},
                        onEditTransaction = {},
                        onOpenActivityForCard = {},
                        onOpenCardsTab = {},
                        onLoadSampleData = {}
                    )
                }
            }

            // Card still shows ₹550 left (NOT wiped to Unassigned!)
            composeRule.onNodeWithText("HSBC live+").assertIsDisplayed()
            composeRule.onNodeWithText("${CurrencyCatalog.formatMinor(55_000L, "INR")} left").assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    fun activityHidesPaidCycleTransactionsAndExpandsPaidHistoryWithMarkUnpaidConfirmation() {
        val paidCycle = CardCycle(
            id = "cyc-paid-rbl",
            cardId = secondCard.id,
            cycleKey = "2026-11",
            startEpochDay = LocalDate.of(2026, 10, 15).toEpochDay(),
            billEpochDay = LocalDate.of(2026, 11, 14).toEpochDay(),
            dueEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(),
            paidAtMs = LocalDate.of(2026, 11, 25).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        val paidTx = pendingTx.copy(
            id = "tx-paid-rbl",
            cardId = secondCard.id,
            cycleId = paidCycle.id,
            amountMinor = 160_500L,
            merchant = "Blinkit Headphones",
            source = TransactionSource.MANUAL_FALLBACK,
            occurredAtMs = LocalDate.of(2026, 11, 7).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        val paidSummary = CycleSummary(
            card = secondCard,
            cycle = paidCycle,
            stage = CycleStage.PAID,
            daysUntilDue = 0L,
            transactionCount = 1,
            pendingReviewCount = 0,
            totalsByCurrency = listOf(
                CurrencyCycleTotals(
                    currencyCode = "INR",
                    confirmedPurchasesMinor = 160_500L,
                    confirmedRefundsMinor = 0L,
                    netSpendMinor = 160_500L,
                    setAsideMinor = 160_500L,
                    remainingToSetAsideMinor = 0L,
                    excessBufferMinor = 0L
                )
            )
        )
        val activeSummary = CycleSummary(
            card = card,
            cycle = cycle,
            stage = CycleStage.BILLED_DUE,
            daysUntilDue = 4L,
            transactionCount = 1,
            pendingReviewCount = 0,
            totalsByCurrency = listOf(
                CurrencyCycleTotals(
                    currencyCode = "INR",
                    confirmedPurchasesMinor = pendingTx.amountMinor,
                    confirmedRefundsMinor = 0L,
                    netSpendMinor = pendingTx.amountMinor,
                    setAsideMinor = 0L,
                    remainingToSetAsideMinor = pendingTx.amountMinor,
                    excessBufferMinor = 0L
                )
            )
        )
        val uiState = ParkPayUiState(
            isReady = true,
            settings = AppSettings(onboardingCompleted = true, guidedTourCompleted = true),
            snapshot = LedgerSnapshot(
                activeCurrencyTotals = listOf(
                    CurrencyOverviewTotals(
                        currencyCode = "INR",
                        totalSpendMinor = pendingTx.amountMinor,
                        totalSetAsideMinor = 0L,
                        totalRemainingToSetAsideMinor = pendingTx.amountMinor,
                        totalExcessBufferMinor = 0L
                    )
                ),
                billedDueCycles = listOf(activeSummary),
                currentCycles = emptyList(),
                paidCycles = listOf(paidSummary),
                unassignedTransactions = emptyList(),
                needsReviewTransactions = emptyList(),
                parkedByAccount = emptyList(),
                transactionCoverage = mapOf(
                    pendingTx.id to TransactionCoverage.PENDING,
                    paidTx.id to TransactionCoverage.COVERED
                ),
                transactionCoveredMinor = mapOf(
                    pendingTx.id to 0L,
                    paidTx.id to paidTx.amountMinor
                )
            ),
            cards = listOf(card, secondCard),
            cardRules = emptyList(),
            accounts = emptyList(),
            transactions = listOf(pendingTx, paidTx),
            transfers = emptyList()
        )

        var unmarkedCycleId: String? = null
        composeRule.setContent {
            ParkPayTheme {
                TransactionsScreen(
                    state = uiState,
                    selectedCardFilterId = null,
                    onClearCardFilter = {},
                    onAddManualClick = {},
                    onEditTransaction = {},
                    onReopenCycle = { unmarkedCycleId = it }
                )
            }
        }

        // Default "All" tab hides paid-cycle card/transactions, keeps active cycle visible
        composeRule.onNodeWithText("HSBC live+").assertIsDisplayed()
        composeRule.onAllNodesWithText("RBL Play").assertCountEquals(0)
        composeRule.onAllNodesWithText("Blinkit Headphones").assertCountEquals(0)

        // Switch to "Paid cycles" tab (inside horizontal LazyRow)
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performScrollToNode(hasText("Paid cycles"))
        composeRule.onNodeWithText("Paid cycles").performClick()
        composeRule.onNodeWithText("RBL Play").assertIsDisplayed()
        composeRule.onAllNodesWithText("Reopen").assertCountEquals(0)
        composeRule.onNodeWithText("Mark unpaid").assertIsDisplayed()

        // Settled transactions start collapsed, then expand on tap
        composeRule.onAllNodesWithText("Blinkit Headphones").assertCountEquals(0)
        composeRule.onNodeWithText("1 transaction").performClick()
        composeRule.onNodeWithText("Blinkit Headphones").assertIsDisplayed()

        // Tapping "Mark unpaid" shows confirmation dialog; Cancel does NOT trigger callback
        composeRule.onNodeWithText("Mark unpaid").performClick()
        composeRule.onNodeWithText("Mark RBL Play bill unpaid?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertNull(unmarkedCycleId)

        // Confirming inside the dialog triggers onReopenCycle with the paid cycle ID
        composeRule.onNodeWithText("Mark unpaid").performClick()
        composeRule.onNodeWithText("Mark RBL Play bill unpaid?").assertIsDisplayed()
        composeRule.onAllNodesWithText("Mark unpaid")[1].performClick()
        assertEquals(paidCycle.id, unmarkedCycleId)
    }
}
