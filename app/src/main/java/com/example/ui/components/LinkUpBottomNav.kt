package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CompassCalibration
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CompassCalibration
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DarkCyan
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightCyan
import com.example.ui.theme.LightDeepBlue
import com.example.util.LocalAppPreferences

@Composable
fun LinkUpBottomNav(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val prefs = LocalAppPreferences.current
    val primaryAccent = prefs.accentColor
    val cyanAccent = MaterialTheme.colorScheme.secondary
    val lightAlpha = if (prefs.frostedGlassEnabled) 0.45f else 0.96f
    val darkAlpha = if (prefs.frostedGlassEnabled) 0.88f else 0.98f

    Surface(
        color = if (isDark) {
            MaterialTheme.colorScheme.surface.copy(alpha = darkAlpha)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = lightAlpha)
        },
        tonalElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isDark) {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Tab 0: Explore
                NavTabItem(
                    label = stringResource(R.string.nav_explore),
                    selectedIcon = Icons.Filled.CompassCalibration,
                    unselectedIcon = Icons.Outlined.CompassCalibration,
                    isSelected = selectedTab == 0,
                    primaryColor = primaryAccent,
                    testTag = "nav_tab_explore",
                    onClick = { onTabSelected(0) }
                )

                // Tab 1: Files
                NavTabItem(
                    label = stringResource(R.string.nav_files),
                    selectedIcon = Icons.Filled.Folder,
                    unselectedIcon = Icons.Outlined.Folder,
                    isSelected = selectedTab == 1,
                    primaryColor = primaryAccent,
                    testTag = "nav_tab_files",
                    onClick = { onTabSelected(1) }
                )

                // Tab 2: Home (Center emphasized with circular elevated glow)
                CenterHomeTabItem(
                    isSelected = selectedTab == 2,
                    primaryAccent = primaryAccent,
                    cyanAccent = cyanAccent,
                    onClick = { onTabSelected(2) }
                )

                // Tab 3: Tools
                NavTabItem(
                    label = stringResource(R.string.nav_tools),
                    selectedIcon = Icons.Filled.Build,
                    unselectedIcon = Icons.Outlined.Build,
                    isSelected = selectedTab == 3,
                    primaryColor = primaryAccent,
                    testTag = "nav_tab_tools",
                    onClick = { onTabSelected(3) }
                )

                // Tab 4: Settings
                NavTabItem(
                    label = stringResource(R.string.nav_settings),
                    selectedIcon = Icons.Filled.Settings,
                    unselectedIcon = Icons.Outlined.Settings,
                    isSelected = selectedTab == 4,
                    primaryColor = primaryAccent,
                    testTag = "nav_tab_settings",
                    onClick = { onTabSelected(4) }
                )
            }
        }
    }
}

@Composable
private fun NavTabItem(
    label: String,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    isSelected: Boolean,
    primaryColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val iconColor by animateColorAsState(
        targetValue = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        animationSpec = spring(),
        label = "tab_icon_color"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 64.dp, height = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryColor),
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(primaryColor)
            )
            Spacer(modifier = Modifier.height(2.dp))
        }

        Icon(
            imageVector = if (isSelected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = iconColor
        )
    }
}

@Composable
private fun CenterHomeTabItem(
    isSelected: Boolean,
    primaryAccent: Color,
    cyanAccent: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .offset(y = (-8).dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag("nav_tab_home")
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .shadow(elevation = if (isSelected) 10.dp else 4.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(
                    if (isSelected) {
                        Brush.linearGradient(listOf(primaryAccent, cyanAccent))
                    } else {
                        Brush.linearGradient(
                            listOf(
                                primaryAccent.copy(alpha = 0.35f),
                                cyanAccent.copy(alpha = 0.25f)
                            )
                        )
                    }
                )
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(cyanAccent, primaryAccent)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Home,
                contentDescription = "Home",
                tint = if (isSelected) Color.White else primaryAccent,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        val homeLabel = stringResource(R.string.nav_home)
        Text(
            text = homeLabel,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
