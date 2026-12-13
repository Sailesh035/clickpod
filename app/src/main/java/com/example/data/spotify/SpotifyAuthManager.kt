package com.example.data.spotify

import android.net.Uri
import android.util.Base64
import com.example.BuildConfig
import com.example.data.storage.ClickPodPreferences
import com.example.data.storage.PendingOAuthSession
import com.example.data.storage.SpotifyTokenBundle
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class SpotifyTokenResponse(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "token_type") val tokenType: String? = null,
    @Json(name = "expires_in") val expiresIn: Long = 3600L,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "scope") val scope: String? = null
)

class SpotifyAuthManager(
    private val preferences: ClickPodPreferences
) {
    companion object {
        const val REDIRECT_URI = "clickpod://callback"
        private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
        private const val PLACEHOLDER_CLIENT_ID = "MY_SPOTIFY_CLIENT_ID"

        private val SCOPES = listOf(
            "user-read-private",
            "user-library-read",
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "user-read-recently-played"
        ).joinToString(" ")
    }

    private val secureRandom = SecureRandom()
    private val tokenRefreshMutex = Mutex()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val tokenAdapter = moshi.adapter(SpotifyTokenResponse::class.java)

    val clientId: String
        get() = BuildConfig.SPOTIFY_CLIENT_ID.trim()

    fun isClientConfigured(): Boolean {
        val id = clientId
        return id.isNotBlank() && id != PLACEHOLDER_CLIENT_ID
    }

    suspend fun createAuthorizationUri(): Uri {
        val verifier = generateRandomUrlSafeString(64)
        val state = generateRandomUrlSafeString(32)
        val challenge = sha256Base64Url(verifier)

        preferences.savePendingOAuth(
            PendingOAuthSession(codeVerifier = verifier, state = state)
        )

        return Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .build()
    }

    suspend fun handleAuthorizationRedirect(callbackUri: Uri): Result<SpotifyTokenBundle> {
        if (callbackUri.scheme != "clickpod" || callbackUri.host != "callback") {
            return Result.failure(IllegalArgumentException("Invalid OAuth callback URI."))
        }

        val error = callbackUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            preferences.consumePendingOAuth()
            return Result.failure(IllegalStateException("Spotify sign-in cancelled ($error)."))
        }

        val code = callbackUri.getQueryParameter("code")
        val returnedState = callbackUri.getQueryParameter("state")
        val pending = preferences.consumePendingOAuth()

        if (pending == null || returnedState.isNullOrBlank() || !constantTimeEquals(pending.state, returnedState)) {
            return Result.failure(SecurityException("OAuth state verification failed. Please try again."))
        }

        if (code.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Missing authorization code from Spotify."))
        }

        return exchangeCodeForToken(code = code, codeVerifier = pending.codeVerifier)
    }

    suspend fun getValidAccessToken(): String? {
        return tokenRefreshMutex.withLock {
            val current = preferences.getTokenBundle() ?: return@withLock null
            val now = System.currentTimeMillis()
            if (current.accessToken.isNotBlank() && now < current.expiresAtMs - 60_000L) {
                return@withLock current.accessToken
            }
            if (current.refreshToken.isBlank() || !isClientConfigured()) {
                return@withLock null
            }
            refreshAccessToken(current.refreshToken).getOrNull()?.accessToken
        }
    }

    private suspend fun exchangeCodeForToken(
        code: String,
        codeVerifier: String
    ): Result<SpotifyTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", codeVerifier)
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Spotify token exchange failed (HTTP ${response.code}).")
                }
                val parsed = tokenAdapter.fromJson(rawBody)
                    ?: throw IllegalStateException("Empty Spotify token response.")

                val bundle = SpotifyTokenBundle(
                    accessToken = parsed.accessToken,
                    refreshToken = parsed.refreshToken.orEmpty(),
                    expiresAtMs = System.currentTimeMillis() + (parsed.expiresIn * 1000L)
                )
                preferences.saveTokenBundle(bundle)
                bundle
            }
        }
    }

    private suspend fun refreshAccessToken(refreshToken: String): Result<SpotifyTokenBundle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", refreshToken)
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(body)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code == 400 || response.code == 401) {
                            preferences.clearTokens()
                        }
                        throw IllegalStateException("Token refresh failed (HTTP ${response.code}).")
                    }
                    val parsed = tokenAdapter.fromJson(rawBody)
                        ?: throw IllegalStateException("Empty refresh response.")

                    val bundle = SpotifyTokenBundle(
                        accessToken = parsed.accessToken,
                        refreshToken = parsed.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken,
                        expiresAtMs = System.currentTimeMillis() + (parsed.expiresIn * 1000L)
                    )
                    preferences.saveTokenBundle(bundle)
                    bundle
                }
            }
        }

    private fun generateRandomUrlSafeString(byteLength: Int): String {
        val bytes = ByteArray(byteLength)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}
