package com.example.ui.components

import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.TrackItem
import com.example.ui.ClickPodUiState
import com.example.ui.LcdScreen
import com.example.ui.theme.ClickPodColors
import com.example.ui.theme.LocalLcdPalette
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class MenuRowModel(
    val title: String,
    val subtitle: String? = null,
    val trailingBadge: String? = null,
    val icon: ImageVector? = null,
    val accentTint: Color? = null,
    val showChevron: Boolean = true
)

@Composable
fun ClassicLcdViewport(
    state: ClickPodUiState,
    activeLyricIndex: Int,
    compactMode: Boolean,
    onItemTap: (Int) -> Unit,
    onConnectSpotify: () -> Unit,
    onOpenSpotifyApp: () -> Unit,
    onImportLocalAudio: () -> Unit,
    onDownloadUrlChange: (String) -> Unit,
    onStartUrlDownload: () -> Unit,
    onDeleteDownloadedTrack: (TrackItem) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyrics: () -> Unit,
    onRefreshLyrics: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    val bezelPadding = if (compactMode) 5.dp else 8.dp
    val outerCorner = RoundedCornerShape(14.dp)
    val innerCorner = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .clip(outerCorner)
            .background(lcd.bezel)
            .border(1.5.dp, lcd.divider, outerCorner)
            .padding(bezelPadding)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerCorner)
                .background(lcd.surface)
                .border(1.dp, lcd.divider, innerCorner)
        ) {
            LcdStatusBar(
                title = state.currentScreen.headerTitle,
                isPlaying = state.playback.isPlaying,
                isSpotifyConnected = state.isSpotifyConnected,
                isLoading = state.isLoading
            )

            AnimatedVisibility(visible = !state.statusBanner.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(lcd.highlightBottom.copy(alpha = 0.28f))
                        .clickable(onClick = onDismissBanner)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = state.statusBanner.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (state.currentScreen) {
                    LcdScreen.MainMenu -> MainMenuLcdList(
                        state = state,
                        compactMode = compactMode,
                        onItemTap = onItemTap
                    )
                    LcdScreen.SpotifyHub -> SpotifyHubLcdContent(
                        state = state,
                        onItemTap = onItemTap,
                        onConnectSpotify = onConnectSpotify,
                        onOpenSpotifyApp = onOpenSpotifyApp
                    )
                    LcdScreen.SpotifyLiked -> TrackLcdList(
                        tracks = state.likedTracks,
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading Liked Songs…" else "No Liked Songs synced yet.",
                        onItemTap = onItemTap
                    )
                    LcdScreen.SpotifyPlaylists -> MenuLcdList(
                        rows = state.playlists.map {
                            MenuRowModel(
                                title = it.name,
                                subtitle = "${it.ownerName} • ${it.trackCount} tracks",
                                icon = Icons.Filled.QueueMusic
                            )
                        },
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading Playlists…" else "No Spotify playlists synced yet.",
                        onItemTap = onItemTap
                    )
                    is LcdScreen.SpotifyPlaylistTracks -> TrackLcdList(
                        tracks = state.activePlaylistTracks,
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading tracks…" else "Playlist is empty or not cached offline yet.",
                        onItemTap = onItemTap
                    )
                    LcdScreen.SpotifyAlbums -> MenuLcdList(
                        rows = state.savedAlbums.map {
                            MenuRowModel(
                                title = it.name,
                                subtitle = "${it.artist} • ${it.trackCount} tracks",
                                icon = Icons.Filled.Album
                            )
                        },
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading Saved Albums…" else "No saved albums synced yet.",
                        onItemTap = onItemTap
                    )
                    is LcdScreen.SpotifyAlbumTracks -> TrackLcdList(
                        tracks = state.activeAlbumTracks,
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading album tracks…" else "No tracks cached for this album.",
                        onItemTap = onItemTap
                    )
                    LcdScreen.SpotifyRecent -> TrackLcdList(
                        tracks = state.recentTracks,
                        selectedIndex = state.selectedIndex,
                        emptyText = if (state.isLoading) "Loading Recently Played…" else "No recently played Spotify tracks.",
                        onItemTap = onItemTap
                    )
                    LcdScreen.LocalLibrary -> LocalLibraryLcdContent(
                        state = state,
                        onItemTap = onItemTap,
                        onImportLocalAudio = onImportLocalAudio
                    )
                    LcdScreen.Downloads -> DownloadsLcdContent(
                        state = state,
                        onItemTap = onItemTap,
                        onDeleteTrack = onDeleteDownloadedTrack
                    )
                    LcdScreen.DownloadUrl -> DownloadUrlLcdContent(
                        state = state,
                        onUrlChange = onDownloadUrlChange,
                        onStartDownload = onStartUrlDownload
                    )
                    LcdScreen.AppsLauncher -> AppsLauncherLcdContent(
                        state = state,
                        onItemTap = onItemTap
                    )
                    LcdScreen.ThemePicker -> ThemePickerLcdContent(
                        state = state,
                        onItemTap = onItemTap
                    )
                    LcdScreen.Search -> SearchLcdContent(
                        state = state,
                        onQueryChange = onSearchQueryChange,
                        onSearchSubmit = onSearchSubmit,
                        onItemTap = onItemTap
                    )
                    LcdScreen.NowPlaying -> NowPlayingLcdContent(
                        playback = state.playback,
                        scrubMode = state.nowPlayingScrubMode,
                        showVolumeOverlay = state.showVolumeOverlay,
                        compactMode = compactMode,
                        onSeekTo = onSeekTo,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onOpenLyrics = onOpenLyrics
                    )
                    LcdScreen.LyricsView -> LyricsLcdContent(
                        playback = state.playback,
                        lyricsState = state.lyricsState,
                        activeLineIndex = activeLyricIndex,
                        manualScrollIndex = state.lyricsManualScrollIndex,
                        onSeekToTime = onSeekTo,
                        onRefreshLyrics = onRefreshLyrics
                    )
                    LcdScreen.Settings -> SettingsLcdContent(
                        state = state,
                        onItemTap = onItemTap
                    )
                }
            }
        }
    }
}

@Composable
private fun LcdStatusBar(
    title: String,
    isPlaying: Boolean,
    isSpotifyConnected: Boolean,
    isLoading: Boolean
) {
    val lcd = LocalLcdPalette.current
    val context = LocalContext.current
    var clockText by remember { mutableStateOf("") }
    var batteryPct by remember { mutableStateOf(100) }

    LaunchedEffect(Unit) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = formatter.format(Date())
            batteryPct = runCatching {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 } ?: 100
            }.getOrDefault(100)
            delay(15_000L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .background(Brush.verticalGradient(listOf(lcd.headerTop, lcd.headerBottom)))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = null,
                tint = if (isPlaying) ClickPodColors.SpotifyEmerald else lcd.textMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                color = lcd.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = lcd.highlightTop
                )
            }
            if (clockText.isNotEmpty()) {
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                    color = lcd.textSecondary
                )
            }
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isSpotifyConnected) ClickPodColors.SpotifyEmerald else lcd.textMuted)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 17.dp, height = 9.dp)
                        .border(1.dp, lcd.textSecondary, RoundedCornerShape(2.dp))
                        .padding(1.5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((batteryPct / 100f).coerceIn(0.15f, 1f))
                            .background(
                                if (batteryPct > 20) ClickPodColors.SpotifyEmerald else ClickPodColors.WarningAmber,
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 2.dp, height = 4.dp)
                        .background(lcd.textSecondary)
                )
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(lcd.divider)
    )
}

@Composable
private fun MainMenuLcdList(
    state: ClickPodUiState,
    compactMode: Boolean,
    onItemTap: (Int) -> Unit
) {
    val lcd = LocalLcdPalette.current
    val totalOffline = state.downloadedEntries.size + state.spotifyOfflineTrackCount
    val rows = listOf(
        MenuRowModel(
            title = stringResource(R.string.menu_spotify),
            trailingBadge = if (state.isSpotifyConnected) "LIVE" else if (state.spotifyOfflineTrackCount > 0) "CACHED" else "CONNECT",
            icon = Icons.Filled.GraphicEq,
            accentTint = ClickPodColors.SpotifyEmerald
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_downloads),
            trailingBadge = if (totalOffline > 0) "$totalOffline" else "OFFLINE",
            icon = Icons.Filled.CloudDownload,
            accentTint = lcd.lyricGlow
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_local_library),
            trailingBadge = if (state.localTracks.isNotEmpty()) "${state.localTracks.size}" else "ADD",
            icon = Icons.Filled.LibraryMusic,
            accentTint = lcd.highlightTop
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_lyrics),
            trailingBadge = if (state.offlineLyricsCount > 0) "${state.offlineLyricsCount} LRC" else if (state.playback.currentTrack != null) "SYNC" else null,
            icon = Icons.Filled.Lyrics,
            accentTint = lcd.lyricGlow
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_apps),
            trailingBadge = if (state.installedApps.isNotEmpty()) "${state.installedApps.size}" else null,
            icon = Icons.Filled.Apps
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_search),
            icon = Icons.Filled.Search
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_now_playing),
            trailingBadge = if (state.playback.isPlaying) "PLAY" else null,
            icon = Icons.Filled.PlayArrow
        ),
        MenuRowModel(
            title = stringResource(R.string.menu_settings),
            icon = Icons.Filled.Settings
        )
    )

    if (!compactMode) {
        Row(modifier = Modifier.fillMaxSize()) {
            MenuLcdList(
                rows = rows,
                selectedIndex = state.selectedIndex,
                emptyText = "",
                onItemTap = onItemTap,
                modifier = Modifier.weight(0.62f)
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(lcd.divider)
            )
            Column(
                modifier = Modifier
                    .weight(0.38f)
                    .fillMaxHeight()
                    .background(lcd.surfaceElevated.copy(alpha = 0.7f))
                    .padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TrackArtworkThumb(track = state.playback.currentTrack, sizeDp = 76)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.playback.currentTrack?.title ?: "ClickPod OS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = lcd.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = state.playback.currentTrack?.artist
                        ?: if (state.isDefaultHomeLauncher) "Home Launcher"
                        else state.settings.chassisFinish.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = lcd.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        MenuLcdList(
            rows = rows,
            selectedIndex = state.selectedIndex,
            emptyText = "",
            onItemTap = onItemTap,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun SpotifyHubLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit,
    onConnectSpotify: () -> Unit,
    onOpenSpotifyApp: () -> Unit
) {
    val lcd = LocalLcdPalette.current
    if (!state.isSpotifyConnected && state.spotifyOfflineTrackCount == 0) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = ClickPodColors.SpotifyEmerald,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = stringResource(R.string.spotify_connect_title),
                style = MaterialTheme.typography.titleSmall,
                color = lcd.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (state.isSpotifyConfigured) {
                    "Sign in to sync Playlists & Liked Songs offline and control Spotify's downloaded playback."
                } else {
                    stringResource(R.string.spotify_missing_client_id)
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = lcd.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onConnectSpotify,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClickPodColors.SpotifyEmerald,
                        contentColor = ClickPodColors.LcdBezel
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("spotify_connect_button")
                ) {
                    Text(
                        text = "Sign In",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                if (state.isSpotifyAppInstalled) {
                    Button(
                        onClick = onOpenSpotifyApp,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = lcd.surfaceElevated,
                            contentColor = lcd.textPrimary
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("spotify_open_app_button")
                    ) {
                        Text(
                            text = "Open App",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
        return
    }

    val rows = listOf(
        MenuRowModel(
            title = stringResource(R.string.spotify_liked_songs),
            trailingBadge = if (state.likedTracks.isNotEmpty()) "${state.likedTracks.size}" else null,
            icon = Icons.Filled.Favorite,
            accentTint = ClickPodColors.SpotifyEmerald
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_playlists),
            trailingBadge = if (state.playlists.isNotEmpty()) "${state.playlists.size}" else null,
            icon = Icons.Filled.QueueMusic
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_albums),
            trailingBadge = if (state.savedAlbums.isNotEmpty()) "${state.savedAlbums.size}" else null,
            icon = Icons.Filled.Album
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_recent),
            icon = Icons.Filled.History
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_sync_offline),
            subtitle = "Cache playlists & lyrics for Spotify Downloads",
            trailingBadge = if (state.spotifyOfflineTrackCount > 0) "${state.spotifyOfflineTrackCount}" else "SYNC",
            icon = Icons.Filled.CloudSync,
            accentTint = lcd.lyricGlow,
            showChevron = false
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_open_app),
            subtitle = "Launch Spotify for offline downloaded playback",
            icon = Icons.Filled.OpenInNew,
            showChevron = false
        ),
        MenuRowModel(
            title = stringResource(R.string.spotify_disconnect),
            icon = Icons.Filled.DeleteOutline,
            accentTint = ClickPodColors.ErrorRose,
            showChevron = false
        )
    )
    MenuLcdList(rows = rows, selectedIndex = state.selectedIndex, emptyText = "", onItemTap = onItemTap)
}

@Composable
private fun LocalLibraryLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit,
    onImportLocalAudio: () -> Unit
) {
    val lcd = LocalLcdPalette.current
    if (state.localTracks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.UploadFile,
                contentDescription = null,
                tint = lcd.highlightTop,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Device Audio Library",
                style = MaterialTheme.typography.titleSmall,
                color = lcd.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.local_empty_hint),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                color = lcd.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onImportLocalAudio,
                colors = ButtonDefaults.buttonColors(
                    containerColor = lcd.highlightTop,
                    contentColor = lcd.onHighlight
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .height(36.dp)
                    .testTag("local_import_button")
            ) {
                Text(
                    text = stringResource(R.string.local_import_cta),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        return
    }

    val rows = buildList {
        add(
            MenuRowModel(
                title = stringResource(R.string.local_import_cta),
                subtitle = "Add MP3, FLAC, M4A, or WAV",
                icon = Icons.Filled.UploadFile,
                accentTint = lcd.highlightTop,
                showChevron = false
            )
        )
        state.localTracks.forEach { track ->
            add(
                MenuRowModel(
                    title = track.title,
                    subtitle = track.artist,
                    trailingBadge = formatDuration(track.durationMs),
                    icon = Icons.Filled.AudioFile
                )
            )
        }
        add(
            MenuRowModel(
                title = stringResource(R.string.local_clear_cta),
                icon = Icons.Filled.DeleteOutline,
                accentTint = ClickPodColors.ErrorRose,
                showChevron = false
            )
        )
    }
    MenuLcdList(rows = rows, selectedIndex = state.selectedIndex, emptyText = "", onItemTap = onItemTap)
}

@Composable
private fun SearchLcdContent(
    state: ClickPodUiState,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onItemTap: (Int) -> Unit
) {
    val lcd = LocalLcdPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(lcd.surfaceElevated)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = stringResource(R.string.cd_search_icon),
                tint = lcd.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (state.searchQuery.isEmpty()) {
                    Text(
                        text = "Search Spotify or offline library…",
                        style = MaterialTheme.typography.bodySmall,
                        color = lcd.textMuted
                    )
                }
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = lcd.textPrimary),
                    cursorBrush = SolidColor(ClickPodColors.SpotifyEmerald),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spotify_search_input")
                )
            }
            Text(
                text = "GO",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = ClickPodColors.SpotifyEmerald,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onSearchSubmit)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .testTag("spotify_search_go_button")
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(lcd.divider)
        )
        TrackLcdList(
            tracks = state.searchResults,
            selectedIndex = state.selectedIndex,
            emptyText = "Type a song or artist and tap GO (works online & offline).",
            onItemTap = onItemTap,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SettingsLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit
) {
    val lcd = LocalLcdPalette.current
    val s = state.settings
    val rows = listOf(
        MenuRowModel(
            title = stringResource(R.string.menu_themes),
            trailingBadge = s.chassisFinish.label,
            icon = Icons.Filled.Palette,
            accentTint = lcd.highlightTop,
            showChevron = true
        ),
        MenuRowModel(
            title = "3.2\" Layout Mode",
            trailingBadge = s.displayMode.label,
            showChevron = false
        ),
        MenuRowModel(
            title = stringResource(R.string.settings_set_home_launcher),
            trailingBadge = if (state.isDefaultHomeLauncher) "ACTIVE" else "SET",
            icon = Icons.Filled.Home,
            accentTint = lcd.lyricGlow,
            showChevron = false
        ),
        MenuRowModel(
            title = "Wheel Haptics",
            trailingBadge = if (s.hapticsEnabled) "ON" else "OFF",
            showChevron = false
        ),
        MenuRowModel(
            title = "Wheel Click Sound",
            trailingBadge = if (s.clickSoundEnabled) "ON" else "OFF",
            showChevron = false
        ),
        MenuRowModel(
            title = "Spotify Account",
            trailingBadge = if (state.isSpotifyConnected) "CONNECTED" else "SIGN IN",
            accentTint = ClickPodColors.SpotifyEmerald,
            showChevron = false
        )
    )
    MenuLcdList(rows = rows, selectedIndex = state.selectedIndex, emptyText = "", onItemTap = onItemTap)
}

@Composable
private fun TrackLcdList(
    tracks: List<TrackItem>,
    selectedIndex: Int,
    emptyText: String,
    onItemTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = tracks.map {
        MenuRowModel(
            title = it.title,
            subtitle = it.artist,
            trailingBadge = formatDuration(it.durationMs),
            showChevron = true
        )
    }
    MenuLcdList(
        rows = rows,
        selectedIndex = selectedIndex,
        emptyText = emptyText,
        onItemTap = onItemTap,
        modifier = modifier
    )
}

@Composable
internal fun MenuLcdList(
    rows: List<MenuRowModel>,
    selectedIndex: Int,
    emptyText: String,
    onItemTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    if (rows.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = lcd.textSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, rows.size) {
        if (rows.isNotEmpty()) {
            val safe = selectedIndex.coerceIn(0, rows.lastIndex)
            listState.animateScrollToItem((safe - 1).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("lcd_menu_list")
    ) {
        itemsIndexed(rows) { index, row ->
            LcdMenuRowItem(
                row = row,
                isSelected = index == selectedIndex,
                onClick = { onItemTap(index) },
                testTag = "lcd_row_$index"
            )
        }
    }
}

@Composable
internal fun LcdMenuRowItem(
    row: MenuRowModel,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val lcd = LocalLcdPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) {
                    Brush.verticalGradient(listOf(lcd.highlightTop, lcd.highlightBottom))
                } else {
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (row.icon != null) {
                Icon(
                    imageVector = row.icon,
                    contentDescription = null,
                    tint = if (isSelected) lcd.onHighlight else (row.accentTint ?: lcd.textSecondary),
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = if (isSelected) lcd.onHighlight else lcd.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!row.subtitle.isNullOrBlank()) {
                    Text(
                        text = row.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                        color = if (isSelected) lcd.onHighlight.copy(alpha = 0.85f) else lcd.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!row.trailingBadge.isNullOrBlank()) {
                Text(
                    text = row.trailingBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) lcd.onHighlight else (row.accentTint ?: lcd.textSecondary),
                    maxLines = 1
                )
            }
            if (row.showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (isSelected) lcd.onHighlight else lcd.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(lcd.divider.copy(alpha = 0.5f))
    )
}
