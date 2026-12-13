package com.example.ui

import android.content.Intent
import android.net.Uri
import com.example.data.local.ActiveDownloadState
import com.example.data.local.DownloadedAudioEntry
import com.example.data.model.AlbumItem
import com.example.data.model.LauncherAppItem
import com.example.data.model.LyricsState
import com.example.data.model.PlaybackState
import com.example.data.model.PlaylistItem
import com.example.data.model.SpotifyUserProfile
import com.example.data.model.TrackItem
import com.example.data.storage.AppSettings

sealed interface LcdScreen {
    val headerTitle: String

    data object MainMenu : LcdScreen {
        override val headerTitle = "ClickPod"
    }
    data object SpotifyHub : LcdScreen {
        override val headerTitle = "Spotify"
    }
    data object SpotifyLiked : LcdScreen {
        override val headerTitle = "Liked Songs"
    }
    data object SpotifyPlaylists : LcdScreen {
        override val headerTitle = "Playlists"
    }
    data class SpotifyPlaylistTracks(val playlist: PlaylistItem) : LcdScreen {
        override val headerTitle = playlist.name
    }
    data object SpotifyAlbums : LcdScreen {
        override val headerTitle = "Saved Albums"
    }
    data class SpotifyAlbumTracks(val album: AlbumItem) : LcdScreen {
        override val headerTitle = album.name
    }
    data object SpotifyRecent : LcdScreen {
        override val headerTitle = "Recently Played"
    }
    data object LocalLibrary : LcdScreen {
        override val headerTitle = "My Library"
    }
    data object Downloads : LcdScreen {
        override val headerTitle = "Downloads"
    }
    data object DownloadUrl : LcdScreen {
        override val headerTitle = "Download URL"
    }
    data object AppsLauncher : LcdScreen {
        override val headerTitle = "Apps"
    }
    data object ThemePicker : LcdScreen {
        override val headerTitle = "Themes"
    }
    data object Search : LcdScreen {
        override val headerTitle = "Search"
    }
    data object NowPlaying : LcdScreen {
        override val headerTitle = "Now Playing"
    }
    data object LyricsView : LcdScreen {
        override val headerTitle = "Lyrics"
    }
    data object Settings : LcdScreen {
        override val headerTitle = "Settings"
    }
}

sealed interface UiEvent {
    data class OpenExternalUri(val uri: Uri) : UiEvent
    data class LaunchActivityIntent(val intent: Intent, val fallbackMessage: String) : UiEvent
    data object LaunchLocalAudioPicker : UiEvent
    data object LaunchDownloadsFolderPicker : UiEvent
}

data class ClickPodUiState(
    val backStack: List<LcdScreen> = listOf(LcdScreen.MainMenu),
    val selectedIndex: Int = 0,
    val settings: AppSettings = AppSettings(),
    val isSpotifyConfigured: Boolean = false,
    val isSpotifyConnected: Boolean = false,
    val isSpotifyAppInstalled: Boolean = false,
    val isDefaultHomeLauncher: Boolean = false,
    val spotifyProfile: SpotifyUserProfile? = null,
    val spotifyOfflineTrackCount: Int = 0,
    val isLoading: Boolean = false,
    val statusBanner: String? = null,
    val likedTracks: List<TrackItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val activePlaylistTracks: List<TrackItem> = emptyList(),
    val savedAlbums: List<AlbumItem> = emptyList(),
    val activeAlbumTracks: List<TrackItem> = emptyList(),
    val recentTracks: List<TrackItem> = emptyList(),
    val localTracks: List<TrackItem> = emptyList(),
    val downloadedEntries: List<DownloadedAudioEntry> = emptyList(),
    val installedApps: List<LauncherAppItem> = emptyList(),
    val activeDownload: ActiveDownloadState = ActiveDownloadState(),
    val downloadUrlInput: String = "",
    val offlineLyricsCount: Int = 0,
    val downloadsStorageLabel: String = "0 B",
    val searchQuery: String = "",
    val searchResults: List<TrackItem> = emptyList(),
    val playback: PlaybackState = PlaybackState(),
    val lyricsState: LyricsState = LyricsState.Idle,
    val nowPlayingScrubMode: Boolean = false,
    val showVolumeOverlay: Boolean = false,
    val lyricsManualScrollIndex: Int? = null
) {
    val currentScreen: LcdScreen
        get() = backStack.lastOrNull() ?: LcdScreen.MainMenu

    val canNavigateBack: Boolean
        get() = backStack.size > 1
}
