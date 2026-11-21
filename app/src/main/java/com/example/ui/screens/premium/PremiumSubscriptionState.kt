package com.example.ui.screens.premium

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.model.PremiumToolDefinition
import com.example.data.model.SubscriptionTier

object PremiumToolsCatalog {
    val tools: List<PremiumToolDefinition> = listOf(
        // Tool 1: Advanced File Converter
        PremiumToolDefinition(
            id = "premium_converter",
            title = "Advanced File Converter",
            category = "Media & Documents",
            description = "Multi-format engine with MP4 to MP3, JPG to PNG/WEBP, MP3 to WAV, and PDF to DOCX with quality controls.",
            iconName = "Sync",
            capabilities = listOf("Audio/Video Transcoder", "Image Formats", "PDF to DOCX", "Batch Presets")
        ),
        // Tool 2: Premium Wi-Fi Transfer
        PremiumToolDefinition(
            id = "premium_wifi_transfer",
            title = "Premium Wi-Fi Transfer",
            category = "Sharing & Connectivity",
            description = "Local wireless multi-stream transfer with dynamic pairing credentials, speed measurement, and SHA-256 check.",
            iconName = "WifiTethering",
            capabilities = listOf("Multi-Stream Beam", "Dynamic PIN", "Real Speed & ETA", "SHA-256 Verified")
        ),
        // Tool 3: Remote Sharing
        PremiumToolDefinition(
            id = "remote_sharing",
            title = "Remote Sharing",
            category = "Sharing & Connectivity",
            description = "Send files over the internet to recipients across different networks with explicit recipient authorization.",
            iconName = "Public",
            capabilities = listOf("Internet Transfer", "Account Handshake", "Expiring Links", "Access Controls")
        ),
        // Tool 4: Batch File Studio
        PremiumToolDefinition(
            id = "batch_file_studio",
            title = "Batch File Studio",
            category = "Productivity & Utilities",
            description = "Bulk renaming patterns, sequential numbering, search & replace, batch move/copy, and conflict detection preview.",
            iconName = "DriveFileMove",
            capabilities = listOf("Naming Patterns", "Conflict Pre-Check", "Batch Move/Copy", "Auto-Organization")
        ),
        // Tool 5: PDF Professional Toolkit
        PremiumToolDefinition(
            id = "pdf_professional",
            title = "PDF Professional Toolkit",
            category = "Media & Documents",
            description = "Merge multiple PDFs, split by page ranges, extract pages, rotate, compress, convert images to PDF, and DOCX.",
            iconName = "PictureAsPdf",
            capabilities = listOf("Merge & Split Ranges", "DPI Compression", "Rotate Pages", "Visual Stamp/Signature")
        ),
        // Tool 6: Image Studio
        PremiumToolDefinition(
            id = "image_studio",
            title = "Image Studio",
            category = "Media & Documents",
            description = "High-precision resizing with aspect-ratio locking, compression quality slider, JPEG/PNG/WEBP conversion, and crop/rotate.",
            iconName = "Image",
            capabilities = listOf("Aspect-Lock Resize", "Before/After View", "Format Converter", "Lossless Compress")
        ),
        // Tool 7: Audio & Video Studio
        PremiumToolDefinition(
            id = "audio_video_studio",
            title = "Audio & Video Studio",
            category = "Media & Documents",
            description = "Extract audio from video (MP4 to MP3), transcode codecs, trim start/end timestamps, and compress videos.",
            iconName = "GraphicEq",
            capabilities = listOf("Extract Audio Stream", "Precise Trimmer", "Codec Conversion", "Video Compressor")
        ),
        // Tool 8: Advanced Storage Analyzer
        PremiumToolDefinition(
            id = "advanced_storage_analyzer",
            title = "Advanced Storage Analyzer",
            category = "Productivity & Utilities",
            description = "Hardware internal storage analysis, verified duplicate discovery (MD5/SHA-256), largest files, and review-before-delete.",
            iconName = "PieChart",
            capabilities = listOf("StatFs Hardware Map", "MD5 Hash Duplicates", "Category Breakdown", "Safe Delete Review")
        ),
        // Tool 9: Private Vault Plus
        PremiumToolDefinition(
            id = "private_vault_plus",
            title = "Private Vault Plus",
            category = "Security & Cloud",
            description = "Hardware-backed Android Keystore AES-256-GCM encrypted container with master PIN/Biometrics and auto-lock.",
            iconName = "Lock",
            capabilities = listOf("Keystore AES-256-GCM", "Auto-Lock Timers", "Partitioned Notes", "Encrypted Package Backup")
        ),
        // Tool 10: Cloud Backup & Sync
        PremiumToolDefinition(
            id = "cloud_backup_sync",
            title = "Cloud Backup & Sync",
            category = "Security & Cloud",
            description = "Multi-provider cloud synchronization (Google Drive, OneDrive, LinkUp Cloud) with conflict guards and Wi-Fi restriction.",
            iconName = "CloudSync",
            capabilities = listOf("Google Drive & OneDrive", "Two-Way Sync", "Wi-Fi Only Mode", "Conflict Guard")
        ),
        // Tool 11: Advanced Archive Manager
        PremiumToolDefinition(
            id = "advanced_archive_manager",
            title = "Advanced Archive Manager",
            category = "Productivity & Utilities",
            description = "Create and safely extract ZIP, 7Z, and TAR archives with AES-256 password protection and Zip-Slip traversal defense.",
            iconName = "FolderZip",
            capabilities = listOf("ZIP / 7Z / TAR", "AES-256 Passwords", "Zip-Slip Defense", "Integrity Test")
        ),
        // Tool 12: AI File Assistant
        PremiumToolDefinition(
            id = "ai_file_assistant",
            title = "AI File Assistant",
            category = "Intelligence & Automation",
            description = "Conversational natural language assistant for document summarization, file structure recommendations, and action preview.",
            iconName = "AutoAwesome",
            capabilities = listOf("Doc Summarization", "Folder Organization", "Rename Rule Engine", "Local-First Privacy")
        ),
        // Tool 13: Block Note
        PremiumToolDefinition(
            id = "block_note",
            title = "Block Note",
            category = "Productivity & Utilities",
            description = "Premium notebook for rich notes, notebooks, checklists, drawings, and encrypted vault storage.",
            iconName = "Edit",
            capabilities = listOf("Rich Notes", "Notebooks", "Checklists", "Drawing", "Private Vault", "Cloud Backup")
        )
    )

    fun getToolIcon(id: String): ImageVector {
        return when (id) {
            "block_note", "digital_notes", "notes" -> Icons.Default.Edit
            "premium_converter", "file_converter", "media_converter" -> Icons.Default.Sync
            "premium_wifi_transfer", "nearby_devices", "share_anything" -> Icons.Default.WifiTethering
            "remote_sharing", "secure_sharing" -> Icons.Default.Public
            "batch_file_studio", "batch_operations" -> Icons.Default.DriveFileMove
            "pdf_professional", "document_studio", "pdf_tools" -> Icons.Default.PictureAsPdf
            "image_studio", "smart_photo_studio", "image_editor" -> Icons.Default.Image
            "audio_video_studio", "video_player", "music_player" -> Icons.Default.GraphicEq
            "advanced_storage_analyzer", "storage_intelligence", "storage_analyzer", "smart_cleanup" -> Icons.Default.PieChart
            "private_vault_plus", "private_vault_pro", "private_vault", "app_lock" -> Icons.Default.Lock
            "cloud_backup_sync", "cloud_transfer" -> Icons.Default.CloudSync
            "advanced_archive_manager", "archive_master", "compress_zip", "extract_archive" -> Icons.Default.FolderZip
            "ai_file_assistant", "ai_assistant" -> Icons.Default.AutoAwesome
            else -> Icons.Default.AutoAwesome
        }
    }

    fun getToolColor(category: String): Color {
        return when (category) {
            "Media & Documents" -> Color(0xFFEF4444)
            "Sharing & Connectivity" -> Color(0xFF0284C7)
            "Productivity & Utilities" -> Color(0xFF6366F1)
            "Security & Cloud" -> Color(0xFF0D9488)
            "Intelligence & Automation" -> Color(0xFFF59E0B)
            else -> Color(0xFF2563EB)
        }
    }
}
