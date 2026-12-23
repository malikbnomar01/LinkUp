package com.example.ui.screens.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.PhonelinkLock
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.HorizontalDivider
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.firebase.GoogleSignInButton
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionState
import com.example.ui.components.BackgroundAtmosphere
import com.example.ui.components.OnboardingAmbientOverlay
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import com.example.util.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AuthContainerPage(
    authManager: AuthManager,
    onShowMessage: (String) -> Unit = {}
) {
    val authState by authManager.authState.collectAsState()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = LocalAppPreferences.current.accentColor
    val reducedMotion = rememberReducedMotion()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("auth_root_container")
    ) {
        BackgroundAtmosphere()
        OnboardingAmbientOverlay(accentColor = primaryAccent, isDark = isDark)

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
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                        }
                    },
                    label = "linkup_auth_state_transition"
                ) { state ->
                    when (state) {
                        is AuthSessionState.RestoringSession -> {
                            SessionRestoringCard(isDark = isDark, primaryAccent = primaryAccent)
                        }

                        is AuthSessionState.DeviceConflict -> {
                            DeviceActiveConflictScreen(
                                state = state,
                                authManager = authManager,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                onShowMessage = onShowMessage
                            )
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
                contentDescription = stringResource(R.string.auth_logo_desc),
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
    val context = LocalContext.current

    var email by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember(initialNotice) { mutableStateOf(initialNotice) }

    LaunchedEffect(Unit) {
        val credentialManager = CredentialManager.create(context)
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { fbUser ->
                if (fbUser != null && authManager.currentUser.value == null) {
                    authManager.completeFirebaseGoogleSignIn(
                        firebaseUid = fbUser.uid,
                        email = fbUser.email,
                        displayName = fbUser.displayName
                    )
                }
            },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val submitEmail: () -> Unit = {
        focusManager.clearFocus()
        if (!isLoading) {
            isLoading = true
            errorMessage = null
            scope.launch {
                val res = authManager.requestVerificationCode(email)
                isLoading = false
                res.onFailure { err ->
                    errorMessage = err.message ?: context.getString(R.string.auth_send_code_error)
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
            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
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
                subtitle = stringResource(R.string.auth_email_subtitle),
                primaryAccent = primaryAccent
            )

            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    errorMessage = null
                },
                label = { Text(stringResource(R.string.auth_email_label)) },
                placeholder = { Text(stringResource(R.string.auth_email_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = stringResource(R.string.auth_email_label),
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

            val curErr = errorMessage
            if (!curErr.isNullOrBlank()) {
                AuthErrorBanner(message = curErr)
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
                        text = stringResource(R.string.action_continue),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
                Text(
                    text = stringResource(R.string.auth_or_divider),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
            }

            GoogleSignInButton(
                enabled = !isLoading,
                onAuthSuccess = { fbUser ->
                    if (fbUser != null) {
                        val account = authManager.completeFirebaseGoogleSignIn(
                            firebaseUid = fbUser.uid,
                            email = fbUser.email,
                            displayName = fbUser.displayName
                        )
                        onShowMessage(context.getString(R.string.auth_signed_in_snackbar, account.email))
                    }
                },
                onAuthError = { msg ->
                    errorMessage = msg
                }
            )

            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    authManager.continueAsGuest()
                    onShowMessage(context.getString(R.string.auth_guest_snackbar))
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
                    contentDescription = stringResource(R.string.auth_continue_guest),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.auth_continue_guest),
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
    val context = LocalContext.current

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
                    onShowMessage(context.getString(R.string.auth_signed_in_snackbar, user.email))
                }.onFailure { err ->
                    errorMessage = err.message ?: context.getString(R.string.auth_verify_failed)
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
            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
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
                        contentDescription = stringResource(R.string.auth_change_email_desc),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Text(
                    text = stringResource(
                        if (state.isRecoveryMode) R.string.auth_recovery_title
                        else R.string.auth_verification_title
                    ),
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
                    contentDescription = stringResource(R.string.auth_code_sent_desc),
                    tint = primaryAccent,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = stringResource(
                    if (state.isRecoveryMode) R.string.auth_enter_recovery_code_prompt
                    else R.string.auth_enter_code_prompt
                ),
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
                label = { Text(stringResource(R.string.auth_otp_label)) },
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

            val curInfo = infoMessage
            if (!curInfo.isNullOrBlank()) {
                Text(
                    text = curInfo,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF10B981),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("auth_info_banner")
                )
            }

            val curErr = errorMessage
            if (!curErr.isNullOrBlank()) {
                AuthErrorBanner(message = curErr)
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
                        text = stringResource(
                            if (state.isRecoveryMode) R.string.auth_verify_recovery_button
                            else R.string.auth_verify_button
                        ),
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
                            val res = if (state.isRecoveryMode) {
                                authManager.requestRecoveryCode(state.email)
                            } else {
                                authManager.requestVerificationCode(state.email)
                            }
                            isResending = false
                            res.onSuccess {
                                codeInput = ""
                                infoMessage = context.getString(R.string.auth_new_code_banner, state.email)
                                onShowMessage(context.getString(R.string.auth_new_code_snackbar))
                            }.onFailure { err ->
                                errorMessage = err.message ?: context.getString(R.string.auth_resend_failed)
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
                        stringResource(R.string.auth_resend_countdown, remainingSeconds.toInt())
                    } else {
                        stringResource(R.string.auth_resend_code)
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
private fun DeviceActiveConflictScreen(
    state: AuthSessionState.DeviceConflict,
    authManager: AuthManager,
    isDark: Boolean,
    primaryAccent: Color,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var isRequestingRecovery by remember { mutableStateOf(false) }
    var recoveryError by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !isRequestingRecovery) {
        authManager.backToEmailEntry()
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
            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_device_conflict_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                    .border(1.5.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PhonelinkLock,
                    contentDescription = stringResource(R.string.auth_device_conflict_title),
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = stringResource(R.string.auth_device_conflict_title),
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            AuthErrorBanner(message = state.message)

            Text(
                text = stringResource(R.string.auth_device_conflict_desc),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            val curRecoveryErr = recoveryError
            if (!curRecoveryErr.isNullOrBlank()) {
                AuthErrorBanner(message = curRecoveryErr)
            }

            Button(
                onClick = {
                    if (!isRequestingRecovery) {
                        isRequestingRecovery = true
                        recoveryError = null
                        scope.launch {
                            val res = authManager.requestRecoveryCode(state.email)
                            isRequestingRecovery = false
                            res.onSuccess {
                                onShowMessage(context.getString(R.string.auth_new_code_snackbar))
                            }.onFailure { err ->
                                recoveryError = err.message ?: context.getString(R.string.auth_send_code_error)
                            }
                        }
                    }
                },
                enabled = !isRequestingRecovery,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("auth_recover_device_button")
            ) {
                if (isRequestingRecovery) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = stringResource(R.string.auth_recover_device_button),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            OutlinedButton(
                onClick = { authManager.backToEmailEntry() },
                enabled = !isRequestingRecovery,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("auth_conflict_back_button")
            ) {
                Text(
                    text = stringResource(R.string.auth_conflict_back_button),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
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
            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFD4E9F8)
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
                subtitle = stringResource(R.string.auth_verifying_session),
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
