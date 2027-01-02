package com.frmewtwo.bloom.discord

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkceSession(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
)

/**
 * Pure Kotlin OAuth2 PKCE (RFC 7636, S256 only) helper for Discord.
 * Survives HyperOS process death when `codeVerifier` and `state` are persisted
 * in DataStore before launching Custom Tabs.
 */
object DiscordOAuthPkce {
    const val TOKEN_ENDPOINT = "https://discord.com/api/oauth2/token"
    const val AUTHORIZE_ENDPOINT = "https://discord.com/oauth2/authorize"
    const val DEFAULT_SCOPES = "openid sdk.social_layer_presence"

    private val secureRandom = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    fun generateSession(): PkceSession {
        val verifierBytes = ByteArray(32)
        secureRandom.nextBytes(verifierBytes)
        val verifier = base64UrlEncode(verifierBytes)
        val stateBytes = ByteArray(16)
        secureRandom.nextBytes(stateBytes)
        val state = base64UrlEncode(stateBytes)
        return PkceSession(
            codeVerifier = verifier,
            codeChallenge = codeChallengeS256(verifier),
            state = state,
        )
    }

    fun codeChallengeS256(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return base64UrlEncode(digest)
    }

    fun redirectUriForAppId(appId: Long): String = "discord-$appId:/authorize/callback"

    fun buildAuthorizeUrl(
        appId: Long,
        redirectUri: String = redirectUriForAppId(appId),
        session: PkceSession,
        scopes: String = DEFAULT_SCOPES,
    ): String {
        fun enc(v: String) = URLEncoder.encode(v, Charsets.UTF_8.name())
        return buildString {
            append(AUTHORIZE_ENDPOINT)
            append("?response_type=code")
            append("&client_id=").append(appId)
            append("&redirect_uri=").append(enc(redirectUri))
            append("&scope=").append(enc(scopes))
            append("&state=").append(enc(session.state))
            append("&code_challenge=").append(enc(session.codeChallenge))
            append("&code_challenge_method=S256")
        }
    }

    fun buildTokenExchangeForm(
        appId: Long,
        code: String,
        codeVerifier: String,
        redirectUri: String = redirectUriForAppId(appId),
    ): FormBody = FormBody.Builder()
        .add("client_id", appId.toString())
        .add("grant_type", "authorization_code")
        .add("code", code)
        .add("redirect_uri", redirectUri)
        .add("code_verifier", codeVerifier)
        .build()

    fun parseTokenResponse(body: String, nowEpochSec: Long = System.currentTimeMillis() / 1000L): OAuthTokenBundle? {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val access = obj["access_token"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
            val refresh = obj["refresh_token"]?.jsonPrimitive?.content.orEmpty()
            val expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 0
            val expiresAt = if (expiresIn > 0) nowEpochSec + expiresIn else 0L
            OAuthTokenBundle(
                accessToken = access,
                refreshToken = refresh,
                expiresAtEpochSec = expiresAt,
            )
        }.getOrNull()
    }

    suspend fun exchangeCodeForToken(
        httpClient: OkHttpClient,
        appId: Long,
        code: String,
        codeVerifier: String,
        redirectUri: String = redirectUriForAppId(appId),
    ): Result<OAuthTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val form = buildTokenExchangeForm(appId, code, codeVerifier, redirectUri)
            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .post(form)
                .build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${raw.take(200)}")
                }
                parseTokenResponse(raw) ?: error("Invalid token JSON response")
            }
        }
    }

    suspend fun refreshToken(client: OkHttpClient, appId: Long, token: String): Result<OAuthTokenBundle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = FormBody.Builder()
                    .add("client_id", appId.toString())
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", token)
                    .build()
                val request = Request.Builder().url(TOKEN_ENDPOINT).post(form).build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val reason = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
                        if (reason == "invalid_grant") error("OAuth refresh grant invalid")
                        error("HTTP ${response.code}")
                    }
                    val bundle = parseTokenResponse(body) ?: error("Invalid refresh response")
                    bundle.copy(refreshToken = bundle.refreshToken.ifBlank { token })
                }
            }
        }

    private fun base64UrlEncode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
