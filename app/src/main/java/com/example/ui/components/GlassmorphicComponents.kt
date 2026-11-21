package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryText

/**
 * Reusable Glassmorphic Label component.
 * In Light Mode, labels feature authentic glassmorphism (70% transparent frosted aesthetic:
 * 30% white fill, 70% background pass-through transparency with luminous frosted border).
 */
@Composable
fun GlassmorphicLabel(
    text: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    accentColor: Color = Color(0xFF087CF0),
    shape: Shape = RoundedCornerShape(12.dp),
    fontSize: TextUnit = 11.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    horizontalPadding: Dp = 10.dp,
    verticalPadding: Dp = 5.dp,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val prefs = com.example.util.LocalAppPreferences.current
    val resolvedAccent = if (accentColor == Color(0xFF087CF0)) prefs.accentColor else accentColor
    val lightFillAlpha = if (prefs.frostedGlassEnabled) 0.30f else 0.92f
    val darkFillAlpha = if (prefs.frostedGlassEnabled) 0.65f else 0.96f

    // In Light mode: 70% transparent glassmorphism when enabled, crisp solid card otherwise
    val backgroundColor = if (isDark) {
        if (isSelected) resolvedAccent.copy(alpha = 0.30f) else Color(0xFF0E2A4C).copy(alpha = darkFillAlpha)
    } else {
        if (isSelected) resolvedAccent.copy(alpha = 0.20f) else Color(0xFFFFFFFF).copy(alpha = lightFillAlpha)
    }

    val borderColor = if (isDark) {
        if (isSelected) resolvedAccent else Color(0xFF1E3A8A).copy(alpha = 0.5f)
    } else {
        if (isSelected) resolvedAccent.copy(alpha = 0.70f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
    }

    val textColor = if (isDark) {
        if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
    } else {
        if (isSelected) resolvedAccent else LightPrimaryText
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = if (isSelected) FontWeight.Bold else fontWeight,
                color = textColor,
                maxLines = 1
            )
            if (trailingBadge != null) {
                Spacer(modifier = Modifier.width(4.dp))
                trailingBadge()
            }
        }
    }
}

/**
 * Compact Glassmorphic Badge / Tag for file sizes, statuses, and counts.
 * In Light Mode: 70% transparent frosted glass aesthetic.
 */
@Composable
fun GlassmorphicBadge(
    text: String,
    modifier: Modifier = Modifier,
    badgeColor: Color = Color(0xFF087CF0),
    isDark: Boolean = MaterialTheme.colorScheme.background == DarkPrimaryBackground,
    fontSize: TextUnit = 10.sp
) {
    val prefs = com.example.util.LocalAppPreferences.current
    val resolvedColor = if (badgeColor == Color(0xFF087CF0)) prefs.accentColor else badgeColor
    val bg = if (isDark) {
        resolvedColor.copy(alpha = if (prefs.frostedGlassEnabled) 0.18f else 0.34f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = if (prefs.frostedGlassEnabled) 0.30f else 0.90f)
    }

    val border = if (isDark) {
        resolvedColor.copy(alpha = 0.40f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.80f)
    }

    val textColor = resolvedColor

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1
        )
    }
}

/**
 * Modifier extension for glassmorphic surface in light mode (70% transparency).
 */
fun Modifier.glassmorphicSurface(
    isDark: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
    isSelected: Boolean = false,
    accentColor: Color = Color(0xFF087CF0),
    frostedEnabled: Boolean = true
): Modifier {
    val bg = if (isDark) {
        if (isSelected) accentColor.copy(alpha = 0.25f)
        else Color(0xFF0E2A4C).copy(alpha = if (frostedEnabled) 0.65f else 0.95f)
    } else {
        if (isSelected) accentColor.copy(alpha = 0.20f)
        else Color(0xFFFFFFFF).copy(alpha = if (frostedEnabled) 0.30f else 0.92f)
    }
    val border = if (isDark) {
        if (isSelected) accentColor else Color(0xFF1E3A8A).copy(alpha = 0.5f)
    } else {
        if (isSelected) accentColor.copy(alpha = 0.70f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
    }
    return this
        .clip(shape)
        .background(bg)
        .border(1.dp, border, shape)
}
