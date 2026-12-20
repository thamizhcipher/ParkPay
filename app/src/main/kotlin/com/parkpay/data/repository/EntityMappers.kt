package com.parkpay.data.repository

import com.parkpay.core.model.Account
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransferCycleAllocation
import com.parkpay.data.local.AccountEntity
import com.parkpay.data.local.CardCycleEntity
import com.parkpay.data.local.CardEntity
import com.parkpay.data.local.CardRuleEntity
import com.parkpay.data.local.CardTransactionEntity
import com.parkpay.data.local.TransferCycleAllocationEntity
import com.parkpay.data.local.TransferWithAllocations

internal fun CardEntity.toDomain(): Card = Card(
    id = id,
    nickname = nickname,
    networkTag = networkTag,
    last4Hint = last4Hint,
    statementDay = statementDay,
    dueDay = dueDay,
    colorArgb = colorArgb,
    archived = archived,
    createdAtMs = createdAtMs
)

internal fun Card.toEntity(): CardEntity = CardEntity(
    id = id,
    nickname = nickname,
    networkTag = networkTag,
    last4Hint = last4Hint,
    statementDay = statementDay,
    dueDay = dueDay,
    colorArgb = colorArgb,
    archived = archived,
    createdAtMs = createdAtMs
)

internal fun CardRuleEntity.toDomain(): CardRule = CardRule(
    id = id,
    cardId = cardId,
    last4Hint = last4Hint,
    senderToken = senderToken,
    enabled = enabled
)

internal fun CardRule.toEntity(): CardRuleEntity = CardRuleEntity(
    id = id,
    cardId = cardId,
    last4Hint = last4Hint,
    senderToken = senderToken,
    enabled = enabled
)

internal fun CardCycleEntity.toDomain(): CardCycle = CardCycle(
    id = id,
    cardId = cardId,
    cycleKey = cycleKey,
    startEpochDay = startEpochDay,
    billEpochDay = billEpochDay,
    dueEpochDay = dueEpochDay,
    isPaid = isPaid,
    paidAtMs = paidAtMs
)

internal fun CardCycle.toEntity(): CardCycleEntity = CardCycleEntity(
    id = id,
    cardId = cardId,
    cycleKey = cycleKey,
    startEpochDay = startEpochDay,
    billEpochDay = billEpochDay,
    dueEpochDay = dueEpochDay,
    isPaid = isPaid,
    paidAtMs = paidAtMs
)

internal fun AccountEntity.toDomain(): Account = Account(
    id = id,
    nickname = nickname,
    kind = kind,
    defaultCurrency = defaultCurrency,
    archived = archived,
    createdAtMs = createdAtMs
)

internal fun Account.toEntity(): AccountEntity = AccountEntity(
    id = id,
    nickname = nickname,
    kind = kind,
    defaultCurrency = defaultCurrency,
    archived = archived,
    createdAtMs = createdAtMs
)

internal fun CardTransactionEntity.toDomain(): CardTransaction = CardTransaction(
    id = id,
    cardId = cardId,
    cycleId = cycleId,
    kind = kind,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    merchant = merchant,
    source = source,
    status = status,
    capturedLast4Hint = capturedLast4Hint,
    dedupHash = dedupHash,
    note = note,
    occurredAtMs = occurredAtMs,
    createdAtMs = createdAtMs,
    skipAutoCover = skipAutoCover
)

internal fun CardTransaction.toEntity(): CardTransactionEntity = CardTransactionEntity(
    id = id,
    cardId = cardId,
    cycleId = cycleId,
    kind = kind,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    merchant = merchant,
    source = source,
    status = status,
    capturedLast4Hint = capturedLast4Hint,
    dedupHash = dedupHash,
    note = note,
    occurredAtMs = occurredAtMs,
    createdAtMs = createdAtMs,
    skipAutoCover = skipAutoCover
)

internal fun TransferCycleAllocationEntity.toDomain(): TransferCycleAllocation =
    TransferCycleAllocation(
        id = id,
        transferId = transferId,
        cardCycleId = cardCycleId,
        allocatedAmountMinor = allocatedAmountMinor,
        targetTransactionId = targetTransactionId
    )

internal fun TransferWithAllocations.toDomain(): SetAsideTransfer = SetAsideTransfer(
    id = transfer.id,
    fromAccountId = transfer.fromAccountId,
    toAccountId = transfer.toAccountId,
    totalAmountMinor = transfer.totalAmountMinor,
    currencyCode = transfer.currencyCode,
    note = transfer.note,
    transferredAtMs = transfer.transferredAtMs,
    createdAtMs = transfer.createdAtMs,
    allocations = allocations.map { it.toDomain() }
)
