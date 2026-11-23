package com.example.ui.screens.cloud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudProvider
import com.example.ui.theme.DarkPrimaryBackground

@Composable
fun CloudProviderLogo(
    provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val bgColor = Color(provider.brandColorHex)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
            .border(
                width = 0.75.dp,
                color = bgColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.60f)) {
            val w = this.size.width
            val h = this.size.height
            val left = Path().apply {
                moveTo(w * 0.38f, h * 0.12f)
                lineTo(w * 0.54f, h * 0.40f)
                lineTo(w * 0.26f, h * 0.88f)
                lineTo(w * 0.08f, h * 0.60f)
                close()
            }
            drawPath(left, Color(0xFF0F9D58))

            val right = Path().apply {
                moveTo(w * 0.38f, h * 0.12f)
                lineTo(w * 0.62f, h * 0.12f)
                lineTo(w * 0.92f, h * 0.62f)
                lineTo(w * 0.68f, h * 0.62f)
                close()
            }
            drawPath(right, Color(0xFFF4B400))

            val bottom = Path().apply {
                moveTo(w * 0.34f, h * 0.62f)
                lineTo(w * 0.92f, h * 0.62f)
                lineTo(w * 0.76f, h * 0.88f)
                lineTo(w * 0.20f, h * 0.88f)
                close()
            }
            drawPath(bottom, Color(0xFF4285F4))
        }
    }
}

@Composable
fun CloudStatusBadge(
    status: CloudConnectionStatus,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val (bg, fg) = when (status) {
        CloudConnectionStatus.CONNECTED ->
            Color(0xFF10B981).copy(alpha = if (isDark) 0.18f else 0.12f) to Color(0xFF10B981)
        CloudConnectionStatus.REFRESHING ->
            Color(0xFF0284C7).copy(alpha = if (isDark) 0.18f else 0.12f) to Color(0xFF0284C7)
        CloudConnectionStatus.EXPIRED ->
            Color(0xFFF59E0B).copy(alpha = if (isDark) 0.22f else 0.14f) to Color(0xFFF59E0B)
        CloudConnectionStatus.OFFLINE ->
            Color(0xFF64748B).copy(alpha = if (isDark) 0.22f else 0.14f) to Color(0xFF64748B)
        CloudConnectionStatus.REVOKED, CloudConnectionStatus.ERROR ->
            MaterialTheme.colorScheme.error.copy(alpha = if (isDark) 0.20f else 0.12f) to MaterialTheme.colorScheme.error
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = status.label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = fg
            )
        }
    }
}
