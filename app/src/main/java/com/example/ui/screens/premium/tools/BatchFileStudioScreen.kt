package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch

enum class BatchOperationType {
    RENAME_PATTERN,
    SEARCH_REPLACE,
    BATCH_MOVE_COPY,
    BATCH_ORGANIZE
}

data class PlannedChange(
    val file: FileItem,
    val oldName: String,
    val newName: String,
    val isConflict: Boolean,
    val conflictReason: String = ""
)

@Composable
fun BatchFileStudioScreen(
    allFiles: List<FileItem>,
    onBatchRename: suspend (
        items: List<FileItem>,
        findText: String,
        replaceWith: String,
        prefix: String,
        suffix: String,
        sequential: Boolean
    ) -> ToolResult<Int>,
    onBatchMoveOrCopy: suspend (List<FileItem>, String, Boolean) -> ToolResult<Int>,
    onBatchOrganize: suspend (List<FileItem>) -> ToolResult<Int>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()
    val utilityEngine = remember { FileUtilityEngine() }

    val selectableFiles = remember(allFiles, externalSearchQuery, externalTypeFilter) {
        allFiles.filter { !it.isDirectory && UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }

    var operationType by remember { mutableStateOf(BatchOperationType.RENAME_PATTERN) }
    var prefixText by remember { mutableStateOf("Batch_") }
    var suffixText by remember { mutableStateOf("") }
    var useSequential by remember { mutableStateOf(true) }
    var searchStr by remember { mutableStateOf("") }
    var replaceStr by remember { mutableStateOf("") }
    var destinationFolder by remember { mutableStateOf("Documents") }
    var moveInsteadOfCopy by remember { mutableStateOf(true) }

    val selectedFiles = remember { mutableStateListOf<FileItem>() }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var isExecuting by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val proposedChanges = remember(
        operationType,
        prefixText,
        suffixText,
        useSequential,
        searchStr,
        replaceStr,
        destinationFolder,
        selectedFiles.toList()
    ) {
        when (operationType) {
            BatchOperationType.RENAME_PATTERN -> {
                utilityEngine.buildBatchRenamePreview(
                    files = selectedFiles,
                    findText = "",
                    replaceWith = "",
                    prefix = prefixText,
                    suffix = suffixText,
                    useSequentialNumbering = useSequential
                ).map {
                    PlannedChange(
                        file = it.original,
                        oldName = it.original.name,
                        newName = it.newName,
                        isConflict = it.willConflict,
                        conflictReason = if (it.willConflict) "Target filename already exists or conflicts in batch" else ""
                    )
                }
            }
            BatchOperationType.SEARCH_REPLACE -> {
                utilityEngine.buildBatchRenamePreview(
                    files = selectedFiles,
                    findText = searchStr,
                    replaceWith = replaceStr,
                    prefix = "",
                    suffix = "",
                    useSequentialNumbering = false
                ).map {
                    PlannedChange(
                        file = it.original,
                        oldName = it.original.name,
                        newName = it.newName,
                        isConflict = it.willConflict,
                        conflictReason = if (it.willConflict) "Target filename already exists or conflicts in batch" else ""
                    )
                }
            }
            BatchOperationType.BATCH_MOVE_COPY -> {
                selectedFiles.map { f ->
                    PlannedChange(f, f.name, "${destinationFolder.trim().trimEnd('/')}/${f.name}", false)
                }
            }
            BatchOperationType.BATCH_ORGANIZE -> {
                selectedFiles.map { f ->
                    PlannedChange(f, f.name, "${f.category.name.lowercase().replaceFirstChar { it.uppercase() }}/${f.name}", false)
                }
            }
        }
    }

    ToolPageLayout(
        title = "Batch File Studio",
        icon = Icons.Default.DriveFileMove,
        iconBg = Color(0xFF6366F1),
        subtitle = "Bulk rename with conflict check, batch move/copy & category auto-organizer",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("batch_file_studio_screen"),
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
                            Text("Selected (${selectedFiles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            Text(StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes }), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                val existingPaths = selectedFiles.map { it.path }.toSet()
                                selectedFiles.addAll(selectableFiles.filter { it.path !in existingPaths }.take(50))
                            }) {
                                Text("Select Shown", fontSize = 11.sp)
                            }
                            TextButton(onClick = { selectedFiles.clear() }) {
                                Text("Clear", fontSize = 11.sp, color = Color(0xFFEF4444))
                            }
                        }

                        if (selectableFiles.isEmpty()) {
                            if (allFiles.any { !it.isDirectory } && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                                    testTag = "batch_studio_search_empty_state"
                                )
                            } else {
                                Text("No matching files found.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(modifier = Modifier.height(170.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(selectableFiles.take(100), key = { it.path }) { f ->
                                    val isChecked = selectedFiles.any { it.path == f.path }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (isChecked) selectedFiles.removeAll { it.path == f.path }
                                                else selectedFiles.add(f)
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { chk ->
                                                if (chk) selectedFiles.add(f) else selectedFiles.removeAll { it.path == f.path }
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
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
                        Text("Batch Operation", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val ops = listOf(
                                BatchOperationType.RENAME_PATTERN to "Pattern",
                                BatchOperationType.SEARCH_REPLACE to "Replace",
                                BatchOperationType.BATCH_MOVE_COPY to "Move/Copy",
                                BatchOperationType.BATCH_ORGANIZE to "Organize"
                            )
                            ops.forEach { (type, label) ->
                                val isSel = operationType == type
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                        .clickable { operationType = type }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else primaryColor)
                                }
                            }
                        }

                        when (operationType) {
                            BatchOperationType.RENAME_PATTERN -> {
                                OutlinedTextField(value = prefixText, onValueChange = { prefixText = it }, label = { Text("Prefix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = suffixText, onValueChange = { suffixText = it }, label = { Text("Suffix (before extension)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Append sequential number (_001, _002)", fontSize = 12.sp)
                                    Switch(checked = useSequential, onCheckedChange = { useSequential = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor))
                                }
                            }
                            BatchOperationType.SEARCH_REPLACE -> {
                                OutlinedTextField(value = searchStr, onValueChange = { searchStr = it }, label = { Text("Find text in filename") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = replaceStr, onValueChange = { replaceStr = it }, label = { Text("Replace with") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            }
                            BatchOperationType.BATCH_MOVE_COPY -> {
                                OutlinedTextField(value = destinationFolder, onValueChange = { destinationFolder = it }, label = { Text("Destination Folder (relative to storage root)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (moveInsteadOfCopy) "Mode: Move Files" else "Mode: Copy Files", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Switch(checked = moveInsteadOfCopy, onCheckedChange = { moveInsteadOfCopy = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor))
                                }
                            }
                            BatchOperationType.BATCH_ORGANIZE -> {
                                Text("Moves selected files into Pictures/, Movies/, Music/, Documents/, Archives/, and APKs/.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Preview (${proposedChanges.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            val conflictCount = proposedChanges.count { it.isConflict }
                            if (conflictCount > 0) {
                                GlassmorphicBadge(text = "$conflictCount Conflicts", badgeColor = Color(0xFFEF4444))
                            } else {
                                GlassmorphicBadge(text = "0 Conflicts", badgeColor = Color(0xFF10B981))
                            }
                        }

                        proposedChanges.take(4).forEach { change ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (change.isConflict) Color(0xFFEF4444).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(change.oldName, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp), tint = primaryColor)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(change.newName, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (change.isConflict) Color(0xFFEF4444) else primaryColor, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (isExecuting) {
                            Text("Executing batch operation...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showPreviewDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Preview, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Full Preview")
                                }
                                Button(
                                    onClick = {
                                        if (selectedFiles.isEmpty()) {
                                            onShowMessage("Please select files first.")
                                            return@Button
                                        }
                                        val snapshot = selectedFiles.toList()
                                        isExecuting = true
                                        successMsg = null
                                        errorMsg = null
                                        scope.launch {
                                            val result = when (operationType) {
                                                BatchOperationType.RENAME_PATTERN ->
                                                    onBatchRename(snapshot, "", "", prefixText, suffixText, useSequential)
                                                BatchOperationType.SEARCH_REPLACE -> {
                                                    if (searchStr.isEmpty()) {
                                                        ToolResult.Error("Enter text to find before replacing.")
                                                    } else {
                                                        onBatchRename(snapshot, searchStr, replaceStr, "", "", false)
                                                    }
                                                }
                                                BatchOperationType.BATCH_MOVE_COPY ->
                                                    onBatchMoveOrCopy(snapshot, destinationFolder, moveInsteadOfCopy)
                                                BatchOperationType.BATCH_ORGANIZE ->
                                                    onBatchOrganize(snapshot)
                                            }
                                            isExecuting = false
                                            when (result) {
                                                is ToolResult.Success -> {
                                                    successMsg = result.message
                                                    selectedFiles.clear()
                                                    onShowMessage(result.message)
                                                }
                                                is ToolResult.Error -> {
                                                    errorMsg = result.message
                                                    onShowMessage(result.message)
                                                }
                                            }
                                        }
                                    },
                                    enabled = selectedFiles.isNotEmpty(),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Execute")
                                }
                            }
                        }

                        ToolOutputBanner(
                            successMessage = successMsg,
                            errorMessage = errorMsg,
                            outputFile = null,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }

    if (showPreviewDialog) {
        AlertDialog(
            onDismissRequest = { showPreviewDialog = false },
            title = { Text("Complete Batch Preview", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(proposedChanges, key = { it.file.path }) { chg ->
                        Column {
                            Text("Original: ${chg.oldName}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Target: ${chg.newName}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (chg.isConflict) Color(0xFFEF4444) else primaryColor)
                            if (chg.isConflict) {
                                Text(chg.conflictReason, fontSize = 10.sp, color = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showPreviewDialog = false }) { Text("Close") }
            }
        )
    }
}
