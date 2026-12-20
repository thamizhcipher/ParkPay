package com.parkpay.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.parkpay.BuildConfig
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.CycleSummary
import com.parkpay.core.model.LedgerSnapshot
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.core.parser.RawSmsInput
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.backup.BackupDetectionResult
import com.parkpay.data.backup.DetectedLocalBackup
import com.parkpay.data.backup.LocalBackupManager
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.preferences.AppSettings
import com.parkpay.data.repository.ParkPayRepository
import com.parkpay.debug.DebugSampleDataSeeder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface LocalBackupCheckState {
    data object Idle : LocalBackupCheckState
    data object Checking : LocalBackupCheckState
    data class Found(val backup: DetectedLocalBackup) : LocalBackupCheckState
    data class NotFound(val reason: String) : LocalBackupCheckState
    data object Restoring : LocalBackupCheckState
    data class Error(val message: String) : LocalBackupCheckState
}

data class ParkPayUiState(
    val isReady: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val snapshot: LedgerSnapshot = LedgerSnapshot(
        activeCurrencyTotals = emptyList(),
        billedDueCycles = emptyList(),
        currentCycles = emptyList(),
        paidCycles = emptyList(),
        unassignedTransactions = emptyList(),
        needsReviewTransactions = emptyList(),
        parkedByAccount = emptyList()
    ),
    val cards: List<Card> = emptyList(),
    val cardRules: List<CardRule> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val transactions: List<CardTransaction> = emptyList(),
    val transfers: List<SetAsideTransfer> = emptyList()
) {
    val activeCards: List<Card> get() = cards.filter { !it.archived }
    val activeSourceAccounts: List<Account> get() = accounts.filter { !it.archived && it.kind == AccountKind.SOURCE }
    val activeSetAsideAccounts: List<Account> get() = accounts.filter { !it.archived && it.kind == AccountKind.SET_ASIDE }
    val allUnpaidCycles: List<CycleSummary> get() = snapshot.billedDueCycles + snapshot.currentCycles
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: ParkPayRepository,
    private val preferencesRepository: AppPreferencesRepository,
    private val localBackupManager: LocalBackupManager,
    private val smsParser: SmsPurchaseParser,
    private val debugSampleDataSeeder: DebugSampleDataSeeder
) : ViewModel() {

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _backupCheckState = MutableStateFlow<LocalBackupCheckState>(LocalBackupCheckState.Idle)
    val backupCheckState: StateFlow<LocalBackupCheckState> = _backupCheckState.asStateFlow()

    private val _isExportingBackup = MutableStateFlow(false)
    val isExportingBackup: StateFlow<Boolean> = _isExportingBackup.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ParkPayUiState> = preferencesRepository.settingsFlow
        .flatMapLatest { settings ->
            if (!settings.onboardingCompleted) {
                flowOf(
                    ParkPayUiState(
                        isReady = true,
                        settings = settings
                    )
                )
            } else {
                repository.observeUiBundle()
                    .flowOn(Dispatchers.Default)
                    .map { bundle ->
                        ParkPayUiState(
                            isReady = true,
                            settings = settings,
                            snapshot = bundle.snapshot,
                            cards = bundle.cards,
                            cardRules = bundle.rules,
                            accounts = bundle.accounts,
                            transactions = bundle.transactions,
                            transfers = bundle.transfers
                        )
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ParkPayUiState()
        )

    fun refreshCycles() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.ensureCurrentCyclesForActiveCards()
        }
    }

    fun completeOnboarding(
        defaultCurrency: String,
        smsEnabled: Boolean,
        notificationsEnabled: Boolean,
        starterCardNickname: String?,
        starterCardLast4: String?,
        starterStatementDay: Int,
        starterDueDay: Int,
        starterSourceName: String?,
        starterSetAsideName: String?
    ) {
        viewModelScope.launch {
            if (!starterCardNickname.isNullOrBlank()) {
                repository.createCard(
                    nickname = starterCardNickname,
                    networkTag = null,
                    last4Hint = starterCardLast4,
                    statementDay = starterStatementDay,
                    dueDay = starterDueDay,
                    colorArgb = 0xFF3B4CCA
                )
            }
            if (!starterSourceName.isNullOrBlank()) {
                repository.createAccount(starterSourceName, AccountKind.SOURCE, defaultCurrency)
            }
            if (!starterSetAsideName.isNullOrBlank()) {
                repository.createAccount(starterSetAsideName, AccountKind.SET_ASIDE, defaultCurrency)
            }
            preferencesRepository.completeOnboarding(
                defaultCurrencyCode = defaultCurrency,
                smsCaptureEnabled = smsEnabled,
                notificationsEnabled = notificationsEnabled
            )
        }
    }

    fun setDefaultCurrency(currencyCode: String) {
        viewModelScope.launch { preferencesRepository.setDefaultCurrency(currencyCode) }
    }

    fun setSmsCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setSmsCaptureEnabled(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setNotificationsEnabled(enabled) }
    }

    fun setGuidedTourCompleted(completed: Boolean) {
        viewModelScope.launch { preferencesRepository.setGuidedTourCompleted(completed) }
    }

    fun createCard(
        nickname: String,
        networkTag: String?,
        last4Hint: String?,
        statementDay: Int,
        dueDay: Int,
        colorArgb: Long,
        optionalSenderToken: String?
    ) {
        viewModelScope.launch {
            repository.createCard(
                nickname = nickname,
                networkTag = networkTag,
                last4Hint = last4Hint,
                statementDay = statementDay,
                dueDay = dueDay,
                colorArgb = colorArgb,
                optionalSenderToken = optionalSenderToken
            )
            _messages.tryEmit("Saved card \"$nickname\"")
        }
    }

    fun updateCard(card: Card) {
        viewModelScope.launch {
            repository.updateCard(card)
            _messages.tryEmit("Updated \"${card.nickname}\"")
        }
    }

    fun setCardArchived(cardId: String, archived: Boolean) {
        viewModelScope.launch { repository.setCardArchived(cardId, archived) }
    }

    fun saveCardRule(cardId: String, last4Hint: String?, senderToken: String?) {
        viewModelScope.launch {
            repository.saveCardRule(
                CardRule(
                    id = UUID.randomUUID().toString(),
                    cardId = cardId,
                    last4Hint = last4Hint,
                    senderToken = senderToken,
                    enabled = true
                )
            )
            _messages.tryEmit("Rule saved")
        }
    }

    fun deleteCardRule(ruleId: String) {
        viewModelScope.launch { repository.deleteCardRule(ruleId) }
    }

    fun createAccount(nickname: String, kind: AccountKind, currency: String) {
        viewModelScope.launch {
            repository.createAccount(nickname, kind, currency)
            _messages.tryEmit("Added account \"$nickname\"")
        }
    }

    fun updateAccount(account: Account) {
        viewModelScope.launch { repository.updateAccount(account) }
    }

    fun setAccountArchived(accountId: String, archived: Boolean) {
        viewModelScope.launch { repository.setAccountArchived(accountId, archived) }
    }

    fun saveTransaction(
        existingId: String?,
        cardId: String?,
        kind: TransactionKind,
        amountMinor: Long,
        currencyCode: String,
        merchant: String,
        note: String,
        status: TransactionStatus,
        occurredAtMs: Long,
        explicitCycleKey: String? = null
    ) {
        viewModelScope.launch {
            if (existingId == null) {
                repository.createManualTransaction(
                    cardId = cardId,
                    kind = kind,
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    merchant = merchant,
                    note = note,
                    occurredAtMs = occurredAtMs,
                    explicitCycleKey = explicitCycleKey
                )
                _messages.tryEmit("Transaction added")
            } else {
                repository.updateTransaction(
                    txId = existingId,
                    cardId = cardId,
                    kind = kind,
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    merchant = merchant,
                    note = note,
                    status = status,
                    occurredAtMs = occurredAtMs,
                    explicitCycleKey = explicitCycleKey
                )
                _messages.tryEmit("Transaction updated")
            }
        }
    }

    fun assignAndConfirmTransaction(txId: String, cardId: String, rememberLast4: Boolean) {
        viewModelScope.launch {
            repository.assignAndConfirmTransaction(txId, cardId, rememberLast4)
            _messages.tryEmit("Assigned to card")
        }
    }

    fun confirmTransaction(txId: String) {
        viewModelScope.launch {
            repository.updateTransactionStatus(txId, TransactionStatus.CONFIRMED)
            _messages.tryEmit("Confirmed")
        }
    }

    fun ignoreTransaction(txId: String) {
        viewModelScope.launch {
            repository.updateTransactionStatus(txId, TransactionStatus.IGNORED)
            _messages.tryEmit("Ignored")
        }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            repository.deleteTransaction(txId)
            _messages.tryEmit("Entry deleted")
        }
    }

    fun setCyclePaid(cycleId: String, paid: Boolean) {
        viewModelScope.launch {
            repository.setCyclePaid(cycleId, paid)
            _messages.tryEmit(
                if (paid) "Cycle marked paid · moved to Activity" else "Moved back to Overview"
            )
        }
    }

    fun recordSetAsideTransfer(
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String? = null
    ) {
        viewModelScope.launch {
            repository.recordSetAsideTransfer(
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                currencyCode = currencyCode,
                note = note,
                transferredAtMs = transferredAtMs,
                cycleAllocations = cycleAllocations,
                targetTransactionId = targetTransactionId
            )
            _messages.tryEmit("Set-aside transfer recorded")
        }
    }

    fun updateSetAsideTransfer(
        transferId: String,
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String? = null
    ) {
        viewModelScope.launch {
            repository.updateSetAsideTransfer(
                transferId = transferId,
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                currencyCode = currencyCode,
                note = note,
                transferredAtMs = transferredAtMs,
                cycleAllocations = cycleAllocations,
                targetTransactionId = targetTransactionId
            )
            _messages.tryEmit("Set-aside transfer updated")
        }
    }

    fun deleteTransfer(transferId: String) {
        viewModelScope.launch {
            repository.deleteTransfer(transferId)
            _messages.tryEmit("Transfer removed")
        }
    }

    fun unSetAsideTransaction(txId: String, shiftAutoPoolToOthers: Boolean) {
        viewModelScope.launch {
            repository.unSetAsideTransaction(txId, shiftAutoPoolToOthers)
            _messages.tryEmit("Allocation released")
        }
    }

    fun updateTransferAllocationTarget(
        transferId: String,
        cycleId: String,
        targetTransactionId: String?
    ) {
        viewModelScope.launch {
            repository.updateTransferAllocationTarget(transferId, cycleId, targetTransactionId)
            _messages.tryEmit(
                if (targetTransactionId != null) {
                    "Pinned transfer to selected purchase"
                } else {
                    "Applied to oldest unpaid purchases first"
                }
            )
        }
    }

    fun checkForLocalBackup() {
        viewModelScope.launch {
            _backupCheckState.value = LocalBackupCheckState.Checking
            runCatching { localBackupManager.detectExistingLocalBackup() }
                .onSuccess { result ->
                    _backupCheckState.value = when (result) {
                        is BackupDetectionResult.Found -> LocalBackupCheckState.Found(result.backup)
                        is BackupDetectionResult.NotFound -> LocalBackupCheckState.NotFound(result.reason)
                    }
                }
                .onFailure { error ->
                    _backupCheckState.value = LocalBackupCheckState.Error(
                        error.message ?: "Could not check local backup data."
                    )
                }
        }
    }

    fun inspectBackupFile(uri: Uri) {
        viewModelScope.launch {
            _backupCheckState.value = LocalBackupCheckState.Checking
            runCatching { localBackupManager.inspectBackupUri(uri) }
                .onSuccess { detected ->
                    _backupCheckState.value = LocalBackupCheckState.Found(detected)
                }
                .onFailure { error ->
                    _backupCheckState.value = LocalBackupCheckState.Error(
                        error.message ?: "Selected file is not a valid ParkPay backup."
                    )
                }
        }
    }

    fun restoreBackup(backup: DetectedLocalBackup) {
        viewModelScope.launch {
            _backupCheckState.value = LocalBackupCheckState.Restoring
            runCatching { localBackupManager.restoreBackup(backup) }
                .onSuccess {
                    _backupCheckState.value = LocalBackupCheckState.Idle
                    _messages.tryEmit(
                        "Restored ${backup.cardCount} cards & ${backup.transactionCount} entries"
                    )
                }
                .onFailure { error ->
                    _backupCheckState.value = LocalBackupCheckState.Error(
                        error.message ?: "Could not restore backup data."
                    )
                }
        }
    }

    fun resetBackupCheck() {
        _backupCheckState.value = LocalBackupCheckState.Idle
    }

    fun exportLocalBackup(customUri: Uri? = null) {
        if (_isExportingBackup.value) return
        viewModelScope.launch {
            _isExportingBackup.value = true
            runCatching { localBackupManager.exportLocalBackup(customUri) }
                .onSuccess { result ->
                    val summary = "${result.cardCount} cards · ${result.transactionCount} entries"
                    val destinationMessage = when {
                        result.customUriSaved -> "Backup file saved ($summary)"
                        result.savedToDownloads -> "Saved to Downloads/ParkPay ($summary)"
                        else -> "Local backup saved on device ($summary)"
                    }
                    _messages.tryEmit(destinationMessage)
                }
                .onFailure { error ->
                    _messages.tryEmit(error.message ?: "Local backup failed")
                }
            _isExportingBackup.value = false
        }
    }

    /**
     * Runs [SmsPurchaseParser] strictly in memory without saving the test message anywhere.
     */
    fun testSmsFormatInMemory(senderHeader: String, sampleMessage: String): ParsedSmsResult {
        val state = uiState.value
        return smsParser.parse(
            input = RawSmsInput(
                senderAddress = senderHeader,
                body = sampleMessage,
                receivedAtMs = System.currentTimeMillis()
            ),
            defaultCurrencyCode = state.settings.defaultCurrencyCode,
            cards = state.cards,
            rules = state.cardRules,
            installSalt = "sandbox-ephemeral"
        )
    }

    /** TEMPORARY DEBUG STUB HOOK — REMOVE BEFORE MVP RELEASE */
    fun loadDebugSampleData() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            debugSampleDataSeeder.resetAndSeedSampleData()
            _messages.tryEmit("Loaded sample cards, cycles & SMS alerts")
        }
    }

    /** TEMPORARY DEBUG STUB HOOK — REMOVE BEFORE MVP RELEASE */
    fun clearDebugData() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            debugSampleDataSeeder.clearAllData()
            _messages.tryEmit("Cleared all ledger data")
        }
    }
}
