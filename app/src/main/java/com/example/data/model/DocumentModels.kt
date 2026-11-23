package com.example.data.model

import android.os.Build
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

enum class DocumentFilter(val label: String) {
    ALL("All"),
    PDF("PDF"),
    WORD("Word"),
    EXCEL("Excel"),
    POWERPOINT("PowerPoint"),
    TEXT("Text")
}

object DocumentClassifier {

    val PDF_EXTENSIONS = setOf("pdf")
    val WORD_EXTENSIONS = setOf("doc", "docx", "rtf", "odt")
    val EXCEL_EXTENSIONS = setOf("xls", "xlsx", "csv", "ods", "tsv")
    val POWERPOINT_EXTENSIONS = setOf("ppt", "pptx", "odp")
    val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "log", "json", "xml",
        "ini", "cfg", "conf", "yaml", "yml", "toml", "properties",
        "html", "htm", "css", "js", "ts", "kt", "kts", "java",
        "py", "c", "cpp", "h", "hpp", "sql"
    )

    private val WORD_MIMES = setOf(
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/rtf",
        "text/rtf",
        "application/vnd.oasis.opendocument.text"
    )

    private val EXCEL_MIMES = setOf(
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv",
        "text/comma-separated-values",
        "text/tab-separated-values",
        "application/vnd.oasis.opendocument.spreadsheet"
    )

    private val POWERPOINT_MIMES = setOf(
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.presentation"
    )

    private val TEXT_MIMES = setOf(
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-yaml"
    )

    fun isInsideTrashPath(path: String): Boolean {
        val norm = path.replace('\\', '/')
        return norm.contains("/.linkup_trash")
    }

    fun classify(item: FileItem): DocumentFilter? {
        if (item.isDirectory) return null
        if (isInsideTrashPath(item.path)) return null

        val ext = item.extension.ifBlank {
            item.name.substringAfterLast('.', "")
        }.lowercase(Locale.ROOT)
        val mime = item.mimeType.lowercase(Locale.ROOT)

        return when {
            ext in PDF_EXTENSIONS || mime == "application/pdf" -> DocumentFilter.PDF
            ext in WORD_EXTENSIONS || mime in WORD_MIMES -> DocumentFilter.WORD
            ext in EXCEL_EXTENSIONS || mime in EXCEL_MIMES -> DocumentFilter.EXCEL
            ext in POWERPOINT_EXTENSIONS || mime in POWERPOINT_MIMES -> DocumentFilter.POWERPOINT
            ext in TEXT_EXTENSIONS || mime in TEXT_MIMES -> DocumentFilter.TEXT
            mime.startsWith("text/") &&
                ext !in WORD_EXTENSIONS &&
                ext !in EXCEL_EXTENSIONS &&
                ext !in POWERPOINT_EXTENSIONS &&
                ext !in PDF_EXTENSIONS -> DocumentFilter.TEXT
            else -> null
        }
    }

    fun isDocument(item: FileItem): Boolean = classify(item) != null

    fun matchesFilter(item: FileItem, filter: DocumentFilter): Boolean {
        val docType = classify(item) ?: return false
        return filter == DocumentFilter.ALL || docType == filter
    }

    fun getTypeLabel(item: FileItem): String {
        val ext = item.extension.ifBlank {
            item.name.substringAfterLast('.', "")
        }.lowercase(Locale.ROOT)
        val extLabel = ext.uppercase(Locale.ROOT).takeIf { it.isNotBlank() }
        val base = when (classify(item)) {
            DocumentFilter.PDF -> "PDF Document"
            DocumentFilter.WORD -> "Word Document"
            DocumentFilter.EXCEL -> if (ext == "csv") "CSV Spreadsheet" else "Excel Spreadsheet"
            DocumentFilter.POWERPOINT -> "PowerPoint Presentation"
            DocumentFilter.TEXT -> when (ext) {
                "md", "markdown" -> "Markdown Document"
                "json" -> "JSON File"
                "xml" -> "XML Document"
                "html", "htm" -> "HTML Document"
                "log" -> "Log File"
                else -> "Text Document"
            }
            else -> "Document"
        }
        return if (extLabel != null) "$base (.$extLabel)" else base
    }

    fun readCreatedAndModifiedTimes(item: FileItem): Pair<Long?, Long> {
        val file = File(item.path)
        val modified = if (file.exists() && file.lastModified() > 0L) {
            file.lastModified()
        } else {
            item.modifiedTime
        }
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && file.exists()) {
            try {
                val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                attrs.creationTime()?.toMillis()?.takeIf { it > 0L }
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        return created to modified
    }
}
