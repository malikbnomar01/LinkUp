package com.example.ui.screens.premium.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun RemoteSharingScreen(
    allFiles: List<FileItem>,
    onCreateProtectedBundle: suspend (List<FileItem>, String, String?) -> ToolResult<ArchiveInspection>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {}
) {
    val context = LocalContext.current
    val unifiedShareHandler = LocalUnifiedShareHandler.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()
    val utilityEngine = remember { FileUtilityEngine() }

    val selectable = remember(allFiles, externalSearchQuery, externalTypeFilter) {
        allFiles.filter { !it.isDirectory && UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }
    val selectedFiles = remember { mutableStateListOf<FileItem>() }

    var passwordProtect by remember { mutableStateOf(true) }
    var bundlePassword by remember { mutableStateOf("") }
    var bundleName by remember { mutableStateOf("LinkUp_Share_${System.currentTimeMillis() % 10000}.zip") }
    var isBundling by remember { mutableStateOf(false) }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Protected Share & Package",
        icon = Icons.Default.Public,
        iconBg = Color(0xFF0D9488),
        subtitle = "Package files into encrypted ZIPs, generate SHA-256 verification QR & share via Android Share Sheet",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("remote_sharing_screen"),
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
                            Text("1. Select Files to Share (${selectedFiles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            GlassmorphicBadge(text = StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes }), badgeColor = primaryColor)
                        }

                        if (selectable.isEmpty() && allFiles.any { !it.isDirectory } && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                                testTag = "remote_sharing_search_empty_state"
                            )
                        } else {
                            LazyColumn(modifier = Modifier.height(160.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(selectable.take(60), key = { it.path }) { f ->
                                    val checked = selectedFiles.any { it.path == f.path }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { if (checked) selectedFiles.removeAll { it.path == f.path } else selectedFiles.add(f) }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { chk -> if (chk) selectedFiles.add(f) else selectedFiles.removeAll { it.path == f.path } },
                                            colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                        )
                                        Text(f.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text("2. Direct Share or Encrypted Package", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                        OutlinedButton(
                            onClick = {
                                if (selectedFiles.isEmpty()) {
                                    onShowMessage("Select at least one file to share directly.")
                                    return@OutlinedButton
                                }
                                val handler = unifiedShareHandler
                                if (handler != null) {
                                    handler(selectedFiles.toList())
                                } else {
                                    when (val r = ShareHelper.shareFiles(context, selectedFiles.toList())) {
                                        is ShareActionResult.Launched -> onShowMessage(r.message)
                                        is ShareActionResult.Failure -> onShowMessage(r.error)
                                    }
                                }
                            },
                            enabled = selectedFiles.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share Selected Files via Android Sheet", fontWeight = FontWeight.Bold)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Encrypt Package with AES-256 ZIP Password", fontSize = 12.sp)
                            }
                            Switch(checked = passwordProtect, onCheckedChange = { passwordProtect = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor))
                        }

                        OutlinedTextField(
                            value = bundleName,
                            onValueChange = { bundleName = it },
                            label = { Text("Package Filename (.zip)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (passwordProtect) {
                            OutlinedTextField(
                                value = bundlePassword,
                                onValueChange = { bundlePassword = it },
                                label = { Text("Package Password (optional or required for AES-256)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isBundling) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                        } else {
                            Button(
                                onClick = {
                                    if (selectedFiles.isEmpty()) {
                                        onShowMessage("Select at least one file.")
                                        return@Button
                                    }
                                    if (passwordProtect && bundlePassword.isBlank()) {
                                        onShowMessage("Enter an archive password or turn off encryption.")
                                        return@Button
                                    }
                                    isBundling = true
                                    successMsg = null
                                    errorMsg = null
                                    outputFile = null
                                    qrBitmap = null
                                    scope.launch {
                                        val pwd = bundlePassword.takeIf { passwordProtect && it.isNotBlank() }
                                        when (val res = onCreateProtectedBundle(selectedFiles.toList(), bundleName, pwd)) {
                                            is ToolResult.Success -> {
                                                val zipFile = res.outputFile
                                                outputFile = zipFile
                                                successMsg = res.message
                                                if (zipFile != null && zipFile.exists()) {
                                                    val sha = utilityEngine.computeDigest(zipFile, "SHA-256")
                                                    qrBitmap = ShareHelper.generateQrCodeBitmap(
                                                        "LINKUP|FILE=${zipFile.name}|SIZE=${zipFile.length()}|SHA256=$sha"
                                                    )
                                                }
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                errorMsg = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                        isBundling = false
                                    }
                                },
                                enabled = selectedFiles.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().testTag("send_remote_share_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Build Protected Share ZIP & Integrity QR", fontWeight = FontWeight.Bold)
                            }
                        }

                        val currentQr = qrBitmap
                        if (currentQr != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = currentQr.asImageBitmap(),
                                    contentDescription = "SHA-256 verification QR code",
                                    modifier = Modifier.size(150.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("SHA-256 Verification QR", fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)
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
