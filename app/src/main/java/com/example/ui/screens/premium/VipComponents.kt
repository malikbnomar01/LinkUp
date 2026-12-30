package com.example.ui.screens.premium

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shortcut
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.vip.VipBenefitItem
import com.example.data.vip.VipBenefitsCatalog
import com.example.data.vip.VipCountdown
import com.example.data.vip.VipCountdownCalculator
import com.example.data.vip.VipMembershipSnapshot
import com.example.data.vip.VipOffer
import com.example.data.vip.VipPaymentRecord
import com.example.data.vip.VipPromoOfferState
import com.example.data.vip.VipRegionCurrency
import kotlinx.coroutines.delay
import com.example.ui.theme.GoldenBorderStrong
import com.example.ui.theme.GoldenChampagne
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.GoldenMetallicLight
import com.example.ui.theme.GoldenOnPrimary
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.GoldenSecondaryBackground
import com.example.ui.theme.GoldenSurface
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.ui.theme.VipDarkCardSurface
import com.example.ui.theme.VipDarkElevatedSurface
import com.example.ui.theme.VipGold
import com.example.ui.theme.VipGoldBorder
import com.example.ui.theme.VipGoldBright
import com.example.ui.theme.VipGoldDark
import com.example.ui.theme.VipGoldLight
import com.example.ui.theme.VipGoldSoftBg
import com.example.util.LocalAppPreferences
import com.example.util.rememberReducedMotion

/**
 * Shared gentle, battery-friendly golden sheen progress (0f -> 1f over 4.2s).
 * Automatically freezes cleanly when reduced motion is active or animations are disabled.
 */
@Composable
fun rememberVipShimmerProgress(enabled: Boolean = true): Float {
    val reducedMotion = rememberReducedMotion()
    val animationsEnabled = LocalAppPreferences.current.animationsEnabled
    if (!enabled || reducedMotion || !animationsEnabled) {
        return 0.5f
    }
    val transition = rememberInfiniteTransition(label = "vip_golden_sheen")
    val progress by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vip_sheen_sweep"
    )
    return progress
}

/**
 * Luminous metallic gold brush used consistently across VIP surfaces and controls.
 */
fun vipGoldGradientBrush(): Brush = Brush.horizontalGradient(
    colors = listOf(
        VipGoldDark,
        VipGold,
        VipGoldBright,
        VipGoldLight
    )
)

/**
 * Soft animated golden sheen overlay brush (subtle — never blinking).
 */
fun vipGoldSheenBrush(progress: Float): Brush {
    val startX = (progress * 700f) - 220f
    return Brush.linearGradient(
        colors = listOf(
            Color.Transparent,
            VipGoldBright.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.14f),
            VipGoldLight.copy(alpha = 0.12f),
            Color.Transparent
        ),
        start = Offset(startX, 0f),
        end = Offset(startX + 260f, 180f)
    )
}

/**
 * Theme-aware luminous golden border color for cards, badges, and interactive VIP elements.
 */
@Composable
fun vipBorderBrush(isProminent: Boolean = false): Brush {
    val isGolden = LocalIsGoldenTheme.current
    val isDark = LocalIsDarkTheme.current
    return if (isProminent) {
        Brush.linearGradient(
            listOf(
                if (isGolden) GoldenMetallicLight else VipGoldBright,
                if (isGolden) GoldenPrimary else VipGold,
                if (isGolden) GoldenChampagne else VipGoldLight
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                if (isGolden) GoldenBorderStrong else VipGoldLight.copy(alpha = if (isDark) 0.72f else 0.85f),
                if (isGolden) GoldenPrimary.copy(alpha = 0.45f) else VipGold.copy(alpha = if (isDark) 0.42f else 0.55f),
                if (isGolden) GoldenChampagne.copy(alpha = 0.68f) else VipGoldDark.copy(alpha = if (isDark) 0.58f else 0.70f)
            )
        )
    }
}

/**
 * Subtle luminous border + soft elevation helper for VIP cards and controls.
 */
@Composable
fun Modifier.vipGoldGlowBorder(
    shape: Shape,
    strokeWidth: Dp = 1.dp,
    isProminent: Boolean = false
): Modifier {
    val isDark = LocalIsDarkTheme.current
    val brush = vipBorderBrush(isProminent = isProminent)
    return this
        .then(
            if (isProminent) {
                Modifier.shadow(
                    elevation = if (isDark) 6.dp else 4.dp,
                    shape = shape,
                    ambientColor = VipGold.copy(alpha = 0.45f),
                    spotColor = VipGoldLight.copy(alpha = 0.55f)
                )
            } else {
                Modifier
            }
        )
        .border(width = strokeWidth, brush = brush, shape = shape)
}

@Composable
fun VipCrownBadge(
    label: String = "VIP",
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    glowing: Boolean = false
) {
    val shape = RoundedCornerShape(if (compact) 6.dp else 8.dp)
    val sheenProgress = rememberVipShimmerProgress(enabled = glowing)
    Box(
        modifier = modifier
            .clip(shape)
            .background(vipGoldGradientBrush())
            .then(
                if (glowing) {
                    Modifier.background(vipGoldSheenBrush(sheenProgress))
                } else {
                    Modifier
                }
            )
            .border(
                width = 0.75.dp,
                color = VipGoldBright.copy(alpha = 0.85f),
                shape = shape
            )
            .padding(
                horizontal = if (compact) 5.dp else 8.dp,
                vertical = if (compact) 1.5.dp else 3.dp
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.5.dp else 4.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_crown),
                contentDescription = label,
                tint = GoldenOnPrimary,
                modifier = Modifier.size(if (compact) 9.dp else 12.dp)
            )
            Text(
                text = label,
                fontSize = if (compact) 8.5.sp else 10.sp,
                fontWeight = FontWeight.Black,
                color = GoldenOnPrimary,
                letterSpacing = if (compact) 0.4.sp else 0.6.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Refined status indicator pill for VIP vs Free states across headers, settings, and account screens.
 */
@Composable
fun VipStatusIndicatorPill(
    isVip: Boolean,
    label: String = if (isVip) "VIP ACTIVE" else "VIP",
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val shape = RoundedCornerShape(20.dp)
    val sheen = rememberVipShimmerProgress(enabled = isVip)
    Row(
        modifier = modifier
            .clip(shape)
            .then(
                if (isVip) {
                    Modifier
                        .background(vipGoldGradientBrush())
                        .background(vipGoldSheenBrush(sheen))
                        .border(0.8.dp, VipGoldBright.copy(alpha = 0.9f), shape)
                } else {
                    Modifier
                        .background(
                            if (isGolden || isDark) VipGold.copy(alpha = 0.22f)
                            else Color(0xFFFFF8E1)
                        )
                        .border(
                            1.dp,
                            vipBorderBrush(isProminent = false),
                            shape
                        )
                }
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_crown),
            contentDescription = label,
            tint = when {
                isVip -> GoldenOnPrimary
                isDark || isGolden -> VipGoldBright
                else -> VipGoldDark
            },
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.5.sp,
            color = when {
                isVip -> GoldenOnPrimary
                isDark || isGolden -> VipGoldBright
                else -> VipGoldDark
            },
            maxLines = 1
        )
    }
}

/**
 * Luxury gold gradient primary CTA button with subtle sheen and accessible 48dp+ height.
 */
@Composable
fun VipGoldPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showCrown: Boolean = true,
    trailingIcon: ImageVector? = null
) {
    val shape = RoundedCornerShape(14.dp)
    val sheen = rememberVipShimmerProgress(enabled = enabled)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = GoldenOnPrimary,
            disabledContainerColor = Color(0xFF475569).copy(alpha = 0.45f),
            disabledContentColor = Color.White.copy(alpha = 0.6f)
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = if (enabled) 4.dp else 0.dp,
            pressedElevation = 1.dp
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(
                if (enabled) {
                    Modifier
                        .background(vipGoldGradientBrush(), shape)
                        .background(vipGoldSheenBrush(sheen), shape)
                        .border(1.dp, VipGoldBright.copy(alpha = 0.85f), shape)
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (showCrown) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_crown),
                    contentDescription = null,
                    tint = if (enabled) GoldenOnPrimary else Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Reusable luxury VIP preview & upgrade dialog for locked VIP-exclusive features
 * (such as Background Video Playback and Video Casting).
 */
@Composable
fun VipExclusiveFeatureDialog(
    featureTitle: String,
    featureSubtitle: String,
    featureIcon: ImageVector,
    benefits: List<String>,
    compatibilityNote: String? = null,
    onBecomeVip: () -> Unit,
    onDismiss: () -> Unit,
    testTagPrefix: String = "vip_feature_preview"
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val dialogBg = when {
        isGolden -> GoldenSecondaryBackground
        isDark -> VipDarkCardSurface
        else -> Color.White
    }
    val sheen = rememberVipShimmerProgress(enabled = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = dialogBg,
        modifier = Modifier
            .vipGoldGlowBorder(RoundedCornerShape(24.dp), strokeWidth = 1.5.dp, isProminent = true)
            .testTag("${testTagPrefix}_dialog"),
        icon = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(vipGoldGradientBrush())
                    .background(vipGoldSheenBrush(sheen))
                    .border(1.5.dp, VipGoldBright, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = featureIcon,
                    contentDescription = featureTitle,
                    tint = GoldenOnPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VipCrownBadge(label = "VIP EXCLUSIVE", glowing = true)
                Text(
                    text = featureTitle,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = featureSubtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isDark || isGolden) VipGold.copy(alpha = 0.10f)
                            else Color(0xFFFFFBEB)
                        )
                        .border(
                            1.dp,
                            VipGoldBorder.copy(alpha = 0.65f),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    benefits.forEach { line ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isDark || isGolden) VipGoldLight else VipGoldDark,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = line,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                if (!compatibilityNote.isNullOrBlank()) {
                    Text(
                        text = compatibilityNote,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            VipGoldPrimaryButton(
                text = "Become a VIP Member",
                onClick = onBecomeVip,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_upgrade_cta")
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_dismiss_button")
            ) {
                Text(
                    text = "Not Now",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}

/**
 * Shared real-time VIP snapshot observer.
 * - Updates every second while a verified paid VIP membership is active.
 * - Immediately calls [VaultManager.getVipMembershipSnapshot], which automatically
 *   transitions expired memberships to EXPIRED, refreshes widgets, and notifies all screens.
 */
@Composable
fun rememberLiveVipSnapshot(vaultManager: VaultManager): VipMembershipSnapshot {
    val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
    var nowMs by remember(vaultManager) { mutableLongStateOf(vaultManager.getVerifiedNowMs()) }
    val snapshot = remember(vaultManager, entitlementVersion, nowMs) {
        vaultManager.getVipMembershipSnapshot(nowMs)
    }

    LaunchedEffect(vaultManager, entitlementVersion, snapshot.isVipActive, snapshot.isGuestVip, snapshot.expiresAtMs) {
        if (!snapshot.isVipActive || snapshot.isGuestVip) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            val tick = vaultManager.getVerifiedNowMs()
            nowMs = tick
            if (snapshot.expiresAtMs in 1L..tick) {
                // Force immediate transition to EXPIRED and propagate entitlement change across app.
                vaultManager.getPaidVipStatus()
                break
            }
        }
    }
    return snapshot
}

/**
 * Displays the real-time calendar-accurate VIP countdown in separate live units:
 * [MONTHS |] [DAYS |] HOURS | MIN | SEC
 * - Shows MONTHS when remaining time >= 1 calendar month.
 * - Shows DAYS when remaining time >= 1 day (or >= 1 month).
 * - Always shows HOURS, MINUTES, and SECONDS while active.
 * - Displays EXPIRED immediately when time reaches zero.
 * - Always shows the verified expiration date below.
 */
@Composable
fun VipCountdownTimerCard(
    countdown: VipCountdown,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val cardBg = when {
        isGolden -> GoldenSecondaryBackground
        isDark -> VipDarkCardSurface
        else -> Color(0xFF0A1D3D)
    }
    val sheen = rememberVipShimmerProgress(enabled = !countdown.isExpired)
    val cardShape = RoundedCornerShape(16.dp)
    val unitCount = 3 + (if (countdown.showMonths) 1 else 0) + (if (countdown.showDays) 1 else 0)

    Surface(
        shape = cardShape,
        color = cardBg,
        border = BorderStroke(
            width = 1.25.dp,
            brush = if (countdown.isExpired) {
                Brush.linearGradient(
                    listOf(Color(0xFFEF4444).copy(alpha = 0.7f), Color(0xFFF87171).copy(alpha = 0.4f))
                )
            } else {
                vipBorderBrush(isProminent = true)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vip_countdown_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!countdown.isExpired) Modifier.background(vipGoldSheenBrush(sheen)) else Modifier)
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_crown),
                    contentDescription = null,
                    tint = if (countdown.isExpired) Color(0xFFF87171) else VipGoldBright,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (countdown.isExpired) "VIP MEMBERSHIP EXPIRED" else "VIP TIME REMAINING",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                    color = if (countdown.isExpired) Color(0xFFF87171) else VipGoldBright
                )
            }

            if (countdown.isExpired) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFEF4444).copy(alpha = 0.18f))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                        .testTag("vip_countdown_expired_badge")
                ) {
                    Text(
                        text = "EXPIRED",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFFCA5A5),
                        letterSpacing = 1.5.sp
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (countdown.showMonths) {
                        CountdownUnitBox(
                            value = countdown.months.toString().padStart(2, '0'),
                            label = "MO",
                            compact = unitCount >= 5,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vip_countdown_months")
                        )
                    }
                    if (countdown.showDays) {
                        CountdownUnitBox(
                            value = countdown.days.toString().padStart(2, '0'),
                            label = "DAYS",
                            compact = unitCount >= 5,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vip_countdown_days")
                        )
                    }
                    CountdownUnitBox(
                        value = countdown.hours.toString().padStart(2, '0'),
                        label = "HRS",
                        compact = unitCount >= 5,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vip_countdown_hours")
                    )
                    CountdownUnitBox(
                        value = countdown.minutes.toString().padStart(2, '0'),
                        label = "MIN",
                        compact = unitCount >= 5,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vip_countdown_minutes")
                    )
                    CountdownUnitBox(
                        value = countdown.seconds.toString().padStart(2, '0'),
                        label = "SEC",
                        compact = unitCount >= 5,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vip_countdown_seconds")
                    )
                }
            }

            Text(
                text = if (countdown.expiryEpochMs > 0L) {
                    if (countdown.isExpired) "Expired on ${countdown.formattedExpiryDate}"
                    else "Expires on ${countdown.formattedExpiryDate}"
                } else {
                    "No active VIP expiration date"
                },
                fontSize = 12.sp,
                color = if (isGolden) GoldenChampagne else Color(0xFFDDEAFE),
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("vip_countdown_expiry_date")
            )
        }
    }
}

@Composable
private fun CountdownUnitBox(
    value: String,
    label: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isGolden = LocalIsGoldenTheme.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isGolden) GoldenSurface else VipDarkElevatedSurface)
            .border(1.dp, VipGoldLight.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(vertical = if (compact) 8.dp else 10.dp, horizontal = if (compact) 2.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = if (compact) 18.sp else 22.sp,
            fontWeight = FontWeight.Black,
            color = VipGoldBright,
            maxLines = 1
        )
        Text(
            text = label,
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (isGolden) GoldenChampagne else Color(0xFFA5C5E8),
            letterSpacing = 0.4.sp,
            maxLines = 1
        )
    }
}

/**
 * Completely separate promotional offer countdown timer.
 * Never activates or charges a paid VIP plan and never resets when closed/reopened.
 */
@Composable
fun VipPromoCountdownBanner(
    promoState: VipPromoOfferState?,
    nowMs: Long,
    onOpenPromo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val isExpired = promoState?.isExpired == true
    val remainingText = if (promoState != null) {
        VipCountdownCalculator.formatPromoRemaining(nowMs, promoState.expiresAtMs)
    } else {
        "Tap to view"
    }

    val bannerBg = when {
        isExpired -> if (isDark) Color(0xFF1E293B).copy(alpha = 0.85f) else Color(0xFFF1F5F9)
        isGolden -> GoldenPrimary.copy(alpha = 0.16f)
        isDark -> VipGoldSoftBg
        else -> Color(0xFFFFF8E1)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bannerBg,
        border = BorderStroke(
            1.dp,
            if (isExpired) {
                Brush.linearGradient(listOf(Color(0xFF64748B).copy(alpha = 0.4f), Color(0xFF94A3B8).copy(alpha = 0.3f)))
            } else {
                vipBorderBrush(isProminent = true)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenPromo)
            .testTag("vip_promo_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isExpired) Brush.linearGradient(listOf(Color(0xFF475569), Color(0xFF334155)))
                        else vipGoldGradientBrush()
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isExpired) Icons.Default.AccessTime else Icons.Default.LocalOffer,
                    contentDescription = null,
                    tint = if (isExpired) Color.White else GoldenOnPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isExpired) "Promotional Window Ended" else "Promotional Offer Timer",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isExpired) {
                        "Standard VIP Monthly, 6 Months & Yearly offers remain available."
                    } else {
                        "Independent timer — does not activate or charge any plan."
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isExpired) Color(0xFF475569) else if (isGolden) GoldenSurface else VipDarkCardSurface,
                border = BorderStroke(1.dp, if (isExpired) Color.Transparent else VipGoldLight.copy(alpha = 0.7f))
            ) {
                Text(
                    text = remainingText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isExpired) Color.White else VipGoldBright,
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("vip_promo_timer_text")
                )
            }
        }
    }
}

@Composable
fun VipOfferCard(
    offer: VipOffer,
    currency: VipRegionCurrency,
    isSelected: Boolean,
    isActiveCurrentOffer: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val cardBg = when {
        isSelected && isGolden -> Color(0xFF211C10)
        isSelected && isDark -> VipDarkElevatedSurface
        isSelected -> Color(0xFFFFFBEB)
        isGolden -> GoldenSurface
        isDark -> VipDarkCardSurface
        else -> Color.White
    }
    val shape = RoundedCornerShape(16.dp)
    val sheen = rememberVipShimmerProgress(enabled = isSelected || offer == VipOffer.VIP_YEARLY)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 6.dp else 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(
                when {
                    isSelected -> Modifier.vipGoldGlowBorder(shape, strokeWidth = 2.dp, isProminent = true)
                    isActiveCurrentOffer -> Modifier.border(1.5.dp, Color(0xFF10B981), shape)
                    else -> Modifier.border(
                        1.dp,
                        when {
                            isGolden -> GoldenDivider
                            isDark -> Color(0xFF1E3A8A).copy(alpha = 0.65f)
                            else -> Color(0xFFCBD5E1)
                        },
                        shape
                    )
                }
            )
            .clip(shape)
            .clickable(onClick = onSelect)
            .testTag("vip_offer_card_${offer.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelected) Modifier.background(vipGoldSheenBrush(sheen))
                    else Modifier
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) {
                            if (isDark || isGolden) VipGoldLight else VipGoldDark
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = offer.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (isActiveCurrentOffer) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF10B981).copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "ACTIVE",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF10B981),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${offer.durationMonths} month${if (offer.durationMonths > 1) "s" else ""} • All VIP tools & benefits",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = offer.formattedPrice(currency),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isDark || isGolden) VipGoldBright else VipGoldDark
                    )
                    Text(
                        text = offer.formattedDualPrice(),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (offer.badgeLabel != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .padding(start = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (offer == VipOffer.VIP_YEARLY) vipGoldGradientBrush()
                            else Brush.horizontalGradient(listOf(Color(0xFF0756C9), Color(0xFF087CF0)))
                        )
                ) {
                    Text(
                        text = offer.badgeLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = if (offer == VipOffer.VIP_YEARLY) GoldenOnPrimary else Color.White,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("vip_offer_badge_${offer.id}")
                    )
                }
            }
        }
    }
}

@Composable
fun VipBenefitRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isUnlocked: Boolean,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val rowShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                when {
                    isGolden -> GoldenSurface
                    isDark -> Color(0xFF0E1F3A).copy(alpha = 0.78f)
                    else -> Color(0xFFFFFCF3)
                }
            )
            .border(
                width = 0.9.dp,
                color = when {
                    isUnlocked && (isDark || isGolden) -> VipGoldLight.copy(alpha = 0.45f)
                    isUnlocked -> VipGold.copy(alpha = 0.42f)
                    isGolden -> GoldenDivider
                    isDark -> VipGoldBorder.copy(alpha = 0.35f)
                    else -> VipGold.copy(alpha = 0.25f)
                },
                shape = rowShape
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isUnlocked) vipGoldGradientBrush()
                    else Brush.linearGradient(
                        listOf(
                            VipGold.copy(alpha = if (isDark || isGolden) 0.24f else 0.16f),
                            VipGoldLight.copy(alpha = if (isDark || isGolden) 0.16f else 0.12f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isUnlocked -> GoldenOnPrimary
                    isDark || isGolden -> VipGoldBright
                    else -> VipGoldDark
                },
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (badge != null) {
                    if (badge.equals("VIP", ignoreCase = true) || badge.equals("NEW VIP", ignoreCase = true)) {
                        VipCrownBadge(label = badge, compact = true)
                    } else {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = VipGoldSoftBg,
                            border = BorderStroke(1.dp, VipGoldBorder)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDark || isGolden) VipGoldBright else VipGoldDark,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isUnlocked) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Unlocked",
                tint = Color(0xFF10B981),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun iconForVipBenefit(item: VipBenefitItem): ImageVector = when (item.id) {
    "tasks_tool" -> Icons.Default.TaskAlt
    "hidden_files" -> Icons.Default.VisibilityOff
    "app_lock" -> Icons.Default.Security
    "cast_tool" -> Icons.Default.Cast
    "premium_converter" -> Icons.Default.Sync
    "remote_sharing" -> Icons.Default.Public
    "block_note" -> Icons.Default.EditNote
    "scan_convert" -> Icons.Default.DocumentScanner
    "crypted" -> Icons.Default.EnhancedEncryption
    "bg_video" -> Icons.Default.PlayCircle
    "tv_casting" -> Icons.Default.CastConnected
    "unlimited_playlists" -> Icons.Default.LibraryMusic
    "multi_gdrive" -> Icons.Default.Cloud
    "golden_theme" -> Icons.Default.Palette
    "vip_shortcuts" -> Icons.Default.Shortcut
    "vip_widgets" -> Icons.Default.Widgets
    else -> Icons.Default.Schedule
}

/**
 * Displays all VIP benefits organized into clear categories with concise descriptions.
 * Upcoming items are clearly badged COMING SOON and never displayed as unlocked/active.
 */
@Composable
fun VipCategorizedBenefitsList(
    isVip: Boolean,
    includeToolsCategory: Boolean = true,
    includeUpcomingCategory: Boolean = true,
    modifier: Modifier = Modifier
) {
    val visibleCategories = remember(includeToolsCategory, includeUpcomingCategory) {
        VipBenefitsCatalog.categories.filter { cat ->
            (includeToolsCategory || cat.id != "vip_tools") &&
                (includeUpcomingCategory || !cat.isUpcomingSection)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        visibleCategories.forEach { category ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = category.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = category.subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                category.items.forEach { item ->
                    VipBenefitRow(
                        title = item.title,
                        subtitle = item.description,
                        icon = iconForVipBenefit(item),
                        isUnlocked = isVip && !item.isComingSoon,
                        badge = item.badge,
                        modifier = Modifier.testTag("vip_benefit_row_${item.id}")
                    )
                }
            }
        }
    }
}

@Composable
fun VipPaymentHistoryCard(
    records: List<VipPaymentRecord>,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isGolden) GoldenSurface else if (isDark) VipDarkCardSurface else Color.White,
        border = BorderStroke(
            1.dp,
            if (isGolden) GoldenDivider else if (isDark) VipGoldBorder.copy(alpha = 0.45f) else Color(0xFFE2E8F0)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vip_payment_history_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Payment History",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (records.isEmpty()) {
                Text(
                    text = "No verified VIP payments recorded yet.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                records.take(10).forEach { item ->
                    val offerLabel = VipOffer.fromId(item.offerId)?.title ?: item.offerId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isGolden) GoldenSecondaryBackground
                                else if (isDark) VipDarkElevatedSurface
                                else Color(0xFFF8FAFC)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = offerLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${VipCountdownCalculator.formatDate(item.purchasedAtMs)} • ${item.status}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = item.amountFormatted.ifBlank { item.currencyCode },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark || isGolden) VipGoldBright else VipGoldDark
                        )
                    }
                }
            }
        }
    }
}
