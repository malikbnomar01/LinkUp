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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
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
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = LocalAppPreferences.current.accentColor
    val cyanAccent = if (isDark) DarkCyan else LightCyan

    Surface(
        color = if (isDark) MaterialTheme.colorScheme.surface.copy(alpha = 0.85f) else Color(0xFFFFFFFF).copy(alpha = 0.30f),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isDark) MaterialTheme.colorScheme.outline.copy(alpha = 0.2f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: LinkUp ribbon emblem + "LinkUp" wordmark from the reference design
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
                                listOf(Color(0xFF00D4FF), Color(0xFF3B82F6), Color(0xFF8B5CF6))
                            )
                        )
                        .padding(1.5.dp)
                ) {
                    AsyncImage(
                        model = R.drawable.ic_linkup_ribbon,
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

            // Action 1: Search Pill (Light mode) or Circular Search Button (Dark mode)
            if (!isDark) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFF1F5F9),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1)))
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
                            tint = Color(0xFF0284C7),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_search),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF64748B)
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
                            .background(Color(0xFF0B1B32))
                            .border(1.dp, Color(0xFF1E3A8A), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Action 2: Glowing Premium Pill matching mockup
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF0284C7).copy(alpha = 0.85f) else Color(0xFFEFF6FF),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        1.dp,
                        if (isDark) Color(0xFF38BDF8) else Color(0xFFBFDBFE),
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
                        tint = if (isDark) Color.White else Color(0xFF0284C7),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_premium),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color.White else primaryAccent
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
                                Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F264A)))
                            } else {
                                Brush.linearGradient(listOf(Color(0xFFDBEAFE), Color(0xFFEFF6FF)))
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = if (isDark) Color(0xFF60A5FA).copy(alpha = 0.6f) else Color(0xFF93C5FD),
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
                                tint = Color(0xFF1D4ED8),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Action 4: Avatar Profile matching screenshot
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = Color(0xFF0284C7),
                        shape = CircleShape
                    )
                    .clickable(onClick = onProfileClick)
                    .testTag("topbar_profile_button"),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = R.drawable.img_pic_mountain,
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
