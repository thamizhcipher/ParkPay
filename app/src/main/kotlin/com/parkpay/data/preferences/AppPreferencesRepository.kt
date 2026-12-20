package com.parkpay.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

private val Context.parkPayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "parkpay_preferences"
)

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val guidedTourCompleted: Boolean = false,
    val defaultCurrencyCode: String = "INR",
    val smsCaptureEnabled: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val lastLocalBackupAtMs: Long = 0L
)

@Singleton
class AppPreferencesRepository @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val GUIDED_TOUR_COMPLETED = booleanPreferencesKey("guided_tour_completed")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        val SMS_CAPTURE_ENABLED = booleanPreferencesKey("sms_capture_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val LAST_LOCAL_BACKUP_AT_MS = longPreferencesKey("last_local_backup_at_ms")
        val INSTALL_SALT = stringPreferencesKey("install_salt")
        val SENT_DUE_REMINDER_KEYS = stringSetPreferencesKey("sent_due_reminder_keys")
    }

    val settingsFlow: Flow<AppSettings> = context.parkPayDataStore.data.map { prefs ->
        AppSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            guidedTourCompleted = prefs[Keys.GUIDED_TOUR_COMPLETED] ?: false,
            defaultCurrencyCode = prefs[Keys.DEFAULT_CURRENCY] ?: "INR",
            smsCaptureEnabled = prefs[Keys.SMS_CAPTURE_ENABLED] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: false,
            lastLocalBackupAtMs = prefs[Keys.LAST_LOCAL_BACKUP_AT_MS] ?: 0L
        )
    }

    suspend fun getOrCreateInstallSalt(): String {
        val existing = context.parkPayDataStore.data.first()[Keys.INSTALL_SALT]
        if (!existing.isNullOrBlank()) return existing

        val randomBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val generated = randomBytes.joinToString("") { "%02x".format(it) }
        context.parkPayDataStore.edit { prefs ->
            prefs[Keys.INSTALL_SALT] = prefs[Keys.INSTALL_SALT] ?: generated
        }
        return context.parkPayDataStore.data.first()[Keys.INSTALL_SALT] ?: generated
    }

    suspend fun completeOnboarding(
        defaultCurrencyCode: String,
        smsCaptureEnabled: Boolean,
        notificationsEnabled: Boolean
    ) {
        context.parkPayDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = true
            prefs[Keys.DEFAULT_CURRENCY] = defaultCurrencyCode
            prefs[Keys.SMS_CAPTURE_ENABLED] = smsCaptureEnabled
            prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
        }
    }

    suspend fun setDefaultCurrency(currencyCode: String) {
        context.parkPayDataStore.edit { it[Keys.DEFAULT_CURRENCY] = currencyCode }
    }

    suspend fun setSmsCaptureEnabled(enabled: Boolean) {
        context.parkPayDataStore.edit { it[Keys.SMS_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.parkPayDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setGuidedTourCompleted(completed: Boolean) {
        context.parkPayDataStore.edit { it[Keys.GUIDED_TOUR_COMPLETED] = completed }
    }

    suspend fun setLastLocalBackupAtMs(timestampMs: Long) {
        context.parkPayDataStore.edit { it[Keys.LAST_LOCAL_BACKUP_AT_MS] = timestampMs }
    }

    suspend fun getSentDueReminderKeys(): Set<String> {
        return context.parkPayDataStore.data.first()[Keys.SENT_DUE_REMINDER_KEYS].orEmpty()
    }

    suspend fun recordSentDueReminderKeys(
        newKeys: Set<String>,
        activeCycleIds: Set<String>
    ) {
        context.parkPayDataStore.edit { prefs ->
            val current = prefs[Keys.SENT_DUE_REMINDER_KEYS].orEmpty()
            val retained = current.filterTo(mutableSetOf()) { key ->
                val cycleId = key.substringBefore('|')
                cycleId in activeCycleIds
            }
            retained.addAll(newKeys)
            prefs[Keys.SENT_DUE_REMINDER_KEYS] = retained
        }
    }

    suspend fun restoreSettings(
        defaultCurrencyCode: String,
        smsCaptureEnabled: Boolean,
        notificationsEnabled: Boolean,
        guidedTourCompleted: Boolean,
        lastLocalBackupAtMs: Long
    ) {
        context.parkPayDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = true
            prefs[Keys.DEFAULT_CURRENCY] = defaultCurrencyCode
            prefs[Keys.SMS_CAPTURE_ENABLED] = smsCaptureEnabled
            prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
            prefs[Keys.GUIDED_TOUR_COMPLETED] = guidedTourCompleted
            if (lastLocalBackupAtMs > 0L) {
                prefs[Keys.LAST_LOCAL_BACKUP_AT_MS] = lastLocalBackupAtMs
            }
        }
    }
}
