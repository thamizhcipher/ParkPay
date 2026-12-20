package com.parkpay.data.repository

import androidx.room.withTransaction
import com.parkpay.core.cycles.CycleCalculator
import com.parkpay.core.cycles.CycleResolver
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.LedgerSnapshot
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.parser.ParsedSmsResult
import com.parkpay.data.local.CardCycleEntity
import com.parkpay.data.local.CardRuleEntity
import com.parkpay.data.local.CardTransactionEntity
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.local.SetAsideTransferEntity
import com.parkpay.data.local.TransferCycleAllocationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for ParkPay's local ledger, reactive UI state,
 * cycle resolution, and atomic SMS / manual transaction writes.
 */
data class LedgerBackupSnapshot(
    val cards: List<Card>,
    val cardRules: List<CardRule>,
    val cardCycles: List<CardCycle>,
    val accounts: List<Account>,
    val transactions: List<com.parkpay.core.model.CardTransaction>,
    val transfers: List<com.parkpay.core.model.SetAsideTransfer>
)

@Singleton
class ParkPayRepository @Inject constructor(
    private val database: ParkPayDatabase,
    private val zoneId: ZoneId
) {
    private val cardDao = database.cardDao()
    private val cardRuleDao = database.cardRuleDao()
    private val cardCycleDao = database.cardCycleDao()
    private val accountDao = database.accountDao()
    private val transactionDao = database.transactionDao()
    private val transferDao = database.transferDao()

    val cardsFlow: Flow<List<Card>> = cardDao.observeAll().map { list -> list.map { it.toDomain() } }
    val cardRulesFlow: Flow<List<CardRule>> = cardRuleDao.observeAll().map { list -> list.map { it.toDomain() } }
    val cyclesFlow: Flow<List<CardCycle>> = cardCycleDao.observeAll().map { list -> list.map { it.toDomain() } }
    val accountsFlow: Flow<List<Account>> = accountDao.observeAll().map { list -> list.map { it.toDomain() } }
    val transactionsFlow: Flow<List<CardTransaction>> =
        transactionDao.observeAll().map { list -> list.map { it.toDomain() } }
    val transfersFlow: Flow<List<SetAsideTransfer>> =
        transferDao.observeAllWithAllocations().map { list -> list.map { it.toDomain() } }

    fun observeSnapshot(todayProvider: () -> LocalDate = { LocalDate.now(zoneId) }): Flow<LedgerSnapshot> {
        return combine(
            cardsFlow,
            cyclesFlow,
            accountsFlow,
            transactionsFlow,
            transfersFlow
        ) { cards, cycles, accounts, transactions, transfers ->
            CycleCalculator.computeSnapshot(
                cards = cards,
                cycles = cycles,
                accounts = accounts,
                transactions = transactions,
                transfers = transfers,
                todayEpochDay = todayProvider().toEpochDay()
            )
        }
    }

    data class UiLedgerBundle(
        val snapshot: LedgerSnapshot,
        val cards: List<Card>,
        val rules: List<CardRule>,
        val accounts: List<Account>,
        val transactions: List<CardTransaction>,
        val transfers: List<SetAsideTransfer>
    )

    private data class EntityHeaderBundle(
        val cards: List<Card>,
        val rules: List<CardRule>,
        val cycles: List<CardCycle>,
        val accounts: List<Account>
    )

    /** Single shared subscription across all 6 ledger tables without duplicate DAO observers. */
    fun observeUiBundle(todayProvider: () -> LocalDate = { LocalDate.now(zoneId) }): Flow<UiLedgerBundle> {
        val headerFlow = combine(
            cardsFlow,
            cardRulesFlow,
            cyclesFlow,
            accountsFlow
        ) { cards, rules, cycles, accounts ->
            EntityHeaderBundle(cards, rules, cycles, accounts)
        }
        return combine(
            headerFlow,
            transactionsFlow,
            transfersFlow
        ) { header, transactions, transfers ->
            val snapshot = CycleCalculator.computeSnapshot(
                cards = header.cards,
                cycles = header.cycles,
                accounts = header.accounts,
                transactions = transactions,
                transfers = transfers,
                todayEpochDay = todayProvider().toEpochDay()
            )
            UiLedgerBundle(
                snapshot = snapshot,
                cards = header.cards,
                rules = header.rules,
                accounts = header.accounts,
                transactions = transactions,
                transfers = transfers
            )
        }
    }

    suspend fun getActiveCardsAndRules(): Pair<List<Card>, List<CardRule>> {
        val cards = cardDao.getAll().map { it.toDomain() }
        val rules = cardRuleDao.getAll().map { it.toDomain() }
        return cards to rules
    }

    /** Ensures every non-archived card has an open cycle record for today's date. */
    suspend fun ensureCurrentCyclesForActiveCards(nowMs: Long = System.currentTimeMillis()) {
        val activeCards = cardDao.getAll().filter { !it.archived }.map { it.toDomain() }
        for (card in activeCards) {
            getOrCreateCycleFor(card, nowMs)
        }
    }

    suspend fun createCard(
        nickname: String,
        networkTag: String?,
        last4Hint: String?,
        statementDay: Int,
        dueDay: Int,
        colorArgb: Long,
        optionalSenderToken: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Card {
        val card = Card(
            id = UUID.randomUUID().toString(),
            nickname = nickname,
            networkTag = networkTag,
            last4Hint = last4Hint,
            statementDay = statementDay,
            dueDay = dueDay,
            colorArgb = colorArgb,
            archived = false,
            createdAtMs = nowMs
        )
        database.withTransaction {
            cardDao.upsert(card.toEntity())
            if (last4Hint != null || !optionalSenderToken.isNullOrBlank()) {
                cardRuleDao.upsert(
                    CardRuleEntity(
                        id = UUID.randomUUID().toString(),
                        cardId = card.id,
                        last4Hint = last4Hint,
                        senderToken = optionalSenderToken,
                        enabled = true
                    )
                )
            }
            getOrCreateCycleFor(card, nowMs)
        }
        return card
    }

    suspend fun updateCard(card: Card) {
        database.withTransaction {
            cardDao.update(card.toEntity())
            getOrCreateCycleFor(card, System.currentTimeMillis())
        }
    }

    suspend fun setCardArchived(cardId: String, archived: Boolean) {
        cardDao.setArchived(cardId, archived)
    }

    suspend fun saveCardRule(rule: CardRule) {
        cardRuleDao.upsert(rule.toEntity())
    }

    suspend fun deleteCardRule(ruleId: String) {
        cardRuleDao.deleteById(ruleId)
    }

    suspend fun createAccount(
        nickname: String,
        kind: AccountKind,
        defaultCurrency: String,
        nowMs: Long = System.currentTimeMillis()
    ): Account {
        val account = Account(
            id = UUID.randomUUID().toString(),
            nickname = nickname,
            kind = kind,
            defaultCurrency = defaultCurrency,
            archived = false,
            createdAtMs = nowMs
        )
        accountDao.upsert(account.toEntity())
        return account
    }

    suspend fun updateAccount(account: Account) {
        accountDao.update(account.toEntity())
    }

    suspend fun setAccountArchived(accountId: String, archived: Boolean) {
        accountDao.setArchived(accountId, archived)
    }

    /**
     * Persists a structured parsed SMS transaction (never containing raw SMS text).
     * Returns true when inserted, or false if dropped by dedupHash uniqueness.
     */
    suspend fun recordParsedSmsIfNew(
        detected: ParsedSmsResult.Detected,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        return database.withTransaction {
            val matchedCard = detected.matchedCardId?.let { cardDao.getById(it)?.toDomain() }
            val cycleId = matchedCard?.let { getOrCreateCycleFor(it, detected.occurredAtMs).id }

            val entity = CardTransactionEntity(
                id = UUID.randomUUID().toString(),
                cardId = matchedCard?.id,
                cycleId = cycleId,
                kind = detected.kind,
                amountMinor = detected.amountMinor,
                currencyCode = detected.currencyCode,
                merchant = detected.merchant,
                source = TransactionSource.SMS_AUTO,
                status = detected.recommendedStatus,
                capturedLast4Hint = detected.capturedLast4Hint,
                dedupHash = detected.dedupHash,
                note = "",
                occurredAtMs = detected.occurredAtMs,
                createdAtMs = nowMs
            )
            transactionDao.insertIfNew(entity) != -1L
        }
    }

    suspend fun createManualTransaction(
        cardId: String?,
        kind: TransactionKind,
        amountMinor: Long,
        currencyCode: String,
        merchant: String,
        note: String,
        occurredAtMs: Long,
        explicitCycleKey: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        database.withTransaction {
            val card = cardId?.let { cardDao.getById(it)?.toDomain() }
            val cycleId = card?.let {
                getOrCreateCycleByKeyOrOccurredAt(it, explicitCycleKey, occurredAtMs).id
            }
            transactionDao.insertIfNew(
                CardTransactionEntity(
                    id = UUID.randomUUID().toString(),
                    cardId = card?.id,
                    cycleId = cycleId,
                    kind = kind,
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    merchant = merchant,
                    source = TransactionSource.MANUAL_FALLBACK,
                    status = TransactionStatus.CONFIRMED,
                    capturedLast4Hint = card?.last4Hint,
                    dedupHash = null,
                    note = note,
                    occurredAtMs = occurredAtMs,
                    createdAtMs = nowMs
                )
            )
        }
    }

    suspend fun updateTransaction(
        txId: String,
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
        database.withTransaction {
            val existing = transactionDao.getById(txId) ?: return@withTransaction
            val card = cardId?.let { cardDao.getById(it)?.toDomain() }
            val cycleId = card?.let {
                getOrCreateCycleByKeyOrOccurredAt(it, explicitCycleKey, occurredAtMs).id
            }
            transactionDao.update(
                existing.copy(
                    cardId = card?.id,
                    cycleId = cycleId,
                    kind = kind,
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    merchant = merchant,
                    note = note,
                    status = status,
                    occurredAtMs = occurredAtMs
                )
            )
            if (cycleId != null && existing.cycleId != cycleId) {
                transferDao.retargetCycleForTransaction(txId, cycleId)
            } else if (cycleId == null) {
                transferDao.clearTargetTransaction(txId)
            }
        }
    }

    suspend fun assignAndConfirmTransaction(
        txId: String,
        cardId: String,
        rememberLast4Rule: Boolean
    ) {
        database.withTransaction {
            val existing = transactionDao.getById(txId) ?: return@withTransaction
            val card = cardDao.getById(cardId)?.toDomain() ?: return@withTransaction
            val cycle = getOrCreateCycleFor(card, existing.occurredAtMs)
            val nextStatus = if (existing.status == TransactionStatus.IGNORED) {
                TransactionStatus.IGNORED
            } else {
                TransactionStatus.CONFIRMED
            }
            transactionDao.update(
                existing.copy(
                    cardId = card.id,
                    cycleId = cycle.id,
                    status = nextStatus
                )
            )
            if (rememberLast4Rule && !existing.capturedLast4Hint.isNullOrBlank()) {
                val existingRules = cardRuleDao.getAll()
                val alreadyExists = existingRules.any {
                    it.cardId == card.id && it.last4Hint == existing.capturedLast4Hint
                }
                if (!alreadyExists) {
                    cardRuleDao.upsert(
                        CardRuleEntity(
                            id = UUID.randomUUID().toString(),
                            cardId = card.id,
                            last4Hint = existing.capturedLast4Hint,
                            senderToken = null,
                            enabled = true
                        )
                    )
                }
            }
        }
    }

    suspend fun updateTransactionStatus(txId: String, status: TransactionStatus) {
        val existing = transactionDao.getById(txId) ?: return
        transactionDao.update(existing.copy(status = status))
    }

    suspend fun deleteTransaction(txId: String) {
        database.withTransaction {
            transferDao.clearTargetTransaction(txId)
            transactionDao.deleteById(txId)
        }
    }

    suspend fun setCyclePaid(cycleId: String, paid: Boolean, nowMs: Long = System.currentTimeMillis()) {
        cardCycleDao.setPaid(
            cycleId = cycleId,
            isPaid = paid,
            paidAtMs = if (paid) nowMs else null
        )
    }

    /**
     * Records a set-aside transfer from a Source account to a Set-Aside account,
     * split across one or more target [CardCycle] IDs (optionally covering one specific transaction).
     */
    suspend fun recordSetAsideTransfer(
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val validAllocations = cycleAllocations.filter { it.second > 0L }
        require(validAllocations.isNotEmpty()) { "At least one positive cycle allocation is required." }

        val transferId = UUID.randomUUID().toString()
        val totalMinor = validAllocations.sumOf { it.second }
        val linkedTxId = if (validAllocations.size == 1) targetTransactionId else null

        database.withTransaction {
            transferDao.insertTransfer(
                SetAsideTransferEntity(
                    id = transferId,
                    fromAccountId = fromAccountId,
                    toAccountId = toAccountId,
                    totalAmountMinor = totalMinor,
                    currencyCode = currencyCode,
                    note = note,
                    transferredAtMs = transferredAtMs,
                    createdAtMs = nowMs
                )
            )
            transferDao.insertAllocations(
                validAllocations.map { (cycleId, amountMinor) ->
                    TransferCycleAllocationEntity(
                        id = UUID.randomUUID().toString(),
                        transferId = transferId,
                        cardCycleId = cycleId,
                        allocatedAmountMinor = amountMinor,
                        targetTransactionId = linkedTxId
                    )
                }
            )
            if (linkedTxId != null) {
                transactionDao.setSkipAutoCover(linkedTxId, false)
            }
        }
    }

    suspend fun updateSetAsideTransfer(
        transferId: String,
        fromAccountId: String?,
        toAccountId: String,
        currencyCode: String,
        note: String,
        transferredAtMs: Long,
        cycleAllocations: List<Pair<String, Long>>,
        targetTransactionId: String? = null
    ) {
        val validAllocations = cycleAllocations.filter { it.second > 0L }
        require(validAllocations.isNotEmpty()) { "At least one positive cycle allocation is required." }

        val totalMinor = validAllocations.sumOf { it.second }
        val linkedTxId = if (validAllocations.size == 1) targetTransactionId else null

        database.withTransaction {
            val existing = transferDao.getAllWithAllocations()
                .firstOrNull { it.transfer.id == transferId }
                ?.transfer ?: return@withTransaction

            transferDao.deleteAllocationsByTransferId(transferId)
            transferDao.updateTransfer(
                existing.copy(
                    fromAccountId = fromAccountId,
                    toAccountId = toAccountId,
                    totalAmountMinor = totalMinor,
                    currencyCode = currencyCode,
                    note = note,
                    transferredAtMs = transferredAtMs
                )
            )
            transferDao.insertAllocations(
                validAllocations.map { (cycleId, amountMinor) ->
                    TransferCycleAllocationEntity(
                        id = UUID.randomUUID().toString(),
                        transferId = transferId,
                        cardCycleId = cycleId,
                        allocatedAmountMinor = amountMinor,
                        targetTransactionId = linkedTxId
                    )
                }
            )
            if (linkedTxId != null) {
                transactionDao.setSkipAutoCover(linkedTxId, false)
            }
        }
    }

    suspend fun deleteTransfer(transferId: String) {
        transferDao.deleteTransfer(transferId)
    }

    suspend fun unSetAsideTransaction(
        txId: String,
        shiftAutoPoolToOthers: Boolean
    ) {
        database.withTransaction {
            val allTransfers = transferDao.getAllWithAllocations()
            for (item in allTransfers) {
                val matching = item.allocations.filter { it.targetTransactionId == txId }
                if (matching.isEmpty()) continue

                val remaining = item.allocations.filter { it.targetTransactionId != txId }
                if (remaining.isEmpty()) {
                    transferDao.deleteTransfer(item.transfer.id)
                } else {
                    transferDao.deleteAllocationsByTransferId(item.transfer.id)
                    transferDao.insertTransfer(
                        item.transfer.copy(totalAmountMinor = remaining.sumOf { it.allocatedAmountMinor })
                    )
                    transferDao.insertAllocations(remaining)
                }
            }
            if (shiftAutoPoolToOthers) {
                transactionDao.setSkipAutoCover(txId, true)
            }
        }
    }

    suspend fun updateTransferAllocationTarget(
        transferId: String,
        cycleId: String,
        targetTransactionId: String?
    ) {
        database.withTransaction {
            transferDao.setTargetTransactionForCycleAllocation(
                transferId = transferId,
                cycleId = cycleId,
                txId = targetTransactionId
            )
            if (targetTransactionId != null) {
                transactionDao.setSkipAutoCover(targetTransactionId, false)
            }
        }
    }

    suspend fun getAllCycles(): List<CardCycle> = cardCycleDao.getAll().map { it.toDomain() }

    suspend fun hasExistingLedgerData(): Boolean = withContext(Dispatchers.IO) {
        cardDao.getAll().isNotEmpty() ||
            accountDao.getAll().isNotEmpty() ||
            transactionDao.getAll().isNotEmpty() ||
            transferDao.getAllWithAllocations().isNotEmpty()
    }

    suspend fun exportLedgerSnapshot(): LedgerBackupSnapshot = withContext(Dispatchers.IO) {
        database.withTransaction {
            LedgerBackupSnapshot(
                cards = cardDao.getAll().map { it.toDomain() },
                cardRules = cardRuleDao.getAll().map { it.toDomain() },
                cardCycles = cardCycleDao.getAll().map { it.toDomain() },
                accounts = accountDao.getAll().map { it.toDomain() },
                transactions = transactionDao.getAll().map { it.toDomain() },
                transfers = transferDao.getAllWithAllocations().map { it.toDomain() }
            )
        }
    }

    /**
     * Atomically validates foreign keys and replaces all local ledger tables from a local backup.
     * Any constraint failure rolls back the entire transaction cleanly.
     */
    suspend fun replaceLedgerFromBackup(snapshot: LedgerBackupSnapshot) {
        withContext(Dispatchers.IO) {
            val validCards = snapshot.cards.distinctBy { it.id }
            val validCardIds = validCards.map { it.id }.toHashSet()

            val validAccounts = snapshot.accounts.distinctBy { it.id }
            val validAccountIds = validAccounts.map { it.id }.toHashSet()

            val validRules = snapshot.cardRules
                .distinctBy { it.id }
                .filter { it.cardId in validCardIds }

            val validCycles = snapshot.cardCycles
                .filter { it.cardId in validCardIds }
                .distinctBy { it.id }
                .distinctBy { it.cardId to it.cycleKey }
            val validCycleIds = validCycles.map { it.id }.toHashSet()

            val seenDedupHashes = HashSet<String>()
            val validTransactions = snapshot.transactions
                .distinctBy { it.id }
                .map { tx ->
                    val normalizedHash = tx.dedupHash
                        ?.takeIf { it.isNotBlank() && seenDedupHashes.add(it) }
                    tx.copy(
                        cardId = tx.cardId?.takeIf { it in validCardIds },
                        cycleId = tx.cycleId?.takeIf { it in validCycleIds },
                        dedupHash = normalizedHash
                    )
                }
            val validTransactionIds = validTransactions.map { it.id }.toHashSet()

            val validTransfers = snapshot.transfers
                .distinctBy { it.id }
                .filter { it.toAccountId in validAccountIds }
                .map { transfer ->
                    transfer.copy(
                        fromAccountId = transfer.fromAccountId?.takeIf { it in validAccountIds }
                    )
                }
            val validTransferIds = validTransfers.map { it.id }.toHashSet()

            val validAllocations = validTransfers
                .flatMap { transfer ->
                    transfer.allocations.filter { alloc ->
                        alloc.transferId in validTransferIds &&
                            alloc.cardCycleId in validCycleIds &&
                            alloc.allocatedAmountMinor > 0L
                    }
                }
                .distinctBy { it.id }

            database.withTransaction {
                transferDao.deleteAllAllocations()
                transferDao.deleteAllTransfers()
                transactionDao.deleteAll()
                cardCycleDao.deleteAll()
                cardRuleDao.deleteAll()
                accountDao.deleteAll()
                cardDao.deleteAll()

                if (validCards.isNotEmpty()) {
                    cardDao.upsertAll(validCards.map { it.toEntity() })
                }
                if (validRules.isNotEmpty()) {
                    cardRuleDao.upsertAll(validRules.map { it.toEntity() })
                }
                if (validCycles.isNotEmpty()) {
                    cardCycleDao.upsertAll(validCycles.map { it.toEntity() })
                }
                if (validAccounts.isNotEmpty()) {
                    accountDao.upsertAll(validAccounts.map { it.toEntity() })
                }
                if (validTransactions.isNotEmpty()) {
                    transactionDao.upsertAll(validTransactions.map { it.toEntity() })
                }
                if (validTransfers.isNotEmpty()) {
                    transferDao.insertTransfers(
                        validTransfers.map { transfer ->
                            com.parkpay.data.local.SetAsideTransferEntity(
                                id = transfer.id,
                                fromAccountId = transfer.fromAccountId,
                                toAccountId = transfer.toAccountId,
                                totalAmountMinor = transfer.totalAmountMinor,
                                currencyCode = transfer.currencyCode,
                                note = transfer.note,
                                transferredAtMs = transfer.transferredAtMs,
                                createdAtMs = transfer.createdAtMs
                            )
                        }
                    )
                }
                if (validAllocations.isNotEmpty()) {
                    transferDao.insertAllocations(
                        validAllocations.map { alloc ->
                            TransferCycleAllocationEntity(
                                id = alloc.id,
                                transferId = alloc.transferId,
                                cardCycleId = alloc.cardCycleId,
                                allocatedAmountMinor = alloc.allocatedAmountMinor,
                                targetTransactionId = alloc.targetTransactionId?.takeIf { it in validTransactionIds }
                            )
                        }
                    )
                }
            }
        }
    }

    /** Clears all local ledger tables (used by temporary debug data reset). */
    suspend fun clearAllLedgerData() {
        withContext(Dispatchers.IO) {
            database.clearAllTables()
        }
    }

    private suspend fun getOrCreateCycleByKeyOrOccurredAt(
        card: Card,
        explicitCycleKey: String?,
        epochMs: Long
    ): CardCycle {
        val parsedMonth = explicitCycleKey
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
        if (parsedMonth == null) {
            return getOrCreateCycleFor(card, epochMs)
        }
        val window = CycleResolver.windowForBillMonth(
            statementDay = card.statementDay,
            dueDay = card.dueDay,
            billMonth = parsedMonth
        )
        val existing = cardCycleDao.findByCardAndKey(card.id, window.cycleKey)
        if (existing != null) return existing.toDomain()

        val created = CycleResolver.toCardCycle(
            id = UUID.randomUUID().toString(),
            card = card,
            window = window
        )
        cardCycleDao.insertIfAbsent(created.toEntity())
        return cardCycleDao.findByCardAndKey(card.id, window.cycleKey)?.toDomain() ?: created
    }

    private suspend fun getOrCreateCycleFor(card: Card, epochMs: Long): CardCycle {
        val window = CycleResolver.resolveWindow(
            statementDay = card.statementDay,
            dueDay = card.dueDay,
            epochMs = epochMs,
            zoneId = zoneId
        )
        val existing = cardCycleDao.findByCardAndKey(card.id, window.cycleKey)
        if (existing != null) return existing.toDomain()

        val created = CycleResolver.toCardCycle(
            id = UUID.randomUUID().toString(),
            card = card,
            window = window
        )
        cardCycleDao.insertIfAbsent(created.toEntity())
        return cardCycleDao.findByCardAndKey(card.id, window.cycleKey)?.toDomain() ?: created
    }
}
