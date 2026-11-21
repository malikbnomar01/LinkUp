package com.example

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicPlaybackHolder
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.widget.MusicWidgetProvider
import com.example.widget.MusicWidgetUpdater
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MusicWidgetTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        MusicLibraryStore(context).savePlaybackSnapshot(null, 0L)
        MusicPlaybackHolder.getController(context).clearQueue()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        MusicPlaybackHolder.getController(context).clearQueue()
        MusicLibraryStore(context).savePlaybackSnapshot(null, 0L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    @Test
    fun buildRemoteViewsDisplaysCurrentTrackAndProgress() {
        val track = MusicTrack(
            path = "/storage/emulated/0/Music/MidnightCity.mp3",
            fileName = "MidnightCity.mp3",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up",
            folderPath = "/storage/emulated/0/Music",
            folderName = "Music",
            durationMs = 200_000L,
            sizeBytes = 4_000_000L,
            dateModifiedMs = 1_700_000_000_000L,
            mimeType = "audio/mpeg"
        )
        val state = MusicUiState(
            currentTrack = track,
            isPlaying = true,
            positionMs = 100_000L,
            durationMs = 200_000L,
            allTracks = listOf(track)
        )

        val remoteViews = MusicWidgetUpdater.buildRemoteViews(context, state)
        val container = LinearLayout(context)
        val inflated = remoteViews.apply(context, container)

        val statusView = inflated.findViewById<TextView>(R.id.widget_status_label)
        val titleView = inflated.findViewById<TextView>(R.id.widget_track_title)
        val artistView = inflated.findViewById<TextView>(R.id.widget_track_artist)
        val durationView = inflated.findViewById<TextView>(R.id.widget_duration_label)
        val progressBar = inflated.findViewById<ProgressBar>(R.id.widget_progress)

        assertEquals(context.getString(R.string.music_widget_status_playing), statusView.text.toString())
        assertEquals("Midnight City", titleView.text.toString())
        assertEquals("M83 • Hurry Up", artistView.text.toString())
        assertEquals("1:40 / 3:20", durationView.text.toString())
        assertEquals(50, progressBar.progress)
    }

    @Test
    fun buildRemoteViewsFallsBackToLibraryAndSnapshotWhenIdle() {
        val store = MusicLibraryStore(context)
        val savedTrack = MusicTrack(
            path = "/storage/emulated/0/Music/SavedSong.mp3",
            fileName = "SavedSong.mp3",
            title = "Saved Horizon",
            artist = "LinkUp Band",
            album = "Singles",
            folderPath = "/storage/emulated/0/Music",
            folderName = "Music",
            durationMs = 180_000L,
            sizeBytes = 2_000_000L,
            dateModifiedMs = 1_700_000_000_000L,
            mimeType = "audio/mpeg"
        )
        store.savePlaybackSnapshot(savedTrack, 45_000L)

        val loaded = store.loadPlaybackSnapshot()
        assertNotNull(loaded)
        assertEquals("Saved Horizon", loaded?.track?.title)
        assertEquals(45_000L, loaded?.positionMs)

        val idleState = MusicUiState(currentTrack = null, isPlaying = false, allTracks = emptyList())
        val resolved = MusicWidgetUpdater.resolveDisplayTrack(context, idleState)
        assertEquals("Saved Horizon", resolved?.title)

        val inflated = MusicWidgetUpdater.buildRemoteViews(context, idleState).apply(context, LinearLayout(context))
        assertEquals(
            context.getString(R.string.music_widget_status_idle),
            inflated.findViewById<TextView>(R.id.widget_status_label).text.toString()
        )
        assertEquals("Saved Horizon", inflated.findViewById<TextView>(R.id.widget_track_title).text.toString())

        store.savePlaybackSnapshot(null, 0L)
        assertNull(store.loadPlaybackSnapshot())
    }

    @Test
    fun widgetBroadcastPlayPauseAndNextControlsPlayback() {
        val file1 = File.createTempFile("widget_track_1_", ".mp3", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        }
        val file2 = File.createTempFile("widget_track_2_", ".mp3", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        }
        tempFiles.add(file1)
        tempFiles.add(file2)

        val controller = MusicPlaybackHolder.getController(context)
        controller.syncIndexedAudioFiles(
            listOf(
                FileItem(
                    id = file1.absolutePath,
                    name = file1.name,
                    path = file1.absolutePath,
                    sizeBytes = file1.length(),
                    modifiedTime = file1.lastModified(),
                    isDirectory = false,
                    extension = "mp3",
                    category = FileCategory.AUDIO,
                    mimeType = "audio/mpeg",
                    contentUriString = "content://media/external/audio/media/1",
                    parentDirectory = file1.parent ?: ""
                ),
                FileItem(
                    id = file2.absolutePath,
                    name = file2.name,
                    path = file2.absolutePath,
                    sizeBytes = file2.length(),
                    modifiedTime = file2.lastModified(),
                    isDirectory = false,
                    extension = "mp3",
                    category = FileCategory.AUDIO,
                    mimeType = "audio/mpeg",
                    contentUriString = "content://media/external/audio/media/2",
                    parentDirectory = file2.parent ?: ""
                )
            )
        )

        val deadline = System.currentTimeMillis() + 3000L
        while (controller.state.value.allTracks.size < 2 && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25L)
        }
        assertEquals(2, controller.state.value.allTracks.size)

        val provider = MusicWidgetProvider()
        provider.onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(1))

        // Press Play from idle state via widget broadcast
        provider.onReceive(context, Intent(context, MusicWidgetProvider::class.java).apply {
            action = MusicWidgetUpdater.ACTION_PLAY_PAUSE
        })

        assertTrue(controller.state.value.isPlaying)
        assertNotNull(controller.state.value.currentTrack)
        val firstPath = controller.state.value.currentTrack?.path

        // Press Next via widget broadcast
        provider.onReceive(context, Intent(context, MusicWidgetProvider::class.java).apply {
            action = MusicWidgetUpdater.ACTION_NEXT
        })

        assertTrue(controller.state.value.isPlaying)
        val secondPath = controller.state.value.currentTrack?.path
        assertEquals(
            if (firstPath == file1.absolutePath) file2.absolutePath else file1.absolutePath,
            secondPath
        )

        // Press Previous via widget broadcast
        provider.onReceive(context, Intent(context, MusicWidgetProvider::class.java).apply {
            action = MusicWidgetUpdater.ACTION_PREVIOUS
        })

        assertTrue(controller.state.value.isPlaying)
        assertEquals(firstPath, controller.state.value.currentTrack?.path)

        // Press Pause via widget broadcast
        provider.onReceive(context, Intent(context, MusicWidgetProvider::class.java).apply {
            action = MusicWidgetUpdater.ACTION_PLAY_PAUSE
        })

        assertFalse(controller.state.value.isPlaying)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
