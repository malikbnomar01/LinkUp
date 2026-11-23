package com.example.data.cloud

import android.net.Uri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkcePair(
    val codeVerifier: String,
    val codeChallenge: String
)

data class OAuthRedirectPayload(
    val provider: CloudProvider?,
    val code: String?,
    val state: String?,
    val error: String?,
    val errorDescription: String?
) {
    val isCancelled: Boolean
        get() = error.equals("access_denied", ignoreCase = true) ||
            error.equals("user_cancelled", ignoreCase = true) ||
            error.equals("cancelled", ignoreCase = true)
}

object OAuthPkceHelper {

    private val secureRandom = SecureRandom()
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()

    fun generateState(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return urlEncoder.encodeToString(bytes)
    }

    fun generatePkcePair(): PkcePair {
        val bytes = ByteArray(48)
        secureRandom.nextBytes(bytes)
        val verifier = urlEncoder.encodeToString(bytes)
        val challenge = computeS256Challenge(verifier)
        return PkcePair(codeVerifier = verifier, codeChallenge = challenge)
    }

    fun computeS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        return urlEncoder.encodeToString(digest)
    }

    fun buildAuthorizationUri(
        provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
        clientId: String,
        pendingSession: CloudOAuthPendingSession
    ): Uri {
        val challenge = computeS256Challenge(pendingSession.codeVerifier)
        val scopeParam = provider.scopes.joinToString(" ")
        val base = Uri.parse(provider.authEndpoint).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", pendingSession.redirectUri)
            .appendQueryParameter("state", pendingSession.state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent select_account")
            .appendQueryParameter("include_granted_scopes", "true")

        if (scopeParam.isNotBlank()) {
            base.appendQueryParameter("scope", scopeParam)
        }
        val hint = pendingSession.loginHint.trim()
        if (hint.isNotBlank()) {
            base.appendQueryParameter("login_hint", hint)
        }
        return base.build()
    }

    fun parseRedirectUri(uri: Uri): OAuthRedirectPayload? {
        val path = uri.path.orEmpty()
        val host = uri.host.orEmpty()
        if (!path.contains("oauth2redirect", ignoreCase = true) &&
            !host.equals("oauth2redirect", ignoreCase = true)
        ) {
            return null
        }

        val combined = "$host/$path".lowercase()
        val provider = if (combined.contains("google")) CloudProvider.GOOGLE_DRIVE else null

        return OAuthRedirectPayload(
            provider = provider,
            code = uri.getQueryParameter("code"),
            state = uri.getQueryParameter("state"),
            error = uri.getQueryParameter("error"),
            errorDescription = uri.getQueryParameter("error_description")
        )
    }

    fun formEncode(params: Map<String, String>): String {
        return params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
    }
}
