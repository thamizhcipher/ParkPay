package com.parkpay.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.parkpay.data.backup.DetectedBackupOrigin
import com.parkpay.data.backup.DetectedLocalBackup
import com.parkpay.ui.LocalBackupCheckState
import com.parkpay.ui.theme.ObsidianColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BACKUP_OPEN_MIME_TYPES = arrayOf(
    "application/json",
    "text/plain",
    "application/octet-stream"
)

fun formatBackupTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "Unknown date"
    val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    return fmt.format(Date(epochMs))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalBackupRestoreSheet(
    backupCheckState: LocalBackupCheckState,
    onRetryCheck: () -> Unit,
    onPickBackupFile: (Uri) -> Unit,
    onConfirmRestore: (DetectedLocalBackup) -> Unit,
    onDismiss: () -> Unit
) {
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickBackupFile(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Rounded.Restore,
                    tint = ObsidianColors.Platinum,
                    backgroundColor = ObsidianColors.SurfaceHigh,
                    borderColor = ObsidianColors.OutlineVariant
                )
                Column {
                    Text(
                        text = "Restore local backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.Platinum
                    )
                    Text(
                        text = "On-device check · Zero cloud upload",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }

            BackupCheckStatusPanel(
                backupCheckState = backupCheckState,
                isOverwriteWarning = false,
                onRetryCheck = onRetryCheck,
                onPickFileClick = { openDocumentLauncher.launch(BACKUP_OPEN_MIME_TYPES) },
                onConfirmRestore = onConfirmRestore,
                onDismiss = onDismiss
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalBackupManageSheet(
    lastBackupAtMs: Long,
    isExportingBackup: Boolean,
    backupCheckState: LocalBackupCheckState,
    onSaveBackupToDevice: () -> Unit,
    onSaveBackupToUri: (Uri) -> Unit,
    onPickRestoreFile: (Uri) -> Unit,
    onConfirmRestore: (DetectedLocalBackup) -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onSaveBackupToUri(uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickRestoreFile(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianColors.SurfaceCard,
        contentColor = ObsidianColors.Platinum
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Rounded.Backup,
                    tint = ObsidianColors.Platinum,
                    backgroundColor = ObsidianColors.SurfaceHigh,
                    borderColor = ObsidianColors.OutlineVariant
                )
                Column {
                    Text(
                        text = "Local backup & restore",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObsidianColors.Platinum
                    )
                    Text(
                        text = if (lastBackupAtMs > 0L) {
                            "Last saved: ${formatBackupTimestamp(lastBackupAtMs)}"
                        } else {
                            "No local backup saved yet"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }

            Text(
                text = "Exports your cards, SMS matching rules, cycles, accounts, and ledger entries to a local .json file on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.Muted
            )

            PlatinumPrimaryButton(
                text = if (isExportingBackup) "Saving backup..." else "Save backup to device",
                onClick = { if (!isExportingBackup) onSaveBackupToDevice() },
                icon = Icons.Rounded.Backup,
                modifier = Modifier.fillMaxWidth(),
                height = 44.dp
            )

            ObsidianSecondaryButton(
                text = "Export .json to chosen folder",
                onClick = {
                    val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                    createDocumentLauncher.launch("parkpay_backup_$datePart.json")
                },
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 42.dp
            )

            HorizontalDivider(thickness = 1.dp, color = ObsidianColors.OutlineVariant)

            Text(
                text = "Restore from a previous backup",
                style = MaterialTheme.typography.titleSmall,
                color = ObsidianColors.Platinum
            )

            if (backupCheckState is LocalBackupCheckState.Idle) {
                ObsidianSecondaryButton(
                    text = "Choose backup file (.json)",
                    onClick = { openDocumentLauncher.launch(BACKUP_OPEN_MIME_TYPES) },
                    icon = Icons.Rounded.Restore,
                    modifier = Modifier.fillMaxWidth(),
                    height = 42.dp
                )
            } else {
                BackupCheckStatusPanel(
                    backupCheckState = backupCheckState,
                    isOverwriteWarning = true,
                    onRetryCheck = onRetryCheck,
                    onPickFileClick = { openDocumentLauncher.launch(BACKUP_OPEN_MIME_TYPES) },
                    onConfirmRestore = onConfirmRestore,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun BackupCheckStatusPanel(
    backupCheckState: LocalBackupCheckState,
    isOverwriteWarning: Boolean,
    onRetryCheck: () -> Unit,
    onPickFileClick: () -> Unit,
    onConfirmRestore: (DetectedLocalBackup) -> Unit,
    onDismiss: () -> Unit
) {
    when (backupCheckState) {
        LocalBackupCheckState.Idle,
        LocalBackupCheckState.Checking -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow,
                border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = ObsidianColors.Success,
                        strokeWidth = 2.dp
                    )
                    Column {
                        Text(
                            text = "Checking for local backup data...",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.Platinum
                        )
                        Text(
                            text = "Scanning app storage & Downloads/ParkPay",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Muted
                        )
                    }
                }
            }
        }

        is LocalBackupCheckState.Found -> {
            val backup = backupCheckState.backup
            val heading = when (backup.origin) {
                DetectedBackupOrigin.USER_PICKED_FILE -> "Backup file verified"
                DetectedBackupOrigin.ON_DEVICE_DATABASE -> "Old ledger data found"
                DetectedBackupOrigin.INTERNAL_FILE,
                DetectedBackupOrigin.DOWNLOADS_FOLDER -> "Old backup data found"
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow,
                border = BorderStroke(1.dp, ObsidianColors.Success.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(
                            icon = Icons.Rounded.CheckCircle,
                            tint = ObsidianColors.OnSuccessContainer,
                            backgroundColor = ObsidianColors.SuccessContainer,
                            size = 34.dp,
                            iconSize = 18.dp,
                            borderColor = ObsidianColors.Success.copy(alpha = 0.3f)
                        )
                        Column {
                            Text(
                                text = heading,
                                style = MaterialTheme.typography.titleSmall,
                                color = ObsidianColors.Platinum
                            )
                            Text(
                                text = "${backup.sourceLabel} · ${formatBackupTimestamp(backup.exportedAtMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Muted
                            )
                        }
                    }

                    Text(
                        text = "${backup.cardCount} cards · ${backup.accountCount} accounts · " +
                            "${backup.transactionCount} entries · ${backup.transferCount} transfers",
                        style = tabularStyle(MaterialTheme.typography.bodySmall),
                        color = ObsidianColors.Success
                    )

                    if (isOverwriteWarning) {
                        Text(
                            text = "Restoring replaces the current ledger with this backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Warning
                        )
                    }
                }
            }

            PlatinumPrimaryButton(
                text = if (isOverwriteWarning) "Restore & replace data" else "Restore backup data",
                onClick = { onConfirmRestore(backup) },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )

            ObsidianSecondaryButton(
                text = "Choose another .json file",
                onClick = onPickFileClick,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 42.dp
            )
        }

        is LocalBackupCheckState.NotFound -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow,
                border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(
                            icon = Icons.Rounded.Info,
                            tint = ObsidianColors.OnWarningContainer,
                            backgroundColor = ObsidianColors.WarningContainer,
                            size = 34.dp,
                            iconSize = 18.dp,
                            borderColor = ObsidianColors.Warning.copy(alpha = 0.3f)
                        )
                        Text(
                            text = "No old backup data found",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.Platinum
                        )
                    }
                    Text(
                        text = "No automatic ParkPay backup was found on this install. If you exported a .json backup before reinstalling (e.g. in Downloads/ParkPay), pick it below — or start fresh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }

            PlatinumPrimaryButton(
                text = "Choose backup file (.json)",
                onClick = onPickFileClick,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )

            ObsidianSecondaryButton(
                text = if (isOverwriteWarning) "Cancel" else "Start fresh",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 42.dp
            )
        }

        LocalBackupCheckState.Restoring -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow,
                border = BorderStroke(1.dp, ObsidianColors.OutlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = ObsidianColors.Success,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "Restoring your cards, cycles & ledger...",
                        style = MaterialTheme.typography.titleSmall,
                        color = ObsidianColors.Platinum
                    )
                }
            }
        }

        is LocalBackupCheckState.Error -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.SurfaceLow,
                border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(
                            icon = Icons.Rounded.Warning,
                            tint = ObsidianColors.OnWarningContainer,
                            backgroundColor = ObsidianColors.WarningContainer,
                            size = 34.dp,
                            iconSize = 18.dp
                        )
                        Text(
                            text = "Backup could not be read",
                            style = MaterialTheme.typography.titleSmall,
                            color = ObsidianColors.Platinum
                        )
                    }
                    Text(
                        text = backupCheckState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Muted
                    )
                }
            }

            PlatinumPrimaryButton(
                text = "Choose backup file (.json)",
                onClick = onPickFileClick,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                height = 44.dp
            )

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onRetryCheck) {
                    Text("Check again", color = ObsidianColors.Platinum)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = ObsidianColors.Muted)
                }
            }
        }
    }
}
