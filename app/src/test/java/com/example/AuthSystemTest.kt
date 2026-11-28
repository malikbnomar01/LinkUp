package com.example

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthApiErrorCode
import com.example.data.local.AuthApiException
import com.example.data.local.AuthBackendTransport
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionPayload
import com.example.data.local.AuthSessionState
import com.example.data.local.AuthSessionStorage
import com.example.data.local.CodeRequestResult
import com.example.data.local.OkHttpAuthBackendTransport
import com.example.data.local.PersistedAuthSession
import com.example.shortcuts.LinkUpShortcutManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AuthSystemTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AuthManager.testTransportFactory = null
        AuthSessionStorage(context).clearSession()
    }

    @After
    fun tearDown() {
        AuthManager.testTransportFactory = null
        AuthSessionStorage(context).clearSession()
    }

    private fun installFakeBackend(
        fixedOtp: String = "48291037",
        refreshSucceeds: Boolean = true,
        isNewUser: Boolean = true
    ): FakeBackendRecorder {
        val recorder = FakeBackendRecorder(fixedOtp, refreshSucceeds, isNewUser)
        AuthManager.testTransportFactory = { recorder }
        return recorder
    }

    private class FakeBackendRecorder(
        private val fixedOtp: String,
        private val refreshSucceeds: Boolean,
        private val isNewUser: Boolean
    ) : AuthBackendTransport {
        val requestedEmails = mutableListOf<String>()
        val verifyCalls = mutableListOf<Pair<String, String>>()
        val refreshCalls = mutableListOf<String>()
        val logoutCalls = mutableListOf<String>()
        var wrongAttempts = 0

        override suspend fun requestVerificationCode(email: String): Result<CodeRequestResult> {
            requestedEmails += email
            return Result.success(
                CodeRequestResult(
                    email = email,
                    expiresInSeconds = 300,
                    resendCooldownSeconds = 60
                )
            )
        }

        override suspend fun verifyCode(email: String, code: String): Result<AuthSessionPayload> {
            verifyCalls += email to code
            if (code != fixedOtp) {
                wrongAttempts++
                if (wrongAttempts >= 5) {
                    return Result.failure(
                        AuthApiException(
                            errorCode = AuthApiErrorCode.TOO_MANY_ATTEMPTS,
                            message = "Too many incorrect attempts. Please request a new code."
                        )
                    )
                }
                return Result.failure(
                    AuthApiException(
                        errorCode = AuthApiErrorCode.INVALID_CODE,
                        message = "Incorrect verification code. Please try again."
                    )
                )
            }
            val now = System.currentTimeMillis()
            return Result.success(
                AuthSessionPayload(
                    userId = "user-${email.hashCode()}",
                    email = email,
                    fullName = "Alex Mercer",
                    username = email.substringBefore("@"),
                    dateJoined = "Nov 27, 2026",
                    accessToken = "acc_${now}",
                    refreshToken = "ref_${now}",
                    expiresAtEpochMs = now + 900_000L,
                    refreshExpiresAtEpochMs = now + 30L * 24 * 60 * 60 * 1000,
                    isNewUser = isNewUser
                )
            )
        }

        override suspend fun refreshSession(refreshToken: String): Result<AuthSessionPayload> {
            refreshCalls += refreshToken
            if (!refreshSucceeds) {
                return Result.failure(
                    AuthApiException(
                        errorCode = AuthApiErrorCode.SESSION_EXPIRED,
                        message = "Session expired."
                    )
                )
            }
            val now = System.currentTimeMillis()
            return Result.success(
                AuthSessionPayload(
                    userId = "user-refreshed",
                    email = "alex.mercer@gmail.com",
                    fullName = "Alex Mercer",
                    username = "alex.mercer",
                    dateJoined = "Nov 27, 2026",
                    accessToken = "acc_refreshed_${now}",
                    refreshToken = "ref_rotated_${now}",
                    expiresAtEpochMs = now + 900_000L,
                    refreshExpiresAtEpochMs = now + 30L * 24 * 60 * 60 * 1000,
                    isNewUser = false
                )
            )
        }

        override suspend fun logout(refreshToken: String): Result<Unit> {
            logoutCalls += refreshToken
            return Result.success(Unit)
        }
    }

    @Test
    fun firstInstallStartsOnCleanGmailLoginScreenWithoutBottomBarOrMainContent() {
        installFakeBackend()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()

            // Unified login/signup screen only: logo + welcome + email input + Continue
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("auth_brand_title").assertTextContains("LinkUp")
            composeRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
            composeRule.onNodeWithTag("auth_continue_button").assertIsDisplayed()

            // Forbidden elements on isolated auth screen
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_files").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_tools").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_settings").assertCountEquals(0)
            composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)
        }
    }

    @Test
    fun fullEmailOtpVerificationFlowSupportsPasted8DigitCodeAndEncryptsSession() {
        val recorder = installFakeBackend(fixedOtp = "73910462")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()

            // Invalid email validation
            composeRule.onNodeWithTag("auth_email_input").performTextInput("not-an-email")
            composeRule.onNodeWithTag("auth_continue_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("auth_error_banner").assertIsDisplayed()
            assertTrue(recorder.requestedEmails.isEmpty())

            // Valid Gmail submission
            composeRule.onNodeWithTag("auth_email_input").performTextReplacement("User.Test@Gmail.com")
            composeRule.onNodeWithTag("auth_continue_button").performClick()
            composeRule.waitForIdle()

            assertEquals(listOf("user.test@gmail.com"), recorder.requestedEmails)

            // Isolated verification screen with exact prompt, target email, paste-friendly 8-digit field, and countdown
            composeRule.onNodeWithTag("auth_verification_screen").assertIsDisplayed()
            composeRule.onNodeWithText("Enter the 8-digit code sent to your email.").assertIsDisplayed()
            composeRule.onNodeWithTag("auth_target_email_text").assertTextContains("user.test@gmail.com")
            composeRule.onNodeWithTag("auth_resend_button").assertIsDisplayed()
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)

            // Wrong code fails cleanly
            composeRule.onNodeWithTag("auth_otp_input").performTextInput("11112222")
            composeRule.onNodeWithTag("auth_verify_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("auth_error_banner").assertIsDisplayed()
            composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)

            // Paste complete 8-digit code with spaces -> stripped to 8 digits and verifies cleanly
            composeRule.onNodeWithTag("auth_otp_input").performTextReplacement("7391 0462")
            composeRule.onNodeWithTag("auth_verify_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("home_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            // Opens main LinkUp screen with bottom nav restored
            composeRule.onAllNodesWithTag("auth_email_screen").assertCountEquals(0)
            composeRule.onAllNodesWithTag("auth_verification_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        }

        // Verify encrypted SharedPreferences never exposes plaintext email or tokens
        val prefs = context.getSharedPreferences("linkup_secure_auth_session", Context.MODE_PRIVATE)
        val rawAll = prefs.all.values.joinToString("|") { it?.toString().orEmpty() }
        assertFalse("Email must not be stored in plaintext prefs", rawAll.contains("user.test@gmail.com"))
        assertFalse("Access token must not be stored in plaintext prefs", rawAll.contains("acc_"))
        assertFalse("Refresh token must not be stored in plaintext prefs", rawAll.contains("ref_"))
        assertNotNull(AuthSessionStorage(context).loadSession())
    }

    @Test
    fun persistedSessionSkipsLoginOnReopenAndLogoutRevokesAndRedirectsToEmailScreen() {
        val recorder = installFakeBackend()
        AuthManager.seedAuthenticatedSessionForTesting(
            context = context,
            email = "alex.mercer@gmail.com",
            fullName = "Alex Mercer"
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()

            // Authenticated reopen lands directly on Home without Login screen
            composeRule.onAllNodesWithTag("auth_email_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()

            // Navigate to Settings -> Log Out -> Confirm
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_screen")
                .performScrollToNode(hasTestTag("settings_logout_row"))
            composeRule.onNodeWithTag("settings_logout_row").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("confirm_logout_button").performClick()
            composeRule.waitForIdle()

            // Session cleared, backend logout notified, bottom bar hidden, Login screen shown
            assertTrue(recorder.logoutCalls.isNotEmpty())
            assertNull(AuthSessionStorage(context).loadSession())
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
        }
    }

    @Test
    fun unauthenticatedShortcutRemainsGatedOnAuthThenNavigatesDirectlyToShortcutTarget() {
        installFakeBackend(fixedOtp = "90817263")
        val musicSpec = LinkUpShortcutManager.shortcuts.first { it.routeId == "quick_music" }
        val launchIntent = LinkUpShortcutManager.createShortcutIntent(context, musicSpec)

        ActivityScenario.launch<MainActivity>(launchIntent).use {
            composeRule.waitForIdle()

            // Must NOT reveal Music screen before authentication completes
            composeRule.onAllNodesWithTag("music_main_screen").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()

            // Complete OTP flow
            composeRule.onNodeWithTag("auth_email_input").performTextInput("listener@gmail.com")
            composeRule.onNodeWithTag("auth_continue_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("auth_otp_input").performTextInput("90817263")
            composeRule.onNodeWithTag("auth_verify_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("music_main_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            // Lands directly on the shortcut destination with bottom bar hidden
            composeRule.onNodeWithTag("music_main_screen").assertIsDisplayed()
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
        }
    }

    @Test
    fun expiredAccessTokenRefreshesAutomaticallyAndFailedRefreshClearsSessionToLogin() = runBlocking {
        val now = System.currentTimeMillis()
        AuthSessionStorage(context).saveSession(
            PersistedAuthSession(
                userId = "u1",
                email = "alex.mercer@gmail.com",
                fullName = "Alex Mercer",
                username = "alex.mercer",
                dateJoined = "Nov 27, 2026",
                accessToken = "old-expired-access",
                refreshToken = "valid-refresh-token",
                expiresAtEpochMs = now - 5_000L, // expired access token
                refreshExpiresAtEpochMs = now + 3_600_000L
            )
        )

        val okRecorder = FakeBackendRecorder("00000000", refreshSucceeds = true, isNewUser = false)
        val manager1 = AuthManager(context, transport = okRecorder)
        assertTrue(manager1.authState.value is AuthSessionState.RestoringSession)
        assertTrue(manager1.ensureValidSession())
        assertTrue(manager1.authState.value is AuthSessionState.Authenticated)
        assertEquals(listOf("valid-refresh-token"), okRecorder.refreshCalls)

        // Now expire the access token again and simulate a revoked refresh token
        AuthSessionStorage(context).saveSession(
            PersistedAuthSession(
                userId = "u1",
                email = "alex.mercer@gmail.com",
                fullName = "Alex Mercer",
                username = "alex.mercer",
                dateJoined = "Nov 27, 2026",
                accessToken = "expired-access-2",
                refreshToken = "revoked-refresh-token",
                expiresAtEpochMs = now - 5_000L,
                refreshExpiresAtEpochMs = now + 3_600_000L
            )
        )
        val failRecorder = FakeBackendRecorder("00000000", refreshSucceeds = false, isNewUser = false)
        val manager2 = AuthManager(context, transport = failRecorder)
        assertFalse(manager2.ensureValidSession())
        assertTrue(manager2.authState.value is AuthSessionState.Unauthenticated)
        assertNull(AuthSessionStorage(context).loadSession())
    }

    @Test
    fun okHttpTransportParsesRealBackendSuccessAndStructuredHttpErrors() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor()
        server.createContext("/api/auth/request-code") { ex ->
            val req = JSONObject(ex.requestBody.bufferedReader().readText())
            val email = req.optString("email", "")
            val (status, resp) = if (email.contains("bounce")) {
                502 to JSONObject()
                    .put("errorCode", "EMAIL_DELIVERY_FAILED")
                    .put("message", "Could not deliver email.")
            } else {
                200 to JSONObject()
                    .put("email", email)
                    .put("expiresInSeconds", 300)
                    .put("resendCooldownSeconds", 60)
            }
            val bytes = resp.toString().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/api/auth/verify-code") { ex ->
            val req = JSONObject(ex.requestBody.bufferedReader().readText())
            val code = req.optString("code", "")
            val (status, resp) = if (code == "88776655") {
                200 to JSONObject()
                    .put("accessToken", "http-acc-1")
                    .put("refreshToken", "http-ref-1")
                    .put("expiresAtEpochMs", System.currentTimeMillis() + 900_000L)
                    .put("refreshExpiresAtEpochMs", System.currentTimeMillis() + 86_400_000L)
                    .put("isNewUser", true)
                    .put(
                        "user",
                        JSONObject()
                            .put("id", "u-http-1")
                            .put("email", req.optString("email"))
                            .put("fullName", "Http User")
                            .put("username", "httpuser")
                            .put("dateJoined", "Nov 27, 2026")
                    )
            } else {
                401 to JSONObject()
                    .put("errorCode", "CODE_EXPIRED")
                    .put("message", "Verification code expired.")
            }
            val bytes = resp.toString().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val transport = OkHttpAuthBackendTransport(baseUrlProvider = { baseUrl })

            val okReq = transport.requestVerificationCode("realuser@gmail.com")
            assertTrue(okReq.isSuccess)
            assertEquals(300, okReq.getOrNull()?.expiresInSeconds)

            val emailFail = transport.requestVerificationCode("bounce@gmail.com")
            assertTrue(emailFail.isFailure)
            assertEquals(
                AuthApiErrorCode.EMAIL_DELIVERY_FAILED,
                (emailFail.exceptionOrNull() as AuthApiException).errorCode
            )

            val expiredVerify = transport.verifyCode("realuser@gmail.com", "00000000")
            assertTrue(expiredVerify.isFailure)
            assertEquals(
                AuthApiErrorCode.CODE_EXPIRED,
                (expiredVerify.exceptionOrNull() as AuthApiException).errorCode
            )

            val okVerify = transport.verifyCode("realuser@gmail.com", "88776655")
            assertTrue(okVerify.isSuccess)
            assertEquals("http-acc-1", okVerify.getOrNull()?.accessToken)
            assertEquals("realuser@gmail.com", okVerify.getOrNull()?.email)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun guestButtonEntersMainAppPersistsAcrossReopenAndSignInExitsBackToEmailLogin() {
        installFakeBackend(fixedOtp = "55443322")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("auth_guest_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            // Enters main app cleanly as Guest
            composeRule.onAllNodesWithTag("auth_email_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        }

        assertTrue(AuthSessionStorage(context).isGuestMode())
        assertNull(AuthSessionStorage(context).loadSession())

        // Reopening app keeps Guest active; Settings shows Guest User + Sign In -> returns to Login screen
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Guest User").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_screen")
                .performScrollToNode(hasTestTag("settings_logout_row"))
            composeRule.onNodeWithTag("settings_logout_row").performClick()
            composeRule.waitForIdle()

            assertFalse(AuthSessionStorage(context).isGuestMode())
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)

            // Signing in after Guest mode transitions cleanly to Authenticated and clears Guest flag
            composeRule.onNodeWithTag("auth_email_input").performTextInput("guest.upgraded@gmail.com")
            composeRule.onNodeWithTag("auth_continue_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("auth_otp_input").performTextInput("55443322")
            composeRule.onNodeWithTag("auth_verify_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("home_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            assertFalse(AuthSessionStorage(context).isGuestMode())
            assertNotNull(AuthSessionStorage(context).loadSession())
        }
    }
}
