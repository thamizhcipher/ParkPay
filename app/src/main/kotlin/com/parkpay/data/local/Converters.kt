package com.parkpay.data.local

import androidx.room.TypeConverter
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus

class Converters {
    @TypeConverter fun fromAccountKind(value: AccountKind): String = value.name
    @TypeConverter fun toAccountKind(raw: String): AccountKind = AccountKind.valueOf(raw)

    @TypeConverter fun fromTransactionKind(value: TransactionKind): String = value.name
    @TypeConverter fun toTransactionKind(raw: String): TransactionKind = TransactionKind.valueOf(raw)

    @TypeConverter fun fromTransactionSource(value: TransactionSource): String = value.name
    @TypeConverter fun toTransactionSource(raw: String): TransactionSource = TransactionSource.valueOf(raw)

    @TypeConverter fun fromTransactionStatus(value: TransactionStatus): String = value.name
    @TypeConverter fun toTransactionStatus(raw: String): TransactionStatus = TransactionStatus.valueOf(raw)
}
