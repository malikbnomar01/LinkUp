package com.example.data.music

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.data.model.FileItem
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Enforces LinkUp Music Player's strict supported format allowlist (MP3, MP3 HD, WAV only)
 * and ensures files containing an active video track are excluded from Music Player and
 * routed to Video playback instead.
 */
object MusicFormatPolicy {

    val SUPPORTED_MUSIC_EXTENSIONS: Set<String> = setOf(
        "mp3",
        "mp3hd",
        "wav",
        "wave"
    )

    val SUPPORTED_MUSIC_MIME_TYPES: Set<String> = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/x-mp3",
        "audio/mpeg3",
        "audio/x-mpeg-3",
        "audio/mp3hd",
        "audio/x-mp3hd",
        "audio/hd-mp3",
        "audio/wav",
        "audio/x-wav",
        "audio/vnd.wave",
        "audio/wave",
        "audio/l16"
    )

    private const val MAX_VIDEO_PROBE_CACHE_ENTRIES = 4_000
    private val videoStreamCache = ConcurrentHashMap<String, Boolean>()

    fun clearVideoProbeCache() {
        videoStreamCache.clear()
    }

    fun resolveNormalizedExtension(extension: String?, fileName: String?): String {
        val rawExt = extension?.trim().orEmpty()
        if (rawExt.isNotBlank()) return rawExt.lowercase(Locale.ROOT)
        val name = fileName?.trim().orEmpty()
        val dot = name.lastIndexOf('.')
        if (dot in 0 until name.length - 1) {
            return name.substring(dot + 1).lowercase(Locale.ROOT)
        }
        return ""
    }

    fun isSupportedMusicFormat(
        extension: String?,
        fileName: String?,
        mimeType: String?
    ): Boolean {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (mime.startsWith("video/") || mime.startsWith("image/")) {
            return false
        }
        val ext = resolveNormalizedExtension(extension, fileName)
        if (ext.isNotBlank()) {
            return ext in SUPPORTED_MUSIC_EXTENSIONS
        }
        return mime in SUPPORTED_MUSIC_MIME_TYPES
    }

    fun isSupportedMusicFileItem(item: FileItem): Boolean {
        if (item.isDirectory) return false
        return isSupportedMusicFormat(
            extension = item.extension,
            fileName = item.name,
            mimeType = item.mimeType
        )
    }

    fun isSupportedMusicTrack(track: MusicTrack): Boolean {
        val ext = resolveNormalizedExtension(null, track.fileName.ifBlank { track.path })
        return isSupportedMusicFormat(
            extension = ext,
            fileName = track.fileName,
            mimeType = track.mimeType
        )
    }

    fun containsVideoStream(
        context: Context,
        path: String,
        contentUriString: String? = null,
        modifiedMs: Long = 0L,
        sizeBytes: Long = 0L
    ): Boolean {
        val cacheKey = "${MusicLibraryStore.normalizePath(path.ifBlank { contentUriString.orEmpty() })}|$modifiedMs|$sizeBytes"
        videoStreamCache[cacheKey]?.let { return it }

        val hasVideo = probeHasVideoTrack(context, path, contentUriString)
        if (videoStreamCache.size >= MAX_VIDEO_PROBE_CACHE_ENTRIES) {
            videoStreamCache.clear()
        }
        videoStreamCache[cacheKey] = hasVideo
        return hasVideo
    }

    private val NON_MUSIC_PATH_SEGMENTS: List<String> = listOf(
        "/recordings/",
        "/voice recorder/",
        "/voice_recorder/",
        "/voicerecorder/",
        "/voice notes/",
        "/voicenotes/",
        "/soundrecorder/",
        "/sound_recorder/",
        "/sound recorder/",
        "/audiorecord/",
        "/dictaphone/",
        "/voice_memo/",
        "/voicememo/",
        "/voice memos/",
        "/call/",
        "/calls/",
        "/callrecordings/",
        "/call_recordings/",
        "/call records/",
        "/call_rec/",
        "/callrec/",
        "/phonecall/",
        "/phone_call/",
        "/notifications/",
        "/alarms/",
        "/ringtones/",
        "/system/media/",
        "/product/media/",
        "/vendor/media/",
        "/oem/media/",
        "/system/app/",
        "/podcasts/",
        "/audiobooks/",
        "/whatsapp voice notes/",
        "/whatsapp audio/",
        "/telegram audio/",
        "/telegram voice/",
        "/viber/media/",
        "/signal/",
        "/messenger/",
        "/wechat/"
    )

    private val NON_MUSIC_NAME_PREFIXES: List<String> = listOf(
        "ptt-",
        "aud-",
        "voice_",
        "voice-",
        "voicenote",
        "voice note",
        "voice_rec",
        "voicerec",
        "voice-rec",
        "voice recording",
        "voice_memo",
        "voicememo",
        "call_rec",
        "callrec",
        "call_",
        "call-",
        "call recording",
        "phonecall",
        "phone_call",
        "rec_",
        "record_",
        "recording_",
        "recording-",
        "recording ",
        "notification_",
        "notification-",
        "notif_",
        "alarm_",
        "alarm-",
        "ringtone_",
        "ringtone-",
        "sys_",
        "system_sound",
        "ui_sound",
        "audio_message",
        "msg_audio",
        "memo_"
    )

    private val NON_MUSIC_NAME_CONTAINS: List<String> = listOf(
        "call_rec",
        "callrec",
        "call recording",
        "voice_recording",
        "voice recording",
        "voicenote",
        "voice_note",
        "audio message",
        "audio_message",
        "shutter_sound",
        "keypress"
    )

    /**
     * Identifies non-music audio files (voice recordings, call recordings, notification sounds,
     * alarms, ringtones, system sounds, podcasts, audiobooks, and messaging audio messages)
     * so they can be excluded from the Music library while staying playable when opened manually.
     */
    fun isNonMusicAudioFile(
        path: String?,
        fileName: String? = null,
        relativePath: String? = null
    ): Boolean {
        val rawPath = path?.replace('\\', '/')?.trim().orEmpty().lowercase(Locale.ROOT)
        val rawRel = relativePath?.replace('\\', '/')?.trim()?.trim('/')?.lowercase(Locale.ROOT).orEmpty()
        val resolvedName = fileName?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }
            ?: rawPath.substringAfterLast('/')

        val paddedPath = if (rawPath.isNotBlank()) "/$rawPath/" else ""
        val paddedRel = if (rawRel.isNotBlank()) "/$rawRel/" else ""

        if (NON_MUSIC_PATH_SEGMENTS.any { seg -> paddedPath.contains(seg) || paddedRel.contains(seg) }) {
            return true
        }
        // System UI audio folder check (avoid matching user folders containing "ui" as substring)
        if (paddedPath.contains("/media/audio/ui/") || paddedRel.contains("/audio/ui/")) {
            return true
        }
        if (resolvedName.isNotBlank()) {
            if (NON_MUSIC_NAME_PREFIXES.any { prefix -> resolvedName.startsWith(prefix) }) {
                return true
            }
            if (NON_MUSIC_NAME_CONTAINS.any { token -> resolvedName.contains(token) }) {
                return true
            }
            val baseName = resolvedName.substringBeforeLast('.')
            if (baseName in setOf("recording", "notification", "alarm", "ringtone", "beep", "chime", "click", "shutter")) {
                return true
            }
        }
        return false
    }

    /**
     * Music-library eligibility: supported audio-only format AND not a non-music audio file.
     * Do NOT use this for manual playback from the File Manager; use [isAudioOnlySupportedMusicItem] instead.
     */
    fun isMusicLibraryCandidate(context: Context, item: FileItem): Boolean {
        if (!isAudioOnlySupportedMusicItem(context, item)) return false
        return !isNonMusicAudioFile(path = item.path, fileName = item.name)
    }

    fun isAudioOnlySupportedMusicItem(context: Context, item: FileItem): Boolean {
        if (!isSupportedMusicFileItem(item)) return false
        return !containsVideoStream(
            context = context,
            path = item.path,
            contentUriString = item.contentUriString,
            modifiedMs = item.modifiedTime,
            sizeBytes = item.sizeBytes
        )
    }

    fun isAudioOnlySupportedMusicTrack(context: Context, track: MusicTrack): Boolean {
        if (!isSupportedMusicTrack(track)) return false
        return !containsVideoStream(
            context = context,
            path = track.path,
            contentUriString = track.contentUriString,
            modifiedMs = track.dateModifiedMs,
            sizeBytes = track.sizeBytes
        )
    }

    private fun probeHasVideoTrack(
        context: Context,
        path: String,
        contentUriString: String?
    ): Boolean {
        val file = path.takeIf { it.isNotBlank() && !it.startsWith("content://") }?.let { File(it) }
            ?.takeIf { it.exists() && it.isFile }
        val uri = contentUriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }

        if (file == null && uri == null) return false

        // 1. Check MediaMetadataRetriever video flags/dimensions
        val retriever = MediaMetadataRetriever()
        try {
            val configured = if (file != null) {
                runCatching { retriever.setDataSource(file.absolutePath) }.isSuccess
            } else {
                false
            } || (uri != null && runCatching { retriever.setDataSource(context, uri) }.isSuccess)

            if (configured) {
                val hasVideoMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                if (hasVideoMeta.equals("yes", ignoreCase = true) || hasVideoMeta == "1") {
                    return true
                }
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (width > 0 && height > 0) {
                    return true
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        // 2. Fallback inspect container tracks with MediaExtractor
        val extractor = MediaExtractor()
        try {
            val configured = if (file != null) {
                runCatching { extractor.setDataSource(file.absolutePath) }.isSuccess
            } else {
                false
            } || (uri != null && runCatching { extractor.setDataSource(context, uri, null) }.isSuccess)

            if (configured) {
                val count = extractor.trackCount
                for (i in 0 until count) {
                    val format = extractor.getTrackFormat(i)
                    val trackMime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.ROOT).orEmpty()
                    if (trackMime.startsWith("video/")) {
                        return true
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { extractor.release() }
        }

        return false
    }
}
