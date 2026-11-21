package com.example.ui.screens.premium.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

@Composable
fun ScanPicturesScreen(
    allFiles: List<FileItem>,
    onSaveScanPdf: suspend (String, String) -> ToolResult<PdfDocumentInfo>,
    onSaveScanNote: suspend (String, String) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val imageFiles = remember(allFiles) {
        allFiles.filter {
            !it.isDirectory && (it.category == FileCategory.IMAGES || it.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp"))
        }
    }

    var selectedImageFile by remember { mutableStateOf(imageFiles.firstOrNull()) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var activeLabel by remember(selectedImageFile, pickedUri) {
        mutableStateOf(
            pickedUri?.lastPathSegment?.substringAfterLast('/')
                ?: selectedImageFile?.name
                ?: "No image selected"
        )
    }
    var isScanning by remember { mutableStateOf(false) }
    var scanComplete by remember { mutableStateOf(false) }
    var extractedText by remember { mutableStateOf("") }
    var scanError by remember { mutableStateOf<String?>(null) }

    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportFile by remember { mutableStateOf<File?>(null) }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            pickedUri = pendingCameraUri
            selectedImageFile = null
            scanComplete = false
            scanError = null
        } else {
            onShowMessage("Camera capture cancelled.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val tmpFile = File(context.cacheDir, "ocr_cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmpFile)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            onShowMessage("Camera permission denied.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            selectedImageFile = null
            scanComplete = false
            scanError = null
        }
    }

    val activeUri: Uri? = pickedUri ?: selectedImageFile?.let { fileItem ->
        val f = File(fileItem.path)
        if (f.exists()) Uri.fromFile(f) else fileItem.contentUriString?.let { Uri.parse(it) }
    }

    ToolPageLayout(
        title = "Scan Pictures (OCR)",
        subtitle = "Real on-device ML Kit text recognition & PDF export",
        icon = Icons.Default.DocumentScanner,
        iconBg = Color(0xFF0284C7),
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("scan_pictures_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("1. Source Image", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        GlassmorphicBadge(text = "${imageFiles.size} Indexed", badgeColor = primaryColor)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                    val tmpFile = File(context.cacheDir, "ocr_cam_${System.currentTimeMillis()}.jpg")
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmpFile)
                                    pendingCameraUri = uri
                                    takePictureLauncher.launch(uri)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Camera", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Photo Picker", fontSize = 11.sp)
                        }
                    }

                    if (imageFiles.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            items(imageFiles, key = { it.path }) { img ->
                                val isSelected = pickedUri == null && selectedImageFile?.path == img.path
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) primaryColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                                    ),
                                    modifier = Modifier
                                        .border(
                                            width = if (isSelected) 1.5.dp else 0.5.dp,
                                            color = if (isSelected) primaryColor else Color.Gray.copy(alpha = 0.3f),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            pickedUri = null
                                            selectedImageFile = img
                                            scanComplete = false
                                            scanError = null
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Image, contentDescription = null, tint = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(img.name, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                                    }
                                }
                            }
                        }
                    } else if (activeUri == null) {
                        Text("No images indexed. Capture with Camera or choose one via Photo Picker.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (activeUri != null) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                            .border(1.dp, primaryColor.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = activeUri,
                            contentDescription = activeLabel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.92f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Run Real ML Kit Text Recognition", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = {
                                val targetUri = activeUri
                                if (targetUri == null) {
                                    onShowMessage("Select or capture an image first.")
                                    return@Button
                                }
                                isScanning = true
                                scanError = null
                                scope.launch {
                                    val result = runMlKitOcr(context, targetUri)
                                    isScanning = false
                                    result.fold(
                                        onSuccess = { recognized ->
                                            extractedText = recognized
                                            scanComplete = true
                                            if (recognized.isBlank()) {
                                                scanError = "No readable text detected in this image."
                                                onShowMessage("No readable text detected.")
                                            } else {
                                                onShowMessage("Extracted ${recognized.length} character(s) via ML Kit OCR.")
                                            }
                                        },
                                        onFailure = { e ->
                                            scanError = "OCR failed: ${e.message ?: "Unable to read image"}"
                                            onShowMessage(scanError!!)
                                        }
                                    )
                                }
                            },
                            enabled = !isScanning && activeUri != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isScanning) "Running ML Kit OCR..." else "Extract Text from Picture", fontWeight = FontWeight.Bold)
                        }

                        if (isScanning) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = primaryColor)
                        }
                        if (scanError != null) {
                            Text(scanError!!, fontSize = 11.sp, color = Color(0xFFEF4444))
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.92f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("3. Extracted Text", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                if (scanComplete && extractedText.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                }
                            }
                            Button(
                                onClick = {
                                    if (extractedText.isBlank()) {
                                        onShowMessage("No text to copy.")
                                    } else {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("OCR Text", extractedText))
                                        onShowMessage("Copied text to clipboard.")
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor.copy(alpha = 0.15f)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = primaryColor, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy", fontSize = 11.sp, color = primaryColor, fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedTextField(
                            value = extractedText,
                            onValueChange = { extractedText = it },
                            placeholder = { Text("Run OCR or enter text to export as PDF or TXT...") },
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            shape = RoundedCornerShape(10.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (extractedText.isBlank()) {
                                        onShowMessage("Extract or enter text before saving PDF.")
                                        return@Button
                                    }
                                    val base = activeLabel.substringBeforeLast('.').ifBlank { "OCR_Scan" }
                                    val fileName = "${base}_${System.currentTimeMillis() % 10000}.pdf"
                                    exportSuccess = null
                                    exportError = null
                                    scope.launch {
                                        when (val res = onSaveScanPdf(fileName, extractedText)) {
                                            is ToolResult.Success -> {
                                                exportSuccess = res.message
                                                exportFile = res.outputFile
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                exportError = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = {
                                    if (extractedText.isBlank()) {
                                        onShowMessage("Extract or enter text before saving note.")
                                        return@Button
                                    }
                                    val base = activeLabel.substringBeforeLast('.').ifBlank { "OCR_Note" }
                                    val fileName = "${base}_${System.currentTimeMillis() % 10000}.txt"
                                    exportSuccess = null
                                    exportError = null
                                    scope.launch {
                                        when (val res = onSaveScanNote(fileName, extractedText)) {
                                            is ToolResult.Success -> {
                                                exportSuccess = res.message
                                                exportFile = res.outputFile
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                exportError = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save TXT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = exportSuccess,
                            errorMessage = exportError,
                            outputFile = exportFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }
}

internal suspend fun runMlKitOcr(context: Context, imageUri: Uri): Result<String> {
    return suspendCancellableCoroutine { cont ->
        try {
            val image = InputImage.fromFilePath(context, imageUri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(Result.success(visionText.text.trim()))
                }
                .addOnFailureListener { exc ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(Result.failure(exc))
                }
        } catch (t: Throwable) {
            if (cont.isActive) cont.resume(Result.failure(t))
        }
    }
}
