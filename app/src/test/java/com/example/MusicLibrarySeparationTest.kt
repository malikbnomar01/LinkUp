package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.music.MusicFormatPolicy
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicPlayerController
import com.example.data.music.MusicSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicLibrarySeparationTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        tempDir = File(context.cacheDir, "music_sep_${System.nanoTime()}").apply { mkdirs() }
        MusicFormatPolicy.clearVideoProbeCache()
    }

    @After
    fun tearDown() {
        MusicFormatPolicy.clearVideoProbeCache()
        tempDir.deleteRecursively()
    }

    @Test
    fun musicLibraryClassifier_excludesNonMusicAndPreservesRealSongTitles() {
        // Real songs that must NOT be falsely excluded
        assertFalse(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Music/Call Me Maybe.mp3", "Call Me Maybe.mp3"))
        assertFalse(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Music/My Voice.mp3", "My Voice.mp3"))
        assertFalse(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Download/Midnight Drive.wav", "Midnight Drive.wav"))

        // Non-music audio that MUST be excluded from Music library
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Recordings/interview.mp3", "interview.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/MIUI/sound_recorder/call_rec/012345.mp3", "012345.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Music/Call_Rec_2026.mp3", "Call_Rec_2026.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Music/Voice_Note_001.wav", "Voice_Note_001.wav"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Notifications/ping.mp3", "ping.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Alarms/morning.wav", "morning.wav"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Ringtones/classic.mp3", "classic.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/system/media/audio/ui/Lock.wav", "Lock.wav"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD-20261225-WA0001.mp3", "AUD-20261225-WA0001.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Music/PTT-20261225-WA0002.mp3", "PTT-20261225-WA0002.mp3"))
        assertTrue(MusicFormatPolicy.isNonMusicAudioFile("/storage/emulated/0/Telegram/Telegram Audio/msg.mp3", "msg.mp3"))
    }

    @Test
    fun loadAllTracks_usesMediaStoreFlags_excludesNonMusic_andDeduplicates() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)

        val cols = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.IS_MUSIC)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_PODCAST)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.IS_AUDIOBOOK)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(MediaStore.Audio.Media.IS_RECORDING)
            }
        }.toTypedArray()

        val cursor = MatrixCursor(cols).apply {
            fun addAudioRow(
                id: Long,
                name: String,
                path: String,
                size: Long,
                duration: Long,
                isMusic: Int,
                isNotif: Int = 0,
                isAlarm: Int = 0,
                isRingtone: Int = 0,
                isPodcast: Int = 0,
                isAudiobook: Int = 0,
                isRecording: Int = 0,
                relPath: String = "Music/"
            ) {
                val values = mutableListOf<Any?>(
                    id, name, path, size, 1_710_000_000L, "audio/mpeg",
                    name.substringBeforeLast('.'), "Artist", "Album", 1L, duration,
                    isMusic, isNotif, isAlarm, isRingtone, isPodcast
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.add(isAudiobook)
                    values.add(relPath)
                    values.add("Music")
                    values.add(0)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    values.add(isRecording)
                }
                addRow(values.toTypedArray())
            }

            // Valid music song (plus duplicate via /sdcard/ alias)
            addAudioRow(1L, "Call Me Maybe.mp3", "/storage/emulated/0/Music/Call Me Maybe.mp3", 4_200_000L, 195_000L, isMusic = 1)
            addAudioRow(2L, "Call Me Maybe.mp3", "/sdcard/Music/Call Me Maybe.mp3", 4_200_000L, 195_000L, isMusic = 1)
            // Valid second music song
            addAudioRow(3L, "My Voice.mp3", "/storage/emulated/0/Music/My Voice.mp3", 3_100_000L, 180_000L, isMusic = 1)
            // Excluded via MediaStore flags
            addAudioRow(4L, "Chime.mp3", "/storage/emulated/0/Music/Chime.mp3", 50_000L, 2_000L, isMusic = 1, isNotif = 1)
            addAudioRow(5L, "WakeUp.mp3", "/storage/emulated/0/Music/WakeUp.mp3", 120_000L, 15_000L, isMusic = 1, isAlarm = 1)
            addAudioRow(6L, "Ring.mp3", "/storage/emulated/0/Music/Ring.mp3", 220_000L, 20_000L, isMusic = 1, isRingtone = 1)
            addAudioRow(7L, "Memo.mp3", "/storage/emulated/0/Music/Memo.mp3", 500_000L, 60_000L, isMusic = 1, isRecording = 1)
            addAudioRow(8L, "NonMusic.mp3", "/storage/emulated/0/Music/NonMusic.mp3", 400_000L, 45_000L, isMusic = 0)
            // Falsely tagged IS_MUSIC=1 in excluded folder / prefix
            addAudioRow(9L, "PTT-20261225.mp3", "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/PTT-20261225.mp3", 300_000L, 30_000L, isMusic = 1, relPath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/")
            addAudioRow(10L, "Call_Rec_555.mp3", "/storage/emulated/0/Recordings/Call/Call_Rec_555.mp3", 900_000L, 90_000L, isMusic = 1, relPath = "Recordings/Call/")
        }

        ShadowContentResolver.registerProviderInternal(
            MediaStore.AUTHORITY,
            SimpleAudioProvider(cursor)
        )

        val store = MusicLibraryStore(context)
        val loaded = store.loadAllTracks(settings = MusicSettingsState(excludeVoiceRecordings = false))

        assertEquals(
            setOf("Call Me Maybe.mp3", "My Voice.mp3"),
            loaded.filteredTracks.map { it.fileName }.toSet()
        )
        assertEquals(2, loaded.filteredTracks.size)
    }

    @Test
    fun manualPlayback_playsExcludedNonMusicAudioWithoutPollutingLibraryHistory() {
        val recordingsDir = File(tempDir, "Recordings").apply { mkdirs() }
        val voiceFile = File(recordingsDir, "Voice_Note_001.mp3").apply { writeBytes(ByteArray(128_000)) }
        val item = FileItem(
            id = voiceFile.absolutePath,
            name = voiceFile.name,
            path = voiceFile.absolutePath,
            sizeBytes = voiceFile.length(),
            modifiedTime = voiceFile.lastModified(),
            isDirectory = false,
            extension = "mp3",
            category = FileCategory.AUDIO,
            mimeType = "audio/mpeg",
            parentDirectory = recordingsDir.absolutePath
        )

        // Excluded from Music library, yet allowed for manual playback
        assertFalse(MusicFormatPolicy.isMusicLibraryCandidate(context, item))
        assertTrue(MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, item))

        val store = MusicLibraryStore(context)
        store.clearRecentlyPlayed()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val controller = MusicPlayerController(context, scope, store)
        controller.playFileItem(item)

        assertNotNull(controller.state.value.currentTrack)
        assertEquals(voiceFile.name, controller.state.value.currentTrack?.fileName)
        assertEquals(1, controller.state.value.queue.size)
        assertTrue(store.getRecentlyPlayed().isEmpty())
        assertTrue(controller.state.value.allTracks.isEmpty())
        scope.cancel()
    }

    private class SimpleAudioProvider(private val cursor: Cursor) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = if (uri.toString().contains("/audio/")) cursor else null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
