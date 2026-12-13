package com.example.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ChassisFinish
import com.example.data.model.DisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.clickPodDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clickpod_preferences"
)

data class SpotifyTokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long
)

data class PendingOAuthSession(
    val codeVerifier: String,
    val state: String
)

data class AppSettings(
    val chassisFinish: ChassisFinish = ChassisFinish.SILVER,
    val displayMode: DisplayMode = DisplayMode.CLASSIC_WHEEL,
    val hapticsEnabled: Boolean = true,
    val clickSoundEnabled: Boolean = true
)

class ClickPodPreferences(private val context: Context) {

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("spotify_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("spotify_refresh_token")
        val EXPIRES_AT_MS = longPreferencesKey("spotify_expires_at_ms")
        val PKCE_VERIFIER = stringPreferencesKey("spotify_pkce_verifier")
        val OAUTH_STATE = stringPreferencesKey("spotify_oauth_state")
        val LOCAL_AUDIO_URIS = stringSetPreferencesKey("local_audio_uris")
        val CHASSIS_FINISH = stringPreferencesKey("chassis_finish")
        val DISPLAY_MODE = stringPreferencesKey("display_mode")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val CLICK_SOUND_ENABLED = booleanPreferencesKey("click_sound_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.clickPodDataStore.data.map { prefs ->
        AppSettings(
            chassisFinish = prefs[Keys.CHASSIS_FINISH]
                ?.let { runCatching { ChassisFinish.valueOf(it) }.getOrNull() }
                ?: ChassisFinish.SILVER,
            displayMode = prefs[Keys.DISPLAY_MODE]
                ?.let { runCatching { DisplayMode.valueOf(it) }.getOrNull() }
                ?: DisplayMode.CLASSIC_WHEEL,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            clickSoundEnabled = prefs[Keys.CLICK_SOUND_ENABLED] ?: true
        )
    }

    val tokenFlow: Flow<SpotifyTokenBundle?> = context.clickPodDataStore.data.map { prefs ->
        val access = prefs[Keys.ACCESS_TOKEN]
        val refresh = prefs[Keys.REFRESH_TOKEN]
        val expiresAt = prefs[Keys.EXPIRES_AT_MS] ?: 0L
        if (!access.isNullOrBlank()) {
            SpotifyTokenBundle(access, refresh.orEmpty(), expiresAt)
        } else {
            null
        }
    }

    val localAudioUrisFlow: Flow<Set<String>> = context.clickPodDataStore.data.map { prefs ->
        prefs[Keys.LOCAL_AUDIO_URIS] ?: emptySet()
    }

    suspend fun getTokenBundle(): SpotifyTokenBundle? = tokenFlow.first()

    suspend fun saveTokenBundle(bundle: SpotifyTokenBundle) {
        context.clickPodDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = bundle.accessToken
            if (bundle.refreshToken.isNotBlank()) {
                prefs[Keys.REFRESH_TOKEN] = bundle.refreshToken
            }
            prefs[Keys.EXPIRES_AT_MS] = bundle.expiresAtMs
        }
    }

    suspend fun clearTokens() {
        context.clickPodDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT_MS)
            prefs.remove(Keys.PKCE_VERIFIER)
            prefs.remove(Keys.OAUTH_STATE)
        }
    }

    suspend fun savePendingOAuth(session: PendingOAuthSession) {
        context.clickPodDataStore.edit { prefs ->
            prefs[Keys.PKCE_VERIFIER] = session.codeVerifier
            prefs[Keys.OAUTH_STATE] = session.state
        }
    }

    suspend fun consumePendingOAuth(): PendingOAuthSession? {
        val current = context.clickPodDataStore.data.first()
        val verifier = current[Keys.PKCE_VERIFIER]
        val state = current[Keys.OAUTH_STATE]
        context.clickPodDataStore.edit { prefs ->
            prefs.remove(Keys.PKCE_VERIFIER)
            prefs.remove(Keys.OAUTH_STATE)
        }
        return if (!verifier.isNullOrBlank() && !state.isNullOrBlank()) {
            PendingOAuthSession(verifier, state)
        } else {
            null
        }
    }

    suspend fun addLocalAudioUris(newUris: Collection<String>) {
        context.clickPodDataStore.edit { prefs ->
            val existing = prefs[Keys.LOCAL_AUDIO_URIS] ?: emptySet()
            prefs[Keys.LOCAL_AUDIO_URIS] = existing + newUris
        }
    }

    suspend fun clearLocalAudioUris() {
        context.clickPodDataStore.edit { prefs ->
            prefs.remove(Keys.LOCAL_AUDIO_URIS)
        }
    }

    suspend fun setChassisFinish(finish: ChassisFinish) {
        context.clickPodDataStore.edit { it[Keys.CHASSIS_FINISH] = finish.name }
    }

    suspend fun setDisplayMode(mode: DisplayMode) {
        context.clickPodDataStore.edit { it[Keys.DISPLAY_MODE] = mode.name }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.clickPodDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setClickSoundEnabled(enabled: Boolean) {
        context.clickPodDataStore.edit { it[Keys.CLICK_SOUND_ENABLED] = enabled }
    }
}
