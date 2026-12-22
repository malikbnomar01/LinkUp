package com.example.ui.screens.premium.tools

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FileManagerRepository
import com.example.data.local.LinkupStorageManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ToolResult
import com.example.share.util.ShareSoundManager
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.GoldenOnPrimary
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class ConverterFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    IMAGES("Images"),
    AUDIO("Audio"),
    DOCUMENTS("Documents")
}

private data class ConvertedOutput(
    val file: File,
    val sourceFile: FileItem,
    val targetFormat: String,
    val locationLabel: String
)

@Composable
fun PremiumConverterScreen(
    allFiles: List<FileItem>,
    isLoading: Boolean = false,
    onEnsureFilesLoaded: () -> Unit = {},
    onConvertFile: suspend (FileItem, String, String) -> ToolResult<File> = { _, _, _ ->
        ToolResult.Error("Converter service unavailable")
    },
    onOpenFile: ((File) -> Unit)? = null,
    onLocateFile: (File) -> Unit = {},
    onFilesChanged: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current

    val accent = when {
        isGolden -> GoldenPrimary
        isDark -> DarkElectricBlue
        else -> LightPrimaryBlue
    }
    val onAccent = if (isGolden) GoldenOnPrimary else Color.White
    val surfaceColor = MaterialTheme.colorScheme.surface
    val cardBorder = when {
        isGolden -> GoldenDivider
        isDark -> Color(0xFF1E3A8A).copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ConverterFilter.ALL) }
    var selectedFile by remember { mutableStateOf<FileItem?>(null) }
    var selectedTargetFormat by remember { mutableStateOf<String?>(null) }
    var isConverting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var conversionResult by remember { mutableStateOf<ConvertedOutput?>(null) }

    LaunchedEffect(Unit) {
        onEnsureFilesLoaded()
    }

    val supportedFiles = remember(allFiles) {
        allFiles
            .filter { !it.isDirectory && isSupportedConverterFile(it) }
            .distinctBy { it.path }
            .sortedByDescending { it.modifiedTime }
    }

    val filteredFiles = remember(supportedFiles, searchQuery, activeFilter) {
        val query = searchQuery.trim().lowercase(Locale.ROOT)
        supportedFiles.filter { file ->
            val matchesFilter = matchesConverterFilter(file, activeFilter)
            val matchesQuery = query.isEmpty() ||
                file.name.lowercase(Locale.ROOT).contains(query) ||
                resolvedExtension(file).contains(query)
            matchesFilter && matchesQuery
        }
    }

    val compatibleFormats = remember(selectedFile) {
        selectedFile?.let { FileManagerRepository.getCompatibleTargetFormats(it) }.orEmpty()
    }

    LaunchedEffect(selectedFile, compatibleFormats) {
        selectedTargetFormat = when {
            compatibleFormats.isEmpty() -> null
            selectedTargetFormat in compatibleFormats -> selectedTargetFormat
            else -> compatibleFormats.first()
        }
    }

    ToolPageLayout(
        title = "Convert",
        icon = Icons.Default.SwapHoriz,
        iconBg = accent,
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Search + category filter
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("converter_search_input"),
                    placeholder = { Text("Search files or extensions", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search files",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("converter_search_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = cardBorder,
                        focusedContainerColor = surfaceColor.copy(alpha = if (isDark) 0.85f else 0.96f),
                        unfocusedContainerColor = surfaceColor.copy(alpha = if (isDark) 0.65f else 0.92f)
                    )
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(ConverterFilter.entries) { filter ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { activeFilter = filter },
                            label = {
                                Text(
                                    text = filter.label,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("converter_filter_${filter.name.lowercase(Locale.ROOT)}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.18f),
                                selectedLabelColor = accent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = cardBorder,
                                selectedBorderColor = accent
                            )
                        )
                    }
                }
            }

            // Available files list
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    isLoading && filteredFiles.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp)
                            Text(
                                text = "Loading files...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                    }

                    filteredFiles.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matching files" else "No files found",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredFiles, key = { it.path }) { file ->
                                val isSelected = selectedFile?.path == file.path
                                ConverterFileRow(
                                    file = file,
                                    isSelected = isSelected,
                                    accent = accent,
                                    borderColor = cardBorder,
                                    onClick = {
                                        if (!isConverting) {
                                            selectedFile = file
                                            errorMessage = null
                                            conversionResult = null
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom conversion / result sheet
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                color = surfaceColor,
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                border = BorderStroke(1.dp, cardBorder)
            ) {
                AnimatedContent(
                    targetState = Triple(conversionResult, selectedFile, isConverting),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    contentKey = { (res, sel, _) ->
                        when {
                            res != null -> "result:${res.file.absolutePath}"
                            sel != null -> "selected:${sel.path}"
                            else -> "empty"
                        }
                    },
                    label = "converter_bottom_panel"
                ) { (result, file, converting) ->
                    when {
                        result != null -> {
                            ConversionResultCard(
                                result = result,
                                accent = accent,
                                onAccent = onAccent,
                                borderColor = cardBorder,
                                onOpen = {
                                    if (onOpenFile != null) {
                                        onOpenFile(result.file)
                                    } else {
                                        when (val openRes = ShareHelper.openFileExternal(context, result.file)) {
                                            is ShareActionResult.Launched -> Unit
                                            is ShareActionResult.Failure -> onShowMessage(openRes.error)
                                        }
                                    }
                                },
                                onLocate = { onLocateFile(result.file) },
                                onConvertAgain = {
                                    conversionResult = null
                                    errorMessage = null
                                }
                            )
                        }

                        file != null -> {
                            ConversionActionPanel(
                                file = file,
                                compatibleFormats = compatibleFormats,
                                selectedFormat = selectedTargetFormat,
                                isConverting = converting,
                                errorMessage = errorMessage,
                                accent = accent,
                                onAccent = onAccent,
                                borderColor = cardBorder,
                                onSelectFormat = {
                                    selectedTargetFormat = it
                                    errorMessage = null
                                },
                                onClearSelection = {
                                    if (!converting) {
                                        selectedFile = null
                                        errorMessage = null
                                    }
                                },
                                onConvert = {
                                    val target = selectedTargetFormat ?: return@ConversionActionPanel
                                    if (converting) return@ConversionActionPanel
                                    isConverting = true
                                    errorMessage = null
                                    scope.launch {
                                        when (val res = onConvertFile(file, target, "Linkup/Converted")) {
                                            is ToolResult.Success -> {
                                                ShareSoundManager.playTransferSuccess()
                                                val outFile = res.data
                                                conversionResult = ConvertedOutput(
                                                    file = outFile,
                                                    sourceFile = file,
                                                    targetFormat = target.uppercase(Locale.ROOT),
                                                    locationLabel = LinkupStorageManager.formatReadableLocation(context, outFile)
                                                )
                                                onFilesChanged()
                                                onShowMessage("Saved to Linkup/converted")
                                            }
                                            is ToolResult.Error -> {
                                                ShareSoundManager.playTransferError()
                                                errorMessage = res.message
                                            }
                                        }
                                        isConverting = false
                                    }
                                }
                            )
                        }

                        else -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Select a file to convert",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConverterFileRow(
    file: FileItem,
    isSelected: Boolean,
    accent: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    val ext = resolvedExtension(file).uppercase(Locale.ROOT).ifBlank { "FILE" }
    val bgColor = if (isSelected) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
    val strokeColor = if (isSelected) accent else borderColor

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("converter_file_row_${ext.lowercase(Locale.ROOT)}"),
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, strokeColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnailBox(
                filePath = file.path,
                contentUriString = file.contentUriString,
                extension = ext,
                category = file.category,
                sizeDp = 44
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FormatPill(label = ext, accent = accent)
                    Text(
                        text = file.formattedSize,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun ConversionActionPanel(
    file: FileItem,
    compatibleFormats: List<String>,
    selectedFormat: String?,
    isConverting: Boolean,
    errorMessage: String?,
    accent: Color,
    onAccent: Color,
    borderColor: Color,
    onSelectFormat: (String) -> Unit,
    onClearSelection: () -> Unit,
    onConvert: () -> Unit
) {
    val sourceExt = resolvedExtension(file).uppercase(Locale.ROOT).ifBlank { "FILE" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Selected file header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnailBox(
                filePath = file.path,
                contentUriString = file.contentUriString,
                extension = sourceExt,
                category = file.category,
                sizeDp = 42
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FormatPill(label = sourceExt, accent = accent)
                    if (selectedFormat != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        FormatPill(
                            label = selectedFormat.uppercase(Locale.ROOT),
                            accent = accent,
                            onAccent = onAccent,
                            filled = true
                        )
                    }
                }
            }
            IconButton(
                onClick = onClearSelection,
                enabled = !isConverting,
                modifier = Modifier.testTag("converter_clear_selection")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear selected file"
                )
            }
        }

        // Compatible output formats
        if (compatibleFormats.isEmpty()) {
            Text(
                text = "No compatible output formats available for .$sourceExt",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.error
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(compatibleFormats, key = { it }) { fmt ->
                    val isSelected = fmt == selectedFormat
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isConverting) { onSelectFormat(fmt) }
                            .testTag("converter_format_${fmt.lowercase(Locale.ROOT)}"),
                        color = if (isSelected) accent else accent.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isSelected) accent else borderColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = onAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = fmt.uppercase(Locale.ROOT),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) onAccent else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Conversion error",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = errorMessage,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        Button(
            onClick = onConvert,
            enabled = !isConverting && selectedFormat != null && compatibleFormats.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("convert_file_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = onAccent
            )
        ) {
            if (isConverting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = onAccent,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Converting...",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (selectedFormat != null) {
                        "Convert to ${selectedFormat.uppercase(Locale.ROOT)}"
                    } else {
                        "Convert"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ConversionResultCard(
    result: ConvertedOutput,
    accent: Color,
    onAccent: Color,
    borderColor: Color,
    onOpen: () -> Unit,
    onLocate: () -> Unit,
    onConvertAgain: () -> Unit
) {
    val ext = result.file.extension.uppercase(Locale.ROOT).ifBlank { result.targetFormat }
    val sizeText = StorageDevice.formatBytes(result.file.length())
    val successColor = Color(0xFF16A34A)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(successColor.copy(alpha = 0.08f))
                .border(1.dp, successColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnailBox(
                filePath = result.file.absolutePath,
                contentUriString = null,
                extension = ext,
                category = inferCategoryFromExt(ext),
                sizeDp = 46
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.file.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${result.locationLabel} • $sizeText",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Converted",
                tint = successColor,
                modifier = Modifier.size(22.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpen,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("converter_result_open"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open", maxLines = 1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onLocate,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("converter_result_locate"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
                border = BorderStroke(1.dp, borderColor)
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Locate", maxLines = 1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onConvertAgain,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("converter_result_again"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
                border = BorderStroke(1.dp, borderColor)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Again", maxLines = 1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun FileThumbnailBox(
    filePath: String,
    contentUriString: String?,
    extension: String,
    category: FileCategory,
    sizeDp: Int
) {
    val ext = extension.lowercase(Locale.ROOT)
    val isVisualMedia = ext in FileManagerRepository.IMAGE_CONVERSION_EXTS ||
        ext in FileManagerRepository.VIDEO_CONVERSION_EXTS ||
        category == FileCategory.IMAGES ||
        category == FileCategory.VIDEOS
    val (icon, tint) = fileVisualFor(ext, category)

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = ext.uppercase(Locale.ROOT).ifBlank { "File" },
            tint = tint,
            modifier = Modifier.size((sizeDp * 0.52f).dp)
        )
        if (isVisualMedia) {
            val model: Any = if (!contentUriString.isNullOrBlank()) {
                Uri.parse(contentUriString)
            } else {
                File(filePath)
            }
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FormatPill(
    label: String,
    accent: Color,
    onAccent: Color = Color.White,
    filled: Boolean = false
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) accent else accent.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (filled) onAccent else accent,
            maxLines = 1
        )
    }
}

private fun resolvedExtension(file: FileItem): String {
    return file.extension.ifBlank { File(file.path).extension }.trim().lowercase(Locale.ROOT).trimStart('.')
}

private fun isSupportedConverterFile(file: FileItem): Boolean {
    val ext = resolvedExtension(file)
    return ext in FileManagerRepository.IMAGE_CONVERSION_EXTS ||
        ext in FileManagerRepository.VIDEO_CONVERSION_EXTS ||
        ext in FileManagerRepository.AUDIO_CONVERSION_EXTS ||
        ext in FileManagerRepository.TEXT_CONVERSION_EXTS ||
        ext == "pdf" ||
        file.category in setOf(
            FileCategory.IMAGES,
            FileCategory.VIDEOS,
            FileCategory.AUDIO,
            FileCategory.DOCUMENTS,
            FileCategory.PDF,
            FileCategory.NOTES
        )
}

private fun matchesConverterFilter(file: FileItem, filter: ConverterFilter): Boolean {
    if (filter == ConverterFilter.ALL) return true
    val ext = resolvedExtension(file)
    return when (filter) {
        ConverterFilter.ALL -> true
        ConverterFilter.VIDEOS -> file.category == FileCategory.VIDEOS || ext in FileManagerRepository.VIDEO_CONVERSION_EXTS
        ConverterFilter.IMAGES -> file.category == FileCategory.IMAGES || ext in FileManagerRepository.IMAGE_CONVERSION_EXTS
        ConverterFilter.AUDIO -> file.category == FileCategory.AUDIO || ext in FileManagerRepository.AUDIO_CONVERSION_EXTS
        ConverterFilter.DOCUMENTS -> file.category in setOf(
            FileCategory.DOCUMENTS,
            FileCategory.PDF,
            FileCategory.NOTES
        ) || ext == "pdf" || ext in FileManagerRepository.TEXT_CONVERSION_EXTS
    }
}

private fun inferCategoryFromExt(ext: String): FileCategory {
    return when (ext.lowercase(Locale.ROOT)) {
        in FileManagerRepository.IMAGE_CONVERSION_EXTS -> FileCategory.IMAGES
        in FileManagerRepository.VIDEO_CONVERSION_EXTS -> FileCategory.VIDEOS
        in FileManagerRepository.AUDIO_CONVERSION_EXTS -> FileCategory.AUDIO
        "pdf" -> FileCategory.PDF
        in FileManagerRepository.TEXT_CONVERSION_EXTS -> FileCategory.DOCUMENTS
        "zip" -> FileCategory.ARCHIVES
        else -> FileCategory.OTHER
    }
}

private fun fileVisualFor(ext: String, category: FileCategory): Pair<ImageVector, Color> {
    return when {
        ext == "pdf" || category == FileCategory.PDF -> Icons.Default.PictureAsPdf to Color(0xFFDC2626)
        ext == "zip" || category == FileCategory.ARCHIVES -> Icons.Default.FolderZip to Color(0xFFD97706)
        category == FileCategory.IMAGES || ext in FileManagerRepository.IMAGE_CONVERSION_EXTS ->
            Icons.Default.Image to Color(0xFF0284C7)
        category == FileCategory.VIDEOS || ext in FileManagerRepository.VIDEO_CONVERSION_EXTS ->
            Icons.Default.Movie to Color(0xFF7C3AED)
        category == FileCategory.AUDIO || ext in FileManagerRepository.AUDIO_CONVERSION_EXTS ->
            Icons.Default.AudioFile to Color(0xFF059669)
        else -> Icons.Default.Description to Color(0xFF2563EB)
    }
}
