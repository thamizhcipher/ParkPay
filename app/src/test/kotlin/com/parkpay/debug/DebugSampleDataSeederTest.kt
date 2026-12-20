package com.parkpay.debug

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parkpay.core.parser.SmsPurchaseParser
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class DebugSampleDataSeederTest {

    private lateinit var database: ParkPayDatabase
    private lateinit var repository: ParkPayRepository
    private lateinit var seeder: DebugSampleDataSeeder

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ParkPayDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val zoneId = ZoneId.of("UTC")
        repository = ParkPayRepository(database, zoneId)
        seeder = DebugSampleDataSeeder(
            repository = repository,
            preferencesRepository = AppPreferencesRepository(context),
            smsParser = SmsPurchaseParser(),
            zoneId = zoneId
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `resetAndSeedSampleData populates billed, current, paid cycles, review refund, and unassigned sms`() = runTest {
        seeder.resetAndSeedSampleData()

        val snapshot = repository.observeSnapshot().first()
        assertThat(snapshot.billedDueCycles).isNotEmpty()
        assertThat(snapshot.currentCycles).isNotEmpty()
        assertThat(snapshot.paidCycles).isNotEmpty()
        assertThat(snapshot.needsReviewTransactions).isNotEmpty()
        assertThat(snapshot.unassignedTransactions).isNotEmpty()
        assertThat(snapshot.parkedByAccount).isNotEmpty()
        assertThat(snapshot.transactionCoverage).isNotEmpty()
        assertThat(snapshot.activityCoverage.totalCount).isGreaterThan(0)
        assertThat(snapshot.activityCoverage.coveredCount).isGreaterThan(0)
        assertThat(snapshot.activityCoverage.pendingCount).isGreaterThan(0)

        seeder.clearAllData()
        val emptySnapshot = repository.observeSnapshot().first()
        assertThat(emptySnapshot.billedDueCycles).isEmpty()
        assertThat(emptySnapshot.currentCycles).isEmpty()
        assertThat(emptySnapshot.paidCycles).isEmpty()
    }
}
