package com.example.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.cloud.CloudFileItem
import com.example.data.local.HiddenItemRecord
import com.example.data.model.DocumentClassifier
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.TrashItem
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import java.util.Locale

enum class UnifiedSearchTypeFilter(
    val label: String,
    @androidx.annotation.StringRes val labelRes: Int
) {
    ALL("All", R.string.search_filter_all),
    MUSIC("Music", R.string.search_filter_music),
    VIDEOS("Videos", R.string.search_filter_videos),
    IMAGES("Images", R.string.search_filter_images),
    DOCUMENTS("Documents", R.string.search_filter_documents),
    FOLDERS("Folders", R.string.search_filter_folders)
}

data class UnifiedSearchContext(
    val placeholder: String,
    val showTypeFilters: Boolean,
    val isSearchAvailable: Boolean = true
)

object UnifiedSearchMatcher {
    private val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr", "mid")
    private val videoExtensions = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "raw", "dng")

    private fun isSupportedDocumentExtension(ext: String): Boolean {
        val clean = ext.lowercase(Locale.ROOT)
        return clean in DocumentClassifier.PDF_EXTENSIONS ||
            clean in DocumentClassifier.WORD_EXTENSIONS ||
            clean in DocumentClassifier.EXCEL_EXTENSIONS ||
            clean in DocumentClassifier.POWERPOINT_EXTENSIONS ||
            clean in DocumentClassifier.TEXT_EXTENSIONS
    }

    fun matchesQuery(text: String, query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        return text.contains(trimmed, ignoreCase = true)
    }

    fun matchesAnyField(query: String, vararg fields: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        return fields.any { it.contains(trimmed, ignoreCase = true) }
    }

    fun matchesFileItem(
        item: FileItem,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        if (!matchesQuery(item.name, query)) return false
        return matchesFileType(item, filter)
    }

    fun matchesFileType(item: FileItem, filter: UnifiedSearchTypeFilter): Boolean {
        val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }.lowercase(Locale.ROOT)
        return when (filter) {
            UnifiedSearchTypeFilter.ALL -> true
            UnifiedSearchTypeFilter.FOLDERS -> item.isDirectory
            UnifiedSearchTypeFilter.MUSIC -> !item.isDirectory &&
                (item.category == FileCategory.AUDIO || ext in audioExtensions)
            UnifiedSearchTypeFilter.VIDEOS -> !item.isDirectory &&
                (item.category == FileCategory.VIDEOS || ext in videoExtensions)
            UnifiedSearchTypeFilter.IMAGES -> !item.isDirectory &&
                (item.category == FileCategory.IMAGES || ext in imageExtensions)
            UnifiedSearchTypeFilter.DOCUMENTS -> !item.isDirectory &&
                (item.category == FileCategory.DOCUMENTS ||
                    item.category == FileCategory.PDF ||
                    DocumentClassifier.isDocument(item))
        }
    }

    fun matchesTrashItem(
        item: TrashItem,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        if (!matchesQuery(item.name, query)) return false
        return matchesFileType(item.toFileItem(), filter)
    }

    fun matchesFavoriteItem(
        item: FavoriteItem,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        if (!matchesQuery(item.name, query)) return false
        return matchesFileType(item.toFileItem(), filter)
    }

    fun matchesCloudItem(
        item: CloudFileItem,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        if (!matchesQuery(item.name, query)) return false
        val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }.lowercase(Locale.ROOT)
        return when (filter) {
            UnifiedSearchTypeFilter.ALL -> true
            UnifiedSearchTypeFilter.FOLDERS -> item.isDirectory
            UnifiedSearchTypeFilter.MUSIC -> !item.isDirectory &&
                (item.mimeType.startsWith("audio/", ignoreCase = true) || ext in audioExtensions)
            UnifiedSearchTypeFilter.VIDEOS -> !item.isDirectory &&
                (item.mimeType.startsWith("video/", ignoreCase = true) || ext in videoExtensions)
            UnifiedSearchTypeFilter.IMAGES -> !item.isDirectory &&
                (item.mimeType.startsWith("image/", ignoreCase = true) || ext in imageExtensions)
            UnifiedSearchTypeFilter.DOCUMENTS -> !item.isDirectory &&
                (item.mimeType.startsWith("text/", ignoreCase = true) ||
                    item.mimeType.contains("pdf", ignoreCase = true) ||
                    item.mimeType.contains("document", ignoreCase = true) ||
                    isSupportedDocumentExtension(ext))
        }
    }

    fun matchesHiddenItem(
        item: HiddenItemRecord,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        if (!matchesQuery(item.displayName, query)) return false
        return matchesFileType(item.toFileItem(), filter)
    }

    fun matchesVaultItem(
        item: SecureVaultItem,
        query: String,
        filter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL
    ): Boolean {
        val displayTitle = item.originalFileName?.takeIf { it.isNotBlank() } ?: item.title
        if (!matchesAnyField(query, item.title, displayTitle)) return false
        val ext = (item.fileExtension ?: displayTitle.substringAfterLast('.', "")).lowercase(Locale.ROOT)
        val typeUpper = item.itemType.uppercase(Locale.ROOT)
        val catLower = item.category.lowercase(Locale.ROOT)
        return when (filter) {
            UnifiedSearchTypeFilter.ALL -> true
            UnifiedSearchTypeFilter.FOLDERS -> typeUpper == "FOLDER"
            UnifiedSearchTypeFilter.MUSIC -> typeUpper == "AUDIO" || catLower == "audio" || ext in audioExtensions
            UnifiedSearchTypeFilter.VIDEOS -> typeUpper == "VIDEO" || catLower == "videos" || ext in videoExtensions
            UnifiedSearchTypeFilter.IMAGES -> typeUpper == "IMAGE" || catLower == "photos" || ext in imageExtensions
            UnifiedSearchTypeFilter.DOCUMENTS -> typeUpper == "DOCUMENT" || typeUpper == "NOTE" ||
                catLower == "documents" || catLower == "notes" || isSupportedDocumentExtension(ext)
        }
    }
}

@Composable
fun UnifiedSearchBarStrip(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    showTypeFilters: Boolean,
    selectedFilter: UnifiedSearchTypeFilter,
    onSelectFilter: (UnifiedSearchTypeFilter) -> Unit,
    modifier: Modifier = Modifier,
    requestFocusOnMount: Boolean = true,
    accentColor: Color = LocalAppPreferences.current.accentColor,
    searchHistory: List<String> = emptyList(),
    onSubmitSearch: (String) -> Unit = {},
    onClearSearchHistory: () -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(requestFocusOnMount) {
        if (requestFocusOnMount) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Surface(
        color = if (isDark) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)
        },
        tonalElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("unified_search_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = if (showTypeFilters) 6.dp else 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.72f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (query.isNotBlank()) accentColor.copy(alpha = 0.75f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (query.isNotBlank()) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(accentColor),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (query.isNotBlank()) onSubmitSearch(query)
                                    keyboardController?.hide()
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("unified_search_input")
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = onClearQuery,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("unified_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.search_clear_desc),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onClose()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("unified_search_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.search_close_desc),
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (showTypeFilters) {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unified_search_filter_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(UnifiedSearchTypeFilter.entries) { filter ->
                        val isSelected = selectedFilter == filter
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectFilter(filter) },
                            label = {
                                Text(
                                    text = stringResource(filter.labelRes),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accentColor,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("unified_search_filter_${filter.name.lowercase(Locale.ROOT)}")
                        )
                    }
                }
            }

            if (query.isBlank() && searchHistory.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unified_search_history_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(searchHistory, key = { it }) { item ->
                        AssistChip(
                            onClick = {
                                onQueryChange(item)
                                onSubmitSearch(item)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = item,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("unified_search_history_chip")
                        )
                    }
                    item {
                        TextButton(
                            onClick = onClearSearchHistory,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("unified_search_history_clear")
                        ) {
                            Text(
                                text = stringResource(R.string.search_clear_desc),
                                fontSize = 12.sp,
                                color = accentColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UnifiedSearchEmptyState(
    query: String = "",
    onClearSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTag: String = "unified_search_empty_state",
    accentColor: Color = LocalAppPreferences.current.accentColor
) {
    val trimmed = query.trim()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.SearchOff,
                contentDescription = null,
                tint = accentColor.copy(alpha = 0.72f),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.search_no_results),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (trimmed.isNotEmpty()) {
                    stringResource(R.string.search_nothing_matched, trimmed)
                } else {
                    stringResource(R.string.search_no_filter_match)
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (onClearSearch != null) {
                TextButton(
                    onClick = onClearSearch,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.search_clear_desc),
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
