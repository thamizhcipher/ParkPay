package com.parkpay.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY archived ASC, createdAtMs ASC")
    fun observeAll(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards ORDER BY archived ASC, createdAtMs ASC")
    suspend fun getAll(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CardEntity?

    @Upsert
    suspend fun upsert(card: CardEntity)

    @Upsert
    suspend fun upsertAll(cards: List<CardEntity>)

    @Update
    suspend fun update(card: CardEntity)

    @Query("DELETE FROM cards")
    suspend fun deleteAll()

    @Query("UPDATE cards SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)
}

@Dao
interface CardRuleDao {
    @Query("SELECT * FROM card_rules")
    fun observeAll(): Flow<List<CardRuleEntity>>

    @Query("SELECT * FROM card_rules")
    suspend fun getAll(): List<CardRuleEntity>

    @Upsert
    suspend fun upsert(rule: CardRuleEntity)

    @Upsert
    suspend fun upsertAll(rules: List<CardRuleEntity>)

    @Query("DELETE FROM card_rules")
    suspend fun deleteAll()

    @Query("DELETE FROM card_rules WHERE id = :ruleId")
    suspend fun deleteById(ruleId: String)
}

@Dao
interface CardCycleDao {
    @Query("SELECT * FROM card_cycles ORDER BY billEpochDay DESC")
    fun observeAll(): Flow<List<CardCycleEntity>>

    @Query("SELECT * FROM card_cycles ORDER BY billEpochDay DESC")
    suspend fun getAll(): List<CardCycleEntity>

    @Query("SELECT * FROM card_cycles WHERE cardId = :cardId AND cycleKey = :cycleKey LIMIT 1")
    suspend fun findByCardAndKey(cardId: String, cycleKey: String): CardCycleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(cycle: CardCycleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(cycles: List<CardCycleEntity>)

    @Query("DELETE FROM card_cycles")
    suspend fun deleteAll()

    @Query("UPDATE card_cycles SET isPaid = :isPaid, paidAtMs = :paidAtMs WHERE id = :cycleId")
    suspend fun setPaid(cycleId: String, isPaid: Boolean, paidAtMs: Long?)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY archived ASC, createdAtMs ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY archived ASC, createdAtMs ASC")
    suspend fun getAll(): List<AccountEntity>

    @Upsert
    suspend fun upsert(account: AccountEntity)

    @Upsert
    suspend fun upsertAll(accounts: List<AccountEntity>)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()

    @Query("UPDATE accounts SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)
}

@Dao
interface CardTransactionDao {
    @Query("SELECT * FROM card_transactions ORDER BY occurredAtMs DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<CardTransactionEntity>>

    @Query("SELECT * FROM card_transactions ORDER BY occurredAtMs DESC, createdAtMs DESC")
    suspend fun getAll(): List<CardTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transactions: List<CardTransactionEntity>)

    @Query("DELETE FROM card_transactions")
    suspend fun deleteAll()

    @Query("SELECT * FROM card_transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CardTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(tx: CardTransactionEntity): Long

    @Update
    suspend fun update(tx: CardTransactionEntity)

    @Query("UPDATE card_transactions SET skipAutoCover = :skip WHERE id = :txId")
    suspend fun setSkipAutoCover(txId: String, skip: Boolean)

    @Query("DELETE FROM card_transactions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SetAsideTransferDao {
    @Transaction
    @Query("SELECT * FROM set_aside_transfers ORDER BY transferredAtMs DESC, createdAtMs DESC")
    fun observeAllWithAllocations(): Flow<List<TransferWithAllocations>>

    @Transaction
    @Query("SELECT * FROM set_aside_transfers ORDER BY transferredAtMs DESC, createdAtMs DESC")
    suspend fun getAllWithAllocations(): List<TransferWithAllocations>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfer(transfer: SetAsideTransferEntity)

    @Update
    suspend fun updateTransfer(transfer: SetAsideTransferEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfers(transfers: List<SetAsideTransferEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllocations(allocations: List<TransferCycleAllocationEntity>)

    @Query("UPDATE transfer_cycle_allocations SET targetTransactionId = :txId WHERE transferId = :transferId AND cardCycleId = :cycleId")
    suspend fun setTargetTransactionForCycleAllocation(transferId: String, cycleId: String, txId: String?)

    @Query("UPDATE transfer_cycle_allocations SET targetTransactionId = NULL WHERE targetTransactionId = :txId")
    suspend fun clearTargetTransaction(txId: String)

    @Query("UPDATE transfer_cycle_allocations SET cardCycleId = :newCycleId WHERE targetTransactionId = :txId")
    suspend fun retargetCycleForTransaction(txId: String, newCycleId: String)

    @Query("DELETE FROM transfer_cycle_allocations WHERE transferId = :transferId")
    suspend fun deleteAllocationsByTransferId(transferId: String)

    @Query("DELETE FROM transfer_cycle_allocations")
    suspend fun deleteAllAllocations()

    @Query("DELETE FROM set_aside_transfers")
    suspend fun deleteAllTransfers()

    @Query("DELETE FROM set_aside_transfers WHERE id = :transferId")
    suspend fun deleteTransfer(transferId: String)
}
