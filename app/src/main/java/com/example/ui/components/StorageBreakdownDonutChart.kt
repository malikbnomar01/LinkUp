package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlin.math.atan2

data class DonutSegment(
    val category: FileCategory,
    val name: String,
    val bytes: Long,
    val color: Color,
    val fileCount: Int = 0
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageBreakdownDonutDashboard(
    breakdown: Map<FileCategory, Long>,
    storageDevice: StorageDevice?,
    dashboardStats: StorageDashboardStats = StorageDashboardStats(),
    modifier: Modifier = Modifier
) {
    val totalBytes = storageDevice?.totalBytes?.takeIf { it > 0 } ?: dashboardStats.totalBytes
    val freeBytes = storageDevice?.freeBytes?.takeIf { it >= 0 } ?: dashboardStats.availableBytes
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val counts = dashboardStats.categoryCounts

    val categoryDefs = listOf(
        Triple(FileCategory.IMAGES, "Images", Color(0xFF10B981)),
        Triple(FileCategory.VIDEOS, "Videos", Color(0xFF8B5CF6)),
        Triple(FileCategory.AUDIO, "Audio", Color(0xFFF59E0B)),
        Triple(FileCategory.DOCUMENTS, "Documents", Color(0xFF0284C7)),
        Triple(FileCategory.PDF, "PDF", Color(0xFFEF4444)),
        Triple(FileCategory.APK, "APK", Color(0xFF84CC16)),
        Triple(FileCategory.ARCHIVES, "Archives", Color(0xFFEC4899)),
        Triple(FileCategory.APPLICATIONS, "Apps", Color(0xFF6366F1)),
        Triple(FileCategory.DOWNLOADS, "Downloads", Color(0xFF14B8A6)),
        Triple(FileCategory.OTHER, "Other", Color(0xFF64748B))
    )

    val categorySegments = categoryDefs.map { (cat, label, color) ->
        DonutSegment(
            category = cat,
            name = label,
            bytes = breakdown[cat] ?: 0L,
            color = color,
            fileCount = counts[cat] ?: 0
        )
    }

    val indexedTotal = categorySegments.sumOf { it.bytes }
    val otherSystemBytes = (usedBytes - indexedTotal).coerceAtLeast(0L)

    val rawSegments = buildList {
        addAll(categorySegments.filter { it.bytes > 0L })
        if (otherSystemBytes > 0L) {
            add(DonutSegment(FileCategory.ALL, "System / Unindexed", otherSystemBytes, Color(0xFF475569)))
        }
        if (freeBytes > 0L || totalBytes == 0L) {
            add(
                DonutSegment(
                    FileCategory.ALL,
                    "Available",
                    freeBytes,
                    if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
                )
            )
        }
    }

    val segmentsTotal = rawSegments.sumOf { it.bytes }.coerceAtLeast(1L)
    var selectedIndex by remember { mutableStateOf<Int?>(null) }

    val animationProgress = remember { Animatable(0f) }
    LaunchedEffect(breakdown, totalBytes) {
        animationProgress.snapTo(0f)
        animationProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
        )
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF0D1B2E) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFCBD5E1),
                RoundedCornerShape(20.dp)
            )
            .testTag("storage_breakdown_dashboard")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PieChart,
                        contentDescription = "Storage Chart",
                        tint = primaryAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Device Storage Overview",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                GlassmorphicBadge(
                    text = "${dashboardStats.totalFilesCount} files • ${dashboardStats.totalFoldersCount} folders",
                    badgeColor = primaryAccent,
                    isDark = isDark,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .size(220.dp)
                    .testTag("donut_chart_canvas"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .size(200.dp)
                        .pointerInput(rawSegments) {
                            detectTapGestures { offset ->
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val dx = offset.x - center.x
                                val dy = offset.y - center.y
                                var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                angle = (angle + 90f + 360f) % 360f

                                var currentAngle = 0f
                                for (i in rawSegments.indices) {
                                    val sweep = (rawSegments[i].bytes.toFloat() / segmentsTotal.toFloat()) * 360f
                                    if (angle >= currentAngle && angle <= currentAngle + sweep) {
                                        selectedIndex = if (selectedIndex == i) null else i
                                        break
                                    }
                                    currentAngle += sweep
                                }
                            }
                        }
                ) {
                    val canvasSize = size.minDimension
                    val strokeWidth = 30.dp.toPx()
                    val selectedStrokeWidth = 38.dp.toPx()
                    val radius = (canvasSize - selectedStrokeWidth) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    if (totalBytes <= 0L && indexedTotal <= 0L) {
                        drawArc(
                            color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2, radius * 2),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                    } else {
                        var startAngle = -90f
                        rawSegments.forEachIndexed { index, seg ->
                            val isSelected = selectedIndex == index
                            val sweepAngle = (seg.bytes.toFloat() / segmentsTotal.toFloat()) * 360f * animationProgress.value
                            val currentStroke = if (isSelected) selectedStrokeWidth else strokeWidth
                            val alpha = if (selectedIndex == null || isSelected) 1f else 0.45f

                            if (sweepAngle > 0f) {
                                drawArc(
                                    color = seg.color.copy(alpha = alpha),
                                    startAngle = startAngle,
                                    sweepAngle = sweepAngle,
                                    useCenter = false,
                                    topLeft = Offset(center.x - radius, center.y - radius),
                                    size = Size(radius * 2, radius * 2),
                                    style = Stroke(width = currentStroke, cap = StrokeCap.Butt)
                                )
                            }
                            startAngle += sweepAngle
                        }
                    }
                }

                val activeSegment = selectedIndex?.let { rawSegments.getOrNull(it) }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    if (activeSegment != null) {
                        Text(
                            text = activeSegment.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = activeSegment.color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = StorageDevice.formatBytes(activeSegment.bytes),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val pct = ((activeSegment.bytes.toDouble() / segmentsTotal.toDouble()) * 100).toInt()
                        Text(
                            text = if (activeSegment.fileCount > 0) "${activeSegment.fileCount} files ($pct%)" else "$pct% of capacity",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Used Storage",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        val usedPercent = if (totalBytes > 0) {
                            ((usedBytes.toDouble() / totalBytes.toDouble()) * 100).toInt().coerceIn(0, 100)
                        } else 0
                        Text(
                            text = "$usedPercent%",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${StorageDevice.formatBytes(usedBytes)} / ${StorageDevice.formatBytes(totalBytes)}",
                            fontSize = 10.sp,
                            color = primaryAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rawSegments.forEachIndexed { index, seg ->
                    val isSelected = selectedIndex == index
                    val pct = ((seg.bytes.toDouble() / segmentsTotal.toDouble()) * 100).toInt()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) seg.color.copy(alpha = 0.2f)
                                else if (isDark) Color(0xFF132238) else Color(0xFFF1F5F9)
                            )
                            .border(
                                width = if (isSelected) 1.2.dp else 0.8.dp,
                                color = if (isSelected) seg.color else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                selectedIndex = if (selectedIndex == index) null else index
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(seg.color)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = seg.name,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$pct%",
                            fontSize = 10.sp,
                            color = seg.color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricPill(
                    label = "Total Capacity",
                    value = StorageDevice.formatBytes(totalBytes),
                    accentColor = primaryAccent,
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Used Storage",
                    value = StorageDevice.formatBytes(usedBytes),
                    accentColor = Color(0xFFF59E0B),
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Available",
                    value = StorageDevice.formatBytes(freeBytes),
                    accentColor = Color(0xFF10B981),
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricPill(
                    label = "Discovered Files",
                    value = dashboardStats.totalFilesCount.toString(),
                    accentColor = Color(0xFF38BDF8),
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Folders",
                    value = dashboardStats.totalFoldersCount.toString(),
                    accentColor = Color(0xFF8B5CF6),
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Indexed Data",
                    value = StorageDevice.formatBytes(dashboardStats.totalIndexedBytes),
                    accentColor = Color(0xFFEC4899),
                    isDark = isDark,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    accentColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isDark) Color(0xFF102138) else Color(0xFFF8FAFC))
            .border(
                1.dp,
                if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFE2E8F0),
                RoundedCornerShape(12.dp)
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}
