package com.example

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppLockAuthMethod
import com.example.data.local.SettingsRepository
import com.example.data.local.VaultManager
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.screens.toolpages.AppLockPage
import com.example.ui.theme.LinkUpTheme
import com.example.util.BiometricAuthHelper
import com.example.util.BiometricHardwareCapabilities
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AppLockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        BiometricAuthHelper.testCapabilitiesOverride = null
        BiometricAuthHelper.testAuthenticateOverride = null
    }

    @Test
    fun `vault salted pbkdf2 stores distinct hashes verifies pin and migrates legacy sha256`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val vault = VaultManager(context)
        assertTrue(vault.setCredential("2468", AppLockAuthMethod.PIN))
        val hash1 = vault.getStoredPin()!!
        assertTrue("Stored credential must use salted PBKDF2 format", hash1.startsWith("pbkdf2v1$"))
        assertFalse("Plaintext PIN must never be stored", hash1.contains("2468"))

        assertTrue(vault.setCredential("2468", AppLockAuthMethod.PIN))
        val hash2 = vault.getStoredPin()!!
        assertNotEquals("Salted PBKDF2 must produce unique hash per write", hash1, hash2)
        assertTrue(vault.verifyCredential("2468"))
        assertFalse(vault.verifyCredential("0000"))

        val legacyHex = MessageDigest.getInstance("SHA-256")
            .digest("1357".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        prefs.edit()
            .putString("vault_pin_hash", legacyHex)
            .putString("vault_auth_method", AppLockAuthMethod.PIN.name)
            .remove("vault_cooldown_until_ms")
            .remove("vault_failed_attempts")
            .commit()

        assertTrue(vault.verifyCredential("1357"))
        assertTrue(vault.getStoredPin()!!.startsWith("pbkdf2v1$"))
    }

    @Test
    fun `biometric-only app lock auto locks without PIN when fingerprint or face is enabled and respects deactivated state`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val vault = VaultManager(context)
        val settingsRepo = SettingsRepository(context, vault)

        // Enabling App Lock without any biometric method enabled must not lock
        settingsRepo.setAppLockEnabled(true)
        assertFalse("App Lock without Fingerprint/Face must not lock", vault.shouldAutoLock(isColdLaunch = true))

        // Enable Fingerprint ONLY (no PIN/password set)
        settingsRepo.setFingerprintEnabled(true)
        settingsRepo.setAutoLockTimeoutMs(0L)

        assertTrue("Cold launch must lock when App Lock + Fingerprint are active", vault.shouldAutoLock(isColdLaunch = true))
        vault.recordUnlock()
        assertFalse("Freshly unlocked foreground session should not re-lock without backgrounding", vault.shouldAutoLock(isColdLaunch = false))

        vault.recordBackgrounded()
        assertTrue("Immediate timeout must lock on resume after ON_STOP", vault.shouldAutoLock(isColdLaunch = false))

        // Switch from Fingerprint to Face ID only
        settingsRepo.setFingerprintEnabled(false)
        settingsRepo.setFaceEnabled(true)
        assertTrue("Cold launch must lock when App Lock + Face ID are active", vault.shouldAutoLock(isColdLaunch = true))

        // Deactivated App Lock must allow app to open normally
        settingsRepo.setAppLockEnabled(false)
        assertFalse(vault.shouldAutoLock(isColdLaunch = true))
        assertFalse(vault.shouldAutoLock(isColdLaunch = false))
    }

    @Test
    fun `app lock page has no PIN or password controls and hides unsupported biometric hardware`() {
        BiometricAuthHelper.testCapabilitiesOverride = BiometricHardwareCapabilities(
            hasFingerprintHardware = false,
            hasFaceHardware = false,
            isBiometricEnrolled = false,
            statusMessage = "No biometric hardware present on this device.",
            rawCanAuthenticateResult = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        )

        var appLockEnabled = false
        composeRule.setContent {
            LinkUpTheme {
                AppLockPage(
                    isAppLockEnabled = appLockEnabled,
                    isFingerprintEnabled = false,
                    isFaceEnabled = false,
                    onToggleAppLock = { appLockEnabled = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("app_lock_fingerprint_row").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("app_lock_face_row").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("app_lock_method_pin").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("app_lock_method_password").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("app_lock_change_credential_button").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("app_lock_no_biometrics_notice").assertIsDisplayed()

        // Trying to enable App Lock without biometric hardware must stay off
        composeRule.onNodeWithTag("app_lock_activate_switch").performClick()
        assertFalse(appLockEnabled)
    }

    @Test
    fun `app lock page requires biometric verification to deactivate and toggles supported fingerprint and face`() {
        BiometricAuthHelper.testCapabilitiesOverride = BiometricHardwareCapabilities(
            hasFingerprintHardware = true,
            hasFaceHardware = true,
            isBiometricEnrolled = true,
            statusMessage = "Biometric credentials ready",
            rawCanAuthenticateResult = BiometricManager.BIOMETRIC_SUCCESS
        )
        var shouldSucceedAuth = false
        var authPrompts = 0
        BiometricAuthHelper.testAuthenticateOverride = { _, _, onSuccess, _, onCancel ->
            authPrompts++
            if (shouldSucceedAuth) onSuccess() else onCancel()
        }

        var appLockState = true
        var fingerprintState = true
        var faceState = false

        composeRule.setContent {
            LinkUpTheme {
                AppLockPage(
                    isAppLockEnabled = appLockState,
                    isFingerprintEnabled = fingerprintState,
                    isFaceEnabled = faceState,
                    onToggleAppLock = { appLockState = it },
                    onToggleFingerprint = { fingerprintState = it },
                    onToggleFace = { faceState = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Cancelled biometric verification keeps App Lock ON
        composeRule.onNodeWithTag("app_lock_activate_switch").performClick()
        assertEquals(1, authPrompts)
        assertTrue("App Lock must stay ON when biometric verification is cancelled", appLockState)

        // Successful biometric verification turns App Lock OFF
        shouldSucceedAuth = true
        composeRule.onNodeWithTag("app_lock_activate_switch").performClick()
        assertEquals(2, authPrompts)
        assertFalse("App Lock must turn OFF after biometric verification succeeds", appLockState)

        // Toggle Face ID ON
        composeRule.onNodeWithTag("app_lock_face_switch").assertIsDisplayed().performClick()
        assertTrue(faceState)
    }

    @Test
    fun `app lock gate overlay exposes only biometric unlock controls without PIN or password fields`() {
        BiometricAuthHelper.testCapabilitiesOverride = BiometricHardwareCapabilities(
            hasFingerprintHardware = true,
            hasFaceHardware = true,
            isBiometricEnrolled = true,
            statusMessage = "Biometric credentials ready",
            rawCanAuthenticateResult = BiometricManager.BIOMETRIC_SUCCESS
        )
        var promptCount = 0
        composeRule.setContent {
            LinkUpTheme {
                AppLockGateOverlay(
                    fingerprintEnabled = true,
                    faceEnabled = true,
                    accentColor = DarkElectricBlue,
                    authError = "Authentication cancelled.",
                    onBiometricUnlock = { promptCount++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_gate_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_gate_fingerprint_button").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_gate_face_button").assertIsDisplayed()
        assertTrue("No PIN/Password input may exist on AppLockGateOverlay", composeRule.onAllNodesWithTag("app_lock_gate_input").fetchSemanticsNodes().isEmpty())
        assertTrue("No PIN/Password unlock button may exist on AppLockGateOverlay", composeRule.onAllNodesWithTag("app_lock_gate_unlock_button").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("app_lock_gate_fingerprint_button").performClick()
        composeRule.onNodeWithTag("app_lock_gate_face_button").performClick()
        // LaunchedEffect auto-triggers once + 2 button clicks = 3
        assertEquals(3, promptCount)
    }
}
