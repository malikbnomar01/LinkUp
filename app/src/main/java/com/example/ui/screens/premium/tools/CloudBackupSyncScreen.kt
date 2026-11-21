package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ExternalStorageAccount
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CloudBackupSyncScreen(
    storageRootPath: String,
    externalAccounts: List<ExternalStorageAccount>,
    onCreateBackupArchive: suspend (List<String>, String, String?) -> ToolResult<ArchiveInspection>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val candidateFolders = remember(storageRootPath, externalAccounts) {
        val standard = listOf("Documents", "Pictures", "Download", "DCIM", "Music")
            .map { File(storageRootPath, it) }
            .filter { it.exists() && it.isDirectory }
        val mounted = externalAccounts.map { File(it.mountedPath) }.filter { it.exists() }
        (standard + mounted).distinctBy { it.absolutePath }
    }

    val selectedPaths = remember(candidateFolders) {
        mutableStateListOf<String>().apply {
            candidateFolders.firstOrNull()?.let { add(it.absolutePath) }
        }
    }

    var backupName by remember { mutableStateOf("LinkUp_Backup_${System.currentTimeMillis() % 100000}.zip") }
    var encryptWithPassword by remember { mutableStateOf(false) }
    var backupPassword by remember { mutableStateOf("") }
    var isBackingUp by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Backup & Snapshot",
        icon = Icons.Default.CloudSync,
        iconBg = Color(0xFF0284C7),
        subtitle = "Create real encrypted ZIP snapshots of your storage & mounted folders",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("cloud_backup_sync_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Mounted Locations (${externalAccounts.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            GlassmorphicBadge(text = "LOCAL + OTG", badgeColor = Color(0xFF10B981))
                        }
                        if (externalAccounts.isEmpty()) {
                            Text(
                                "No external cloud/USB mount paths added yet. You can add mounted paths in Explore or back up your shared storage folders below.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            externalAccounts.forEach { acc ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Storage, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("${acc.provider}: ${acc.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(acc.mountedPath, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. Select Existing Folders for Backup (${selectedPaths.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                        if (candidateFolders.isEmpty()) {
                            Text("No accessible folders found under $storageRootPath.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            candidateFolders.forEach { dir ->
                                val path = dir.absolutePath
                                val checked = selectedPaths.contains(path)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { if (checked) selectedPaths.remove(path) else selectedPaths.add(path) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { chk -> if (chk) selectedPaths.add(path) else selectedPaths.remove(path) },
                                        colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                    )
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = primaryColor, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dir.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(path, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Backup Archive Settings", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                        OutlinedTextField(
                            value = backupName,
                            onValueChange = { backupName = it },
                            label = { Text("Backup ZIP Filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("AES-256 Password Protection", fontSize = 12.sp)
                            }
                            Switch(checked = encryptWithPassword, onCheckedChange = { encryptWithPassword = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor))
                        }
                        if (encryptWithPassword) {
                            OutlinedTextField(
                                value = backupPassword,
                                onValueChange = { backupPassword = it },
                                label = { Text("Backup Encryption Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isBackingUp) {
                            Text("Archiving & compressing selected folders...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                        } else {
                            Button(
                                onClick = {
                                    if (selectedPaths.isEmpty()) {
                                        onShowMessage("Select at least one folder to back up.")
                                        return@Button
                                    }
                                    if (encryptWithPassword && backupPassword.isBlank()) {
                                        onShowMessage("Enter an encryption password or disable password protection.")
                                        return@Button
                                    }
                                    isBackingUp = true
                                    successMsg = null
                                    errorMsg = null
                                    outputFile = null
                                    scope.launch {
                                        val pwd = backupPassword.takeIf { encryptWithPassword && it.isNotBlank() }
                                        when (val res = onCreateBackupArchive(selectedPaths.toList(), backupName, pwd)) {
                                            is ToolResult.Success -> {
                                                successMsg = res.message
                                                outputFile = res.outputFile
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                errorMsg = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                        isBackingUp = false
                                    }
                                },
                                enabled = selectedPaths.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().testTag("start_cloud_backup_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Create Backup ZIP Snapshot", fontWeight = FontWeight.Bold)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = successMsg,
                            errorMessage = errorMsg,
                            outputFile = outputFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }
}
