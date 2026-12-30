package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.VipGold
import com.example.ui.theme.VipGoldDark
import com.example.ui.theme.VipGoldLight
import com.example.util.LocalAppPreferences

@Composable
fun LinkUpTopBar(
    onThemeToggleClick: () -> Unit,
    onSearchClick: () -> Unit,
    onPremiumClick: () -> Unit,
    onProfileClick: () -> Unit,
    unreadNotifications: Int = 0,
    onNotificationsClick: (() -> Unit)? = null,
    isSearchActive: Boolean = false,
    showSearchButton: Boolean = true,
    activeViewMode: BrowseViewMode? = null,
    onSelectViewMode: ((BrowseViewMode) -> Unit)? = null,
    musicState: MusicUiState? = null,
    onMusicOpenFullPlayer: () -> Unit = {},
    onMusicTogglePlayPause: () -> Unit = {},
    onMusicDismissMiniPlayer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
    val prefs = LocalAppPreferences.current
    val context = LocalContext.current
    val primaryAccent = prefs.accentColor
    val lightAlpha = if (prefs.frostedGlassEnabled) 0.45f else 0.94f
    val darkAlpha = if (prefs.frostedGlassEnabled) (if (isGolden) 0.92f else 0.82f) else 0.97f

    val activeTrack = musicState?.currentTrack
    val showMiniPlayer = musicState?.shouldShowTopMiniPlayer == true && activeTrack != null

    Surface(
        color = if (isDark) {
            MaterialTheme.colorScheme.surface.copy(alpha = darkAlpha)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = lightAlpha)
        },
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when {
                    isGolden -> com.example.ui.theme.GoldenPrimary.copy(alpha = 0.38f)
                    isDark -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                }
            )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompactForMiniPlayer = showMiniPlayer && maxWidth < 460.dp

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(
                        start = if (isCompactForMiniPlayer) 8.dp else 14.dp,
                        end = if (isCompactForMiniPlayer) 8.dp else 14.dp,
                        top = 8.dp,
                        bottom = 8.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: LinkUp ribbon emblem + "LinkUp" wordmark
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onProfileClick() }
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isCompactForMiniPlayer) 26.dp else 36.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        primaryAccent,
                                        MaterialTheme.colorScheme.secondary,
                                        MaterialTheme.colorScheme.tertiary
                                    )
                                )
                            )
                            .padding(1.5.dp)
                    ) {
                        AsyncImage(
                            model = remember {
                                ImageRequest.Builder(context)
                                    .data(R.drawable.ic_linkup_ribbon)
                                    .size(128)
                                    .build()
                            },
                            contentDescription = stringResource(R.string.topbar_emblem_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                        )
                    }

                    Spacer(modifier = Modifier.width(if (isCompactForMiniPlayer) 4.dp else 8.dp))

                    Text(
                        text = "LinkUp",
                        fontSize = if (isCompactForMiniPlayer) 14.sp else 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isGolden) com.example.ui.theme.GoldenMetallicLight else MaterialTheme.colorScheme.onSurface,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1
                    )
                }

                // Middle: Compact floating pill Music Mini-Player between LinkUp logo/name and Search button
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = if (showMiniPlayer) 4.dp else 0.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showMiniPlayer && activeTrack != null,
                        enter = fadeIn() + scaleIn(initialScale = 0.92f),
                        exit = fadeOut() + scaleOut(targetScale = 0.92f)
                    ) {
                        if (activeTrack != null) {
                            TopNavMusicMiniPlayer(
                                track = activeTrack,
                                isPlaying = musicState?.isPlaying == true,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                onOpenFullPlayer = onMusicOpenFullPlayer,
                                onTogglePlayPause = onMusicTogglePlayPause,
                                onDismiss = onMusicDismissMiniPlayer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = if (isCompactForMiniPlayer) 220.dp else 260.dp)
                            )
                        }
                    }
                }

                // Action 1: Single Unified Search Entry Point in Top Navigation Bar
                if (showSearchButton) {
                    if (!isDark && !isCompactForMiniPlayer) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSearchActive) {
                                primaryAccent.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (prefs.frostedGlassEnabled) 0.75f else 1f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSearchActive) primaryAccent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onSearchClick)
                                .testTag("topbar_search_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = stringResource(R.string.action_search),
                                    tint = primaryAccent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.action_search),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSearchActive) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSearchActive) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        val searchSize = if (isCompactForMiniPlayer) 28.dp else 36.dp
                        val innerSize = if (isCompactForMiniPlayer) 26.dp else 32.dp
                        IconButton(
                            onClick = onSearchClick,
                            modifier = Modifier
                                .size(searchSize)
                                .testTag("topbar_search_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(innerSize)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSearchActive) primaryAccent.copy(alpha = 0.24f)
                                        else if (isDark) MaterialTheme.colorScheme.surfaceVariant
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSearchActive) primaryAccent
                                        else if (isDark) primaryAccent.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = stringResource(R.string.action_search),
                                    tint = if (isGolden || isSearchActive || !isDark) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(if (isCompactForMiniPlayer) 14.dp else 16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(if (isCompactForMiniPlayer) 3.dp else 6.dp))
                }

                // Optional universal View Mode switch button positioned right next to Search
                if (activeViewMode != null && onSelectViewMode != null && !isCompactForMiniPlayer) {
                    ViewModeSwitchButton(
                        currentMode = activeViewMode,
                        onSelectMode = onSelectViewMode,
                        tint = if (isGolden) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        iconSize = 18.dp,
                        testTag = "topbar_view_mode_button"
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                }

                // Action 2: Luminous Golden VIP Crown Pill
                val vipSheen = com.example.ui.screens.premium.rememberVipShimmerProgress(enabled = true)
                if (isCompactForMiniPlayer) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(com.example.ui.screens.premium.vipGoldGradientBrush())
                            .background(com.example.ui.screens.premium.vipGoldSheenBrush(vipSheen))
                            .border(1.dp, com.example.ui.theme.VipGoldBright, CircleShape)
                            .clickable(onClick = onPremiumClick)
                            .testTag("topbar_premium_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown),
                            contentDescription = stringResource(R.string.action_premium),
                            tint = com.example.ui.theme.GoldenOnPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(com.example.ui.screens.premium.vipGoldGradientBrush())
                            .background(com.example.ui.screens.premium.vipGoldSheenBrush(vipSheen))
                            .border(1.dp, com.example.ui.theme.VipGoldBright, RoundedCornerShape(20.dp))
                            .clickable(onClick = onPremiumClick)
                            .testTag("topbar_premium_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_crown),
                                contentDescription = stringResource(R.string.action_premium),
                                tint = com.example.ui.theme.GoldenOnPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.action_premium),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.4.sp,
                                color = com.example.ui.theme.GoldenOnPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(if (isCompactForMiniPlayer) 3.dp else 6.dp))

                // Action 3: Theme Switcher Button (Toggles between Dark and Light mode)
                IconButton(
                    onClick = onThemeToggleClick,
                    modifier = Modifier
                        .size(if (isCompactForMiniPlayer) 28.dp else 38.dp)
                        .testTag("topbar_theme_toggle_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isCompactForMiniPlayer) 26.dp else 34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDark) {
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            primaryAccent.copy(alpha = 0.25f)
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            primaryAccent.copy(alpha = 0.16f),
                                            MaterialTheme.colorScheme.surfaceVariant
                                        )
                                    )
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = primaryAccent.copy(alpha = 0.55f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = isDark,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "theme_icon_transition"
                        ) { darkActive ->
                            if (darkActive) {
                                Icon(
                                    imageVector = Icons.Default.LightMode,
                                    contentDescription = stringResource(R.string.topbar_light_theme_desc),
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(if (isCompactForMiniPlayer) 15.dp else 20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.DarkMode,
                                    contentDescription = stringResource(R.string.topbar_dark_theme_desc),
                                    tint = primaryAccent,
                                    modifier = Modifier.size(if (isCompactForMiniPlayer) 15.dp else 20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(if (isCompactForMiniPlayer) 3.dp else 4.dp))

                // Action 4: Notification Bell + Unread Badge
                val notifButtonSize = if (isCompactForMiniPlayer) 28.dp else 38.dp
                val notifInnerSize = if (isCompactForMiniPlayer) 26.dp else 34.dp
                Box(
                    modifier = Modifier.size(notifButtonSize),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = { (onNotificationsClick ?: onProfileClick)() },
                        modifier = Modifier
                            .size(notifButtonSize)
                            .testTag("topbar_notifications_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(notifInnerSize)
                                .clip(CircleShape)
                                .background(
                                    if (unreadNotifications > 0) {
                                        primaryAccent.copy(alpha = if (isDark) 0.24f else 0.14f)
                                    } else if (isDark) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (unreadNotifications > 0) primaryAccent else primaryAccent.copy(alpha = 0.55f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (unreadNotifications > 0) Icons.Default.NotificationsActive else Icons.Outlined.Notifications,
                                contentDescription = stringResource(R.string.topbar_notifications_desc),
                                tint = if (isGolden || unreadNotifications > 0 || !isDark) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (isCompactForMiniPlayer) 15.dp else 19.dp)
                            )
                        }
                    }

                    if (unreadNotifications > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(
                                    x = if (isCompactForMiniPlayer) 1.dp else (-1).dp,
                                    y = if (isCompactForMiniPlayer) (-1).dp else 0.dp
                                )
                                .height(if (isCompactForMiniPlayer) 14.dp else 16.dp)
                                .widthIn(min = if (isCompactForMiniPlayer) 14.dp else 16.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                                .padding(horizontal = 3.dp)
                                .testTag("notifications_unread_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (unreadNotifications > 99) "99+" else unreadNotifications.toString(),
                                fontSize = if (isCompactForMiniPlayer) 8.sp else 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TopNavMusicMiniPlayer(
    track: MusicTrack,
    isPlaying: Boolean,
    isDark: Boolean,
    primaryAccent: Color,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBackground = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f)
    } else {
        Color.White.copy(alpha = 0.97f)
    }
    val pillBorder = if (isDark) {
        primaryAccent.copy(alpha = 0.50f)
    } else {
        primaryAccent.copy(alpha = 0.42f)
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = pillBackground,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, pillBorder),
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(50))
            .testTag("top_nav_music_mini_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clickable(onClick = onOpenFullPlayer)
                    .testTag("top_mini_player_title_area"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = primaryAccent,
                    modifier = Modifier
                        .size(13.dp)
                        .testTag("top_mini_player_icon")
                )

                Spacer(modifier = Modifier.width(3.dp))

                Text(
                    text = track.title.ifBlank { track.fileName },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("top_mini_player_title")
                )
            }

            Spacer(modifier = Modifier.width(3.dp))

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(primaryAccent.copy(alpha = if (isDark) 0.22f else 0.14f))
                    .clickable(onClick = onTogglePlayPause)
                    .testTag("top_mini_player_play_pause"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
                    tint = primaryAccent,
                    modifier = Modifier.size(13.dp)
                )
            }

            Spacer(modifier = Modifier.width(2.dp))

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isDark) Color.White.copy(alpha = 0.09f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    )
                    .clickable(onClick = onDismiss)
                    .testTag("top_mini_player_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.topbar_close_music_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

