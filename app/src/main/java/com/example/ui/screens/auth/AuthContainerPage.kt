package com.example.ui.screens.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionState
import com.example.ui.components.BackgroundAtmosphere
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AuthContainerPage(
    authManager: AuthManager,
    onShowMessage: (String) -> Unit = {}
) {
    val authState by authManager.authState.collectAsState()
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = LocalAppPreferences.current.accentColor

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("auth_root_container")
    ) {
        BackgroundAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                AnimatedContent(
                    targetState = authState,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "linkup_auth_state_transition"
                ) { state ->
                    when (state) {
                        is AuthSessionState.RestoringSession -> {
                            SessionRestoringCard(isDark = isDark, primaryAccent = primaryAccent)
                        }

                        is AuthSessionState.AwaitingVerification -> {
                            OtpVerificationScreen(
                                state = state,
                                authManager = authManager,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                onShowMessage = onShowMessage
                            )
                        }

                        else -> {
                            val initialError = (state as? AuthSessionState.Unauthenticated)?.message
                            EmailAuthScreen(
                                initialNotice = initialError,
                                authManager = authManager,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                onShowMessage = onShowMessage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkUpAuthBrandHeader(
    subtitle: String,
    primaryAccent: Color
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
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
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = remember {
                    ImageRequest.Builder(context)
                        .data(R.drawable.ic_linkup_ribbon)
                        .size(192)
                        .build()
                },
                contentDescription = "LinkUp Logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "LinkUp",
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("auth_brand_title")
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = subtitle,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun EmailAuthScreen(
    initialNotice: String?,
    authManager: AuthManager,
    isDark: Boolean,
    primaryAccent: Color,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var email by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember(initialNotice) { mutableStateOf(initialNotice) }

    val submitEmail: () -> Unit = {
        focusManager.clearFocus()
        if (!isLoading) {
            isLoading = true
            errorMessage = null
            scope.launch {
                val res = authManager.requestVerificationCode(email)
                isLoading = false
                res.onFailure { err ->
                    errorMessage = err.message ?: "Unable to send verification code."
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) {
                Color(0xFF0F172A).copy(alpha = 0.90f)
            } else {
                Color.White.copy(alpha = 0.96f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.dp,
            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_email_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            LinkUpAuthBrandHeader(
                subtitle = "Welcome to LinkUp. Enter your Gmail address to sign in or create an account.",
                primaryAccent = primaryAccent
            )

            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    errorMessage = null
                },
                label = { Text("Email Address") },
                placeholder = { Text("name@gmail.com") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = "Email Address",
                        tint = primaryAccent
                    )
                },
                singleLine = true,
                enabled = !isLoading,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitEmail() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = primaryAccent,
                    focusedLabelColor = primaryAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_email_input")
            )

            if (!errorMessage.isNullOrBlank()) {
                AuthErrorBanner(message = errorMessage!!)
            }

            Button(
                onClick = submitEmail,
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("auth_continue_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = "Continue",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    authManager.continueAsGuest()
                    onShowMessage("Using LinkUp as Guest")
                },
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("auth_guest_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.PersonOutline,
                    contentDescription = "Continue as Guest",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Continue as Guest",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun OtpVerificationScreen(
    state: AuthSessionState.AwaitingVerification,
    authManager: AuthManager,
    isDark: Boolean,
    primaryAccent: Color,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var codeInput by remember(state.email) { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var isResending by remember { mutableStateOf(false) }
    var errorMessage by remember(state.email) { mutableStateOf<String?>(null) }
    var infoMessage by remember(state.resendAvailableAtEpochMs) { mutableStateOf(state.infoMessage) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state.resendAvailableAtEpochMs) {
        nowMs = System.currentTimeMillis()
        while (nowMs < state.resendAvailableAtEpochMs) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    BackHandler(enabled = !isVerifying) {
        authManager.backToEmailEntry()
    }

    val remainingSeconds = ((state.resendAvailableAtEpochMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L

    val submitVerification: () -> Unit = {
        focusManager.clearFocus()
        if (!isVerifying && !isResending) {
            isVerifying = true
            errorMessage = null
            scope.launch {
                val res = authManager.verifyCode(state.email, codeInput)
                isVerifying = false
                res.onSuccess { user ->
                    onShowMessage("Signed in as ${user.email}")
                }.onFailure { err ->
                    errorMessage = err.message ?: "Verification failed. Please try again."
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) {
                Color(0xFF0F172A).copy(alpha = 0.90f)
            } else {
                Color.White.copy(alpha = 0.96f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(
            1.dp,
            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_verification_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { authManager.backToEmailEntry() },
                    enabled = !isVerifying && !isResending,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("auth_back_to_email_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Change Email",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Text(
                    text = "Email Verification",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(primaryAccent.copy(alpha = 0.14f))
                    .border(1.5.dp, primaryAccent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MarkEmailRead,
                    contentDescription = "Verification Code Sent",
                    tint = primaryAccent,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = "Enter the 8-digit code sent to your email.",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = primaryAccent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.25f))
            ) {
                Text(
                    text = state.email,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryAccent,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("auth_target_email_text")
                )
            }

            OutlinedTextField(
                value = codeInput,
                onValueChange = { raw ->
                    // Supports direct paste of complete 8-digit codes (with spaces or dashes)
                    codeInput = raw.filter { it.isDigit() }.take(AuthManager.OTP_LENGTH)
                    errorMessage = null
                },
                label = { Text("8-Digit Verification Code") },
                placeholder = { Text("00000000") },
                singleLine = true,
                enabled = !isVerifying,
                textStyle = TextStyle(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 4.sp,
                    textAlign = TextAlign.Center
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitVerification() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = primaryAccent,
                    focusedLabelColor = primaryAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_otp_input")
            )

            // 8-digit progress indicator cells
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                repeat(AuthManager.OTP_LENGTH) { index ->
                    val charAtIndex = codeInput.getOrNull(index)
                    val filled = charAtIndex != null
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (filled) primaryAccent else MaterialTheme.colorScheme.surfaceVariant
                            )
                    )
                }
            }

            if (!infoMessage.isNullOrBlank()) {
                Text(
                    text = infoMessage!!,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF10B981),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("auth_info_banner")
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                AuthErrorBanner(message = errorMessage!!)
            }

            Button(
                onClick = submitVerification,
                enabled = !isVerifying,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("auth_verify_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = "Verify",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            TextButton(
                onClick = {
                    if (!isResending && !isVerifying && remainingSeconds <= 0L) {
                        isResending = true
                        errorMessage = null
                        infoMessage = null
                        scope.launch {
                            val res = authManager.requestVerificationCode(state.email)
                            isResending = false
                            res.onSuccess {
                                codeInput = ""
                                infoMessage = "A new 8-digit code has been sent to ${state.email}."
                                onShowMessage("New verification code sent")
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Failed to resend code."
                            }
                        }
                    }
                },
                enabled = remainingSeconds <= 0L && !isResending && !isVerifying,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("auth_resend_button")
            ) {
                if (isResending) {
                    CircularProgressIndicator(
                        color = primaryAccent,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (remainingSeconds > 0L) {
                        "Resend Code (${remainingSeconds}s)"
                    } else {
                        "Resend Code"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (remainingSeconds > 0L) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        primaryAccent
                    }
                )
            }
        }
    }
}

@Composable
private fun SessionRestoringCard(
    isDark: Boolean,
    primaryAccent: Color
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) {
                Color(0xFF0F172A).copy(alpha = 0.90f)
            } else {
                Color.White.copy(alpha = 0.96f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_restoring_session_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LinkUpAuthBrandHeader(
                subtitle = "Verifying your session...",
                primaryAccent = primaryAccent
            )
            CircularProgressIndicator(color = primaryAccent)
        }
    }
}

@Composable
private fun AuthErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_error_banner")
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}
