package com.example.ui.screens.premium

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shortcut
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.vip.BillingPurchaseResult
import com.example.data.vip.DefaultVipServerVerifier
import com.example.data.vip.GooglePlayVipBillingGateway
import com.example.data.vip.VipBillingGateway
import com.example.data.vip.VipConstants
import com.example.data.vip.VipCountdownCalculator
import com.example.data.vip.VipOffer
import com.example.data.vip.VipRegionCurrency
import com.example.data.vip.VipServerVerifier
import com.example.data.vip.VipStatus
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.VipDarkCardSurface
import com.example.ui.theme.VipGold
import com.example.ui.theme.VipGoldBorder
import com.example.ui.theme.VipGoldBright
import com.example.ui.theme.VipGoldDark
import com.example.ui.theme.VipGoldLight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * LinkUp VIP Membership & Subscription Screen.
 * - Dark blue LinkUp theme + golden crown VIP identity.
 * - EXACTLY 3 offers:
 *   1. VIP Monthly   — 1 month   — $3.99 / €3.99
 *   2. VIP 6 Months  — 6 months  — $19.99 / €19.99  [POPULAR]
 *   3. VIP Yearly    — 12 months — $34.99 / €34.99  [BEST VALUE]
 * - Verified billing + server entitlement architecture (no unverified client-side unlock).
 * - Live calendar-accurate MONTHS | DAYS | HOURS countdown for active VIP members.
 * - Separate, persistent promotional countdown timer (never activates or charges any plan).
 */
@Composable
fun LinkUpSubscriptionPage(
    vaultManager: VaultManager,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    billingGateway: VipBillingGateway = remember { GooglePlayVipBillingGateway() },
    serverVerifier: VipServerVerifier = remember { DefaultVipServerVerifier() }
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
    val bgColor = when {
        isGolden -> com.example.ui.theme.GoldenPrimaryBackground
        isDark -> DarkPrimaryBackground
        else -> Color(0xFFEFF9FF)
    }

    var nowMs by remember { mutableLongStateOf(vaultManager.getVerifiedNowMs()) }
    var snapshot by remember(entitlementVersion, nowMs) {
        mutableStateOf(vaultManager.getVipMembershipSnapshot(nowMs))
    }
    var selectedOffer by remember {
        mutableStateOf(snapshot.activeOffer ?: vaultManager.getSelectedVipOffer())
    }
    var selectedCurrency by remember { mutableStateOf(VipRegionCurrency.detectFromLocale()) }
    var promoState by remember(nowMs, entitlementVersion) {
        mutableStateOf(vaultManager.getPromoOfferState(nowMs))
    }
    var isProcessing by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf<String?>(null) }

    // Live ticker for countdown & independent promo timer
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            val tick = vaultManager.getVerifiedNowMs()
            nowMs = tick
            if (vaultManager.consumePromoExpiryNotification(tick)) {
                onShowMessage("Promotional window ended. Standard VIP offers remain available.")
            }
        }
    }

    // Online entitlement verification check (every 3 days, uses cached verified state offline)
    LaunchedEffect(Unit) {
        if (vaultManager.isOnlineVerificationDue()) {
            val result = serverVerifier.fetchAccountEntitlement(
                accountId = vaultManager.getVipAccountId(),
                cachedTokenHash = vaultManager.getVerificationTokenHash(),
                cachedExpiresAtMs = vaultManager.getOfferExpiryTime()
            )
            vaultManager.applyVerifiedVipResult(result)
            snapshot = vaultManager.getVipMembershipSnapshot(vaultManager.getVerifiedNowMs())
        }
    }

    val launchVerifiedPurchase: (VipOffer) -> Unit = { offer ->
        if (!VaultManager.purchaseGuard.tryAcquire()) {
            onShowMessage("A VIP payment is already being verified. Please wait.")
        } else {
            scope.launch {
                isProcessing = true
                statusError = null
                statusSuccess = null
                try {
                    val purchaseResult = billingGateway.launchPurchaseFlow(activity, offer, selectedCurrency)
                    when (purchaseResult) {
                        is BillingPurchaseResult.VerifiedPurchaseReady -> {
                            val verified = serverVerifier.verifyPurchase(
                                accountId = vaultManager.getVipAccountId(),
                                purchase = purchaseResult,
                                existingExpiryMs = vaultManager.getOfferExpiryTime(),
                                processedTransactionIds = vaultManager.getProcessedTransactionIds()
                            )
                            val applied = vaultManager.applyVerifiedVipResult(verified)
                            if (applied) {
                                val updated = vaultManager.getVipMembershipSnapshot(vaultManager.getVerifiedNowMs())
                                snapshot = updated
                                val msg = "${offer.title} verified! Active until ${updated.countdown.formattedExpiryDate}."
                                statusSuccess = msg
                                onShowMessage(msg)
                            } else {
                                statusError = "Payment verification failed. VIP access was not changed."
                            }
                        }
                        is BillingPurchaseResult.Cancelled -> {
                            statusError = "Purchase cancelled. No charge was made."
                        }
                        is BillingPurchaseResult.StoreUnavailable -> {
                            statusError = purchaseResult.message
                        }
                        is BillingPurchaseResult.Error -> {
                            statusError = purchaseResult.message
                        }
                    }
                } catch (e: Exception) {
                    statusError = "Unable to complete purchase right now: ${e.message ?: "Please try again."}"
                } finally {
                    isProcessing = false
                    VaultManager.purchaseGuard.release()
                }
            }
        }
    }

    val restorePurchases: () -> Unit = {
        if (!isProcessing && VaultManager.purchaseGuard.tryAcquire()) {
            scope.launch {
                isProcessing = true
                statusError = null
                statusSuccess = null
                try {
                    val existing = billingGateway.queryExistingPurchases()
                    if (existing.isEmpty()) {
                        val check = serverVerifier.fetchAccountEntitlement(
                            accountId = vaultManager.getVipAccountId(),
                            cachedTokenHash = vaultManager.getVerificationTokenHash(),
                            cachedExpiresAtMs = vaultManager.getOfferExpiryTime()
                        )
                        vaultManager.applyVerifiedVipResult(check)
                        snapshot = vaultManager.getVipMembershipSnapshot(vaultManager.getVerifiedNowMs())
                        statusError = "No active Google Play VIP purchases found to restore."
                    } else {
                        val verified = serverVerifier.verifyPurchase(
                            accountId = vaultManager.getVipAccountId(),
                            purchase = existing.first(),
                            existingExpiryMs = vaultManager.getOfferExpiryTime(),
                            processedTransactionIds = vaultManager.getProcessedTransactionIds()
                        )
                        if (vaultManager.applyVerifiedVipResult(verified)) {
                            snapshot = vaultManager.getVipMembershipSnapshot(vaultManager.getVerifiedNowMs())
                            val msg = "VIP Membership restored and verified."
                            statusSuccess = msg
                            onShowMessage(msg)
                        } else {
                            statusError = "Could not verify restored purchase."
                        }
                    }
                } catch (e: Exception) {
                    statusError = "Unable to restore purchases right now: ${e.message ?: "Please try again."}"
                } finally {
                    isProcessing = false
                    VaultManager.purchaseGuard.release()
                }
            }
        }
    }

    val isVip = snapshot.isVipActive
    val isExpired = snapshot.status == VipStatus.EXPIRED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("vip_subscription_page")
    ) {
        // Header Bar
        Surface(
            color = when {
                isGolden -> com.example.ui.theme.GoldenSecondaryBackground
                isDark -> VipDarkCardSurface
                else -> Color(0xFF0A1D3D)
            },
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("vip_sub_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    painter = painterResource(id = R.drawable.ic_crown),
                    contentDescription = null,
                    tint = VipGoldLight,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "LinkUp VIP",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                VipCrownBadge(
                    label = when {
                        isVip -> "VIP ACTIVE"
                        isExpired -> "EXPIRED"
                        else -> "VIP"
                    },
                    glowing = isVip
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("vip_subscription_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner
            item {
                val heroSheen = rememberVipShimmerProgress(enabled = true)
                val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                if (isGolden) {
                                    listOf(Color(0xFF0A0905), Color(0xFF1E190C), Color(0xFF141108))
                                } else {
                                    listOf(Color(0xFF06152B), Color(0xFF0D2346), Color(0xFF1F2640))
                                }
                            )
                        )
                        .background(vipGoldSheenBrush(heroSheen))
                        .vipGoldGlowBorder(RoundedCornerShape(22.dp), strokeWidth = 1.5.dp, isProminent = true)
                        .padding(22.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(vipGoldGradientBrush())
                                .border(1.5.dp, VipGoldBright, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_crown),
                                contentDescription = "LinkUp VIP Crown",
                                tint = Color(0xFF141108),
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        VipCrownBadge(
                            label = if (isVip) "MEMBERSHIP ACTIVE" else "LINKUP VIP",
                            glowing = true
                        )

                        Text(
                            text = when {
                                isVip -> "You Are a VIP Member"
                                isExpired -> "VIP Membership Expired"
                                else -> "Become a VIP Member"
                            },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = VipGoldBright,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Unlock all 7 VIP Tools, Background Video Playback, Video Casting to TV, Golden VIP Theme, extended music playlists, and up to 5 Google Drive accounts.",
                            fontSize = 13.sp,
                            color = Color(0xFFE2E8F0),
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            // Active VIP Dashboard / Countdown Card
            val isGuestOnlyVip = isVip && vaultManager.isGuestVipActive() && vaultManager.getPaidVipStatus() != VipStatus.VIP
            if ((isVip && !isGuestOnlyVip) || isExpired) {
                item {
                    VipCountdownTimerCard(countdown = snapshot.countdown)
                }

                if (isVip) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) VipDarkCardSurface else Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, VipGoldBorder.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Membership Summary",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                SummaryMetaRow("Status", snapshot.status.displayLabel, VipGold)
                                SummaryMetaRow("Selected Offer", snapshot.activeOffer?.title ?: "VIP Membership")
                                SummaryMetaRow("Activation Date", VipCountdownCalculator.formatDate(snapshot.activatedAtMs))
                                SummaryMetaRow("Expiration Date", snapshot.countdown.formattedExpiryDate)
                                SummaryMetaRow(
                                    "Online Check",
                                    if (snapshot.needsOnlineVerification) "Due for sync" else "Verified cache active"
                                )
                            }
                        }
                    }
                }
            } else if (isGuestOnlyVip) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) VipDarkCardSurface else Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, VipGoldBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Membership Summary",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            SummaryMetaRow("Status", "VIP Active (Guest)", VipGold)
                            SummaryMetaRow("Access", "All VIP tools & Golden Theme unlocked")
                            SummaryMetaRow("Duration", "Active while in Guest Mode")
                        }
                    }
                }
            }

            // Independent Promotional Offer Countdown (NEVER activates/charges a paid plan)
            item {
                VipPromoCountdownBanner(
                    promoState = promoState,
                    nowMs = nowMs,
                    onOpenPromo = {
                        val started = vaultManager.startPromoOfferIfNeeded(nowMs = nowMs)
                        promoState = started
                        onShowMessage(
                            if (started.isExpired) {
                                "This promotional window has ended. All 3 standard VIP offers remain available."
                            } else {
                                "Promotional timer started (${VipCountdownCalculator.formatPromoRemaining(nowMs, started.expiresAtMs)} left). No plan was activated."
                            }
                        )
                    }
                )
            }

            // Currency Selector (USD / EUR)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Choose Your VIP Offer",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VipRegionCurrency.entries.forEach { currency ->
                            val active = selectedCurrency == currency
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) VipGold else Color.Transparent,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (active) VipGoldDark else VipGoldBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .testTag("vip_currency_${currency.code}")
                            ) {
                                OutlinedButton(
                                    onClick = { selectedCurrency = currency },
                                    border = null,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(
                                        text = "${currency.symbol} ${currency.code}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color(0xFF141108) else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // EXACTLY 3 OFFICIAL VIP OFFERS
            items(VipOffer.ALL_OFFERS.size) { index ->
                val offer = VipOffer.ALL_OFFERS[index]
                VipOfferCard(
                    offer = offer,
                    currency = selectedCurrency,
                    isSelected = selectedOffer == offer,
                    isActiveCurrentOffer = isVip && snapshot.activeOffer == offer,
                    onSelect = {
                        selectedOffer = offer
                        vaultManager.setSelectedPlan(offer.id)
                    }
                )
            }

            // Verification / Error / Success Feedback
            val errorText = statusError
            if (errorText != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vip_status_error")
                    ) {
                        Text(
                            text = errorText,
                            fontSize = 12.sp,
                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            val successText = statusSuccess
            if (successText != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vip_status_success")
                    ) {
                        Text(
                            text = successText,
                            fontSize = 12.sp,
                            color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Primary CTA (Become VIP / Renew VIP) + Restore
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isProcessing) {
                        Button(
                            onClick = {},
                            enabled = false,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = VipGold.copy(alpha = 0.7f),
                                disabledContentColor = Color(0xFF141108)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("vip_primary_cta_button")
                        ) {
                            CircularProgressIndicator(
                                color = Color(0xFF141108),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        VipGoldPrimaryButton(
                            text = if (isVip) {
                                "Renew ${selectedOffer.title} • ${selectedOffer.formattedPrice(selectedCurrency)}"
                            } else {
                                "Become a VIP Member • ${selectedOffer.formattedPrice(selectedCurrency)}"
                            },
                            onClick = { launchVerifiedPurchase(selectedOffer) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("vip_primary_cta_button")
                        )
                    }

                    OutlinedButton(
                        onClick = restorePurchases,
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("vip_restore_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore & Verify VIP Purchases", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Official 7 VIP Tools
            item {
                Text(
                    text = "7 Official VIP Tools",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VipBenefitRow("Tasks", "Plan reminders, widgets & recurring tasks", Icons.Default.TaskAlt, isVip)
                    VipBenefitRow("Hidden Items", "Protect private files & folders safely", Icons.Default.VisibilityOff, isVip)
                    VipBenefitRow("App Lock", "Protect LinkUp with fingerprint & face biometrics", Icons.Default.Security, isVip)
                    VipBenefitRow("Files Converter", "Multi-format image, audio & document conversion", Icons.Default.Sync, isVip)
                    VipBenefitRow("Remote Share", "Internet file sharing with access controls", Icons.Default.Public, isVip)
                    VipBenefitRow("Block Note", "Rich notebooks, mind maps, sketches & backups", Icons.Default.EditNote, isVip)
                    VipBenefitRow("Scan & Convert", "Document camera scan, OCR & PDF/DOCX export", Icons.Default.DocumentScanner, isVip)
                }
            }

            // Additional VIP Benefits
            item {
                Text(
                    text = "Additional VIP Benefits",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VipBenefitRow(
                        "Background Video Playback",
                        "Play videos continuously while using other apps or with screen off",
                        Icons.Default.PlayCircle,
                        isVip,
                        badge = "VIP"
                    )
                    VipBenefitRow(
                        "Video Casting to TV",
                        "Cast local videos to Google Cast & Android TV on your Wi-Fi",
                        Icons.Default.CastConnected,
                        isVip,
                        badge = "VIP"
                    )
                    VipBenefitRow(
                        "Golden VIP Theme",
                        "Exclusive deep black & metallic gold theme in Appearance",
                        Icons.Default.Palette,
                        isUnlocked = isVip,
                        badge = "VIP"
                    )
                    VipBenefitRow(
                        "Extended Music Playlists",
                        "Unlimited playlists (Free accounts limited to ${VipConstants.FREE_MAX_MUSIC_PLAYLISTS})",
                        Icons.Default.LibraryMusic,
                        isVip
                    )
                    VipBenefitRow(
                        "Multiple Google Drive Accounts",
                        "Up to ${VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS} active connected accounts (Free: ${VipConstants.FREE_MAX_GOOGLE_DRIVE_ACCOUNTS})",
                        Icons.Default.Cloud,
                        isVip
                    )
                    VipBenefitRow(
                        "Exclusive Home-Screen Shortcuts",
                        "Quick VIP shortcuts for Cloud Storage, Tasks & Block Note",
                        Icons.Default.Shortcut,
                        isVip
                    )
                    VipBenefitRow(
                        "Exclusive Home-Screen Widgets",
                        "Full interactive Tasks & Block Note widgets for Android 13+",
                        Icons.Default.Widgets,
                        isVip
                    )
                }
            }

            // Payment History
            item {
                VipPaymentHistoryCard(records = snapshot.paymentHistory)
            }

            // Security / No Data Loss Footer
            item {
                Text(
                    text = "All VIP memberships are verified via Google Play Billing and synced with your account. Existing files, notes, tasks, playlists, and cloud connections are never deleted when VIP expires.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SummaryMetaRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
