package com.example.ui.screens.premium.tools

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.cast.CastConnectionStatus
import com.example.data.cast.CastDevice
import com.example.data.cast.CastMediaItem
import com.example.data.cast.CastMediaKind
import com.example.data.cast.CastProtocol
import com.example.data.cast.CastSessionState
import com.example.data.cast.LinkUpCastController
import com.example.data.gallery.GalleryImage
import com.example.data.music.MusicTrack
import com.example.data.video.VideoItem
import com.example.data.video.formatVideoDuration
import com.example.ui.screens.premium.rememberVipShimmerProgress
import com.example.ui.screens.premium.vipBorderBrush
import com.example.ui.screens.premium.vipGoldGradientBrush
import com.example.ui.screens.premium.vipGoldSheenBrush
import com.example.ui.theme.GoldenBurnished
import com.example.ui.theme.GoldenChampagne
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.GoldenElevatedSurface
import com.example.ui.theme.GoldenMetallicLight
import com.example.ui.theme.GoldenOnPrimary
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.GoldenPrimaryBackground
import com.example.ui.theme.GoldenSurface
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.ui.theme.VipGold
import com.example.ui.theme.VipGoldBright
import com.example.ui.theme.VipGoldDark
import com.example.ui.theme.VipGoldLight

@Composable
fun CastToolScreen(
    videos: List<VideoItem>,
    pictures: List<GalleryImage>,
    musicTracks: List<MusicTrack>,
    isVipAllowed: () -> Boolean,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context) {
        LinkUpCastController(
            context = context,
            scope = scope,
            isVipAllowedProvider = isVipAllowed
        )
    }
    val state by controller.state.collectAsState()
    var selectedTab by remember { mutableStateOf(CastMediaKind.VIDEO) }

    val videoItems = remember(videos) { videos.map { CastMediaItem.fromVideo(it) } }
    val pictureItems = remember(pictures) { pictures.map { CastMediaItem.fromPicture(it) } }
    val musicItems = remember(musicTracks) { musicTracks.map { CastMediaItem.fromMusic(it) } }

    val activeItems = when (selectedTab) {
        CastMediaKind.VIDEO -> videoItems
        CastMediaKind.PICTURE -> pictureItems
        CastMediaKind.MUSIC -> musicItems
    }

    LaunchedEffect(Unit) {
        controller.startDiscovery()
    }

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }

    BackHandler(onBack = onBack)

    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val surfaceCardColor = when {
        isGolden -> GoldenSurface
        isDark -> Color(0xFF141318)
        else -> Color(0xFFFFFCF3)
    }
    val elevatedCardColor = when {
        isGolden -> GoldenElevatedSurface
        isDark -> Color(0xFF1D1B22)
        else -> Color(0xFFFFF6DE)
    }
    val goldAccent = if (isDark || isGolden) GoldenMetallicLight else VipGoldDark
    val borderStrokeColor = if (isDark || isGolden) GoldenDivider else VipGold.copy(alpha = 0.45f)
    val sheen = rememberVipShimmerProgress(enabled = true)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (isDark || isGolden) {
                    Brush.verticalGradient(
                        listOf(
                            GoldenPrimaryBackground,
                            Color(0xFF15120B),
                            GoldenPrimaryBackground
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFFFBF0),
                            Color(0xFFFFF5DB),
                            Color(0xFFFFFCF5)
                        )
                    )
                }
            )
            .testTag("cast_tool_screen")
    ) {
        // Golden VIP Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("cast_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = goldAccent
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(vipGoldGradientBrush())
                    .background(vipGoldSheenBrush(sheen))
                    .border(1.dp, VipGoldBright, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                    contentDescription = stringResource(R.string.tool_cast),
                    tint = GoldenOnPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tool_cast),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isDark || isGolden) GoldenChampagne else Color(0xFF451A03),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(vipGoldGradientBrush())
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown),
                            contentDescription = stringResource(R.string.tools_tab_premium),
                            tint = GoldenOnPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.tools_tab_premium),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = GoldenOnPrimary
                        )
                    }
                }
            }

            IconButton(
                onClick = { controller.refreshScan() },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(goldAccent.copy(alpha = 0.14f))
                    .border(1.dp, goldAccent.copy(alpha = 0.45f), CircleShape)
                    .testTag("cast_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.cast_refresh),
                    tint = goldAccent
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Wi-Fi Warning or Error / Status Banner
            if (!state.isOnWifi || !state.errorMessage.isNullOrBlank()) {
                item {
                    val isWifiIssue = !state.isOnWifi
                    val message = state.errorMessage
                        ?: stringResource(R.string.cast_error_wifi_required)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isWifiIssue) VipGold.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                        border = BorderStroke(
                            1.dp,
                            if (isWifiIssue) VipGold.copy(alpha = 0.55f) else MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cast_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isWifiIssue) Icons.Default.WifiOff else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isWifiIssue) goldAccent else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = message,
                                fontSize = 13.sp,
                                color = if (isWifiIssue) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            if (!state.errorMessage.isNullOrBlank()) {
                                IconButton(
                                    onClick = { controller.clearMessages() },
                                    modifier = Modifier.testTag("cast_dismiss_error_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_close),
                                        tint = if (isWifiIssue) goldAccent else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active Casting Session Card
            item {
                AnimatedVisibility(
                    visible = state.isConnected || state.isConnecting,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    ActiveCastSessionCard(
                        state = state,
                        sheen = sheen,
                        goldAccent = goldAccent,
                        onTogglePlayPause = { controller.togglePlayPause() },
                        onPrevious = { controller.playPrevious() },
                        onNext = { controller.playNext() },
                        onSeek = { controller.seekTo(it) },
                        onVolumeChange = { controller.setVolume(it) },
                        onToggleMute = { controller.toggleMute() },
                        onDisconnect = { controller.disconnect() }
                    )
                }
            }

            // Device Discovery Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.cast_devices_title),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark || isGolden) GoldenChampagne else Color(0xFF451A03)
                            )
                            if (state.isDiscovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = goldAccent
                                )
                            }
                        }
                        Text(
                            text = if (state.isDiscovering) stringResource(R.string.cast_scanning)
                            else stringResource(R.string.cast_devices_count, state.devices.size),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (state.devices.isEmpty()) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = surfaceCardColor),
                            border = BorderStroke(1.dp, borderStrokeColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cast_empty_devices_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(goldAccent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tv,
                                        contentDescription = null,
                                        tint = goldAccent,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.cast_no_devices_title),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(R.string.cast_no_devices_desc),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = { controller.refreshScan() },
                                    border = BorderStroke(1.dp, goldAccent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("cast_empty_refresh_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = goldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.cast_refresh),
                                        color = goldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.devices.forEach { device ->
                                CastDeviceRow(
                                    device = device,
                                    containerColor = surfaceCardColor,
                                    borderColor = borderStrokeColor,
                                    goldAccent = goldAccent,
                                    onClick = { controller.connectToDevice(device) }
                                )
                            }
                        }
                    }

                    // Miracast / Wireless Display shortcut for Smart TVs supporting WFD
                    if (state.isMiracastSupported) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = elevatedCardColor,
                            border = BorderStroke(1.dp, borderStrokeColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val opened = controller.openSystemCastSettings(context)
                                    if (!opened) {
                                        onShowMessage(context.getString(R.string.cast_error_miracast_unavailable))
                                    }
                                }
                                .testTag("cast_open_system_miracast")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(goldAccent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ScreenShare,
                                        contentDescription = stringResource(R.string.cast_miracast_title),
                                        tint = goldAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.cast_miracast_title),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.cast_miracast_desc),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Media Selection Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.cast_media_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark || isGolden) GoldenChampagne else Color(0xFF451A03)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(surfaceCardColor)
                            .border(1.dp, borderStrokeColor, RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CastMediaTabButton(
                            label = stringResource(R.string.cast_tab_videos),
                            icon = Icons.Default.Videocam,
                            selected = selectedTab == CastMediaKind.VIDEO,
                            goldAccent = goldAccent,
                            onClick = { selectedTab = CastMediaKind.VIDEO },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cast_tab_videos")
                        )
                        CastMediaTabButton(
                            label = stringResource(R.string.cast_tab_pictures),
                            icon = Icons.Default.Image,
                            selected = selectedTab == CastMediaKind.PICTURE,
                            goldAccent = goldAccent,
                            onClick = { selectedTab = CastMediaKind.PICTURE },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cast_tab_pictures")
                        )
                        CastMediaTabButton(
                            label = stringResource(R.string.cast_tab_music),
                            icon = Icons.Default.MusicNote,
                            selected = selectedTab == CastMediaKind.MUSIC,
                            goldAccent = goldAccent,
                            onClick = { selectedTab = CastMediaKind.MUSIC },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cast_tab_music")
                        )
                    }
                }
            }

            if (activeItems.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = surfaceCardColor,
                        border = BorderStroke(1.dp, borderStrokeColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when (selectedTab) {
                                CastMediaKind.VIDEO -> stringResource(R.string.cast_empty_videos)
                                CastMediaKind.PICTURE -> stringResource(R.string.cast_empty_pictures)
                                CastMediaKind.MUSIC -> stringResource(R.string.cast_empty_music)
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(activeItems, key = { it.id }) { item ->
                    val isActiveItem = state.currentMedia?.id == item.id && state.isConnected
                    CastMediaRow(
                        item = item,
                        isActive = isActiveItem,
                        containerColor = if (isActiveItem) elevatedCardColor else surfaceCardColor,
                        borderColor = if (isActiveItem) goldAccent else borderStrokeColor,
                        goldAccent = goldAccent,
                        onClick = {
                            if (!state.isConnected) {
                                onShowMessage(context.getString(R.string.cast_error_connect_first))
                            } else {
                                controller.castMedia(item, activeItems)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveCastSessionCard(
    state: CastSessionState,
    sheen: Float,
    goldAccent: Color,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onDisconnect: () -> Unit
) {
    val device = state.connectedDevice ?: return
    val media = state.currentMedia

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = GoldenSecondarySurfaceFallback()),
        border = BorderStroke(1.5.dp, vipBorderBrush(isProminent = true)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cast_active_session_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1A160B),
                            Color(0xFF121014),
                            Color(0xFF1E190C)
                        )
                    )
                )
                .background(vipGoldSheenBrush(sheen))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Connected device header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(vipGoldGradientBrush()),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = GoldenOnPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.CastConnected,
                            contentDescription = null,
                            tint = GoldenOnPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = GoldenChampagne,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.isConnecting) {
                            stringResource(R.string.cast_status_connecting)
                        } else {
                            "${device.deviceType} • ${stringResource(R.string.cast_status_connected)}"
                        },
                        fontSize = 12.sp,
                        color = GoldenMetallicLight.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF3A1A1A),
                        contentColor = Color(0xFFFCA5A5)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cast_disconnect_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.LinkOff,
                        contentDescription = stringResource(R.string.cast_disconnect),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.cast_disconnect),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Current media info
            if (media != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, GoldenDivider, RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CastMediaThumbnail(
                        item = media,
                        size = 52.dp,
                        goldAccent = GoldenMetallicLight
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFAF6EB),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = media.subtitle.ifBlank {
                                when (media.kind) {
                                    CastMediaKind.VIDEO -> stringResource(R.string.cast_tab_videos)
                                    CastMediaKind.PICTURE -> stringResource(R.string.cast_tab_pictures)
                                    CastMediaKind.MUSIC -> stringResource(R.string.cast_tab_music)
                                }
                            },
                            fontSize = 12.sp,
                            color = GoldenChampagne.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Seek bar for video & music
                if (media.kind != CastMediaKind.PICTURE && state.durationMs > 0L) {
                    Column {
                        Slider(
                            value = (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { fraction ->
                                onSeek((fraction * state.durationMs).toLong())
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = VipGoldBright,
                                activeTrackColor = GoldenPrimary,
                                inactiveTrackColor = GoldenDivider
                            ),
                            modifier = Modifier.testTag("cast_seek_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatVideoDuration(state.positionMs),
                                fontSize = 11.sp,
                                color = GoldenChampagne.copy(alpha = 0.8f)
                            )
                            Text(
                                text = formatVideoDuration(state.durationMs),
                                fontSize = 11.sp,
                                color = GoldenChampagne.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                // Playback Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onPrevious,
                        enabled = state.hasPrevious,
                        modifier = Modifier.testTag("cast_previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = stringResource(R.string.cast_previous),
                            tint = if (state.hasPrevious) GoldenMetallicLight else GoldenDivider,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    if (media.kind != CastMediaKind.PICTURE) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(vipGoldGradientBrush())
                                .border(1.dp, VipGoldBright, CircleShape)
                                .clickable(onClick = onTogglePlayPause)
                                .testTag("cast_play_pause_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(
                                    if (state.isPlaying) R.string.cast_pause else R.string.cast_play
                                ),
                                tint = GoldenOnPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onNext,
                        enabled = state.hasNext,
                        modifier = Modifier.testTag("cast_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = stringResource(R.string.cast_next),
                            tint = if (state.hasNext) GoldenMetallicLight else GoldenDivider,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Volume row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.testTag("cast_mute_button")
                    ) {
                        Icon(
                            imageVector = if (state.isMuted || state.volume == 0f) {
                                Icons.AutoMirrored.Filled.VolumeOff
                            } else {
                                Icons.AutoMirrored.Filled.VolumeUp
                            },
                            contentDescription = stringResource(R.string.cast_volume),
                            tint = goldAccent
                        )
                    }
                    Slider(
                        value = if (state.isMuted) 0f else state.volume,
                        onValueChange = onVolumeChange,
                        colors = SliderDefaults.colors(
                            thumbColor = VipGoldBright,
                            activeTrackColor = GoldenPrimary,
                            inactiveTrackColor = GoldenDivider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cast_volume_slider")
                    )
                }
            }
        }
    }
}

private fun GoldenSecondarySurfaceFallback(): Color = Color(0xFF161519)

@Composable
private fun CastDeviceRow(
    device: CastDevice,
    containerColor: Color,
    borderColor: Color,
    goldAccent: Color,
    onClick: () -> Unit
) {
    val statusText = when (device.status) {
        CastConnectionStatus.CONNECTED -> stringResource(R.string.cast_status_connected)
        CastConnectionStatus.CONNECTING -> stringResource(R.string.cast_status_connecting)
        CastConnectionStatus.FAILED -> stringResource(R.string.cast_status_failed)
        CastConnectionStatus.AVAILABLE -> stringResource(R.string.cast_status_available)
    }
    val statusColor = when (device.status) {
        CastConnectionStatus.CONNECTED -> Color(0xFF10B981)
        CastConnectionStatus.CONNECTING -> VipGoldLight
        CastConnectionStatus.FAILED -> MaterialTheme.colorScheme.error
        CastConnectionStatus.AVAILABLE -> goldAccent
    }
    val icon = when (device.protocol) {
        CastProtocol.GOOGLE_CAST -> Icons.Default.Cast
        CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> Icons.Default.ScreenShare
        CastProtocol.DLNA -> Icons.Default.Tv
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (device.status == CastConnectionStatus.CONNECTED) 1.5.dp else 1.dp,
            color = if (device.status == CastConnectionStatus.CONNECTED) goldAccent else borderColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("cast_device_row_${device.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(goldAccent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (device.status == CastConnectionStatus.CONNECTING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = goldAccent
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = device.name,
                        tint = goldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = device.deviceType,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusColor.copy(alpha = 0.15f),
                border = BorderStroke(0.75.dp, statusColor.copy(alpha = 0.5f))
            ) {
                Text(
                    text = statusText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun CastMediaTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    goldAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(vipGoldGradientBrush())
                        .border(1.dp, VipGoldBright, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) GoldenOnPrimary else goldAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (selected) GoldenOnPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CastMediaRow(
    item: CastMediaItem,
    isActive: Boolean,
    containerColor: Color,
    borderColor: Color,
    goldAccent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("cast_media_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CastMediaThumbnail(
                item = item,
                size = 48.dp,
                goldAccent = goldAccent
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isActive) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = if (isActive) stringResource(R.string.cast_status_connected) else stringResource(R.string.tool_cast),
                tint = if (isActive) goldAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CastMediaThumbnail(
    item: CastMediaItem,
    size: androidx.compose.ui.unit.Dp,
    goldAccent: Color
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(goldAccent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        if (item.kind == CastMediaKind.MUSIC || item.thumbnailModel == null) {
            Icon(
                imageVector = when (item.kind) {
                    CastMediaKind.VIDEO -> Icons.Default.Videocam
                    CastMediaKind.PICTURE -> Icons.Default.Image
                    CastMediaKind.MUSIC -> Icons.Default.MusicNote
                },
                contentDescription = null,
                tint = goldAccent,
                modifier = Modifier.size(24.dp)
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.thumbnailModel)
                    .crossfade(true)
                    .build(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
