package com.parkpay.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CardEntity::class,
        CardRuleEntity::class,
        CardCycleEntity::class,
        AccountEntity::class,
        CardTransactionEntity::class,
        SetAsideTransferEntity::class,
        TransferCycleAllocationEntity::class
    ],
    version = 4,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class ParkPayDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun cardRuleDao(): CardRuleDao
    abstract fun cardCycleDao(): CardCycleDao
    abstract fun accountDao(): AccountDao
    abstract fun transactionDao(): CardTransactionDao
    abstract fun transferDao(): SetAsideTransferDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transfer_cycle_allocations` ADD COLUMN `targetTransactionId` TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_targetTransactionId` " +
                        "ON `transfer_cycle_allocations` (`targetTransactionId`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `card_transactions` ADD COLUMN `skipAutoCover` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }
    }
}
