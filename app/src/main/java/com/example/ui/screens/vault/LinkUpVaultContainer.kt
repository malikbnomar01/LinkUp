package com.example.ui.screens.vault

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.SecureVaultRepository
import com.example.data.local.VaultManager
import com.example.data.model.FileItem
import com.example.ui.search.UnifiedSearchTypeFilter

/**
 * LinkUpVaultContainer
 * Master coordinator for the LinkUp Private Encrypted Vault.
 * Strictly adheres to the 6-page architecture from the LinkUp Vault Specification:
 * - Page 1: Vault Entry / Premium Lock Screen
 * - Page 2: Master PIN / Biometric / Recovery Authentication Screen
 * - Page 3: Vault Home Screen (Categories, Folders, Search, Storage Metrics, Decrypted Preview)
 * - Page 4: Import Files Screen (Storage browser, Move vs Copy, AES-256-GCM verification)
 * - Page 5: Vault Settings Screen (PIN, Biometrics, Auto-Lock, Storage Breakdown, Audit Log)
 * - Page 6: Premium Status / Expired Access Screen (Data preserved, renewal flow)
 */
@Composable
fun LinkUpVaultContainer(
    availableFiles: List<FileItem>,
    vaultManager: VaultManager,
    vaultRepository: SecureVaultRepository,
    onBackToTools: () -> Unit,
    onOpenPremiumPaywall: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onModeChanged: (VaultScreenMode) -> Unit = {}
) {
    var isAuthenticated by remember { mutableStateOf(false) }

    // Initial mode determination based on subscription
    var currentMode by remember {
        mutableStateOf(
            when (vaultManager.getSubscriptionStatus()) {
                "EXPIRED" -> VaultScreenMode.EXPIRED
                "PREMIUM" -> VaultScreenMode.ENTRY
                else -> VaultScreenMode.ENTRY // Free users start at Entry with upgrade lock
            }
        )
    }

    LaunchedEffect(currentMode) {
        onModeChanged(currentMode)
    }

    // Auto-Lock monitoring with Lifecycle
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                // If auto-lock timeout is 0 (Immediately), lock immediately on stop
                if (vaultManager.getAutoLockTimeoutMs() == 0L) {
                    isAuthenticated = false
                    if (vaultManager.isPremiumActive()) {
                        currentMode = VaultScreenMode.AUTH
                    }
                }
            } else if (event == Lifecycle.Event.ON_START) {
                if (isAuthenticated && vaultManager.shouldAutoLock()) {
                    isAuthenticated = false
                    currentMode = VaultScreenMode.AUTH
                    onShowMessage("Vault automatically locked for your security")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // BackHandler per screen mode
    BackHandler {
        when (currentMode) {
            VaultScreenMode.ENTRY -> onBackToTools()
            VaultScreenMode.EXPIRED -> onBackToTools()
            VaultScreenMode.AUTH -> {
                isAuthenticated = false
                currentMode = VaultScreenMode.ENTRY
            }
            VaultScreenMode.HOME -> {
                isAuthenticated = false
                onBackToTools()
            }
            VaultScreenMode.IMPORT -> currentMode = VaultScreenMode.HOME
            VaultScreenMode.SETTINGS -> currentMode = VaultScreenMode.HOME
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = currentMode,
            transitionSpec = {
                (slideInHorizontally { width -> width / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { width -> -width / 4 } + fadeOut())
            },
            label = "vault_screen_transition"
        ) { mode ->
            when (mode) {
                VaultScreenMode.ENTRY -> {
                    VaultEntryScreen(
                        vaultManager = vaultManager,
                        isExpiredMode = false,
                        onEnterVault = {
                            currentMode = VaultScreenMode.AUTH
                        },
                        onOpenPremiumOffer = onOpenPremiumPaywall,
                        onBack = onBackToTools,
                        onStatusChange = { newStatus ->
                            if (newStatus.equals("PREMIUM", ignoreCase = true) || newStatus.equals("VIP", ignoreCase = true)) {
                                onOpenPremiumPaywall()
                            } else {
                                vaultManager.setSubscriptionStatus(newStatus)
                                if (newStatus == "EXPIRED") {
                                    currentMode = VaultScreenMode.EXPIRED
                                }
                                onShowMessage("Subscription state changed to $newStatus")
                            }
                        }
                    )
                }

                VaultScreenMode.EXPIRED -> {
                    VaultEntryScreen(
                        vaultManager = vaultManager,
                        isExpiredMode = true,
                        onEnterVault = {
                            currentMode = VaultScreenMode.AUTH
                        },
                        onOpenPremiumOffer = onOpenPremiumPaywall,
                        onBack = onBackToTools,
                        onStatusChange = { newStatus ->
                            if (newStatus.equals("PREMIUM", ignoreCase = true) || newStatus.equals("VIP", ignoreCase = true)) {
                                onOpenPremiumPaywall()
                            } else {
                                vaultManager.setSubscriptionStatus(newStatus)
                                onShowMessage("Subscription state changed to $newStatus")
                            }
                        }
                    )
                }

                VaultScreenMode.AUTH -> {
                    VaultAuthScreen(
                        vaultManager = vaultManager,
                        onAuthSuccess = {
                            isAuthenticated = true
                            vaultManager.recordUnlock()
                            currentMode = VaultScreenMode.HOME
                            onShowMessage("Vault unlocked securely")
                        },
                        onBack = {
                            currentMode = VaultScreenMode.ENTRY
                        },
                        onShowMessage = onShowMessage
                    )
                }

                VaultScreenMode.HOME -> {
                    VaultHomeScreen(
                        vaultManager = vaultManager,
                        vaultRepository = vaultRepository,
                        onOpenImport = {
                            currentMode = VaultScreenMode.IMPORT
                        },
                        onOpenSettings = {
                            currentMode = VaultScreenMode.SETTINGS
                        },
                        onLockVault = {
                            isAuthenticated = false
                            currentMode = VaultScreenMode.AUTH
                            onShowMessage("Vault locked")
                        },
                        onShowMessage = onShowMessage,
                        externalSearchQuery = externalSearchQuery,
                        externalTypeFilter = externalTypeFilter,
                        onClearExternalSearch = onClearExternalSearch
                    )
                }

                VaultScreenMode.IMPORT -> {
                    VaultImportScreen(
                        availableFiles = availableFiles,
                        vaultManager = vaultManager,
                        vaultRepository = vaultRepository,
                        onBack = {
                            currentMode = VaultScreenMode.HOME
                        },
                        onShowMessage = onShowMessage,
                        externalSearchQuery = externalSearchQuery,
                        externalTypeFilter = externalTypeFilter,
                        onClearExternalSearch = onClearExternalSearch
                    )
                }

                VaultScreenMode.SETTINGS -> {
                    VaultSettingsScreen(
                        vaultManager = vaultManager,
                        vaultRepository = vaultRepository,
                        onBack = {
                            currentMode = VaultScreenMode.HOME
                        },
                        onLockVault = {
                            isAuthenticated = false
                            currentMode = VaultScreenMode.AUTH
                            onShowMessage("Vault locked")
                        },
                        onManageSubscription = onOpenPremiumPaywall,
                        onShowMessage = onShowMessage
                    )
                }
            }
        }
    }
}
