package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.DarkCyan
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightCyan
import com.example.util.LocalAppPreferences

import androidx.compose.foundation.layout.statusBarsPadding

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
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val prefs = LocalAppPreferences.current
    val context = LocalContext.current
    val primaryAccent = prefs.accentColor
    val lightAlpha = if (prefs.frostedGlassEnabled) 0.45f else 0.94f
    val darkAlpha = if (prefs.frostedGlassEnabled) 0.82f else 0.96f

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
                color = if (isDark) {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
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
                        .size(36.dp)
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
                        contentDescription = "LinkUp Ribbon Emblem",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = "LinkUp",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacing = (-0.5).sp
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Action 1: Single Unified Search Entry Point in Top Navigation Bar
            if (showSearchButton) {
                if (!isDark) {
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
                                contentDescription = "Search",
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
                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("topbar_search_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSearchActive) primaryAccent.copy(alpha = 0.28f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    1.dp,
                                    if (isSearchActive) primaryAccent else primaryAccent.copy(alpha = 0.45f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = if (isSearchActive) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))
            }

            // Action 2: Theme-accented Premium Pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) primaryAccent.copy(alpha = 0.85f) else primaryAccent.copy(alpha = 0.12f),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        1.dp,
                        if (isDark) primaryAccent else primaryAccent.copy(alpha = 0.35f),
                        RoundedCornerShape(20.dp)
                    )
                    .clickable(onClick = onPremiumClick)
                    .testTag("topbar_premium_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Diamond,
                        contentDescription = "Premium",
                        tint = if (isDark) MaterialTheme.colorScheme.onPrimary else primaryAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_premium),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) MaterialTheme.colorScheme.onPrimary else primaryAccent
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Action 3: Theme Switcher Button (Toggles between Dark and Light mode)
            IconButton(
                onClick = onThemeToggleClick,
                modifier = Modifier
                    .size(38.dp)
                    .testTag("topbar_theme_toggle_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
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
                                contentDescription = "Switch to Light Theme",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.DarkMode,
                                contentDescription = "Switch to Dark Theme",
                                tint = primaryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Action 4: Avatar Profile
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = primaryAccent,
                        shape = CircleShape
                    )
                    .clickable(onClick = onProfileClick)
                    .testTag("topbar_profile_button"),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = remember {
                        ImageRequest.Builder(context)
                            .data(R.drawable.img_pic_mountain)
                            .size(128)
                            .build()
                    },
                    contentDescription = "User Avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}
