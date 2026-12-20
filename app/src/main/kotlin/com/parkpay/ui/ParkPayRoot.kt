package com.parkpay.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionCoverage
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.ui.cards_settings.CardsSettingsScreen
import com.parkpay.ui.components.ObsidianLoadingScreen
import com.parkpay.ui.components.TransactionEditorSheet
import com.parkpay.ui.components.TransferEditorSheet
import com.parkpay.ui.components.UnsetAsideConfirmSheet
import com.parkpay.ui.onboarding.GuidedTourOverlay
import com.parkpay.ui.onboarding.GuidedTourStep
import com.parkpay.ui.onboarding.LocalTourTargetRegistrar
import com.parkpay.ui.onboarding.OnboardingScreen
import com.parkpay.ui.overview.OverviewScreen
import com.parkpay.ui.theme.ObsidianColors
import com.parkpay.ui.transactions.TransactionsScreen

private enum class ParkPayTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Rounded.AccountBalanceWallet),
    ACTIVITY("Activity", Icons.AutoMirrored.Rounded.ReceiptLong),
    CARDS("Cards", Icons.Rounded.CreditCard)
}

@Composable
fun ParkPayRoot(
    viewModel: MainViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backupCheckState by viewModel.backupCheckState.collectAsStateWithLifecycle()
    val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var introSweepFinished by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (!state.isReady || !introSweepFinished) {
        ObsidianLoadingScreen(
            onMinimumSweepCompleted = { introSweepFinished = true }
        )
        return
    }

    if (!state.settings.onboardingCompleted) {
        OnboardingScreen(
            backupCheckState = backupCheckState,
            onCheckLocalBackup = viewModel::checkForLocalBackup,
            onPickBackupFile = viewModel::inspectBackupFile,
            onConfirmRestoreBackup = viewModel::restoreBackup,
            onDismissRestoreBackup = viewModel::resetBackupCheck,
            onFinish = { currency, sms, notif, cardName, last4, stmtDay, dueDay, src, dst ->
                viewModel.completeOnboarding(
                    defaultCurrency = currency,
                    smsEnabled = sms,
                    notificationsEnabled = notif,
                    starterCardNickname = cardName,
                    starterCardLast4 = last4,
                    starterStatementDay = stmtDay,
                    starterDueDay = dueDay,
                    starterSourceName = src,
                    starterSetAsideName = dst
                )
            }
        )
        return
    }

    var currentTab by rememberSaveable { mutableStateOf(ParkPayTab.OVERVIEW) }
    var activityCardFilterId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddTransaction by remember { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf<CardTransaction?>(null) }
    var transferSheetCycleId by remember { mutableStateOf<String?>(null) }
    var transferTargetTransaction by remember { mutableStateOf<CardTransaction?>(null) }
    var editingTransfer by remember { mutableStateOf<SetAsideTransfer?>(null) }
    var showTransferSheet by remember { mutableStateOf(false) }
    var unsetAsideTargetTx by remember { mutableStateOf<CardTransaction?>(null) }

    var activeTourStep by rememberSaveable { mutableStateOf<GuidedTourStep?>(null) }
    var autoTourTriggered by rememberSaveable { mutableStateOf(false) }
    val tourTargets = remember { mutableStateMapOf<String, Rect>() }

    LaunchedEffect(state.settings.onboardingCompleted, state.settings.guidedTourCompleted) {
        if (state.settings.onboardingCompleted &&
            !state.settings.guidedTourCompleted &&
            !autoTourTriggered
        ) {
            autoTourTriggered = true
            currentTab = ParkPayTab.OVERVIEW
            activeTourStep = GuidedTourStep.STEP_1_SET_ASIDE
        }
    }

    LaunchedEffect(activeTourStep) {
        when (activeTourStep) {
            GuidedTourStep.STEP_1_SET_ASIDE,
            GuidedTourStep.STEP_2_PENDING_AND_PAID,
            GuidedTourStep.STEP_3_ATTENTION_AND_REFUNDS -> currentTab = ParkPayTab.OVERVIEW
            GuidedTourStep.STEP_4_ACTIVITY_FIFO -> {
                activityCardFilterId = null
                currentTab = ParkPayTab.ACTIVITY
            }
            GuidedTourStep.STEP_5_CARDS_PRIVACY -> currentTab = ParkPayTab.CARDS
            null -> Unit
        }
    }

    CompositionLocalProvider(
        LocalTourTargetRegistrar provides if (activeTourStep != null) {
            { id, rect ->
                val snapped = Rect(
                    left = kotlin.math.round(rect.left),
                    top = kotlin.math.round(rect.top),
                    right = kotlin.math.round(rect.right),
                    bottom = kotlin.math.round(rect.bottom)
                )
                if (tourTargets[id] != snapped) {
                    tourTargets[id] = snapped
                }
            }
        } else {
            null
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = ObsidianColors.Background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    ObsidianBottomBar(
                        currentTab = currentTab,
                        onSelectTab = { tab ->
                            if (tab == ParkPayTab.ACTIVITY && currentTab != ParkPayTab.ACTIVITY) {
                                activityCardFilterId = null
                            }
                            currentTab = tab
                        }
                    )
                }
            ) { innerPadding ->
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        if (activeTourStep != null) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(150))
                        }
                    },
                    label = "tabTransition",
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianColors.Background)
                        .padding(innerPadding)
                ) { tab ->
                    when (tab) {
                        ParkPayTab.OVERVIEW -> OverviewScreen(
                            state = state,
                            activeTourStep = activeTourStep,
                            onOpenAddPurchase = { showAddTransaction = true },
                            onOpenSetAsideForCycle = { cycleId ->
                                editingTransfer = null
                                transferTargetTransaction = null
                                transferSheetCycleId = cycleId
                                showTransferSheet = true
                            },
                            onMarkCyclePaid = { cycleId -> viewModel.setCyclePaid(cycleId, true) },
                            onEditTransfer = { transfer ->
                                editingTransfer = transfer
                                transferTargetTransaction = null
                                transferSheetCycleId = transfer.allocations.firstOrNull()?.cardCycleId
                                showTransferSheet = true
                            },
                            onAssignTransaction = { txId, cardId, rememberLast4 ->
                                viewModel.assignAndConfirmTransaction(txId, cardId, rememberLast4)
                            },
                            onConfirmTransaction = viewModel::confirmTransaction,
                            onIgnoreTransaction = viewModel::ignoreTransaction,
                            onEditTransaction = { editingTransaction = it },
                            onOpenActivityForCard = { cardId ->
                                activityCardFilterId = cardId
                                currentTab = ParkPayTab.ACTIVITY
                            },
                            onOpenCardsTab = { currentTab = ParkPayTab.CARDS },
                            onLoadSampleData = viewModel::loadDebugSampleData
                        )

                        ParkPayTab.ACTIVITY -> TransactionsScreen(
                            state = state,
                            selectedCardFilterId = activityCardFilterId,
                            activeTourStep = activeTourStep,
                            onClearCardFilter = { activityCardFilterId = null },
                            onAddManualClick = { showAddTransaction = true },
                            onEditTransaction = { editingTransaction = it },
                            onSetAsideTransaction = { tx ->
                                editingTransfer = null
                                transferTargetTransaction = tx
                                transferSheetCycleId = tx.cycleId
                                showTransferSheet = true
                            },
                            onUnsetAsideTransaction = { tx ->
                                unsetAsideTargetTx = tx
                            },
                            onReopenCycle = { cycleId -> viewModel.setCyclePaid(cycleId, false) }
                        )

                        ParkPayTab.CARDS -> CardsSettingsScreen(
                            state = state,
                            activeTourStep = activeTourStep,
                            backupCheckState = backupCheckState,
                            isExportingBackup = isExportingBackup,
                            onOpenAddPurchase = { showAddTransaction = true },
                            onCreateCard = viewModel::createCard,
                            onUpdateCard = viewModel::updateCard,
                            onArchiveCard = viewModel::setCardArchived,
                            onCreateAccount = viewModel::createAccount,
                            onUpdateAccount = viewModel::updateAccount,
                            onArchiveAccount = viewModel::setAccountArchived,
                            onSaveCardRule = viewModel::saveCardRule,
                            onDeleteCardRule = viewModel::deleteCardRule,
                            onSetSmsEnabled = viewModel::setSmsCaptureEnabled,
                            onSetNotificationsEnabled = viewModel::setNotificationsEnabled,
                            onExportLocalBackup = viewModel::exportLocalBackup,
                            onCheckLocalBackup = viewModel::checkForLocalBackup,
                            onInspectBackupFile = viewModel::inspectBackupFile,
                            onConfirmRestoreBackup = viewModel::restoreBackup,
                            onResetBackupCheck = viewModel::resetBackupCheck,
                            onReplayTour = {
                                currentTab = ParkPayTab.OVERVIEW
                                activeTourStep = GuidedTourStep.STEP_1_SET_ASIDE
                            },
                            onTestSmsInMemory = viewModel::testSmsFormatInMemory,
                            onLoadSampleData = viewModel::loadDebugSampleData,
                            onClearSampleData = viewModel::clearDebugData
                        )
                    }
                }
            }

            activeTourStep?.let { step ->
                GuidedTourOverlay(
                    step = step,
                    targets = tourTargets,
                    onBack = {
                        val prev = GuidedTourStep.entries.getOrNull(step.ordinal - 1)
                        if (prev != null) activeTourStep = prev
                    },
                    onNext = {
                        val next = GuidedTourStep.entries.getOrNull(step.ordinal + 1)
                        if (next != null) {
                            activeTourStep = next
                        } else {
                            activeTourStep = null
                            currentTab = ParkPayTab.OVERVIEW
                            viewModel.setGuidedTourCompleted(true)
                        }
                    },
                    onSkip = {
                        activeTourStep = null
                        viewModel.setGuidedTourCompleted(true)
                    }
                )
            }
        }
    }

    if (showAddTransaction || editingTransaction != null) {
        val editing = editingTransaction
        val editingCoverage = editing?.let { state.snapshot.transactionCoverage[it.id] }
        val editingCoveredMinor = editing?.let { state.snapshot.transactionCoveredMinor[it.id] ?: 0L } ?: 0L
        val showSingleSetAsideOption = editing != null &&
            editing.kind == TransactionKind.PURCHASE &&
            editing.status == TransactionStatus.CONFIRMED &&
            editing.cycleId != null &&
            (editingCoverage == TransactionCoverage.PENDING ||
                editingCoverage == TransactionCoverage.PARTIAL ||
                editingCoveredMinor < editing.amountMinor)
        val showSingleUnsetOption = editing != null &&
            editing.kind == TransactionKind.PURCHASE &&
            editing.status == TransactionStatus.CONFIRMED &&
            editing.cycleId != null &&
            (editingCoveredMinor > 0L ||
                editingCoverage == TransactionCoverage.COVERED ||
                editingCoverage == TransactionCoverage.PARTIAL)
        val knownCycles = remember(state.snapshot) {
            (state.snapshot.billedDueCycles + state.snapshot.currentCycles + state.snapshot.paidCycles)
                .map { it.cycle }
                .distinctBy { it.id }
        }
        TransactionEditorSheet(
            existing = editing,
            defaultCurrencyCode = state.settings.defaultCurrencyCode,
            activeCards = state.activeCards,
            allCycles = knownCycles,
            coveredMinor = editingCoveredMinor,
            coverage = editingCoverage,
            onDismiss = {
                showAddTransaction = false
                editingTransaction = null
            },
            onSave = viewModel::saveTransaction,
            onSetAsidePurchase = if (showSingleSetAsideOption) {
                { tx ->
                    editingTransfer = null
                    transferTargetTransaction = tx
                    transferSheetCycleId = tx.cycleId
                    showTransferSheet = true
                }
            } else {
                null
            },
            onUnsetAsidePurchase = if (showSingleUnsetOption) {
                { tx -> unsetAsideTargetTx = tx }
            } else {
                null
            },
            onDelete = viewModel::deleteTransaction
        )
    }

    if (showTransferSheet || editingTransfer != null) {
        val activeTransfer = editingTransfer
        val preselectedRemaining = if (activeTransfer == null) {
            transferTargetTransaction?.let { target ->
                val covered = state.snapshot.transactionCoveredMinor[target.id] ?: 0L
                (target.amountMinor - covered).takeIf { it > 0L }
            }
        } else {
            null
        }
        TransferEditorSheet(
            defaultCurrencyCode = state.settings.defaultCurrencyCode,
            sourceAccounts = state.activeSourceAccounts,
            setAsideAccounts = state.activeSetAsideAccounts,
            unpaidCycles = state.allUnpaidCycles,
            preselectedCycleId = transferSheetCycleId,
            preselectedTransaction = transferTargetTransaction,
            preselectedRemainingMinor = preselectedRemaining,
            existingTransfer = activeTransfer,
            allTransactions = state.transactions,
            onDismiss = {
                showTransferSheet = false
                editingTransfer = null
                transferTargetTransaction = null
            },
            onCreateMissingAccount = { currentTab = ParkPayTab.CARDS },
            onSaveTransfer = viewModel::recordSetAsideTransfer,
            onUpdateTransfer = viewModel::updateSetAsideTransfer,
            onDeleteTransfer = viewModel::deleteTransfer
        )
    }

    unsetAsideTargetTx?.let { targetTx ->
        val cycleId = targetTx.cycleId
        val coveredMinor = state.snapshot.transactionCoveredMinor[targetTx.id] ?: 0L
        val cycleTransfers = remember(state.transfers, cycleId) {
            if (cycleId == null) {
                emptyList()
            } else {
                state.transfers.filter { tr -> tr.allocations.any { it.cardCycleId == cycleId } }
            }
        }
        val pinnedTransfers = remember(cycleTransfers, targetTx.id, cycleId) {
            if (cycleId == null) {
                emptyList()
            } else {
                cycleTransfers.filter { tr ->
                    tr.allocations.any { it.cardCycleId == cycleId && it.targetTransactionId == targetTx.id }
                }
            }
        }
        val pinnedMinorForTx = pinnedTransfers.sumOf { tr ->
            tr.allocations
                .filter { it.cardCycleId == cycleId && it.targetTransactionId == targetTx.id }
                .sumOf { it.allocatedAmountMinor }
        }
        val hasAutoPoolCoverage = (coveredMinor - pinnedMinorForTx) > 0L
        val canShiftAutoToOthers = remember(state.transactions, state.snapshot.transactionCoveredMinor, cycleId, targetTx.id) {
            cycleId != null && state.transactions.any { other ->
                other.id != targetTx.id &&
                    other.cycleId == cycleId &&
                    other.kind == TransactionKind.PURCHASE &&
                    other.status == TransactionStatus.CONFIRMED &&
                    !other.skipAutoCover &&
                    (state.snapshot.transactionCoveredMinor[other.id] ?: 0L) < other.amountMinor
            }
        }
        UnsetAsideConfirmSheet(
            transaction = targetTx,
            coveredMinor = coveredMinor,
            pinnedTransfers = pinnedTransfers,
            hasAutoPoolCoverage = hasAutoPoolCoverage,
            canShiftAutoToOthers = canShiftAutoToOthers,
            cycleTransfers = cycleTransfers,
            onConfirmRemovePinned = { viewModel.unSetAsideTransaction(targetTx.id, false) },
            onConfirmShiftAutoToOthers = { viewModel.unSetAsideTransaction(targetTx.id, true) },
            onOpenTransferEditor = { tr ->
                editingTransfer = tr
                transferTargetTransaction = null
                transferSheetCycleId = tr.allocations.firstOrNull()?.cardCycleId ?: targetTx.cycleId
                showTransferSheet = true
            },
            onDismiss = { unsetAsideTargetTx = null }
        )
    }
}

@Composable
private fun ObsidianBottomBar(
    currentTab: ParkPayTab,
    onSelectTab: (ParkPayTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianColors.SurfaceLow)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ParkPayTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val tint = if (selected) ObsidianColors.Platinum else ObsidianColors.Muted
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(tab) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = tint
                    )
                }
            }
        }
    }
}
