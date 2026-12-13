package com.example.data.model

import android.graphics.Bitmap

enum class TrackSource {
    SPOTIFY,
    LOCAL
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class ChassisFinish(val label: String, val subtitle: String) {
    SILVER("Brushed Silver", "Classic anodized aluminum"),
    GRAPHITE("Space Graphite", "Matte titanium dark"),
    CLASSIC_WHITE("Classic White", "5th-gen glossy pearl"),
    U2_NOIR("Noir Crimson", "Jet black + red click wheel"),
    RETRO_MONO("Retro Mono 2001", "Nostalgic green LCD classic"),
    PRODUCT_RED("Studio Crimson", "Anodized ruby + frost wheel"),
    COBALT_NANO("Cobalt Nano", "Electric blue + pearl wheel"),
    SUNSET_AMBER("Sunset Amber", "Warm copper + slate wheel"),
    MIDNIGHT_GREEN("Studio Emerald", "Deep forest + green accent"),
    CYBER_MIDNIGHT("Cyber Violet", "Obsidian + neon violet LCD")
}

enum class DisplayMode(val label: String) {
    CLASSIC_WHEEL("Classic Click Wheel"),
    FULL_LCD("Full 3.2\" LCD")
}

data class LauncherAppItem(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isSpotify: Boolean = false
)

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String? = null,
    val localArtwork: Bitmap? = null,
    val spotifyUri: String? = null,
    val localUri: String? = null,
    val source: TrackSource
)

data class PlaylistItem(
    val id: String,
    val name: String,
    val ownerName: String,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val uri: String
)

data class AlbumItem(
    val id: String,
    val name: String,
    val artist: String,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val uri: String
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

sealed interface LyricsState {
    data object Idle : LyricsState
    data object Loading : LyricsState
    data class Synced(val lines: List<LyricLine>, val trackKey: String) : LyricsState
    data class Plain(val lines: List<String>, val trackKey: String) : LyricsState
    data class NotFound(val reason: String, val trackKey: String) : LyricsState
}

data class PlaybackState(
    val currentTrack: TrackItem? = null,
    val isPlaying: Boolean = false,
    val progressMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val volumePercent: Int = 75,
    val activeDeviceName: String? = null,
    val source: TrackSource? = null
)

data class SpotifyUserProfile(
    val id: String,
    val displayName: String,
    val product: String?
)
