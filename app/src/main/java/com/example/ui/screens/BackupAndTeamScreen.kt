package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.DriveBackupFile
import com.example.data.model.UserRole
import com.example.data.model.Workshop
import com.example.data.model.WorkshopInvite
import com.example.data.model.WorkshopMember
import com.example.ui.components.ConfirmActionDialog

@Composable
fun BackupAndTeamScreen(
  workshop: Workshop,
  workersCount: Int,
  ratesCount: Int,
  productionCount: Int,
  paymentsCount: Int,
  teamMembers: List<WorkshopMember>,
  sentInvites: List<WorkshopInvite>,
  isDriveConnected: Boolean,
  isDriveBusy: Boolean,
  driveBackups: List<DriveBackupFile>,
  onConnectDrive: () -> Unit,
  onManualBackup: () -> Unit,
  onRefreshBackups: () -> Unit,
  onRestoreBackup: (DriveBackupFile) -> Unit,
  onExportLocalJson: () -> Unit,
  onOpenInviteSheet: () -> Unit,
  onToggleMemberActive: (WorkshopMember, Boolean) -> Unit,
  onRevokeInvite: (String) -> Unit,
) {
  var pendingRestoreFile by remember { mutableStateOf<DriveBackupFile?>(null) }
  var showBackupConfirm by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // -------------------------------------------------------------------------
    // Section 1: Manual Google Drive Cloud Backup & Restore
    // -------------------------------------------------------------------------
    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text("Google Drive Cloud Backup", style = MaterialTheme.typography.titleLarge)
          Text(
            text =
              "Manual backup saves a complete snapshot of $workersCount workers, $ratesCount rates, $productionCount production entries, and $paymentsCount payments into 'StitchLedger Backups' on your Google Drive.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val lastBackupLabel =
            if (workshop.lastBackupIso.isNotBlank()) "Last backup: ${workshop.lastBackupIso}"
            else "No Drive backup uploaded yet"
          Text(
            text = lastBackupLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = {
                if (isDriveConnected) showBackupConfirm = true else onConnectDrive()
              },
              enabled = !isDriveBusy,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              if (isDriveBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Working...", maxLines = 1, softWrap = false)
              } else {
                Icon(
                  imageVector = Icons.Outlined.CloudUpload,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = if (isDriveConnected) "Back Up to Drive" else "Connect Google Drive",
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (isDriveConnected) {
              OutlinedButton(
                onClick = onRefreshBackups,
                enabled = !isDriveBusy,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = RoundedCornerShape(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Refresh,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Refresh Drive List", maxLines = 1, softWrap = false)
              }
            }
            OutlinedButton(
              onClick = onExportLocalJson,
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Save Local JSON", maxLines = 1, softWrap = false)
            }
          }

          if (isDriveConnected) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text("Saved Drive Snapshots", style = MaterialTheme.typography.titleMedium)
            if (driveBackups.isEmpty()) {
              Text(
                text = "No backup snapshots found in 'StitchLedger Backups' yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              driveBackups.forEachIndexed { idx, file ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(file.name, style = MaterialTheme.typography.bodyLarge)
                    val sizeKb =
                      file.size.toLongOrNull()?.let { "${(it / 1024).coerceAtLeast(1)} KB" } ?: ""
                    Text(
                      text = "${file.modifiedTime.take(19).replace('T', ' ')} · $sizeKb",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  OutlinedButton(
                    onClick = { pendingRestoreFile = file },
                    enabled = !isDriveBusy,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.CloudDownload,
                      contentDescription = null,
                      modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", maxLines = 1, softWrap = false)
                  }
                }
              }
            }
          }
        }
      }
    }

    // -------------------------------------------------------------------------
    // Section 2: Multi-User Roles & Access
    // -------------------------------------------------------------------------
    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Multi-User Team & Access", style = MaterialTheme.typography.titleLarge)
              Text(
                text = "Workshop Code: ${workshop.inviteCode}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = onOpenInviteSheet,
              modifier = Modifier.heightIn(min = 44.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.PersonAdd,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Invite", maxLines = 1, softWrap = false)
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outline)
          Text("Active & Registered Users", style = MaterialTheme.typography.titleMedium)

          teamMembers.forEachIndexed { idx, member ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            val memberRole = UserRole.fromString(member.role)
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(member.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "${memberRole.label} · ${member.email}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (memberRole != UserRole.OWNER) {
                Switch(
                  checked = member.active,
                  onCheckedChange = { checked -> onToggleMemberActive(member, checked) },
                )
              }
            }
          }

          if (sentInvites.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text("Pending Invitations", style = MaterialTheme.typography.titleMedium)
            sentInvites.forEachIndexed { idx, invite ->
              if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(invite.displayName, style = MaterialTheme.typography.bodyLarge)
                  Text(
                    text = "${UserRole.fromString(invite.role).label} · ${invite.email}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = { onRevokeInvite(invite.id) },
                  modifier = Modifier.size(44.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove invite",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showBackupConfirm) {
    ConfirmActionDialog(
      title = "Upload Backup to Google Drive?",
      message =
        "Create a manual JSON backup snapshot of ${workshop.name} ($workersCount workers, $productionCount production entries, $paymentsCount payments) in your Google Drive?",
      confirmLabel = "Back Up Now",
      onConfirm = {
        showBackupConfirm = false
        onManualBackup()
      },
      onDismiss = { showBackupConfirm = false },
    )
  }

  pendingRestoreFile?.let { file ->
    ConfirmActionDialog(
      title = "Restore Workshop From Drive?",
      message =
        "Restoring '${file.name}' will replace current workers, piece rates, production logs, and payment records in ${workshop.name} with the contents of this backup snapshot. This cannot be undone.",
      confirmLabel = "Restore Backup",
      isDestructive = true,
      onConfirm = {
        pendingRestoreFile = null
        onRestoreBackup(file)
      },
      onDismiss = { pendingRestoreFile = null },
    )
  }
}
