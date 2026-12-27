package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.session.MediaSession
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VaultManager
import com.example.data.music.MusicPlaybackHolder
import com.example.data.music.MusicSettingsState
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.music.MusicPlaybackService
import com.example.ui.theme.AppThemeMode
import com.example.widget.MusicWidgetUpdater
import com.example.widget.WidgetThemePrefsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MusicNotificationServiceTest {

    private lateinit var context: Context
    private lateinit var tempArtFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WidgetThemePrefsStore.saveSync(
            context = context,
            themeMode = AppThemeMode.BLACK,
            accentColorArgb = 0xFF00A8FFL,
            frostedGlassEnabled = true
        )
        tempArtFile = File(context.cacheDir, "test_album_art.png")
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(32, 120, 220))
        }
        FileOutputStream(tempArtFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        MusicPlaybackHolder.getController(context).clearQueue(stopService = false)
    }

    @After
    fun tearDown() {
        MusicPlaybackHolder.getController(context).clearQueue(stopService = false)
        WidgetThemePrefsStore.resetSync(context)
        if (tempArtFile.exists()) {
            tempArtFile.delete()
        }
    }

    private fun sampleTrack(
        title: String = "Midnight Drive",
        artist: String = "Neon Waves",
        lyrics: String? = "[00:01.00] Secret LRC lyrics line that must never appear"
    ): MusicTrack {
        return MusicTrack(
            path = File(context.cacheDir, "${title.replace(" ", "_")}.mp3").absolutePath,
            fileName = "${title.replace(" ", "_")}.mp3",
            title = title,
            artist = artist,
            album = "Night City",
            folderPath = context.cacheDir.absolutePath,
            folderName = "Music",
            durationMs = 210_000L,
            sizeBytes = 4_200_000L,
            dateModifiedMs = 1_700_000_000_000L,
            mimeType = "audio/mpeg",
            artworkCachePath = tempArtFile.absolutePath,
            lyricsText = lyrics
        )
    }

    @Test
    fun buildNotification_usesDecoratedMediaStyleSession_showsTrackAndArtwork_excludesLyrics() {
        val controller = Robolectric.buildService(MusicPlaybackService::class.java).create()
        val service = controller.get()
        try {
            val track = sampleTrack()
            val state = MusicUiState(
                currentTrack = track,
                queue = listOf(track),
                isPlaying = true,
                isMiniPlayerVisible = true,
                positionMs = 42_000L,
                durationMs = track.durationMs,
                settings = MusicSettingsState(musicOnLockscreen = true)
            )

            val notification = service.buildNotification(state)

            assertEquals(Notification.CATEGORY_TRANSPORT, notification.category)
            assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
            assertEquals(
                Notification.DecoratedMediaCustomViewStyle::class.java.name,
                notification.extras.getString(Notification.EXTRA_TEMPLATE)
            )
            assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)

            @Suppress("DEPRECATION")
            val token = notification.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
            assertNotNull("Notification must attach active MediaSession token", token)
            assertEquals(service.getMediaSessionToken(), token)

            assertEquals("Midnight Drive", notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("Neon Waves", notification.extras.getString(Notification.EXTRA_TEXT))

            val subText = notification.extras.getString(Notification.EXTRA_SUB_TEXT).orEmpty()
            val bigText = notification.extras.getString(Notification.EXTRA_BIG_TEXT).orEmpty()
            assertFalse("Lyrics must not appear in notification title", notification.extras.getString(Notification.EXTRA_TITLE).orEmpty().contains("LRC"))
            assertFalse("Lyrics must not appear in notification text", notification.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("LRC"))
            assertFalse("Lyrics must not appear in notification subtext", subText.contains("LRC") || subText.contains("Secret"))
            assertFalse("Lyrics must not appear in notification bigText", bigText.contains("LRC") || bigText.contains("Secret"))

            assertNotNull("Album artwork large icon must be attached", notification.getLargeIcon())
            assertNotNull("Themed compact RemoteViews must be attached", notification.contentView)
            assertNotNull("Themed expanded RemoteViews must be attached", notification.bigContentView)

            val compactView = notification.contentView!!.apply(context, null)
            assertEquals("Midnight Drive", compactView.findViewById<TextView>(R.id.notif_music_compact_title).text.toString())
            assertEquals("Neon Waves", compactView.findViewById<TextView>(R.id.notif_music_compact_artist).text.toString())
            assertNotNull(compactView.findViewById<ImageView>(R.id.notif_music_compact_artwork).drawable)
            assertNotNull(compactView.findViewById<ImageView>(R.id.notif_music_compact_progress).drawable)

            val expandedView = notification.bigContentView!!.apply(context, null)
            assertEquals("Midnight Drive", expandedView.findViewById<TextView>(R.id.notif_music_expanded_title).text.toString())
            assertEquals("Neon Waves", expandedView.findViewById<TextView>(R.id.notif_music_expanded_artist).text.toString())
            assertNotNull(expandedView.findViewById<ImageView>(R.id.notif_music_expanded_artwork).drawable)
            assertNotNull(expandedView.findViewById<ImageView>(R.id.notif_music_expanded_progress).drawable)
            assertFalse(
                "Lyrics must not appear in expanded view duration or status",
                expandedView.findViewById<TextView>(R.id.notif_music_expanded_duration).text.toString().contains("LRC")
            )

            val compactActions = notification.extras.getIntArray(Notification.EXTRA_COMPACT_ACTIONS)
            assertNotNull(compactActions)
            assertEquals(3, compactActions!!.size)

            assertEquals(4, notification.actions.size)
            assertEquals(context.getString(R.string.media_action_previous), notification.actions[0].title.toString())
            assertEquals(context.getString(R.string.media_action_pause), notification.actions[1].title.toString())
            assertEquals(context.getString(R.string.media_action_next), notification.actions[2].title.toString())
            assertEquals(context.getString(R.string.media_action_stop), notification.actions[3].title.toString())
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun buildNotification_adaptsColorsForDarkLightAndGoldenThemes() {
        val controller = Robolectric.buildService(MusicPlaybackService::class.java).create()
        val service = controller.get()
        try {
            val track = sampleTrack()
            val state = MusicUiState(
                currentTrack = track,
                queue = listOf(track),
                isPlaying = true,
                isMiniPlayerVisible = true,
                positionMs = 60_000L,
                durationMs = track.durationMs
            )

            // Dark theme (default LinkUp navy/black + blue accent)
            WidgetThemePrefsStore.saveSync(context, AppThemeMode.BLACK, 0xFF00A8FFL, true)
            val darkNotif = service.buildNotification(state)
            val darkLum = ColorUtils.calculateLuminance(darkNotif.color)
            assertTrue("Dark theme notification color should be deep navy/black (lum=$darkLum)", darkLum < 0.15)
            val darkCompact = darkNotif.contentView!!.apply(context, null)
            val darkTitleColor = darkCompact.findViewById<TextView>(R.id.notif_music_compact_title).currentTextColor
            assertTrue("Dark theme title should be bright/readable", ColorUtils.calculateLuminance(darkTitleColor) > 0.7)

            // Light theme
            WidgetThemePrefsStore.saveSync(context, AppThemeMode.LIGHT, 0xFF00A8FFL, true)
            val lightNotif = service.buildNotification(state)
            val lightLum = ColorUtils.calculateLuminance(lightNotif.color)
            assertTrue("Light theme notification color should be bright (lum=$lightLum)", lightLum > 0.75)
            val lightCompact = lightNotif.contentView!!.apply(context, null)
            val lightTitleColor = lightCompact.findViewById<TextView>(R.id.notif_music_compact_title).currentTextColor
            assertTrue("Light theme title should be dark/readable", ColorUtils.calculateLuminance(lightTitleColor) < 0.15)
            assertNotEquals(darkNotif.color, lightNotif.color)

            // Golden VIP theme (when VIP active)
            VaultManager(context).activateOffer("vip_monthly")
            WidgetThemePrefsStore.saveSync(context, AppThemeMode.GOLDEN, 0xFFD4AF37L, true)
            val goldenNotif = service.buildNotification(state)
            val goldenLum = ColorUtils.calculateLuminance(goldenNotif.color)
            assertTrue("Golden VIP theme notification background should be dark obsidian", goldenLum < 0.1)
            val goldenExpanded = goldenNotif.bigContentView!!.apply(context, null)
            val goldenStatusColor = goldenExpanded.findViewById<TextView>(R.id.notif_music_expanded_status).currentTextColor
            assertEquals(Color.parseColor("#D4AF37"), goldenStatusColor)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun notificationIntents_bodyOpensMusicPlayer_controlsTargetServiceDirectly() {
        val controller = Robolectric.buildService(MusicPlaybackService::class.java).create()
        val service = controller.get()
        try {
            val track = sampleTrack()
            val state = MusicUiState(
                currentTrack = track,
                queue = listOf(track),
                isPlaying = true,
                isMiniPlayerVisible = true,
                positionMs = 15_000L,
                durationMs = track.durationMs
            )

            val notification = service.buildNotification(state)
            val contentIntent = shadowOf(notification.contentIntent).savedIntent
            assertEquals(MainActivity::class.java.name, contentIntent.component?.className)
            assertTrue(contentIntent.getBooleanExtra(MusicWidgetUpdater.EXTRA_OPEN_MUSIC_PLAYER, false))
            assertTrue(contentIntent.getBooleanExtra(MusicWidgetUpdater.EXTRA_OPEN_FULL_PLAYER, false))

            val expectedActions = listOf(
                MusicPlaybackService.ACTION_PREVIOUS,
                MusicPlaybackService.ACTION_PLAY_PAUSE,
                MusicPlaybackService.ACTION_NEXT,
                MusicPlaybackService.ACTION_STOP
            )
            expectedActions.forEachIndexed { idx, expectedAction ->
                val saved = shadowOf(notification.actions[idx].actionIntent).savedIntent
                assertEquals(MusicPlaybackService::class.java.name, saved.component?.className)
                assertEquals(expectedAction, saved.action)
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun buildNotification_pausedState_showsPlayAction_andAllowsSwipeAway() {
        val controller = Robolectric.buildService(MusicPlaybackService::class.java).create()
        val service = controller.get()
        try {
            val track = sampleTrack(title = "Horizon", artist = "Solaris")
            val state = MusicUiState(
                currentTrack = track,
                queue = listOf(track),
                isPlaying = false,
                isMiniPlayerVisible = true,
                positionMs = 60_000L,
                durationMs = track.durationMs,
                settings = MusicSettingsState(musicOnLockscreen = false)
            )

            val notification = service.buildNotification(state)
            assertEquals(context.getString(R.string.media_action_play), notification.actions[1].title.toString())
            assertEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
            assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun actionStop_clearsPlaybackAndRemovesActiveNotification() {
        val musicController = MusicPlaybackHolder.getController(context)
        val audioFile = File(context.cacheDir, "stop_test_song.mp3").apply { writeBytes(ByteArray(128)) }
        try {
            val track = MusicTrack(
                path = audioFile.absolutePath,
                fileName = audioFile.name,
                title = "Stop Me",
                artist = "LinkUp Artist",
                album = "Test Album",
                folderPath = context.cacheDir.absolutePath,
                folderName = "cache",
                durationMs = 120_000L,
                sizeBytes = audioFile.length(),
                dateModifiedMs = 1_700_000_000_000L,
                mimeType = "audio/mpeg"
            )
            musicController.playTrack(track, listOf(track))
            assertNotNull(musicController.state.value.currentTrack)

            val serviceController = Robolectric.buildService(
                MusicPlaybackService::class.java,
                Intent(context, MusicPlaybackService::class.java).setAction(MusicPlaybackService.ACTION_SYNC)
            ).create().startCommand(0, 1)

            val stopIntent = Intent(context, MusicPlaybackService::class.java).setAction(MusicPlaybackService.ACTION_STOP)
            serviceController.get().onStartCommand(stopIntent, 0, 2)

            assertNull(musicController.state.value.currentTrack)
            assertFalse(musicController.state.value.isPlaying)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val remaining = shadowOf(nm).getNotification(MusicPlaybackService.NOTIFICATION_ID)
            assertNull("Active media notification must be removed on Stop", remaining)
            serviceController.destroy()
        } finally {
            if (audioFile.exists()) audioFile.delete()
        }
    }

    @Test
    fun notificationChannel_isLowImportancePublicOnLockscreenNoBadge() {
        MusicPlaybackService.ensureNotificationChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = nm.getNotificationChannel(MusicPlaybackService.CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertFalse(channel.canShowBadge())
        assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)
    }
}
