package com.example.data.spotify

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Controls the installed Spotify app offline using standard Android AudioManager
 * hardware media key events (Play/Pause, Next, Previous, Music Volume) and
 * validated spotify: URI handoffs so users can play Spotify's downloaded offline library
 * directly from ClickPod without internet connectivity.
 */
class OfflineMediaController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun isSpotifyInstalled(): Boolean {
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE) != null
        }.getOrDefault(false)
    }

    fun buildSafeSpotifyLaunchIntent(spotifyUri: String): Intent? {
        val trimmed = spotifyUri.trim()
        if (!trimmed.startsWith("spotify:")) return null
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        if (parsed.scheme != "spotify") return null
        return Intent(Intent.ACTION_VIEW, parsed).apply {
            setPackage(SPOTIFY_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildOpenSpotifyAppIntent(): Intent? {
        return context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun dispatchPlayPause() {
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    fun dispatchNext() {
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun dispatchPrevious() {
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun adjustMusicVolume(stepDelta: Int): Int {
        val am = audioManager ?: return 75
        val direction = if (stepDelta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        }
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((current * 100) / max).coerceIn(0, 100)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = audioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 15L, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    companion object {
        const val SPOTIFY_PACKAGE = "com.spotify.music"
    }
}
