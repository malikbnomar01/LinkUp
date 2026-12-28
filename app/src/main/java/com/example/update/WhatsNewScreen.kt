package com.example.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.LocalAppPreferences

@Composable
fun WhatsNewScreen(
    focusedVersionCode: Int? = null,
    installedVersionOverride: InstalledAppVersion? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val accent = LocalAppPreferences.current.accentColor

    BackHandler(onBack = onBack)

    val installedVersion = remember(context, installedVersionOverride) {
        installedVersionOverride ?: UpdateNotificationManager.readInstalledVersion(context)
    }

    val currentEntry = remember(installedVersion, focusedVersionCode) {
        if (focusedVersionCode != null && focusedVersionCode != installedVersion.versionCode) {
            ReleaseNotesCatalog.findByVersionCode(focusedVersionCode)
                ?: ReleaseNotesCatalog.resolveForVersion(installedVersion)
        } else {
            ReleaseNotesCatalog.resolveForVersion(installedVersion)
        }
    }

    val historyEntries = remember(installedVersion, currentEntry) {
        val catalog = ReleaseNotesCatalog.allEntriesDescending()
        val containsInstalled = catalog.any { it.versionCode == installedVersion.versionCode }
        if (containsInstalled) {
            catalog
        } else {
            listOf(ReleaseNotesCatalog.fallbackMaintenanceEntry(installedVersion)) + catalog
        }
    }

    val expandedHistory = remember {
        mutableStateMapOf<Int, Boolean>().apply {
            historyEntries.forEach { put(it.versionCode, it.versionCode == currentEntry.versionCode) }
        }
    }

    val cardAlpha = if (isDark) 0.78f else 0.92f
    val cardBorderColor = if (isGolden) {
        accent.copy(alpha = 0.45f)
    } else if (isDark) {
        accent.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }

    ToolPageLayout(
        title = stringResource(R.string.whats_new_page_title),
        icon = Icons.Default.SystemUpdate,
        iconBg = accent,
        subtitle = stringResource(
            R.string.whats_new_subtitle,
            installedVersion.versionName,
            installedVersion.versionCode
        ),
        onBack = onBack,
        pageTagKey = "whats_new"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("whats_new_screen"),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Version Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = cardAlpha)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, cardBorderColor, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NewReleases,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(currentEntry.titleRes),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = accent.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.update_version_badge,
                                                currentEntry.versionName
                                            ),
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (currentEntry.versionCode == installedVersion.versionCode) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981),
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.update_installed_label),
                                                color = Color(0xFF10B981),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = stringResource(currentEntry.summaryRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 20.sp
                        )

                        currentEntry.releaseDateRes?.let { dateRes ->
                            Text(
                                text = stringResource(dateRes),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Categorized Changes OR Maintenance Message
            if (currentEntry.hasCategorizedChanges) {
                if (currentEntry.newFeatures.isNotEmpty()) {
                    item {
                        UpdateCategoryCard(
                            title = stringResource(R.string.update_section_new_features),
                            items = currentEntry.newFeatures.map { stringResource(it) },
                            accentColor = Color(0xFF0EA5E9),
                            cardAlpha = cardAlpha,
                            borderColor = cardBorderColor,
                            tag = "whats_new_features_section",
                            icon = Icons.Default.NewReleases
                        )
                    }
                }
                if (currentEntry.improvements.isNotEmpty()) {
                    item {
                        UpdateCategoryCard(
                            title = stringResource(R.string.update_section_improvements),
                            items = currentEntry.improvements.map { stringResource(it) },
                            accentColor = Color(0xFF10B981),
                            cardAlpha = cardAlpha,
                            borderColor = cardBorderColor,
                            tag = "whats_new_improvements_section",
                            icon = Icons.Default.RocketLaunch
                        )
                    }
                }
                if (currentEntry.bugFixes.isNotEmpty()) {
                    item {
                        UpdateCategoryCard(
                            title = stringResource(R.string.update_section_bug_fixes),
                            items = currentEntry.bugFixes.map { stringResource(it) },
                            accentColor = Color(0xFFF59E0B),
                            cardAlpha = cardAlpha,
                            borderColor = cardBorderColor,
                            tag = "whats_new_fixes_section",
                            icon = Icons.Default.Build
                        )
                    }
                }
            } else {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = cardAlpha)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorderColor, RoundedCornerShape(16.dp))
                            .testTag("whats_new_maintenance_section")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_maintenance_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                            Text(
                                text = stringResource(
                                    currentEntry.maintenanceMessageRes ?: R.string.update_maintenance_message
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Update History Section
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("whats_new_history_section")
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.update_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            items(historyEntries, key = { it.versionCode }) { historyItem ->
                val isExpanded = expandedHistory[historyItem.versionCode] ?: false
                val isCurrent = historyItem.versionCode == installedVersion.versionCode
                HistoryEntryCard(
                    entry = historyItem,
                    isCurrent = isCurrent,
                    isExpanded = isExpanded,
                    accentColor = accent,
                    cardAlpha = cardAlpha,
                    borderColor = cardBorderColor,
                    onToggle = { expandedHistory[historyItem.versionCode] = !isExpanded }
                )
            }

            if (historyEntries.size <= 1) {
                item {
                    Text(
                        text = stringResource(R.string.update_history_future_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateCategoryCard(
    title: String,
    items: List<String>,
    accentColor: Color,
    cardAlpha: Float,
    borderColor: Color,
    tag: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = cardAlpha)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            items.forEach { bullet ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = bullet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: ReleaseNoteEntry,
    isCurrent: Boolean,
    isExpanded: Boolean,
    accentColor: Color,
    cardAlpha: Float,
    borderColor: Color,
    onToggle: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = cardAlpha)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("whats_new_history_item_v${entry.versionCode}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.update_version_badge, entry.versionName),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isCurrent) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accentColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = stringResource(R.string.update_current_badge),
                                    color = accentColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.releaseDateRes?.let { stringResource(it) }
                            ?: stringResource(R.string.update_build_label, entry.versionCode),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(
                        if (isExpanded) R.string.update_collapse_notes else R.string.update_expand_notes
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = borderColor.copy(alpha = 0.6f))
                    Text(
                        text = stringResource(entry.summaryRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.hasCategorizedChanges) {
                        if (entry.newFeatures.isNotEmpty()) {
                            HistoryInlineSection(
                                header = stringResource(R.string.update_section_new_features),
                                bullets = entry.newFeatures.map { stringResource(it) }
                            )
                        }
                        if (entry.improvements.isNotEmpty()) {
                            HistoryInlineSection(
                                header = stringResource(R.string.update_section_improvements),
                                bullets = entry.improvements.map { stringResource(it) }
                            )
                        }
                        if (entry.bugFixes.isNotEmpty()) {
                            HistoryInlineSection(
                                header = stringResource(R.string.update_section_bug_fixes),
                                bullets = entry.bugFixes.map { stringResource(it) }
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(
                                entry.maintenanceMessageRes ?: R.string.update_maintenance_message
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryInlineSection(
    header: String,
    bullets: List<String>
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = header,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        bullets.forEach { bullet ->
            Text(
                text = "• $bullet",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 17.sp
            )
        }
    }
}
