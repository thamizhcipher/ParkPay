package com.parkpay.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.parkpay.core.notifications.DueReminderPlanner
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.ParkPayRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Handles offline scheduled due-date reminder checks and reschedules alarms after
 * boot, app updates, or clock/timezone changes.
 */
@AndroidEntryPoint
class DueReminderReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: ParkPayRepository

    @Inject
    lateinit var preferencesRepository: AppPreferencesRepository

    @Inject
    lateinit var dueDateNotifier: DueDateNotifier

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                DueReminderScheduler.scheduleNext(context)
            }

            DueReminderScheduler.ACTION_CHECK_DUE_REMINDERS -> {
                val pendingResult = goAsync()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                scope.launch {
                    try {
                        val now = ZonedDateTime.now()
                        val slot = DueReminderPlanner.activeSlotAt(now) ?: return@launch
                        val today = now.toLocalDate()
                        val settings = preferencesRepository.settingsFlow.first()
                        val sentKeys = preferencesRepository.getSentDueReminderKeys()
                        val bundle = repository.observeUiBundle { today }.first()
                        val billedCycles = bundle.snapshot.billedDueCycles

                        val items = DueReminderPlanner.dueItemsForSlot(
                            billedDueCycles = billedCycles,
                            todayEpochDay = today.toEpochDay(),
                            slot = slot,
                            defaultCurrencyCode = settings.defaultCurrencyCode,
                            alreadySentKeys = sentKeys
                        )
                        val payload = DueReminderPlanner.buildPayload(items, today.toEpochDay())
                        if (payload != null && dueDateNotifier.notify(payload)) {
                            val activeCycleIds = billedCycles.map { it.cycle.id }.toSet()
                            preferencesRepository.recordSentDueReminderKeys(
                                newKeys = items.map { it.dedupeKey() }.toSet(),
                                activeCycleIds = activeCycleIds
                            )
                        }
                    } finally {
                        DueReminderScheduler.scheduleNext(context)
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
