package com.example.ui.screens.premium.tools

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ImageMetadataInfo
import com.example.data.processing.ImageOutputFormat
import com.example.data.processing.ImageProcessConfig
import com.example.data.processing.ImageProcessResult
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun ImageStudioScreen(
    allFiles: List<FileItem>,
    onInspectImage: suspend (FileItem) -> ToolResult<ImageMetadataInfo>,
    onSaveImage: suspend (FileItem, ImageProcessConfig, String) -> ToolResult<ImageProcessResult>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val imageFiles = remember(allFiles) {
        allFiles.filter {
            !it.isDirectory && (it.category == FileCategory.IMAGES || it.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp"))
        }
    }

    var selectedImage by remember(imageFiles) { mutableStateOf(imageFiles.firstOrNull()) }
    var imageMeta by remember { mutableStateOf<ImageMetadataInfo?>(null) }

    var scalePercent by remember { mutableFloatStateOf(100f) }
    var targetFormat by remember { mutableStateOf(ImageOutputFormat.JPEG) }
    var qualityLevel by remember { mutableFloatStateOf(85f) }
    var lockAspectRatio by remember { mutableStateOf(true) }
    var rotationSteps by remember { mutableIntStateOf(0) }
    var filterName by remember { mutableStateOf("None") }
    var showExifDetails by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var saveSuccess by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var savedFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedImage) {
        val img = selectedImage
        if (img == null) {
            imageMeta = null
        } else {
            imageMeta = when (val res = onInspectImage(img)) {
                is ToolResult.Success -> res.data
                is ToolResult.Error -> null
            }
        }
    }

    val nativeW = imageMeta?.width ?: 0
    val nativeH = imageMeta?.height ?: 0
    val targetW = (nativeW * (scalePercent / 100f)).roundToInt()
    val targetH = (nativeH * (scalePercent / 100f)).roundToInt()

    ToolPageLayout(
        title = "Image Studio",
        icon = Icons.Default.Image,
        iconBg = Color(0xFF8B5CF6),
        subtitle = "Real Bitmap resize, JPEG/PNG/WEBP transcoding, rotation, color filters & EXIF inspection",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("image_studio_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("1. Source Image (${imageFiles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            GlassmorphicBadge(text = "${rotationSteps * 90}° ROT", badgeColor = primaryColor)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36) else Color(0xFFE2EDF8))
                                .border(1.dp, primaryColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            val cur = selectedImage
                            if (cur != null && File(cur.path).exists()) {
                                AsyncImage(
                                    model = File(cur.path),
                                    contentDescription = cur.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                        .rotate(rotationSteps * 90f)
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Image, contentDescription = null, tint = primaryColor, modifier = Modifier.size(44.dp))
                                    Text(if (imageFiles.isEmpty()) "No indexed images found" else "Select an image below", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        val curImg = selectedImage
                        if (curImg != null) {
                            val dimsText = if (nativeW > 0 && nativeH > 0) "${nativeW}×${nativeH} px" else "Inspecting dimensions..."
                            Text(
                                "${curImg.name} • $dimsText • ${curImg.formattedSize}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (imageFiles.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(imageFiles, key = { it.path }) { img ->
                                    val isCur = selectedImage?.path == img.path
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isCur) primaryColor else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .clickable {
                                                selectedImage = img
                                                saveSuccess = null
                                                saveError = null
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(img.name, fontSize = 11.sp, maxLines = 1, color = if (isCur) Color.White else MaterialTheme.colorScheme.onSurface)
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
                        Text("2. Resize, Format & Filter", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageOutputFormat.entries.forEach { fmt ->
                                val isSel = targetFormat == fmt
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                        .clickable { targetFormat = fmt }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(fmt.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else primaryColor)
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("None", "Vivid", "Warm", "Cyber", "Mono")) { flt ->
                                val isSel = filterName == flt
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                        .clickable { filterName = flt }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(flt, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else primaryColor)
                                }
                            }
                        }

                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Scale: ${scalePercent.toInt()}%", fontSize = 11.sp)
                                Text(
                                    if (targetW > 0 && targetH > 0) "${targetW} × ${targetH} px" else "${scalePercent.toInt()}%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryColor
                                )
                            }
                            Slider(value = scalePercent, onValueChange = { scalePercent = it }, valueRange = 20f..100f, colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor))
                        }

                        if (targetFormat != ImageOutputFormat.PNG) {
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Encoder Quality", fontSize = 11.sp)
                                    Text("${qualityLevel.toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                }
                                Slider(value = qualityLevel, onValueChange = { qualityLevel = it }, valueRange = 15f..100f, colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor))
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { rotationSteps = (rotationSteps + 1) % 4 },
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Rotate 90°", fontSize = 11.sp, color = primaryColor)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Lock Aspect", fontSize = 11.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Switch(checked = lockAspectRatio, onCheckedChange = { lockAspectRatio = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor))
                            }
                        }
                    }
                }
            }

            val meta = imageMeta
            if (meta != null) {
                item {
                    Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showExifDetails = !showExifDetails },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Compare, contentDescription = null, tint = primaryColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("EXIF & Resolution Telemetry", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(if (showExifDetails) "Hide" else "Inspect", fontSize = 11.sp, color = primaryColor)
                            }
                            if (showExifDetails) {
                                Text("Dimensions: ${meta.width}×${meta.height} -> ${targetW}×${targetH}", fontSize = 11.sp)
                                Text("Camera: ${meta.cameraModel} • EXIF Rot: ${meta.orientationDegrees}°", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Captured: ${meta.dateTaken} • Size: ${StorageDevice.formatBytes(meta.fileSizeBytes)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isProcessing) {
                            Text("Encoding ${targetFormat.label}...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                        } else {
                            Button(
                                onClick = {
                                    val img = selectedImage
                                    if (img == null) {
                                        onShowMessage("Please select an image first.")
                                        return@Button
                                    }
                                    isProcessing = true
                                    saveSuccess = null
                                    saveError = null
                                    savedFile = null
                                    val outName = "${File(img.path).nameWithoutExtension}_edited_${System.currentTimeMillis() % 10000}.${targetFormat.ext}"
                                    val cfg = ImageProcessConfig(
                                        scalePercent = scalePercent.roundToInt(),
                                        keepAspectRatio = lockAspectRatio,
                                        rotationDegrees = rotationSteps * 90f,
                                        filterName = filterName,
                                        format = targetFormat,
                                        quality = qualityLevel.roundToInt()
                                    )
                                    scope.launch {
                                        when (val res = onSaveImage(img, cfg, outName)) {
                                            is ToolResult.Success -> {
                                                saveSuccess = res.message
                                                savedFile = res.outputFile
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                saveError = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                        isProcessing = false
                                    }
                                },
                                enabled = selectedImage != null,
                                modifier = Modifier.fillMaxWidth().testTag("save_image_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Processed Image", fontWeight = FontWeight.Bold)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = saveSuccess,
                            errorMessage = saveError,
                            outputFile = savedFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }
}
