package com.parkpay.di

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.security.DbKeyManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.time.ZoneId
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSmsPurchaseParser(): SmsPurchaseParser = SmsPurchaseParser()

    @Provides
    @Singleton
    fun provideZoneId(): ZoneId = ZoneId.systemDefault()

    @Provides
    @Singleton
    fun provideParkPayDatabase(
        @ApplicationContext context: Context,
        dbKeyManager: DbKeyManager
    ): ParkPayDatabase {
        return Room.databaseBuilder(
            context,
            ParkPayDatabase::class.java,
            "parkpay_encrypted.db"
        )
            .openHelperFactory(LazySqlCipherOpenHelperFactory { dbKeyManager.getOrCreateDatabaseKey() })
            .addMigrations(ParkPayDatabase.MIGRATION_2_3, ParkPayDatabase.MIGRATION_3_4)
            .build()
    }
}

/**
 * Defers native `libsqlcipher.so` loading and Android Keystore key generation/unwrapping
 * until Room actually opens the SQLite database on its background executor or IO pre-warm.
 */
private class LazySqlCipherOpenHelperFactory(
    private val keyProvider: () -> ByteArray
) : SupportSQLiteOpenHelper.Factory {
    override fun create(
        configuration: SupportSQLiteOpenHelper.Configuration
    ): SupportSQLiteOpenHelper = LazySqlCipherOpenHelper(configuration, keyProvider)
}

private class LazySqlCipherOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val keyProvider: () -> ByteArray
) : SupportSQLiteOpenHelper {

    @Volatile
    private var walEnabled: Boolean? = null

    @Volatile
    private var delegate: SupportSQLiteOpenHelper? = null

    private fun getOrCreateDelegate(): SupportSQLiteOpenHelper {
        delegate?.let { return it }
        return synchronized(this) {
            delegate ?: run {
                System.loadLibrary("sqlcipher")
                val created = SupportOpenHelperFactory(keyProvider()).create(configuration)
                walEnabled?.let { created.setWriteAheadLoggingEnabled(it) }
                delegate = created
                created
            }
        }
    }

    override val databaseName: String?
        get() = configuration.name

    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        walEnabled = enabled
        delegate?.setWriteAheadLoggingEnabled(enabled)
    }

    override val writableDatabase: SupportSQLiteDatabase
        get() = getOrCreateDelegate().writableDatabase

    override val readableDatabase: SupportSQLiteDatabase
        get() = getOrCreateDelegate().readableDatabase

    override fun close() {
        delegate?.close()
    }
}
