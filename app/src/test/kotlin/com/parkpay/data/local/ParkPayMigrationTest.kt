package com.parkpay.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Verifies in-place schema upgrade from version 2 (existing personal phone install)
 * to version 3 preserves every card, cycle, transaction, transfer, and allocation.
 */
@RunWith(RobolectricTestRunner::class)
class ParkPayMigrationTest {

    private lateinit var context: Context
    private val dbName = "migration_test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migrating from v2 to v4 preserves existing data cleanly without destructive wipe`() = runTest {
        createVersion2DatabaseAndSeedRow()

        val upgradedDb = Room.databaseBuilder(context, ParkPayDatabase::class.java, dbName)
            .addMigrations(ParkPayDatabase.MIGRATION_2_3, ParkPayDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val cards = upgradedDb.cardDao().getAll()
            val txs = upgradedDb.transactionDao().getAll()
            val transfers = upgradedDb.transferDao().getAllWithAllocations()

            assertThat(cards).hasSize(1)
            assertThat(cards.single().nickname).isEqualTo("HSBC live+")
            assertThat(txs).hasSize(1)
            assertThat(txs.single().amountMinor).isEqualTo(88500L)
            assertThat(txs.single().skipAutoCover).isFalse()
            assertThat(transfers).hasSize(1)
            assertThat(transfers.single().allocations.single().allocatedAmountMinor).isEqualTo(88500L)
            assertThat(transfers.single().allocations.single().targetTransactionId).isNull()
        } finally {
            upgradedDb.close()
        }
    }

    @Test
    fun `migrating from v3 to v4 adds skipAutoCover while preserving pinned transfer targets`() = runTest {
        createVersion3DatabaseAndSeedRow()

        val upgradedDb = Room.databaseBuilder(context, ParkPayDatabase::class.java, dbName)
            .addMigrations(ParkPayDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val txs = upgradedDb.transactionDao().getAll()
            val transfers = upgradedDb.transferDao().getAllWithAllocations()

            assertThat(txs).hasSize(1)
            assertThat(txs.single().skipAutoCover).isFalse()
            assertThat(transfers.single().allocations.single().targetTransactionId).isEqualTo("tx-1")
        } finally {
            upgradedDb.close()
        }
    }

    private fun createVersion2DatabaseAndSeedRow() {
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `cards` (`id` TEXT NOT NULL, `nickname` TEXT NOT NULL, `networkTag` TEXT, `last4Hint` TEXT, `statementDay` INTEGER NOT NULL, `dueDay` INTEGER NOT NULL, `colorArgb` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_rules` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `last4Hint` TEXT, `senderToken` TEXT, `enabled` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_rules_cardId` ON `card_rules` (`cardId`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_cycles` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `cycleKey` TEXT NOT NULL, `startEpochDay` INTEGER NOT NULL, `billEpochDay` INTEGER NOT NULL, `dueEpochDay` INTEGER NOT NULL, `isPaid` INTEGER NOT NULL, `paidAtMs` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_cycles_cardId_cycleKey` ON `card_cycles` (`cardId`, `cycleKey`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `accounts` (`id` TEXT NOT NULL, `nickname` TEXT NOT NULL, `kind` TEXT NOT NULL, `defaultCurrency` TEXT NOT NULL, `archived` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_transactions` (`id` TEXT NOT NULL, `cardId` TEXT, `cycleId` TEXT, `kind` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `merchant` TEXT NOT NULL, `source` TEXT NOT NULL, `status` TEXT NOT NULL, `capturedLast4Hint` TEXT, `dedupHash` TEXT, `note` TEXT NOT NULL, `occurredAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`cycleId`) REFERENCES `card_cycles`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_transactions_dedupHash` ON `card_transactions` (`dedupHash`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_cardId` ON `card_transactions` (`cardId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_cycleId` ON `card_transactions` (`cycleId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_occurredAtMs` ON `card_transactions` (`occurredAtMs`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `set_aside_transfers` (`id` TEXT NOT NULL, `fromAccountId` TEXT, `toAccountId` TEXT NOT NULL, `totalAmountMinor` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `note` TEXT NOT NULL, `transferredAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`fromAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`toAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_fromAccountId` ON `set_aside_transfers` (`fromAccountId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_toAccountId` ON `set_aside_transfers` (`toAccountId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_transferredAtMs` ON `set_aside_transfers` (`transferredAtMs`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `transfer_cycle_allocations` (`id` TEXT NOT NULL, `transferId` TEXT NOT NULL, `cardCycleId` TEXT NOT NULL, `allocatedAmountMinor` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`transferId`) REFERENCES `set_aside_transfers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`cardCycleId`) REFERENCES `card_cycles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_transferId` ON `transfer_cycle_allocations` (`transferId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_cardCycleId` ON `transfer_cycle_allocations` (`cardCycleId`)")

                        db.execSQL("INSERT INTO `cards` VALUES('card-1','HSBC live+',NULL,'1364',4,19,4282076362,0,100)")
                        db.execSQL("INSERT INTO `card_cycles` VALUES('cyc-1','card-1','2027-01',20792,20822,20837,0,NULL)")
                        db.execSQL("INSERT INTO `accounts` VALUES('acc-1','SBI','SET_ASIDE','INR',0,100)")
                        db.execSQL("INSERT INTO `card_transactions` VALUES('tx-1','card-1','cyc-1','PURCHASE',88500,'INR','PTM*MYNTRA','SMS_AUTO','CONFIRMED','1364','hash1','',200,200)")
                        db.execSQL("INSERT INTO `set_aside_transfers` VALUES('tr-1',NULL,'acc-1',88500,'INR','',300,300)")
                        db.execSQL("INSERT INTO `transfer_cycle_allocations` VALUES('al-1','tr-1','cyc-1',88500)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
    }

    private fun createVersion3DatabaseAndSeedRow() {
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `cards` (`id` TEXT NOT NULL, `nickname` TEXT NOT NULL, `networkTag` TEXT, `last4Hint` TEXT, `statementDay` INTEGER NOT NULL, `dueDay` INTEGER NOT NULL, `colorArgb` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_rules` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `last4Hint` TEXT, `senderToken` TEXT, `enabled` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_rules_cardId` ON `card_rules` (`cardId`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_cycles` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `cycleKey` TEXT NOT NULL, `startEpochDay` INTEGER NOT NULL, `billEpochDay` INTEGER NOT NULL, `dueEpochDay` INTEGER NOT NULL, `isPaid` INTEGER NOT NULL, `paidAtMs` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_cycles_cardId_cycleKey` ON `card_cycles` (`cardId`, `cycleKey`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `accounts` (`id` TEXT NOT NULL, `nickname` TEXT NOT NULL, `kind` TEXT NOT NULL, `defaultCurrency` TEXT NOT NULL, `archived` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `card_transactions` (`id` TEXT NOT NULL, `cardId` TEXT, `cycleId` TEXT, `kind` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `merchant` TEXT NOT NULL, `source` TEXT NOT NULL, `status` TEXT NOT NULL, `capturedLast4Hint` TEXT, `dedupHash` TEXT, `note` TEXT NOT NULL, `occurredAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`cycleId`) REFERENCES `card_cycles`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_transactions_dedupHash` ON `card_transactions` (`dedupHash`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_cardId` ON `card_transactions` (`cardId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_cycleId` ON `card_transactions` (`cycleId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_transactions_occurredAtMs` ON `card_transactions` (`occurredAtMs`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `set_aside_transfers` (`id` TEXT NOT NULL, `fromAccountId` TEXT, `toAccountId` TEXT NOT NULL, `totalAmountMinor` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `note` TEXT NOT NULL, `transferredAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`fromAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`toAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_fromAccountId` ON `set_aside_transfers` (`fromAccountId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_toAccountId` ON `set_aside_transfers` (`toAccountId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_aside_transfers_transferredAtMs` ON `set_aside_transfers` (`transferredAtMs`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `transfer_cycle_allocations` (`id` TEXT NOT NULL, `transferId` TEXT NOT NULL, `cardCycleId` TEXT NOT NULL, `allocatedAmountMinor` INTEGER NOT NULL, `targetTransactionId` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`transferId`) REFERENCES `set_aside_transfers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`cardCycleId`) REFERENCES `card_cycles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_transferId` ON `transfer_cycle_allocations` (`transferId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_cardCycleId` ON `transfer_cycle_allocations` (`cardCycleId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_cycle_allocations_targetTransactionId` ON `transfer_cycle_allocations` (`targetTransactionId`)")

                        db.execSQL("INSERT INTO `cards` VALUES('card-1','HSBC live+',NULL,'1364',4,19,4282076362,0,100)")
                        db.execSQL("INSERT INTO `card_cycles` VALUES('cyc-1','card-1','2027-01',20792,20822,20837,0,NULL)")
                        db.execSQL("INSERT INTO `accounts` VALUES('acc-1','SBI','SET_ASIDE','INR',0,100)")
                        db.execSQL("INSERT INTO `card_transactions` VALUES('tx-1','card-1','cyc-1','PURCHASE',88500,'INR','PTM*MYNTRA','SMS_AUTO','CONFIRMED','1364','hash1','',200,200)")
                        db.execSQL("INSERT INTO `set_aside_transfers` VALUES('tr-1',NULL,'acc-1',88500,'INR','',300,300)")
                        db.execSQL("INSERT INTO `transfer_cycle_allocations` VALUES('al-1','tr-1','cyc-1',88500,'tx-1')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
    }
}
