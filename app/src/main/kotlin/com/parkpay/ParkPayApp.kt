package com.parkpay

import android.app.Application
import android.os.Build
import com.parkpay.data.local.ParkPayDatabase
import com.parkpay.notifications.DueReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider

/**
 * Application entry point for ParkPay.
 *
 * Pre-warms Android Keystore + SQLCipher database initialization on [Dispatchers.IO]
 * so the main UI thread never blocks during cold start.
 */
@HiltAndroidApp
class ParkPayApp : Application() {

    @Inject
    lateinit var databaseProvider: Provider<ParkPayDatabase>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            DueReminderScheduler.scheduleNext(this)
            appScope.launch {
                runCatching { databaseProvider.get().openHelper.writableDatabase }
            }
        }
    }
}
