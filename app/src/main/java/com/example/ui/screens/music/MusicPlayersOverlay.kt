package com.example.ui.screens.music

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.data.music.MusicRepeatMode
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.components.BackgroundAtmosphere
import com.example.ui.components.glassmorphicSurface
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenMusicPlayer(
    state: MusicUiState,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAddTrackToPlaylist: (String, String) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, String) -> Unit = { _, _ -> },
    onSetSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    audioSessionIdProvider: () -> Int = { 0 },
    inactivityTimeoutMs: Long = 30_000L
) {
    val track = state.currentTrack
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val prefs = LocalAppPreferences.current
    val accentColor = MaterialTheme.colorScheme.primary

    var showMoreMenu by remember { mutableStateOf(false) }
    var showLyrics by remember(track?.path) { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showTrackInfoDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showInAppEqualizerDialog by remember { mutableStateOf(false) }

    var isBlackScreenMode by rememberSaveable { mutableStateOf(false) }
    var lastInteractionRealtimeMs by rememberSaveable { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var wasBackgrounded by rememberSaveable { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    val resetInactivityTimer: () -> Unit = {
        lastInteractionRealtimeMs = SystemClock.elapsedRealtime()
        wasBackgrounded = false
        interactionNonce++
    }
    val exitBlackScreenAndResetTimer: () -> Unit = {
        isBlackScreenMode = false
        lastInteractionRealtimeMs = SystemClock.elapsedRealtime()
        wasBackgrounded = false
        interactionNonce++
    }

    LaunchedEffect(state.isPlaying, isBlackScreenMode, interactionNonce, inactivityTimeoutMs) {
        if (state.isPlaying && !isBlackScreenMode && inactivityTimeoutMs > 0L) {
            delay(inactivityTimeoutMs)
            if (state.isPlaying) {
                isBlackScreenMode = true
                showMoreMenu = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.isPlaying, isBlackScreenMode, inactivityTimeoutMs) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasBackgrounded = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasBackgrounded) {
                        wasBackgrounded = false
                        if (state.isPlaying && !isBlackScreenMode && inactivityTimeoutMs > 0L) {
                            val elapsed = SystemClock.elapsedRealtime() - lastInteractionRealtimeMs
                            if (elapsed >= inactivityTimeoutMs) {
                                isBlackScreenMode = true
                                showMoreMenu = false
                            } else {
                                interactionNonce++
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val hostWindow = remember(context) { context.findHostActivity()?.window }
    DisposableEffect(hostWindow, isBlackScreenMode) {
        if (hostWindow != null) {
            runCatching {
                val insetsController = WindowCompat.getInsetsController(hostWindow, hostWindow.decorView)
                if (isBlackScreenMode) {
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        onDispose {
            if (hostWindow != null && isBlackScreenMode) {
                runCatching {
                    WindowCompat.getInsetsController(hostWindow, hostWindow.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            isBlackScreenMode -> exitBlackScreenAndResetTimer()
            showLyrics -> showLyrics = false
            else -> onCollapse()
        }
    }

    if (track == null) {
        onCollapse()
        return
    }

    // Real system media volume control synced with hardware volume keys
    val audioManager = remember(context) {
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    var volumeFraction by remember(audioManager) {
        mutableFloatStateOf(readMediaVolumeFraction(audioManager))
    }
    var lastNonZeroVolume by remember {
        mutableFloatStateOf(volumeFraction.takeIf { it > 0.05f } ?: 0.5f)
    }

    DisposableEffect(context, audioManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val updated = readMediaVolumeFraction(audioManager)
                volumeFraction = updated
                if (updated > 0.05f) {
                    lastNonZeroVolume = updated
                }
            }
        }
        val registered = runCatching {
            val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ContextCompat.registerReceiver(context, receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            }
            true
        }.getOrDefault(false)
        onDispose {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current

    // System Equalizer Activity launcher
    val equalizerActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { _ -> }

    val openEqualizer: () -> Unit = {
        val sessionId = audioSessionIdProvider()
        val systemEqIntent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val canOpenSystemEq = runCatching {
            context.packageManager.resolveActivity(systemEqIntent, 0) != null
        }.getOrDefault(false)

        if (canOpenSystemEq) {
            runCatching {
                equalizerActivityLauncher.launch(systemEqIntent)
            }.onFailure {
                showInAppEqualizerDialog = true
            }
        } else {
            showInAppEqualizerDialog = true
        }
    }

    val hasLyrics = !track.lyricsText.isNullOrBlank()
    val lyricsSupported = state.settings.lyricsDisplayEnabled
    val cardBorderColor = if (isDark) {
        MusicPalette.BorderSubtle
    } else {
        Color.White.copy(alpha = 0.85f)
    }

    val allowPlayerAnims = state.settings.playbackAnimationsEnabled && prefs.animationsEnabled
    val favoriteScale by animateFloatAsState(
        targetValue = if (track.isFavorite && allowPlayerAnims) 1.14f else 1f,
        animationSpec = if (allowPlayerAnims) {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "favorite_scale"
    )
    val playButtonScale by animateFloatAsState(
        targetValue = if (state.isPlaying || !allowPlayerAnims) 1.0f else 0.96f,
        animationSpec = if (allowPlayerAnims) {
            spring(stiffness = Spring.StiffnessMediumLow)
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "play_button_scale"
    )

    val blackScreenArtworkModel: Any? = remember(track.artworkCachePath) {
        val art = track.artworkCachePath
        when {
            art.isNullOrBlank() -> null
            art.startsWith("content://") ||
                art.startsWith("file://") ||
                art.startsWith("http://") ||
                art.startsWith("https://") -> Uri.parse(art)
            else -> File(art).takeIf { it.exists() && it.length() > 0L }
        }
    }

    Surface(
        color = if (isBlackScreenMode) Color.Black else MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .testTag("full_screen_music_player")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isBlackScreenMode) {
                    if (!isBlackScreenMode) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    resetInactivityTimer()
                                }
                            }
                        }
                    }
                }
        ) {
            if (!isBlackScreenMode) {
                // LinkUp's exact global background (theme image, animated waves, and light/dark overlay)
                BackgroundAtmosphere(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("full_player_linkup_background")
                )

                // Foreground Responsive Content Container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 1. Minimal Top Bar: Collapse Left + Optional Sleep Indicator + More Menu Right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onCollapse,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_collapse")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.music_collapse_player_desc),
                                tint = MusicPalette.TextPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        if (state.sleepTimerRemainingSec != null) {
                            Row(
                                modifier = Modifier
                                    .glassmorphicSurface(
                                        isDark = isDark,
                                        shape = RoundedCornerShape(16.dp),
                                        accentColor = accentColor,
                                        frostedEnabled = prefs.frostedGlassEnabled
                                    )
                                    .clickable { showSleepTimerDialog = true }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bedtime,
                                    contentDescription = stringResource(R.string.music_sleep_timer_title),
                                    tint = MusicPalette.RedAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                val rem = state.sleepTimerRemainingSec
                                Text(
                                    text = "%d:%02d".format(rem / 60, rem % 60),
                                    color = MusicPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(48.dp))
                        }

                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("full_player_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.action_more_options),
                                    tint = MusicPalette.TextPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                modifier = Modifier.background(MusicPalette.SurfaceOpaque)
                            ) {
                                if (lyricsSupported && hasLyrics) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(if (showLyrics) R.string.music_show_album_cover else R.string.music_view_lyrics),
                                                color = MusicPalette.TextPrimary,
                                                fontSize = 14.sp
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Lyrics,
                                                contentDescription = null,
                                                tint = MusicPalette.RedAccent
                                            )
                                        },
                                        modifier = Modifier.testTag("full_player_menu_lyrics"),
                                        onClick = {
                                            showMoreMenu = false
                                            showLyrics = !showLyrics
                                        }
                                    )
                                }

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.music_add_to_playlist), color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                            contentDescription = null,
                                            tint = MusicPalette.TextPrimary
                                        )
                                    },
                                    modifier = Modifier.testTag("full_player_menu_add_playlist"),
                                    onClick = {
                                        showMoreMenu = false
                                        showAddToPlaylistDialog = true
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        val timerLabel = state.sleepTimerRemainingSec?.let { rem ->
                                            stringResource(R.string.music_sleep_timer_menu_fmt, rem / 60, rem % 60)
                                        } ?: stringResource(R.string.music_sleep_timer_title)
                                        Text(timerLabel, color = MusicPalette.TextPrimary, fontSize = 14.sp)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Bedtime,
                                            contentDescription = null,
                                            tint = MusicPalette.TextPrimary
                                        )
                                    },
                                    modifier = Modifier.testTag("full_player_menu_sleep_timer"),
                                    onClick = {
                                        showMoreMenu = false
                                        showSleepTimerDialog = true
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.music_equalizer), color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Equalizer,
                                            contentDescription = null,
                                            tint = MusicPalette.TextPrimary
                                        )
                                    },
                                    modifier = Modifier.testTag("full_player_menu_equalizer"),
                                    onClick = {
                                        showMoreMenu = false
                                        openEqualizer()
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.music_share_audio_file), color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = null,
                                            tint = MusicPalette.TextPrimary
                                        )
                                    },
                                    modifier = Modifier.testTag("full_player_menu_share"),
                                    onClick = {
                                        showMoreMenu = false
                                        if (unifiedShareHandler != null) {
                                            unifiedShareHandler(listOf(track.toFileItem()))
                                        } else {
                                            when (val res = ShareHelper.shareFiles(context, listOf(track.toFileItem()))) {
                                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                                is ShareActionResult.Failure -> onShowMessage(res.error)
                                            }
                                        }
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.music_track_info_title), color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            tint = MusicPalette.TextPrimary
                                        )
                                    },
                                    modifier = Modifier.testTag("full_player_menu_info"),
                                    onClick = {
                                        showMoreMenu = false
                                        showTrackInfoDialog = true
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // 2. Centered Square Album Artwork (with smooth track-change transition) or Lyrics Stage
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = min(maxWidth, maxHeight).coerceAtMost(360.dp) * 0.90f
                        val displayLyrics = showLyrics && lyricsSupported && hasLyrics

                        AnimatedContent(
                            targetState = track.path to displayLyrics,
                            transitionSpec = {
                                (fadeIn(tween(320)) + scaleIn(initialScale = 0.94f, animationSpec = tween(320)))
                                    .togetherWith(
                                        fadeOut(tween(220)) + scaleOut(targetScale = 0.97f, animationSpec = tween(220))
                                    )
                            },
                            label = "full_player_artwork_stage"
                        ) { (_, showingLyrics) ->
                            if (showingLyrics) {
                                Box(
                                    modifier = Modifier
                                        .size(artSize)
                                        .glassmorphicSurface(
                                            isDark = isDark,
                                            shape = RoundedCornerShape(24.dp),
                                            accentColor = accentColor,
                                            frostedEnabled = prefs.frostedGlassEnabled
                                        )
                                        .clickable { showLyrics = false }
                                        .padding(18.dp)
                                ) {
                                    Text(
                                        text = track.lyricsText.orEmpty(),
                                        color = MusicPalette.TextPrimary,
                                        fontSize = 15.sp,
                                        lineHeight = 25.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                    )
                                }
                            } else {
                                val artModel: Any? = remember(track.artworkCachePath) {
                                    val art = track.artworkCachePath
                                    when {
                                        art.isNullOrBlank() -> null
                                        art.startsWith("content://") ||
                                            art.startsWith("file://") ||
                                            art.startsWith("http://") ||
                                            art.startsWith("https://") -> Uri.parse(art)
                                        else -> File(art).takeIf { it.exists() && it.length() > 0L }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(artSize)
                                        .shadow(
                                            elevation = if (isDark) 18.dp else 12.dp,
                                            shape = RoundedCornerShape(24.dp),
                                            ambientColor = accentColor.copy(alpha = 0.28f),
                                            spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.18f)
                                        )
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(MusicPalette.SurfaceElevated)
                                        .border(1.dp, cardBorderColor, RoundedCornerShape(24.dp))
                                        .testTag("full_player_artwork")
                                ) {
                                    if (artModel != null) {
                                        AsyncImage(
                                            model = artModel,
                                            contentDescription = stringResource(R.string.music_cover_art_desc_fmt, track.title),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Image(
                                            painter = painterResource(id = R.drawable.img_music_default_cover),
                                            contentDescription = stringResource(R.string.music_cover_art_desc_fmt, track.title),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 3. Song Information Row: Title + Artist Left, Heart Favorite Toggle Right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = MusicPalette.TextPrimary,
                                style = MaterialTheme.typography.headlineSmall,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("full_player_title")
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = track.artist,
                                color = MusicPalette.TextSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("full_player_artist")
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = { onToggleFavorite(track) },
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = favoriteScale
                                    scaleY = favoriteScale
                                }
                                .testTag("full_player_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = stringResource(if (track.isFavorite) R.string.music_remove_from_favorites else R.string.music_add_to_favorites),
                                tint = if (track.isFavorite) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 4. Playback Progress Slider + Time Indicators
                    Slider(
                        value = state.progressFraction,
                        onValueChange = { frac ->
                            if (state.durationMs > 0L) {
                                onSeekTo((frac * state.durationMs).toLong())
                            }
                        },
                        enabled = state.durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = MusicPalette.RedAccent,
                            activeTrackColor = MusicPalette.RedAccent,
                            inactiveTrackColor = MusicPalette.BorderSubtle.copy(alpha = 0.75f),
                            disabledThumbColor = MusicPalette.TextMuted,
                            disabledActiveTrackColor = MusicPalette.TextMuted,
                            disabledInactiveTrackColor = MusicPalette.SurfaceElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("full_player_progress_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMusicDuration(state.positionMs),
                            color = MusicPalette.TextSecondary,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.testTag("full_player_current_time")
                        )
                        Text(
                            text = formatMusicDuration(state.durationMs),
                            color = MusicPalette.TextSecondary,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.testTag("full_player_total_time")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 5. Main Playback Controls: Repeat | Previous | Large Circular Play/Pause | Next | Queue
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = onCycleRepeat,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("full_player_repeat_button")
                            ) {
                                Icon(
                                    imageVector = if (state.repeatMode == MusicRepeatMode.ONE) {
                                        Icons.Default.RepeatOne
                                    } else {
                                        Icons.Default.Repeat
                                    },
                                    contentDescription = stringResource(state.repeatMode.labelRes),
                                    tint = if (state.repeatMode == MusicRepeatMode.OFF) {
                                        MusicPalette.TextSecondary
                                    } else {
                                        MusicPalette.RedAccent
                                    },
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            if (state.repeatMode != MusicRepeatMode.OFF) {
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(MusicPalette.RedAccent)
                                )
                            }
                        }

                        IconButton(
                            onClick = onSkipPrevious,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("full_player_previous_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = stringResource(R.string.music_previous_track),
                                tint = MusicPalette.TextPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .graphicsLayer {
                                    scaleX = playButtonScale
                                    scaleY = playButtonScale
                                }
                                .shadow(
                                    elevation = 10.dp,
                                    shape = CircleShape,
                                    ambientColor = accentColor.copy(alpha = 0.45f),
                                    spotColor = accentColor.copy(alpha = 0.45f)
                                )
                                .clip(CircleShape)
                                .background(MusicPalette.RedAccent)
                                .clickable(onClick = onTogglePlayPause)
                                .testTag("full_player_play_pause_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = state.isPlaying,
                                transitionSpec = {
                                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f))
                                        .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.8f))
                                },
                                label = "play_pause_icon"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
                                    tint = MusicPalette.OnAccent,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onSkipNext,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("full_player_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = stringResource(R.string.music_next_track),
                                tint = MusicPalette.TextPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = { showQueueSheet = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_queue_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = stringResource(R.string.music_open_queue_desc),
                                tint = MusicPalette.TextPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 6. Minimal Bottom Control Panel (LinkUp Frosted Glassmorphic Bar): Equalizer + Volume Icon + Interactive Volume Slider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassmorphicSurface(
                                isDark = isDark,
                                shape = RoundedCornerShape(20.dp),
                                accentColor = accentColor,
                                frostedEnabled = prefs.frostedGlassEnabled
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = openEqualizer,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_equalizer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Equalizer,
                                contentDescription = stringResource(R.string.music_equalizer),
                                tint = MusicPalette.TextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(MusicPalette.BorderSubtle)
                        )

                        IconButton(
                            onClick = {
                                val nextFrac = if (volumeFraction <= 0.01f) {
                                    lastNonZeroVolume.coerceIn(0.15f, 1f)
                                } else {
                                    lastNonZeroVolume = volumeFraction
                                    0f
                                }
                                volumeFraction = nextFrac
                                writeMediaVolumeFraction(audioManager, nextFrac)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_volume_icon")
                        ) {
                            val volIcon = when {
                                volumeFraction <= 0.01f -> Icons.AutoMirrored.Filled.VolumeOff
                                volumeFraction < 0.45f -> Icons.AutoMirrored.Filled.VolumeDown
                                else -> Icons.AutoMirrored.Filled.VolumeUp
                            }
                            Icon(
                                imageVector = volIcon,
                                contentDescription = stringResource(if (volumeFraction <= 0.01f) R.string.music_unmute_volume_desc else R.string.music_mute_volume_desc),
                                tint = if (volumeFraction <= 0.01f) MusicPalette.TextSecondary else MusicPalette.RedAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Slider(
                            value = volumeFraction,
                            onValueChange = { frac ->
                                val clamped = frac.coerceIn(0f, 1f)
                                volumeFraction = clamped
                                if (clamped > 0.05f) {
                                    lastNonZeroVolume = clamped
                                }
                                writeMediaVolumeFraction(audioManager, clamped)
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = MusicPalette.RedAccent,
                                activeTrackColor = MusicPalette.RedAccent,
                                inactiveTrackColor = MusicPalette.BorderSubtle.copy(alpha = 0.75f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                                .testTag("full_player_volume_slider")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
            } else {
                // Automatic pure black-screen mode: hides all controls/text and displays only centered album artwork
                val returnLabel = stringResource(R.string.music_return_to_player)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .testTag("full_player_black_screen_mode")
                        .semantics {
                            onClick(label = returnLabel) {
                                exitBlackScreenAndResetTimer()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                waitForUpOrCancellation()
                                exitBlackScreenAndResetTimer()
                            }
                        }
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val artworkSize = min(maxWidth, maxHeight) * 0.72f
                    if (blackScreenArtworkModel != null) {
                        AsyncImage(
                            model = blackScreenArtworkModel,
                            contentDescription = stringResource(R.string.music_cover_art_desc_fmt, track.title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(artworkSize)
                                .clip(RoundedCornerShape(24.dp))
                                .testTag("full_player_black_screen_artwork")
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_music_default_cover),
                            contentDescription = stringResource(R.string.music_cover_art_desc_fmt, track.title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(artworkSize)
                                .clip(RoundedCornerShape(24.dp))
                                .testTag("full_player_black_screen_artwork")
                        )
                    }
                }
            }
        }
    }

    // 7. Queue / Playlist Bottom Sheet (Adapted to LinkUp Surface & Accent Identity)
    if (!isBlackScreenMode && showQueueSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                resetInactivityTimer()
                showQueueSheet = false
            },
            sheetState = sheetState,
            containerColor = MusicPalette.SurfaceOpaque,
            contentColor = MusicPalette.TextPrimary,
            modifier = Modifier.testTag("full_player_queue_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    resetInactivityTimer()
                                }
                            }
                        }
                    }
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.queueTitle.ifBlank { stringResource(R.string.status_now_playing) },
                            color = MusicPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("queue_sheet_title")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(
                                if (state.queue.size == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                                state.queue.size
                            ),
                            color = MusicPalette.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("queue_sheet_count")
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_shuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = stringResource(if (state.isShuffleEnabled) R.string.music_shuffle_on_desc else R.string.music_shuffle_off_desc),
                                tint = if (state.isShuffleEnabled) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_queue_repeat_button")
                        ) {
                            Icon(
                                imageVector = if (state.repeatMode == MusicRepeatMode.ONE) {
                                    Icons.Default.RepeatOne
                                } else {
                                    Icons.Default.Repeat
                                },
                                contentDescription = stringResource(state.repeatMode.labelRes),
                                tint = if (state.repeatMode == MusicRepeatMode.OFF) {
                                    MusicPalette.TextSecondary
                                } else {
                                    MusicPalette.RedAccent
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        if (state.queue.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    onClearQueue()
                                    showQueueSheet = false
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("queue_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = stringResource(R.string.music_clear_queue_desc),
                                    tint = MusicPalette.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MusicPalette.BorderSubtle,
                    modifier = Modifier.padding(vertical = 8.dp)
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.queue, key = { idx, item -> "${item.path}_$idx" }) { idx, qTrack ->
                        val isCurrent = idx == state.currentQueueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassmorphicSurface(
                                    isDark = isDark,
                                    shape = RoundedCornerShape(14.dp),
                                    isSelected = isCurrent,
                                    accentColor = accentColor,
                                    frostedEnabled = prefs.frostedGlassEnabled
                                )
                                .clickable { onJumpToQueueIndex(idx) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("queue_item_$idx"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkImage(
                                artworkPath = qTrack.artworkCachePath,
                                contentDescription = qTrack.title,
                                size = 44.dp,
                                cornerRadius = 8.dp,
                                useMinimalIconFallback = true
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isCurrent) {
                                        Icon(
                                            imageVector = Icons.Default.GraphicEq,
                                            contentDescription = stringResource(R.string.music_currently_playing_desc),
                                            tint = MusicPalette.RedAccent,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .padding(end = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = qTrack.title,
                                        color = if (isCurrent) MusicPalette.RedAccent else MusicPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = qTrack.artist,
                                    color = MusicPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (idx > 0) {
                                IconButton(
                                    onClick = { onMoveQueueItem(idx, idx - 1) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("queue_move_up_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowUpward,
                                        contentDescription = stringResource(R.string.music_move_up),
                                        tint = MusicPalette.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (idx < state.queue.lastIndex) {
                                IconButton(
                                    onClick = { onMoveQueueItem(idx, idx + 1) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("queue_move_down_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = stringResource(R.string.music_move_down),
                                        tint = MusicPalette.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveFromQueue(idx) },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("queue_remove_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.music_remove_from_queue_desc),
                                    tint = MusicPalette.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (!isBlackScreenMode && showAddToPlaylistDialog) {
        MusicAddToPlaylistDialog(
            track = track,
            playlists = state.playlists,
            onAddTrackToExisting = { playlist ->
                onAddTrackToPlaylist(playlist.id, track.path)
                onShowMessage(context.getString(R.string.music_added_to_playlist_fmt, track.title, playlist.name))
            },
            onCreatePlaylistAndAdd = { name ->
                onCreatePlaylistAndAdd(name, track.path)
                onShowMessage(context.getString(R.string.music_created_playlist_and_added_fmt, name))
            },
            onDismiss = {
                resetInactivityTimer()
                showAddToPlaylistDialog = false
            }
        )
    }

    if (!isBlackScreenMode && showTrackInfoDialog) {
        MusicTrackInfoDialog(
            track = track,
            onDismiss = {
                resetInactivityTimer()
                showTrackInfoDialog = false
            }
        )
    }

    if (!isBlackScreenMode && showSleepTimerDialog) {
        SleepTimerQuickDialog(
            remainingSec = state.sleepTimerRemainingSec,
            onSelectMinutes = { mins ->
                resetInactivityTimer()
                if (mins <= 0) onCancelSleepTimer() else onSetSleepTimer(mins)
                showSleepTimerDialog = false
            },
            onDismiss = {
                resetInactivityTimer()
                showSleepTimerDialog = false
            }
        )
    }

    if (!isBlackScreenMode && showInAppEqualizerDialog) {
        DeviceEqualizerDialog(
            audioSessionId = audioSessionIdProvider(),
            onUnsupported = {
                showInAppEqualizerDialog = false
                onShowMessage(context.getString(R.string.music_equalizer_unsupported))
            },
            onDismiss = {
                resetInactivityTimer()
                showInAppEqualizerDialog = false
            }
        )
    }
}

@Composable
private fun SleepTimerQuickDialog(
    remainingSec: Int?,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        titleContentColor = MusicPalette.TextPrimary,
        textContentColor = MusicPalette.TextPrimary,
        title = { Text(stringResource(R.string.music_sleep_timer_title), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (remainingSec != null) {
                    Text(
                        text = stringResource(R.string.music_sleep_remaining_fmt, remainingSec / 60, remainingSec % 60),
                        color = MusicPalette.RedAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                listOf(15, 30, 45, 60).forEach { mins ->
                    TextButton(
                        onClick = { onSelectMinutes(mins) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.music_sleep_minutes_fmt, mins),
                            color = MusicPalette.TextPrimary,
                            fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (remainingSec != null) {
                    TextButton(
                        onClick = { onSelectMinutes(0) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.music_turn_off_timer),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = MusicPalette.TextSecondary)
            }
        }
    )
}

@Composable
private fun DeviceEqualizerDialog(
    audioSessionId: Int,
    onUnsupported: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val eqInstance = remember(audioSessionId) {
        if (audioSessionId < 0) null
        else runCatching { Equalizer(0, audioSessionId) }.getOrNull()
    }

    if (eqInstance == null) {
        DisposableEffect(Unit) {
            onUnsupported()
            onDispose {}
        }
        return
    }

    DisposableEffect(eqInstance) {
        onDispose {
            runCatching { eqInstance.release() }
        }
    }

    val numBands = remember(eqInstance) { runCatching { eqInstance.numberOfBands.toInt() }.getOrDefault(0) }
    val range = remember(eqInstance) {
        runCatching { eqInstance.bandLevelRange }.getOrNull() ?: shortArrayOf(-1500, 1500)
    }
    val minMb = range.getOrElse(0) { -1500 }.toFloat()
    val maxMb = range.getOrElse(1) { 1500 }.toFloat().coerceAtLeast(minMb + 1f)
    val presetCount = remember(eqInstance) { runCatching { eqInstance.numberOfPresets.toInt() }.getOrDefault(0) }
    val presetNames = remember(eqInstance, presetCount) {
        (0 until presetCount).map { idx ->
            runCatching { eqInstance.getPresetName(idx.toShort()) }.getOrDefault(
                context.getString(R.string.music_eq_preset_fmt, idx + 1)
            )
        }
    }

    var isEnabled by remember(eqInstance) { mutableStateOf(runCatching { eqInstance.enabled }.getOrDefault(true)) }
    var selectedPreset by remember(eqInstance) {
        mutableIntStateOf(runCatching { eqInstance.currentPreset.toInt() }.getOrDefault(-1))
    }
    val bandLevels = remember(eqInstance, numBands) {
        mutableStateListOf<Float>().apply {
            for (i in 0 until numBands) {
                add(runCatching { eqInstance.getBandLevel(i.toShort()).toFloat() }.getOrDefault(0f))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        titleContentColor = MusicPalette.TextPrimary,
        textContentColor = MusicPalette.TextPrimary,
        modifier = Modifier.testTag("full_player_equalizer_dialog"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.music_equalizer), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Switch(
                    checked = isEnabled,
                    onCheckedChange = { checked ->
                        isEnabled = checked
                        runCatching { eqInstance.enabled = checked }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = MusicPalette.RedAccent)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (presetNames.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(presetNames) { idx, presetName ->
                            FilterChip(
                                selected = selectedPreset == idx,
                                onClick = {
                                    selectedPreset = idx
                                    runCatching {
                                        eqInstance.usePreset(idx.toShort())
                                        for (b in 0 until numBands) {
                                            bandLevels[b] = eqInstance.getBandLevel(b.toShort()).toFloat()
                                        }
                                    }
                                },
                                label = { Text(presetName, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MusicPalette.RedAccent,
                                    selectedLabelColor = MusicPalette.OnAccent,
                                    labelColor = MusicPalette.TextPrimary
                                )
                            )
                        }
                    }
                }

                for (band in 0 until numBands) {
                    val centerHz = remember(eqInstance, band) {
                        runCatching { eqInstance.getCenterFreq(band.toShort()) / 1000 }.getOrDefault(0)
                    }
                    val label = if (centerHz >= 1000) {
                        stringResource(R.string.music_eq_khz_fmt, centerHz / 1000)
                    } else {
                        stringResource(R.string.music_eq_hz_fmt, centerHz)
                    }
                    val levelDb = (bandLevels.getOrElse(band) { 0f } / 100f)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, color = MusicPalette.TextSecondary, fontSize = 12.sp)
                            Text(stringResource(R.string.music_eq_db_fmt, levelDb), color = MusicPalette.RedAccent, fontSize = 12.sp)
                        }
                        Slider(
                            value = bandLevels.getOrElse(band) { 0f },
                            onValueChange = { value ->
                                if (band < bandLevels.size) {
                                    bandLevels[band] = value
                                }
                                runCatching {
                                    eqInstance.setBandLevel(band.toShort(), value.roundToInt().toShort())
                                }
                            },
                            valueRange = minMb..maxMb,
                            enabled = isEnabled,
                            colors = SliderDefaults.colors(
                                thumbColor = MusicPalette.RedAccent,
                                activeTrackColor = MusicPalette.RedAccent,
                                inactiveTrackColor = MusicPalette.BorderSubtle
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_done), color = MusicPalette.RedAccent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

private fun readMediaVolumeFraction(audioManager: AudioManager?): Float {
    if (audioManager == null) return 0.7f
    return runCatching {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        cur.toFloat() / max.toFloat()
    }.getOrDefault(0.7f)
}

private fun writeMediaVolumeFraction(audioManager: AudioManager?, fraction: Float) {
    if (audioManager == null) return
    runCatching {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = (fraction.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
