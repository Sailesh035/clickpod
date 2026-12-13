package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppLauncherRepository
import com.example.data.local.LocalAudioManager
import com.example.data.local.OfflineDownloadManager
import com.example.data.lyrics.LyricsRepository
import com.example.data.model.ChassisFinish
import com.example.data.model.DisplayMode
import com.example.data.model.LyricsState
import com.example.data.model.PlaybackState
import com.example.data.model.RepeatMode
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import com.example.data.spotify.OfflineMediaController
import com.example.data.spotify.SpotifyAuthManager
import com.example.data.spotify.SpotifyOfflineCache
import com.example.data.spotify.SpotifyOfflineCache.Companion.toCachedDto
import com.example.data.spotify.SpotifyOfflineCache.Companion.toDomainAlbum
import com.example.data.spotify.SpotifyOfflineCache.Companion.toDomainPlaylist
import com.example.data.spotify.SpotifyOfflineCache.Companion.toDomainTrack
import com.example.data.spotify.SpotifyOfflineSnapshot
import com.example.data.spotify.SpotifyRepository
import com.example.data.storage.ClickPodPreferences
import com.example.ui.feedback.ClickWheelFeedback
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ClickPodViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = ClickPodPreferences(application)
    private val authManager = SpotifyAuthManager(preferences)
    private val spotifyRepository = SpotifyRepository(authManager)
    private val spotifyOfflineCache = SpotifyOfflineCache(application)
    private val offlineMediaController = OfflineMediaController(application)
    private val lyricsRepository = LyricsRepository(application)
    private val localAudioManager = LocalAudioManager(application, viewModelScope)
    private val offlineDownloadManager = OfflineDownloadManager(application)
    private val appLauncherRepository = AppLauncherRepository(application)
    private val wheelFeedback = ClickWheelFeedback(application)

    private var offlineSnapshot = SpotifyOfflineSnapshot()

    private val _uiState = MutableStateFlow(
        ClickPodUiState(
            isSpotifyConfigured = authManager.isClientConfigured(),
            isSpotifyAppInstalled = offlineMediaController.isSpotifyInstalled(),
            isDefaultHomeLauncher = appLauncherRepository.isDefaultHomeLauncher(),
            offlineLyricsCount = lyricsRepository.offlineLyricsCount(),
            downloadsStorageLabel = offlineDownloadManager.formatBytes(offlineDownloadManager.totalManagedBytes())
        )
    )
    val uiState: StateFlow<ClickPodUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 6)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val indexHistory = mutableMapOf<Int, Int>()
    private var spotifyPollingJob: Job? = null
    private var spotifyTickerJob: Job? = null
    private var lyricsFetchJob: Job? = null
    private var volumeOverlayJob: Job? = null
    private var manualLyricsTimeoutJob: Job? = null
    private var bannerJob: Job? = null
    private var lastLyricsTrackId: String? = null

    init {
        observeSettings()
        observeSpotifyTokens()
        observeLocalLibrary()
        observeLocalPlayback()
        observeDownloadProgress()
        refreshManagedDownloads()
        loadCachedSpotifySnapshot()
        refreshLauncherState()
    }

    fun refreshLauncherState() {
        viewModelScope.launch {
            val apps = appLauncherRepository.loadInstalledApps()
            _uiState.update {
                it.copy(
                    installedApps = apps,
                    isDefaultHomeLauncher = appLauncherRepository.isDefaultHomeLauncher(),
                    isSpotifyAppInstalled = offlineMediaController.isSpotifyInstalled()
                )
            }
        }
    }

    private fun loadCachedSpotifySnapshot() {
        viewModelScope.launch {
            offlineSnapshot = spotifyOfflineCache.loadSnapshot()
            applySnapshotToState(offlineSnapshot)
        }
    }

    private fun applySnapshotToState(snapshot: SpotifyOfflineSnapshot) {
        val totalCached = snapshot.likedTracks.size +
            snapshot.playlists.sumOf { it.tracks.size } +
            snapshot.albums.sumOf { it.tracks.size }
        _uiState.update { state ->
            state.copy(
                spotifyOfflineTrackCount = totalCached,
                likedTracks = state.likedTracks.ifEmpty { snapshot.likedTracks.map { it.toDomainTrack() } },
                playlists = state.playlists.ifEmpty { snapshot.playlists.map { it.toDomainPlaylist() } },
                savedAlbums = state.savedAlbums.ifEmpty { snapshot.albums.map { it.toDomainAlbum() } },
                recentTracks = state.recentTracks.ifEmpty { snapshot.recentTracks.map { it.toDomainTrack() } }
            )
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            preferences.settingsFlow.collectLatest { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
    }

    private fun observeSpotifyTokens() {
        viewModelScope.launch {
            preferences.tokenFlow.collectLatest { token ->
                val connected = token != null
                _uiState.update { it.copy(isSpotifyConnected = connected) }
                if (connected) {
                    loadSpotifyProfileAndPlayback()
                    startSpotifyPolling()
                } else {
                    stopSpotifyPolling()
                    _uiState.update { it.copy(spotifyProfile = null) }
                }
            }
        }
    }

    private fun observeLocalLibrary() {
        viewModelScope.launch {
            preferences.localAudioUrisFlow.collectLatest { uris ->
                val loaded = localAudioManager.loadTracksFromUris(uris)
                _uiState.update { it.copy(localTracks = loaded) }
            }
        }
    }

    private fun observeLocalPlayback() {
        viewModelScope.launch {
            localAudioManager.playbackState.collectLatest { localState ->
                if (localState.currentTrack != null) {
                    _uiState.update { current ->
                        if (current.playback.source == TrackSource.SPOTIFY && current.playback.isPlaying && !localState.isPlaying) {
                            current
                        } else {
                            current.copy(playback = localState)
                        }
                    }
                    triggerLyricsIfTrackChanged(localState.currentTrack)
                }
            }
        }
    }

    private fun observeDownloadProgress() {
        viewModelScope.launch {
            offlineDownloadManager.downloadState.collectLatest { dlState ->
                _uiState.update { it.copy(activeDownload = dlState) }
            }
        }
    }

    fun startSpotifySignIn() {
        clickButtonFeedback()
        if (!authManager.isClientConfigured()) {
            showBanner("Add SPOTIFY_CLIENT_ID in AI Studio Secrets first.")
            return
        }
        viewModelScope.launch {
            val uri = authManager.createAuthorizationUri()
            _events.emit(UiEvent.OpenExternalUri(uri))
        }
    }

    fun handleOAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "clickpod" || data.host != "callback") return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            authManager.handleAuthorizationRedirect(data)
                .onSuccess {
                    showBanner("Connected to Spotify")
                    loadSpotifyProfileAndPlayback()
                }
                .onFailure { err ->
                    showBanner(err.message ?: "Spotify sign-in failed")
                }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun disconnectSpotify() {
        clickButtonFeedback()
        viewModelScope.launch {
            stopSpotifyPolling()
            preferences.clearTokens()
            spotifyOfflineCache.clear()
            offlineSnapshot = SpotifyOfflineSnapshot()
            _uiState.update { state ->
                val resetPlayback = if (state.playback.source == TrackSource.SPOTIFY) PlaybackState() else state.playback
                state.copy(
                    playback = resetPlayback,
                    spotifyProfile = null,
                    isSpotifyConnected = false,
                    spotifyOfflineTrackCount = 0,
                    likedTracks = emptyList(),
                    playlists = emptyList(),
                    savedAlbums = emptyList(),
                    recentTracks = emptyList()
                )
            }
            showBanner("Disconnected from Spotify")
        }
    }

    fun syncSpotifyForOffline() {
        clickButtonFeedback()
        if (!_uiState.value.isSpotifyConnected) {
            showBanner("Connect Spotify first to sync offline catalog")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            showBanner("Syncing Spotify library & lyrics offline…")
            val liked = spotifyRepository.getLikedTracks().getOrDefault(_uiState.value.likedTracks)
            val playlists = spotifyRepository.getPlaylists().getOrDefault(_uiState.value.playlists)
            val albums = spotifyRepository.getSavedAlbums().getOrDefault(_uiState.value.savedAlbums)
            val recent = spotifyRepository.getRecentlyPlayed().getOrDefault(_uiState.value.recentTracks)

            val cachedPlaylists = playlists.take(15).map { pl ->
                val tracks = spotifyRepository.getPlaylistTracks(pl.id).getOrDefault(emptyList())
                pl.toCachedDto(tracks)
            }
            val cachedAlbums = albums.take(15).map { alb ->
                val tracks = spotifyRepository.getAlbumTracks(alb).getOrDefault(emptyList())
                alb.toCachedDto(tracks)
            }

            offlineSnapshot = SpotifyOfflineSnapshot(
                syncedAtMs = System.currentTimeMillis(),
                likedTracks = liked.map { it.toCachedDto() },
                playlists = cachedPlaylists,
                albums = cachedAlbums,
                recentTracks = recent.map { it.toCachedDto() }
            )
            spotifyOfflineCache.saveSnapshot(offlineSnapshot)

            val allTracksForLyrics = buildList {
                addAll(liked.take(30))
                cachedPlaylists.forEach { pl -> addAll(pl.tracks.take(10).map { it.toDomainTrack() }) }
            }.distinctBy { "${it.artist.lowercase()}|${it.title.lowercase()}" }.take(40)
            val savedLrc = lyricsRepository.downloadLyricsBatch(allTracksForLyrics)

            _uiState.update {
                it.copy(
                    likedTracks = liked,
                    playlists = playlists,
                    savedAlbums = albums,
                    recentTracks = recent,
                    isLoading = false
                )
            }
            applySnapshotToState(offlineSnapshot)
            updateOfflineMetrics()
            showBanner("Synced Spotify offline + $savedLrc synced lyrics")
        }
    }

    fun openSpotifyApp() {
        clickButtonFeedback()
        val intent = offlineMediaController.buildOpenSpotifyAppIntent()
        if (intent != null) {
            _events.tryEmit(UiEvent.LaunchActivityIntent(intent, "Could not open Spotify app"))
        } else {
            showBanner("Spotify app is not installed on this device")
        }
    }

    fun openHomeLauncherSettings() {
        clickButtonFeedback()
        _events.tryEmit(
            UiEvent.LaunchActivityIntent(
                appLauncherRepository.buildHomeSettingsIntent(),
                "Open Android Settings > Apps > Default apps > Home app"
            )
        )
    }

    fun launchInstalledApp(index: Int) {
        val app = _uiState.value.installedApps.getOrNull(index) ?: return
        clickButtonFeedback()
        _events.tryEmit(
            UiEvent.LaunchActivityIntent(
                appLauncherRepository.buildLaunchAppIntent(app),
                "Could not launch ${app.label}"
            )
        )
    }

    fun selectTheme(finish: ChassisFinish) {
        clickButtonFeedback()
        viewModelScope.launch {
            preferences.setChassisFinish(finish)
        }
    }

    fun onLocalAudioFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val validStrings = uris.mapNotNull { uri ->
                if (uri.scheme == "content") {
                    localAudioManager.persistReadPermission(uri)
                    uri.toString()
                } else {
                    null
                }
            }
            if (validStrings.isNotEmpty()) {
                preferences.addLocalAudioUris(validStrings)
                showBanner("Imported ${validStrings.size} audio file(s)")
            }
        }
    }

    fun clearLocalLibrary() {
        clickButtonFeedback()
        viewModelScope.launch {
            localAudioManager.clearLibrary()
            preferences.clearLocalAudioUris()
            _uiState.update { state ->
                val updatedPlayback = if (state.playback.source == TrackSource.LOCAL) PlaybackState() else state.playback
                state.copy(localTracks = emptyList(), playback = updatedPlayback, selectedIndex = 0)
            }
            showBanner("Local library cleared")
        }
    }

    fun requestImportLocalFiles() {
        clickButtonFeedback()
        _events.tryEmit(UiEvent.LaunchLocalAudioPicker)
    }

    fun requestScanDownloadsFolder() {
        clickButtonFeedback()
        _events.tryEmit(UiEvent.LaunchDownloadsFolderPicker)
    }

    fun onDownloadsFolderPicked(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            offlineDownloadManager.persistTreePermission(treeUri)
            val scanned = offlineDownloadManager.scanAudioUrisFromFolder(treeUri)
            if (scanned.isNotEmpty()) {
                preferences.addLocalAudioUris(scanned)
                showBanner("Synced ${scanned.size} audio file(s) from folder")
            } else {
                showBanner("No audio files found in that folder")
            }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun updateDownloadUrlInput(url: String) {
        _uiState.update { it.copy(downloadUrlInput = url) }
    }

    fun startUrlAudioDownload() {
        val url = _uiState.value.downloadUrlInput.trim()
        if (url.isBlank()) {
            showBanner("Paste an https:// audio link first")
            return
        }
        if (_uiState.value.activeDownload.isDownloading) return
        clickButtonFeedback()
        viewModelScope.launch {
            offlineDownloadManager.downloadAudioFromUrl(url)
                .onSuccess { savedTrack ->
                    _uiState.update { it.copy(downloadUrlInput = "") }
                    refreshManagedDownloads()
                    showBanner("Downloaded \"${savedTrack.title}\" offline")
                    lyricsRepository.fetchLyrics(savedTrack)
                    updateOfflineMetrics()
                }
                .onFailure { err ->
                    showBanner(err.message ?: "Download failed")
                }
        }
    }

    fun deleteDownloadedTrack(track: TrackItem) {
        clickButtonFeedback()
        viewModelScope.launch {
            if (offlineDownloadManager.deleteManagedDownload(track)) {
                if (_uiState.value.playback.currentTrack?.id == track.id) {
                    localAudioManager.pauseIfPlaying()
                }
                refreshManagedDownloads()
                showBanner("Deleted \"${track.title}\"")
            }
        }
    }

    fun downloadAllOfflineLyrics() {
        clickButtonFeedback()
        viewModelScope.launch {
            val pool = buildList {
                addAll(_uiState.value.downloadedEntries.map { it.track })
                addAll(_uiState.value.localTracks)
                addAll(_uiState.value.likedTracks.take(30))
                _uiState.value.playback.currentTrack?.let { add(it) }
            }.distinctBy { "${it.artist.lowercase()}|${it.title.lowercase()}" }

            if (pool.isEmpty()) {
                showBanner("Add tracks or connect Spotify first to cache lyrics")
                return@launch
            }
            _uiState.update { it.copy(isLoading = true) }
            val count = lyricsRepository.downloadLyricsBatch(pool)
            updateOfflineMetrics()
            _uiState.update { it.copy(isLoading = false) }
            showBanner("Saved offline lyrics for $count/${pool.size} tracks")
        }
    }

    fun clearOfflineLyricsCache() {
        clickButtonFeedback()
        viewModelScope.launch {
            lyricsRepository.clearOfflineLyricsCache()
            updateOfflineMetrics()
            showBanner("Cleared offline lyrics cache")
        }
    }

    fun navigateTo(screen: LcdScreen) {
        clickButtonFeedback()
        val stack = _uiState.value.backStack
        indexHistory[stack.size] = _uiState.value.selectedIndex
        val initialIdx = if (screen == LcdScreen.ThemePicker) {
            ChassisFinish.entries.indexOf(_uiState.value.settings.chassisFinish).coerceAtLeast(0)
        } else {
            0
        }
        _uiState.update {
            it.copy(
                backStack = it.backStack + screen,
                selectedIndex = initialIdx,
                nowPlayingScrubMode = false,
                lyricsManualScrollIndex = null
            )
        }
        onScreenEntered(screen)
    }

    fun navigateBack() {
        clickButtonFeedback()
        val stack = _uiState.value.backStack
        if (stack.size <= 1) return
        val newStack = stack.dropLast(1)
        val restoredIndex = indexHistory.remove(newStack.size) ?: 0
        _uiState.update {
            it.copy(
                backStack = newStack,
                selectedIndex = restoredIndex,
                nowPlayingScrubMode = false,
                lyricsManualScrollIndex = null
            )
        }
    }

    fun onWheelScroll(delta: Int) {
        if (delta == 0) return
        val state = _uiState.value
        wheelFeedback.wheelTick(state.settings.hapticsEnabled, state.settings.clickSoundEnabled)

        when (state.currentScreen) {
            LcdScreen.NowPlaying -> handleNowPlayingWheel(delta)
            LcdScreen.LyricsView -> handleLyricsWheel(delta)
            LcdScreen.ThemePicker -> {
                val themes = ChassisFinish.entries
                val next = (state.selectedIndex + delta).coerceIn(0, themes.lastIndex)
                if (next != state.selectedIndex) {
                    _uiState.update { it.copy(selectedIndex = next) }
                    viewModelScope.launch { preferences.setChassisFinish(themes[next]) }
                }
            }
            else -> {
                val count = currentItemCount(state)
                if (count > 0) {
                    val next = (state.selectedIndex + delta).coerceIn(0, count - 1)
                    if (next != state.selectedIndex) {
                        _uiState.update { it.copy(selectedIndex = next) }
                    }
                }
            }
        }
    }

    fun onCenterPress() {
        val state = _uiState.value
        when (val screen = state.currentScreen) {
            LcdScreen.MainMenu -> selectMainMenuItem(state.selectedIndex)
            LcdScreen.SpotifyHub -> selectSpotifyHubItem(state.selectedIndex)
            LcdScreen.SpotifyLiked -> state.likedTracks.getOrNull(state.selectedIndex)?.let {
                playSpotifyTrack(it, contextUri = null)
            }
            LcdScreen.SpotifyPlaylists -> state.playlists.getOrNull(state.selectedIndex)?.let {
                navigateTo(LcdScreen.SpotifyPlaylistTracks(it))
            }
            is LcdScreen.SpotifyPlaylistTracks -> state.activePlaylistTracks.getOrNull(state.selectedIndex)?.let {
                playSpotifyTrack(it, contextUri = screen.playlist.uri)
            }
            LcdScreen.SpotifyAlbums -> state.savedAlbums.getOrNull(state.selectedIndex)?.let {
                navigateTo(LcdScreen.SpotifyAlbumTracks(it))
            }
            is LcdScreen.SpotifyAlbumTracks -> state.activeAlbumTracks.getOrNull(state.selectedIndex)?.let {
                playSpotifyTrack(it, contextUri = screen.album.uri)
            }
            LcdScreen.SpotifyRecent -> state.recentTracks.getOrNull(state.selectedIndex)?.let {
                playSpotifyTrack(it, contextUri = null)
            }
            LcdScreen.LocalLibrary -> selectLocalLibraryItem(state.selectedIndex)
            LcdScreen.Downloads -> selectDownloadsItem(state.selectedIndex)
            LcdScreen.DownloadUrl -> startUrlAudioDownload()
            LcdScreen.AppsLauncher -> launchInstalledApp(state.selectedIndex)
            LcdScreen.ThemePicker -> {
                ChassisFinish.entries.getOrNull(state.selectedIndex)?.let { finish ->
                    selectTheme(finish)
                    showBanner("Theme: ${finish.label}")
                }
            }
            LcdScreen.Search -> state.searchResults.getOrNull(state.selectedIndex)?.let {
                playSpotifyTrack(it, contextUri = null)
            }
            LcdScreen.NowPlaying -> {
                clickButtonFeedback()
                _uiState.update { it.copy(nowPlayingScrubMode = !it.nowPlayingScrubMode, showVolumeOverlay = false) }
            }
            LcdScreen.LyricsView -> {
                val lyrics = state.lyricsState
                val manualIdx = state.lyricsManualScrollIndex
                if (lyrics is LyricsState.Synced && manualIdx != null) {
                    lyrics.lines.getOrNull(manualIdx)?.let { line ->
                        seekTo(line.timeMs)
                        _uiState.update { it.copy(lyricsManualScrollIndex = null) }
                    }
                } else {
                    togglePlayPause()
                }
            }
            LcdScreen.Settings -> selectSettingsItem(state.selectedIndex)
        }
    }

    fun onListItemTap(index: Int) {
        _uiState.update { it.copy(selectedIndex = index) }
        onCenterPress()
    }

    fun togglePlayPause() {
        clickButtonFeedback()
        val playback = _uiState.value.playback
        when (playback.source) {
            TrackSource.LOCAL -> localAudioManager.togglePlayPause()
            TrackSource.SPOTIFY -> {
                viewModelScope.launch {
                    val result = if (playback.isPlaying) {
                        spotifyRepository.pausePlayback()
                    } else {
                        spotifyRepository.resumePlayback()
                    }
                    result.onSuccess {
                        _uiState.update { it.copy(playback = it.playback.copy(isPlaying = !playback.isPlaying)) }
                    }.onFailure {
                        // Offline fallback: control Spotify downloaded playback directly via Android media key
                        offlineMediaController.dispatchPlayPause()
                        _uiState.update { it.copy(playback = it.playback.copy(isPlaying = !playback.isPlaying)) }
                    }
                }
            }
            null -> {
                val firstLocal = _uiState.value.downloadedEntries.firstOrNull()?.track
                    ?: _uiState.value.localTracks.firstOrNull()
                if (firstLocal != null) {
                    playLocalTrack(firstLocal)
                } else {
                    offlineMediaController.dispatchPlayPause()
                }
            }
        }
    }

    fun skipNext() {
        clickButtonFeedback()
        when (_uiState.value.playback.source) {
            TrackSource.LOCAL -> localAudioManager.skipNext()
            TrackSource.SPOTIFY -> viewModelScope.launch {
                spotifyRepository.skipNext()
                    .onSuccess {
                        delay(450L)
                        pollSpotifyPlaybackOnce()
                    }
                    .onFailure { offlineMediaController.dispatchNext() }
            }
            null -> offlineMediaController.dispatchNext()
        }
    }

    fun skipPrevious() {
        clickButtonFeedback()
        when (_uiState.value.playback.source) {
            TrackSource.LOCAL -> localAudioManager.skipPrevious()
            TrackSource.SPOTIFY -> viewModelScope.launch {
                spotifyRepository.skipPrevious()
                    .onSuccess {
                        delay(450L)
                        pollSpotifyPlaybackOnce()
                    }
                    .onFailure { offlineMediaController.dispatchPrevious() }
            }
            null -> offlineMediaController.dispatchPrevious()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _uiState.value.playback.durationMs.coerceAtLeast(1L))
        when (_uiState.value.playback.source) {
            TrackSource.LOCAL -> localAudioManager.seekTo(clamped)
            TrackSource.SPOTIFY -> {
                _uiState.update { it.copy(playback = it.playback.copy(progressMs = clamped)) }
                viewModelScope.launch {
                    spotifyRepository.seekTo(clamped)
                }
            }
            null -> Unit
        }
    }

    fun toggleShuffle() {
        clickButtonFeedback()
        val playback = _uiState.value.playback
        when (playback.source) {
            TrackSource.LOCAL -> localAudioManager.toggleShuffle()
            TrackSource.SPOTIFY -> {
                val next = !playback.shuffleEnabled
                viewModelScope.launch {
                    spotifyRepository.setShuffle(next)
                        .onSuccess { _uiState.update { it.copy(playback = it.playback.copy(shuffleEnabled = next)) } }
                        .onFailure { showBanner(it.message ?: "Shuffle requires online Spotify control") }
                }
            }
            null -> Unit
        }
    }

    fun cycleRepeat() {
        clickButtonFeedback()
        val playback = _uiState.value.playback
        when (playback.source) {
            TrackSource.LOCAL -> localAudioManager.cycleRepeat()
            TrackSource.SPOTIFY -> {
                val next = when (playback.repeatMode) {
                    RepeatMode.OFF -> RepeatMode.ALL
                    RepeatMode.ALL -> RepeatMode.ONE
                    RepeatMode.ONE -> RepeatMode.OFF
                }
                viewModelScope.launch {
                    spotifyRepository.setRepeat(next)
                        .onSuccess { _uiState.update { it.copy(playback = it.playback.copy(repeatMode = next)) } }
                        .onFailure { showBanner(it.message ?: "Repeat requires online Spotify control") }
                }
            }
            null -> Unit
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun executeSearch() {
        val query = _uiState.value.searchQuery.trim()
        if (query.isBlank()) return
        viewModelScope.launch {
            if (_uiState.value.isSpotifyConnected) {
                _uiState.update { it.copy(isLoading = true) }
                spotifyRepository.searchTracks(query)
                    .onSuccess { tracks ->
                        _uiState.update { it.copy(searchResults = tracks, selectedIndex = 0) }
                        if (tracks.isEmpty()) showBanner("No matching tracks found")
                    }
                    .onFailure {
                        searchOfflineFallback(query)
                    }
                _uiState.update { it.copy(isLoading = false) }
            } else {
                searchOfflineFallback(query)
            }
        }
    }

    private fun searchOfflineFallback(query: String) {
        val q = query.lowercase()
        val offlineMatches = buildList {
            addAll(_uiState.value.downloadedEntries.map { it.track })
            addAll(_uiState.value.localTracks)
            addAll(_uiState.value.likedTracks)
        }.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }.distinctBy { it.id }

        _uiState.update { it.copy(searchResults = offlineMatches, selectedIndex = 0) }
        showBanner(if (offlineMatches.isEmpty()) "No offline matches for \"$query\"" else "Showing ${offlineMatches.size} offline match(es)")
    }

    fun refreshLyrics() {
        val track = _uiState.value.playback.currentTrack ?: return
        lastLyricsTrackId = null
        lyricsFetchJob?.cancel()
        lyricsFetchJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsState = LyricsState.Loading, lyricsManualScrollIndex = null) }
            val result = lyricsRepository.fetchLyrics(track, forceNetwork = true)
            _uiState.update { it.copy(lyricsState = result) }
            updateOfflineMetrics()
        }
    }

    fun openLyricsScreen() {
        if (_uiState.value.currentScreen != LcdScreen.LyricsView) {
            navigateTo(LcdScreen.LyricsView)
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun currentActiveLyricIndex(): Int {
        val lyrics = _uiState.value.lyricsState as? LyricsState.Synced ?: return 0
        val pos = _uiState.value.playback.progressMs
        return lyrics.lines.indexOfLast { it.timeMs <= pos + 200L }.coerceAtLeast(0)
    }

    private fun handleNowPlayingWheel(delta: Int) {
        val playback = _uiState.value.playback
        if (_uiState.value.nowPlayingScrubMode && playback.durationMs > 0L) {
            val stepMs = (playback.durationMs / 40L).coerceIn(3_000L, 10_000L)
            seekTo(playback.progressMs + delta * stepMs)
        } else {
            val nextVol = when (playback.source) {
                TrackSource.LOCAL -> {
                    val v = (playback.volumePercent + delta * 5).coerceIn(0, 100)
                    localAudioManager.setVolumePercent(v)
                    v
                }
                else -> {
                    val deviceVol = offlineMediaController.adjustMusicVolume(delta)
                    if (playback.source == TrackSource.SPOTIFY && _uiState.value.isSpotifyConnected) {
                        viewModelScope.launch { spotifyRepository.setVolume(deviceVol) }
                    }
                    deviceVol
                }
            }
            _uiState.update {
                it.copy(
                    playback = it.playback.copy(volumePercent = nextVol),
                    showVolumeOverlay = true
                )
            }
            volumeOverlayJob?.cancel()
            volumeOverlayJob = viewModelScope.launch {
                delay(1800L)
                _uiState.update { it.copy(showVolumeOverlay = false) }
            }
        }
    }

    private fun handleLyricsWheel(delta: Int) {
        val lyrics = _uiState.value.lyricsState
        val count = when (lyrics) {
            is LyricsState.Synced -> lyrics.lines.size
            is LyricsState.Plain -> lyrics.lines.size
            else -> 0
        }
        if (count == 0) return
        val base = _uiState.value.lyricsManualScrollIndex ?: currentActiveLyricIndex()
        val next = (base + delta).coerceIn(0, count - 1)
        _uiState.update { it.copy(lyricsManualScrollIndex = next) }
        manualLyricsTimeoutJob?.cancel()
        manualLyricsTimeoutJob = viewModelScope.launch {
            delay(4500L)
            _uiState.update { it.copy(lyricsManualScrollIndex = null) }
        }
    }

    private fun selectMainMenuItem(index: Int) {
        when (index) {
            0 -> navigateTo(LcdScreen.SpotifyHub)
            1 -> navigateTo(LcdScreen.Downloads)
            2 -> navigateTo(LcdScreen.LocalLibrary)
            3 -> navigateTo(LcdScreen.LyricsView)
            4 -> navigateTo(LcdScreen.AppsLauncher)
            5 -> navigateTo(LcdScreen.Search)
            6 -> navigateTo(LcdScreen.NowPlaying)
            7 -> navigateTo(LcdScreen.Settings)
        }
    }

    private fun selectSpotifyHubItem(index: Int) {
        if (!_uiState.value.isSpotifyConnected && _uiState.value.spotifyOfflineTrackCount == 0) {
            when (index) {
                0 -> startSpotifySignIn()
                1 -> openSpotifyApp()
            }
            return
        }
        when (index) {
            0 -> navigateTo(LcdScreen.SpotifyLiked)
            1 -> navigateTo(LcdScreen.SpotifyPlaylists)
            2 -> navigateTo(LcdScreen.SpotifyAlbums)
            3 -> navigateTo(LcdScreen.SpotifyRecent)
            4 -> syncSpotifyForOffline()
            5 -> openSpotifyApp()
            6 -> disconnectSpotify()
        }
    }

    private fun selectLocalLibraryItem(index: Int) {
        val tracks = _uiState.value.localTracks
        when {
            index == 0 -> requestImportLocalFiles()
            index in 1..tracks.size -> playLocalTrack(tracks[index - 1])
            tracks.isNotEmpty() && index == tracks.size + 1 -> clearLocalLibrary()
        }
    }

    private fun selectDownloadsItem(index: Int) {
        val managed = _uiState.value.downloadedEntries
        when {
            index == 0 -> syncSpotifyForOffline()
            index == 1 -> navigateTo(LcdScreen.DownloadUrl)
            index == 2 -> requestScanDownloadsFolder()
            index == 3 -> downloadAllOfflineLyrics()
            index in 4 until (4 + managed.size) -> {
                val track = managed[index - 4].track
                playDownloadedTrack(track, managed.map { it.track })
            }
            index == 4 + managed.size && _uiState.value.offlineLyricsCount > 0 -> clearOfflineLyricsCache()
        }
    }

    private fun selectSettingsItem(index: Int) {
        val current = _uiState.value.settings
        when (index) {
            0 -> navigateTo(LcdScreen.ThemePicker)
            1 -> {
                clickButtonFeedback()
                val next = if (current.displayMode == DisplayMode.CLASSIC_WHEEL) {
                    DisplayMode.FULL_LCD
                } else {
                    DisplayMode.CLASSIC_WHEEL
                }
                viewModelScope.launch { preferences.setDisplayMode(next) }
            }
            2 -> openHomeLauncherSettings()
            3 -> {
                clickButtonFeedback()
                viewModelScope.launch { preferences.setHapticsEnabled(!current.hapticsEnabled) }
            }
            4 -> {
                clickButtonFeedback()
                viewModelScope.launch { preferences.setClickSoundEnabled(!current.clickSoundEnabled) }
            }
            5 -> {
                if (_uiState.value.isSpotifyConnected) disconnectSpotify() else startSpotifySignIn()
            }
        }
    }

    private fun onScreenEntered(screen: LcdScreen) {
        when (screen) {
            LcdScreen.AppsLauncher -> refreshLauncherState()
            LcdScreen.SpotifyLiked -> loadSpotifySection(
                onlineCall = { spotifyRepository.getLikedTracks() },
                onSuccess = { list ->
                    _uiState.update { it.copy(likedTracks = list) }
                    offlineSnapshot = offlineSnapshot.copy(likedTracks = list.map { it.toCachedDto() })
                    spotifyOfflineCache.saveSnapshot(offlineSnapshot)
                    applySnapshotToState(offlineSnapshot)
                },
                offlineFallback = {
                    val cached = offlineSnapshot.likedTracks.map { it.toDomainTrack() }
                    _uiState.update { it.copy(likedTracks = cached) }
                    if (cached.isNotEmpty()) showBanner("Offline Spotify cache (${cached.size} liked)")
                }
            )
            LcdScreen.SpotifyPlaylists -> loadSpotifySection(
                onlineCall = { spotifyRepository.getPlaylists() },
                onSuccess = { list ->
                    _uiState.update { it.copy(playlists = list) }
                },
                offlineFallback = {
                    val cached = offlineSnapshot.playlists.map { it.toDomainPlaylist() }
                    _uiState.update { it.copy(playlists = cached) }
                    if (cached.isNotEmpty()) showBanner("Offline Spotify playlists (${cached.size})")
                }
            )
            is LcdScreen.SpotifyPlaylistTracks -> loadSpotifySection(
                onlineCall = { spotifyRepository.getPlaylistTracks(screen.playlist.id) },
                onSuccess = { list ->
                    _uiState.update { it.copy(activePlaylistTracks = list) }
                    val updated = offlineSnapshot.playlists.filterNot { it.id == screen.playlist.id } +
                        screen.playlist.toCachedDto(list)
                    offlineSnapshot = offlineSnapshot.copy(playlists = updated)
                    spotifyOfflineCache.saveSnapshot(offlineSnapshot)
                },
                offlineFallback = {
                    val cached = offlineSnapshot.playlists
                        .firstOrNull { it.id == screen.playlist.id }
                        ?.tracks?.map { it.toDomainTrack() }
                        .orEmpty()
                    _uiState.update { it.copy(activePlaylistTracks = cached) }
                    if (cached.isNotEmpty()) showBanner("Offline playlist (${cached.size} tracks)")
                }
            )
            LcdScreen.SpotifyAlbums -> loadSpotifySection(
                onlineCall = { spotifyRepository.getSavedAlbums() },
                onSuccess = { list -> _uiState.update { it.copy(savedAlbums = list) } },
                offlineFallback = {
                    val cached = offlineSnapshot.albums.map { it.toDomainAlbum() }
                    _uiState.update { it.copy(savedAlbums = cached) }
                }
            )
            is LcdScreen.SpotifyAlbumTracks -> loadSpotifySection(
                onlineCall = { spotifyRepository.getAlbumTracks(screen.album) },
                onSuccess = { list ->
                    _uiState.update { it.copy(activeAlbumTracks = list) }
                    val updated = offlineSnapshot.albums.filterNot { it.id == screen.album.id } +
                        screen.album.toCachedDto(list)
                    offlineSnapshot = offlineSnapshot.copy(albums = updated)
                    spotifyOfflineCache.saveSnapshot(offlineSnapshot)
                },
                offlineFallback = {
                    val cached = offlineSnapshot.albums
                        .firstOrNull { it.id == screen.album.id }
                        ?.tracks?.map { it.toDomainTrack() }
                        .orEmpty()
                    _uiState.update { it.copy(activeAlbumTracks = cached) }
                }
            )
            LcdScreen.SpotifyRecent -> loadSpotifySection(
                onlineCall = { spotifyRepository.getRecentlyPlayed() },
                onSuccess = { list ->
                    _uiState.update { it.copy(recentTracks = list) }
                    offlineSnapshot = offlineSnapshot.copy(recentTracks = list.map { it.toCachedDto() })
                    spotifyOfflineCache.saveSnapshot(offlineSnapshot)
                },
                offlineFallback = {
                    val cached = offlineSnapshot.recentTracks.map { it.toDomainTrack() }
                    _uiState.update { it.copy(recentTracks = cached) }
                }
            )
            LcdScreen.LyricsView -> {
                _uiState.value.playback.currentTrack?.let { triggerLyricsIfTrackChanged(it) }
            }
            else -> Unit
        }
    }

    private fun <T> loadSpotifySection(
        onlineCall: suspend () -> Result<T>,
        onSuccess: suspend (T) -> Unit,
        offlineFallback: () -> Unit
    ) {
        viewModelScope.launch {
            if (!_uiState.value.isSpotifyConnected) {
                offlineFallback()
                return@launch
            }
            _uiState.update { it.copy(isLoading = true) }
            onlineCall()
                .onSuccess { onSuccess(it) }
                .onFailure { offlineFallback() }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private fun playSpotifyTrack(track: TrackItem, contextUri: String?) {
        val uri = track.spotifyUri ?: return
        clickButtonFeedback()
        localAudioManager.pauseIfPlaying()

        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    currentTrack = track,
                    isPlaying = true,
                    progressMs = 0L,
                    durationMs = track.durationMs,
                    activeDeviceName = "Spotify",
                    source = TrackSource.SPOTIFY
                )
            )
        }
        triggerLyricsIfTrackChanged(track)
        navigateTo(LcdScreen.NowPlaying)

        viewModelScope.launch {
            spotifyRepository.playTrack(trackUri = uri, contextUri = contextUri)
                .onSuccess {
                    delay(500L)
                    pollSpotifyPlaybackOnce()
                }
                .onFailure {
                    // Offline or no active remote device: hand off directly to Spotify app's offline downloads!
                    val launchIntent = offlineMediaController.buildSafeSpotifyLaunchIntent(uri)
                    if (launchIntent != null && offlineMediaController.isSpotifyInstalled()) {
                        showBanner("Playing via Spotify offline downloads")
                        _events.tryEmit(
                            UiEvent.LaunchActivityIntent(
                                launchIntent,
                                "Open Spotify on this device to play downloaded tracks"
                            )
                        )
                    } else {
                        _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
                        showBanner("Install/open Spotify app to play downloaded Spotify tracks")
                    }
                }
        }
    }

    private fun playLocalTrack(track: TrackItem) {
        clickButtonFeedback()
        localAudioManager.playTrack(track, _uiState.value.localTracks)
        triggerLyricsIfTrackChanged(track)
        navigateTo(LcdScreen.NowPlaying)
    }

    private fun playDownloadedTrack(track: TrackItem, queue: List<TrackItem>) {
        clickButtonFeedback()
        localAudioManager.playTrack(track, queue)
        triggerLyricsIfTrackChanged(track)
        navigateTo(LcdScreen.NowPlaying)
    }

    private fun refreshManagedDownloads() {
        viewModelScope.launch {
            val entries = offlineDownloadManager.listManagedDownloads()
            _uiState.update {
                it.copy(
                    downloadedEntries = entries,
                    downloadsStorageLabel = offlineDownloadManager.formatBytes(offlineDownloadManager.totalManagedBytes()),
                    offlineLyricsCount = lyricsRepository.offlineLyricsCount()
                )
            }
        }
    }

    private fun updateOfflineMetrics() {
        _uiState.update {
            it.copy(
                offlineLyricsCount = lyricsRepository.offlineLyricsCount(),
                downloadsStorageLabel = offlineDownloadManager.formatBytes(offlineDownloadManager.totalManagedBytes())
            )
        }
    }

    private fun loadSpotifyProfileAndPlayback() {
        viewModelScope.launch {
            spotifyRepository.getProfile().onSuccess { profile ->
                _uiState.update { it.copy(spotifyProfile = profile) }
            }
            pollSpotifyPlaybackOnce()
        }
    }

    private suspend fun pollSpotifyPlaybackOnce() {
        spotifyRepository.getPlaybackState().onSuccess { remote ->
            if (remote?.currentTrack != null) {
                val localPlaying = localAudioManager.playbackState.value.isPlaying
                if (!localPlaying || remote.isPlaying) {
                    _uiState.update { it.copy(playback = remote) }
                    triggerLyricsIfTrackChanged(remote.currentTrack)
                }
            }
        }
    }

    private fun startSpotifyPolling() {
        spotifyPollingJob?.cancel()
        spotifyPollingJob = viewModelScope.launch {
            while (isActive) {
                pollSpotifyPlaybackOnce()
                delay(3_500L)
            }
        }
        spotifyTickerJob?.cancel()
        spotifyTickerJob = viewModelScope.launch {
            while (isActive) {
                val pb = _uiState.value.playback
                if (pb.source == TrackSource.SPOTIFY && pb.isPlaying && pb.durationMs > 0L) {
                    val nextPos = (pb.progressMs + 250L).coerceAtMost(pb.durationMs)
                    _uiState.update { it.copy(playback = it.playback.copy(progressMs = nextPos)) }
                }
                delay(250L)
            }
        }
    }

    private fun stopSpotifyPolling() {
        spotifyPollingJob?.cancel()
        spotifyTickerJob?.cancel()
    }

    private fun triggerLyricsIfTrackChanged(track: TrackItem) {
        val trackKey = "${track.id}|${track.title}|${track.artist}"
        if (lastLyricsTrackId == trackKey && _uiState.value.lyricsState !is LyricsState.Idle) return
        lastLyricsTrackId = trackKey

        lyricsFetchJob?.cancel()
        lyricsFetchJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsState = LyricsState.Loading, lyricsManualScrollIndex = null) }
            val result = lyricsRepository.fetchLyrics(track)
            _uiState.update { it.copy(lyricsState = result) }
            updateOfflineMetrics()
        }
    }

    private fun currentItemCount(state: ClickPodUiState): Int = when (state.currentScreen) {
        LcdScreen.MainMenu -> 8
        LcdScreen.SpotifyHub -> if (state.isSpotifyConnected || state.spotifyOfflineTrackCount > 0) 7 else 2
        LcdScreen.SpotifyLiked -> state.likedTracks.size
        LcdScreen.SpotifyPlaylists -> state.playlists.size
        is LcdScreen.SpotifyPlaylistTracks -> state.activePlaylistTracks.size
        LcdScreen.SpotifyAlbums -> state.savedAlbums.size
        is LcdScreen.SpotifyAlbumTracks -> state.activeAlbumTracks.size
        LcdScreen.SpotifyRecent -> state.recentTracks.size
        LcdScreen.LocalLibrary -> 1 + state.localTracks.size + if (state.localTracks.isNotEmpty()) 1 else 0
        LcdScreen.Downloads -> 4 + state.downloadedEntries.size + if (state.offlineLyricsCount > 0) 1 else 0
        LcdScreen.DownloadUrl -> 1
        LcdScreen.AppsLauncher -> state.installedApps.size
        LcdScreen.ThemePicker -> ChassisFinish.entries.size
        LcdScreen.Search -> state.searchResults.size
        LcdScreen.Settings -> 6
        LcdScreen.NowPlaying, LcdScreen.LyricsView -> 0
    }

    private fun clickButtonFeedback() {
        val s = _uiState.value.settings
        wheelFeedback.buttonClick(s.hapticsEnabled, s.clickSoundEnabled)
    }

    private fun showBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(3600L)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopSpotifyPolling()
        localAudioManager.release()
    }
}
