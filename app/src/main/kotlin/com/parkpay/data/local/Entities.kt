package com.parkpay.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus

@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey val id: String,
    val nickname: String,
    val networkTag: String?,
    val last4Hint: String?,
    val statementDay: Int,
    val dueDay: Int,
    val colorArgb: Long,
    val archived: Boolean,
    val createdAtMs: Long
)

@Entity(
    tableName = "card_rules",
    foreignKeys = [
        ForeignKey(
            entity = CardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["cardId"])]
)
data class CardRuleEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    val last4Hint: String?,
    val senderToken: String?,
    val enabled: Boolean
)

@Entity(
    tableName = "card_cycles",
    foreignKeys = [
        ForeignKey(
            entity = CardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["cardId", "cycleKey"], unique = true)
    ]
)
data class CardCycleEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    val cycleKey: String,
    val startEpochDay: Long,
    val billEpochDay: Long,
    val dueEpochDay: Long,
    val isPaid: Boolean,
    val paidAtMs: Long?
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val nickname: String,
    val kind: AccountKind,
    val defaultCurrency: String,
    val archived: Boolean,
    val createdAtMs: Long
)

@Entity(
    tableName = "card_transactions",
    foreignKeys = [
        ForeignKey(
            entity = CardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = CardCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycleId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["dedupHash"], unique = true),
        Index(value = ["cardId"]),
        Index(value = ["cycleId"]),
        Index(value = ["occurredAtMs"])
    ]
)
data class CardTransactionEntity(
    @PrimaryKey val id: String,
    val cardId: String?,
    val cycleId: String?,
    val kind: TransactionKind,
    val amountMinor: Long,
    val currencyCode: String,
    val merchant: String,
    val source: TransactionSource,
    val status: TransactionStatus,
    val capturedLast4Hint: String?,
    val dedupHash: String?,
    val note: String,
    val occurredAtMs: Long,
    val createdAtMs: Long,
    val skipAutoCover: Boolean = false
)

@Entity(
    tableName = "set_aside_transfers",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["fromAccountId"]),
        Index(value = ["toAccountId"]),
        Index(value = ["transferredAtMs"])
    ]
)
data class SetAsideTransferEntity(
    @PrimaryKey val id: String,
    val fromAccountId: String?,
    val toAccountId: String,
    val totalAmountMinor: Long,
    val currencyCode: String,
    val note: String,
    val transferredAtMs: Long,
    val createdAtMs: Long
)

@Entity(
    tableName = "transfer_cycle_allocations",
    foreignKeys = [
        ForeignKey(
            entity = SetAsideTransferEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CardCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardCycleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["transferId"]),
        Index(value = ["cardCycleId"]),
        Index(value = ["targetTransactionId"])
    ]
)
data class TransferCycleAllocationEntity(
    @PrimaryKey val id: String,
    val transferId: String,
    val cardCycleId: String,
    val allocatedAmountMinor: Long,
    val targetTransactionId: String? = null
)

data class TransferWithAllocations(
    @Embedded val transfer: SetAsideTransferEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "transferId"
    )
    val allocations: List<TransferCycleAllocationEntity>
)
