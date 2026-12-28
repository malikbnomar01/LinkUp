package com.example.sharecore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sharecore.ConflictResolution
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferConflict

/**
 * Shared confirmation dialog preventing silent overwrites of existing files or folders
 * inside Linkup/received for both LinkUp Share and Remote Share.
 */
@Composable
fun TransferConflictDialog(
    conflicts: List<TransferConflict>,
    accent: Color,
    onAccent: Color,
    onResolve: (ConflictResolution) -> Unit
) {
    if (conflicts.isEmpty()) return

    AlertDialog(
        onDismissRequest = { onResolve(ConflictResolution.CANCEL) },
        icon = {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Existing items found",
                tint = Color(0xFFF59E0B),
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = if (conflicts.size == 1) "Item already exists" else "${conflicts.size} items already exist",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose how to save matching files or folders in Linkup/received:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                conflicts.take(4).forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (c.isFolder) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = c.displayName,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (conflicts.size > 4) {
                    Text(
                        text = "+${conflicts.size - 4} more",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onResolve(ConflictResolution.KEEP_BOTH) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("conflict_keep_both_btn")
                ) {
                    Text("Keep Both", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { onResolve(ConflictResolution.OVERWRITE) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("conflict_overwrite_btn")
                ) {
                    Text("Overwrite", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    onClick = { onResolve(ConflictResolution.CANCEL) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("conflict_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        },
        modifier = Modifier.testTag("transfer_conflict_dialog")
    )
}

@Composable
fun InsufficientStorageBanner(
    requiredBytes: Long,
    availableBytes: Long,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Low storage warning",
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Not enough space: needs ${ShareFormatters.formatBytes(requiredBytes)}, ${ShareFormatters.formatBytes(availableBytes)} available.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
