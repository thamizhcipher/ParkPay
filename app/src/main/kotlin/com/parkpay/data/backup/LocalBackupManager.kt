package com.parkpay.data.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import com.parkpay.BuildConfig
import com.parkpay.core.model.Account
import com.parkpay.core.model.AccountKind
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CardRule
import com.parkpay.core.model.CardTransaction
import com.parkpay.core.model.SetAsideTransfer
import com.parkpay.core.model.TransactionKind
import com.parkpay.core.model.TransactionSource
import com.parkpay.core.model.TransactionStatus
import com.parkpay.core.model.TransferCycleAllocation
import com.parkpay.data.preferences.AppPreferencesRepository
import com.parkpay.data.repository.LedgerBackupSnapshot
import com.parkpay.data.repository.ParkPayRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class BackupSettingsPayload(
    val defaultCurrencyCode: String = "INR",
    val smsCaptureEnabled: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val guidedTourCompleted: Boolean = true
)

data class LocalBackupDocument(
    val schemaVersion: Int = LocalBackupManager.CURRENT_SCHEMA_VERSION,
    val appVersion: String,
    val exportedAtMs: Long,
    val settings: BackupSettingsPayload,
    val snapshot: LedgerBackupSnapshot
)

enum class DetectedBackupOrigin {
    INTERNAL_FILE,
    DOWNLOADS_FOLDER,
    ON_DEVICE_DATABASE,
    USER_PICKED_FILE
}

data class DetectedLocalBackup(
    val origin: DetectedBackupOrigin,
    val sourceLabel: String,
    val exportedAtMs: Long,
    val cardCount: Int,
    val accountCount: Int,
    val transactionCount: Int,
    val transferCount: Int,
    val document: LocalBackupDocument
)

sealed interface BackupDetectionResult {
    data class Found(val backup: DetectedLocalBackup) : BackupDetectionResult
    data class NotFound(val reason: String) : BackupDetectionResult
}

data class BackupExportResult(
    val exportedAtMs: Long,
    val cardCount: Int,
    val accountCount: Int,
    val transactionCount: Int,
    val transferCount: Int,
    val savedToDownloads: Boolean,
    val customUriSaved: Boolean
)

/**
 * Handles offline local backup export, automatic on-device backup detection,
 * and atomic restore using JSON files without adding storage permissions.
 */
@Singleton
class LocalBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: ParkPayRepository,
    private val preferencesRepository: AppPreferencesRepository
) {
    suspend fun detectExistingLocalBackup(): BackupDetectionResult = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<DetectedLocalBackup>()

        readInternalBackupCandidate()?.let(candidates::add)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryLatestDownloadsBackupCandidate()?.let(candidates::add)
        }

        val bestFileCandidate = candidates.maxByOrNull { it.exportedAtMs }
        if (bestFileCandidate != null) {
            return@withContext BackupDetectionResult.Found(bestFileCandidate)
        }

        if (repository.hasExistingLedgerData()) {
            val snapshot = repository.exportLedgerSnapshot()
            val settings = preferencesRepository.settingsFlow.first()
            val inferredTimestamp = listOfNotNull(
                snapshot.transactions.maxOfOrNull { it.createdAtMs },
                snapshot.transfers.maxOfOrNull { it.createdAtMs },
                snapshot.cards.maxOfOrNull { it.createdAtMs },
                snapshot.accounts.maxOfOrNull { it.createdAtMs }
            ).maxOrNull() ?: System.currentTimeMillis()
            val doc = LocalBackupDocument(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                appVersion = BuildConfig.VERSION_NAME,
                exportedAtMs = inferredTimestamp,
                settings = BackupSettingsPayload(
                    defaultCurrencyCode = settings.defaultCurrencyCode,
                    smsCaptureEnabled = settings.smsCaptureEnabled,
                    notificationsEnabled = settings.notificationsEnabled,
                    guidedTourCompleted = true
                ),
                snapshot = snapshot
            )
            return@withContext BackupDetectionResult.Found(
                toDetectedBackup(
                    origin = DetectedBackupOrigin.ON_DEVICE_DATABASE,
                    sourceLabel = "On-device database",
                    document = doc
                )
            )
        }

        BackupDetectionResult.NotFound(
            "No automatic local backup was found on this install."
        )
    }

    suspend fun inspectBackupUri(uri: Uri): DetectedLocalBackup = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            require(bytes.size <= MAX_BACKUP_BYTES) { "Backup file exceeds 10 MB limit." }
            bytes.toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("Could not open selected backup file.")

        val document = decodeJson(raw)
        val displayName = resolveUriDisplayName(uri) ?: "Selected backup (.json)"
        toDetectedBackup(
            origin = DetectedBackupOrigin.USER_PICKED_FILE,
            sourceLabel = displayName,
            document = document
        )
    }

    suspend fun restoreBackup(backup: DetectedLocalBackup) = withContext(Dispatchers.IO) {
        if (backup.origin != DetectedBackupOrigin.ON_DEVICE_DATABASE) {
            repository.replaceLedgerFromBackup(backup.document.snapshot)
        }
        val settings = backup.document.settings
        preferencesRepository.restoreSettings(
            defaultCurrencyCode = settings.defaultCurrencyCode.ifBlank { "INR" },
            smsCaptureEnabled = settings.smsCaptureEnabled,
            notificationsEnabled = settings.notificationsEnabled,
            guidedTourCompleted = true,
            lastLocalBackupAtMs = backup.exportedAtMs
        )
        runCatching {
            writeInternalBackupFile(encodeJson(backup.document))
        }
    }

    suspend fun exportLocalBackup(customUri: Uri? = null): BackupExportResult = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val snapshot = repository.exportLedgerSnapshot()
        val settings = preferencesRepository.settingsFlow.first()
        val document = LocalBackupDocument(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            exportedAtMs = nowMs,
            settings = BackupSettingsPayload(
                defaultCurrencyCode = settings.defaultCurrencyCode,
                smsCaptureEnabled = settings.smsCaptureEnabled,
                notificationsEnabled = settings.notificationsEnabled,
                guidedTourCompleted = settings.guidedTourCompleted
            ),
            snapshot = snapshot
        )
        val json = encodeJson(document)
        writeInternalBackupFile(json)

        val savedToDownloads = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { saveToMediaStoreDownloads(json) }.getOrDefault(false)
        } else {
            false
        }

        val customUriSaved = if (customUri != null) {
            context.contentResolver.openOutputStream(customUri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: throw IllegalStateException("Could not write to selected location.")
            true
        } else {
            false
        }

        preferencesRepository.setLastLocalBackupAtMs(nowMs)

        BackupExportResult(
            exportedAtMs = nowMs,
            cardCount = snapshot.cards.size,
            accountCount = snapshot.accounts.size,
            transactionCount = snapshot.transactions.size,
            transferCount = snapshot.transfers.size,
            savedToDownloads = savedToDownloads,
            customUriSaved = customUriSaved
        )
    }

    internal fun encodeJson(document: LocalBackupDocument): String {
        val snapshot = document.snapshot
        val root = JSONObject().apply {
            put("schemaVersion", document.schemaVersion)
            put("appVersion", document.appVersion)
            put("exportedAtMs", document.exportedAtMs)
            put(
                "settings",
                JSONObject().apply {
                    put("defaultCurrencyCode", document.settings.defaultCurrencyCode)
                    put("smsCaptureEnabled", document.settings.smsCaptureEnabled)
                    put("notificationsEnabled", document.settings.notificationsEnabled)
                    put("guidedTourCompleted", document.settings.guidedTourCompleted)
                }
            )
            put("cards", JSONArray().apply {
                snapshot.cards.forEach { card ->
                    put(
                        JSONObject().apply {
                            put("id", card.id)
                            put("nickname", card.nickname)
                            putOpt("networkTag", card.networkTag)
                            putOpt("last4Hint", card.last4Hint)
                            put("statementDay", card.statementDay)
                            put("dueDay", card.dueDay)
                            put("colorArgb", card.colorArgb)
                            put("archived", card.archived)
                            put("createdAtMs", card.createdAtMs)
                        }
                    )
                }
            })
            put("cardRules", JSONArray().apply {
                snapshot.cardRules.forEach { rule ->
                    put(
                        JSONObject().apply {
                            put("id", rule.id)
                            put("cardId", rule.cardId)
                            putOpt("last4Hint", rule.last4Hint)
                            putOpt("senderToken", rule.senderToken)
                            put("enabled", rule.enabled)
                        }
                    )
                }
            })
            put("cardCycles", JSONArray().apply {
                snapshot.cardCycles.forEach { cycle ->
                    put(
                        JSONObject().apply {
                            put("id", cycle.id)
                            put("cardId", cycle.cardId)
                            put("cycleKey", cycle.cycleKey)
                            put("startEpochDay", cycle.startEpochDay)
                            put("billEpochDay", cycle.billEpochDay)
                            put("dueEpochDay", cycle.dueEpochDay)
                            put("isPaid", cycle.isPaid)
                            putOpt("paidAtMs", cycle.paidAtMs)
                        }
                    )
                }
            })
            put("accounts", JSONArray().apply {
                snapshot.accounts.forEach { account ->
                    put(
                        JSONObject().apply {
                            put("id", account.id)
                            put("nickname", account.nickname)
                            put("kind", account.kind.name)
                            put("defaultCurrency", account.defaultCurrency)
                            put("archived", account.archived)
                            put("createdAtMs", account.createdAtMs)
                        }
                    )
                }
            })
            put("transactions", JSONArray().apply {
                snapshot.transactions.forEach { tx ->
                    put(
                        JSONObject().apply {
                            put("id", tx.id)
                            putOpt("cardId", tx.cardId)
                            putOpt("cycleId", tx.cycleId)
                            put("kind", tx.kind.name)
                            put("amountMinor", tx.amountMinor)
                            put("currencyCode", tx.currencyCode)
                            put("merchant", tx.merchant)
                            put("source", tx.source.name)
                            put("status", tx.status.name)
                            putOpt("capturedLast4Hint", tx.capturedLast4Hint)
                            putOpt("dedupHash", tx.dedupHash)
                            put("note", tx.note)
                            put("occurredAtMs", tx.occurredAtMs)
                            put("createdAtMs", tx.createdAtMs)
                            put("skipAutoCover", tx.skipAutoCover)
                        }
                    )
                }
            })
            put("transfers", JSONArray().apply {
                snapshot.transfers.forEach { transfer ->
                    put(
                        JSONObject().apply {
                            put("id", transfer.id)
                            putOpt("fromAccountId", transfer.fromAccountId)
                            put("toAccountId", transfer.toAccountId)
                            put("totalAmountMinor", transfer.totalAmountMinor)
                            put("currencyCode", transfer.currencyCode)
                            put("note", transfer.note)
                            put("transferredAtMs", transfer.transferredAtMs)
                            put("createdAtMs", transfer.createdAtMs)
                            put("allocations", JSONArray().apply {
                                transfer.allocations.forEach { alloc ->
                                    put(
                                        JSONObject().apply {
                                            put("id", alloc.id)
                                            put("transferId", alloc.transferId)
                                            put("cardCycleId", alloc.cardCycleId)
                                            put("allocatedAmountMinor", alloc.allocatedAmountMinor)
                                            putOpt("targetTransactionId", alloc.targetTransactionId)
                                        }
                                    )
                                }
                            })
                        }
                    )
                }
            })
        }
        return root.toString(2)
    }

    internal fun decodeJson(raw: String): LocalBackupDocument {
        val root = JSONObject(raw)
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported ParkPay backup version ($schemaVersion)."
        }
        require(root.has("cards") && root.has("accounts")) {
            "This file does not look like a ParkPay local backup."
        }

        val settingsObj = root.optJSONObject("settings")
        val settings = BackupSettingsPayload(
            defaultCurrencyCode = settingsObj?.optString("defaultCurrencyCode", "INR")
                ?.ifBlank { "INR" } ?: "INR",
            smsCaptureEnabled = settingsObj?.optBoolean("smsCaptureEnabled", false) ?: false,
            notificationsEnabled = settingsObj?.optBoolean("notificationsEnabled", false) ?: false,
            guidedTourCompleted = settingsObj?.optBoolean("guidedTourCompleted", true) ?: true
        )

        val cards = root.optJSONArray("cards").toObjects { obj ->
            Card(
                id = obj.getString("id"),
                nickname = obj.getString("nickname"),
                networkTag = obj.optNullableString("networkTag"),
                last4Hint = obj.optNullableString("last4Hint"),
                statementDay = obj.getInt("statementDay"),
                dueDay = obj.getInt("dueDay"),
                colorArgb = obj.optLong("colorArgb", 0xFF0F5C4D),
                archived = obj.optBoolean("archived", false),
                createdAtMs = obj.optLong("createdAtMs", 0L)
            )
        }

        val cardRules = root.optJSONArray("cardRules").toObjects { obj ->
            CardRule(
                id = obj.getString("id"),
                cardId = obj.getString("cardId"),
                last4Hint = obj.optNullableString("last4Hint"),
                senderToken = obj.optNullableString("senderToken"),
                enabled = obj.optBoolean("enabled", true)
            )
        }

        val cardCycles = root.optJSONArray("cardCycles").toObjects { obj ->
            CardCycle(
                id = obj.getString("id"),
                cardId = obj.getString("cardId"),
                cycleKey = obj.getString("cycleKey"),
                startEpochDay = obj.getLong("startEpochDay"),
                billEpochDay = obj.getLong("billEpochDay"),
                dueEpochDay = obj.getLong("dueEpochDay"),
                isPaid = obj.optBoolean("isPaid", false),
                paidAtMs = if (obj.isNull("paidAtMs")) null else obj.optLong("paidAtMs")
            )
        }

        val accounts = root.optJSONArray("accounts").toObjects { obj ->
            Account(
                id = obj.getString("id"),
                nickname = obj.getString("nickname"),
                kind = enumValueOrThrow<AccountKind>(obj.getString("kind")),
                defaultCurrency = obj.optString("defaultCurrency", "INR").ifBlank { "INR" },
                archived = obj.optBoolean("archived", false),
                createdAtMs = obj.optLong("createdAtMs", 0L)
            )
        }

        val transactions = root.optJSONArray("transactions").toObjects { obj ->
            CardTransaction(
                id = obj.getString("id"),
                cardId = obj.optNullableString("cardId"),
                cycleId = obj.optNullableString("cycleId"),
                kind = enumValueOrThrow<TransactionKind>(obj.getString("kind")),
                amountMinor = obj.getLong("amountMinor"),
                currencyCode = obj.optString("currencyCode", "INR").ifBlank { "INR" },
                merchant = obj.optString("merchant", ""),
                source = enumValueOrThrow<TransactionSource>(obj.getString("source")),
                status = enumValueOrThrow<TransactionStatus>(obj.getString("status")),
                capturedLast4Hint = obj.optNullableString("capturedLast4Hint"),
                dedupHash = obj.optNullableString("dedupHash"),
                note = obj.optString("note", ""),
                occurredAtMs = obj.getLong("occurredAtMs"),
                createdAtMs = obj.optLong("createdAtMs", obj.getLong("occurredAtMs")),
                skipAutoCover = obj.optBoolean("skipAutoCover", false)
            )
        }

        val transfers = root.optJSONArray("transfers").toObjects { obj ->
            val transferId = obj.getString("id")
            val allocations = obj.optJSONArray("allocations").toObjects { allocObj ->
                TransferCycleAllocation(
                    id = allocObj.getString("id"),
                    transferId = allocObj.optString("transferId", transferId).ifBlank { transferId },
                    cardCycleId = allocObj.getString("cardCycleId"),
                    allocatedAmountMinor = allocObj.getLong("allocatedAmountMinor"),
                    targetTransactionId = allocObj.optNullableString("targetTransactionId")
                )
            }
            SetAsideTransfer(
                id = transferId,
                fromAccountId = obj.optNullableString("fromAccountId"),
                toAccountId = obj.getString("toAccountId"),
                totalAmountMinor = obj.getLong("totalAmountMinor"),
                currencyCode = obj.optString("currencyCode", "INR").ifBlank { "INR" },
                note = obj.optString("note", ""),
                transferredAtMs = obj.getLong("transferredAtMs"),
                createdAtMs = obj.optLong("createdAtMs", obj.getLong("transferredAtMs")),
                allocations = allocations
            )
        }

        return LocalBackupDocument(
            schemaVersion = schemaVersion,
            appVersion = root.optString("appVersion", "1.0"),
            exportedAtMs = root.optLong("exportedAtMs", 0L),
            settings = settings,
            snapshot = LedgerBackupSnapshot(
                cards = cards,
                cardRules = cardRules,
                cardCycles = cardCycles,
                accounts = accounts,
                transactions = transactions,
                transfers = transfers
            )
        )
    }

    private fun readInternalBackupCandidate(): DetectedLocalBackup? {
        val file = internalBackupFile()
        if (!file.exists() || !file.isFile || file.length() > MAX_BACKUP_BYTES) return null
        return runCatching {
            val doc = decodeJson(file.readText(Charsets.UTF_8))
            toDetectedBackup(
                origin = DetectedBackupOrigin.INTERNAL_FILE,
                sourceLabel = "App backup storage",
                document = doc
            )
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryLatestDownloadsBackupCandidate(): DetectedLocalBackup? {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME
        )
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("parkpay_backup%.json")
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        return runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: BACKUP_FILE_NAME
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val parsed = runCatching {
                        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                            val bytes = stream.readBytes()
                            if (bytes.size > MAX_BACKUP_BYTES) return@runCatching null
                            bytes.toString(Charsets.UTF_8)
                        } ?: return@runCatching null
                        decodeJson(raw)
                    }.getOrNull()
                    if (parsed != null) {
                        return@use toDetectedBackup(
                            origin = DetectedBackupOrigin.DOWNLOADS_FOLDER,
                            sourceLabel = "Downloads/ParkPay ($displayName)",
                            document = parsed
                        )
                    }
                }
                null
            }
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStoreDownloads(json: String): Boolean {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBDIR"

        // Remove any previous app-owned ParkPay latest backup so Downloads/ParkPay stays tidy.
        runCatching {
            resolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(BACKUP_FILE_NAME)
            )
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, BACKUP_FILE_NAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return false
            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)
            true
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun writeInternalBackupFile(json: String) {
        val target = internalBackupFile()
        val dir = target.parentFile ?: return
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val tmp = File(dir, "$BACKUP_FILE_NAME.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun internalBackupFile(): File {
        return File(File(context.filesDir, BACKUP_DIR_NAME), BACKUP_FILE_NAME)
    }

    private fun resolveUriDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun toDetectedBackup(
        origin: DetectedBackupOrigin,
        sourceLabel: String,
        document: LocalBackupDocument
    ): DetectedLocalBackup {
        return DetectedLocalBackup(
            origin = origin,
            sourceLabel = sourceLabel,
            exportedAtMs = document.exportedAtMs,
            cardCount = document.snapshot.cards.size,
            accountCount = document.snapshot.accounts.size,
            transactionCount = document.snapshot.transactions.size,
            transferCount = document.snapshot.transfers.size,
            document = document
        )
    }

    private inline fun <T> JSONArray?.toObjects(mapper: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                add(mapper(obj))
            }
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (isNull(key)) return null
        val value = optString(key, "")
        return value.takeIf { it.isNotEmpty() }
    }

    private inline fun <reified E : Enum<E>> enumValueOrThrow(raw: String): E {
        return enumValues<E>().firstOrNull { it.name == raw }
            ?: throw IllegalArgumentException("Invalid value '$raw' for ${E::class.simpleName}")
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val BACKUP_DIR_NAME = "backups"
        const val BACKUP_FILE_NAME = "parkpay_backup_latest.json"
        const val DOWNLOADS_SUBDIR = "ParkPay"
        private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024
    }
}
