package com.example.data.local

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.PlaybackState
import com.example.data.model.RepeatMode
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LocalAudioManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _tracks = MutableStateFlow<List<TrackItem>>(emptyList())
    val tracks: StateFlow<List<TrackItem>> = _tracks.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState(source = TrackSource.LOCAL))
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var queue: List<TrackItem> = emptyList()
    private var currentIndex: Int = -1

    suspend fun loadTracksFromUris(uriStrings: Collection<String>): List<TrackItem> =
        withContext(Dispatchers.IO) {
            val loaded = uriStrings.mapNotNull { raw ->
                val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@mapNotNull null
                if (uri.scheme != "content") return@mapNotNull null
                extractTrackMetadata(uri)
            }.sortedBy { it.title.lowercase() }

            _tracks.value = loaded
            loaded
        }

    fun persistReadPermission(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun playTrack(track: TrackItem, queueList: List<TrackItem> = _tracks.value) {
        val uriString = track.localUri ?: return
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val isContentUri = uri.scheme == "content"
        val safeDownloadFile = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val downloadsDir = java.io.File(context.filesDir, "downloads")
            val candidate = java.io.File(uri.path!!)
            if (candidate.canonicalPath.startsWith(downloadsDir.canonicalPath + java.io.File.separator) && candidate.isFile) {
                candidate
            } else {
                null
            }
        } else {
            null
        }
        if (!isContentUri && safeDownloadFile == null) return

        queue = if (queueList.isNotEmpty()) queueList else listOf(track)
        currentIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        releasePlayerOnly()

        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (safeDownloadFile != null) {
                    setDataSource(safeDownloadFile.absolutePath)
                } else {
                    setDataSource(context, uri)
                }
                val vol = (_playbackState.value.volumePercent / 100f).coerceIn(0f, 1f)
                setVolume(vol, vol)
                setOnCompletionListener {
                    handleTrackCompletion()
                }
                prepare()
                start()
            }
            mediaPlayer = player
            val duration = player.duration.toLong().coerceAtLeast(track.durationMs)
            _playbackState.update {
                it.copy(
                    currentTrack = track,
                    isPlaying = true,
                    progressMs = 0L,
                    durationMs = duration,
                    activeDeviceName = "This Device",
                    source = TrackSource.LOCAL
                )
            }
            startProgressTicker()
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: run {
            val first = _tracks.value.firstOrNull()
            if (first != null) playTrack(first, _tracks.value)
            return
        }
        if (player.isPlaying) {
            player.pause()
            _playbackState.update { it.copy(isPlaying = false, progressMs = player.currentPosition.toLong()) }
            progressJob?.cancel()
        } else {
            player.start()
            _playbackState.update { it.copy(isPlaying = true) }
            startProgressTicker()
        }
    }

    fun pauseIfPlaying() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            _playbackState.update { it.copy(isPlaying = false, progressMs = player.currentPosition.toLong()) }
            progressJob?.cancel()
        }
    }

    fun skipNext() {
        if (queue.isEmpty()) return
        val nextIndex = if (_playbackState.value.shuffleEnabled && queue.size > 1) {
            (queue.indices - currentIndex).random()
        } else {
            (currentIndex + 1) % queue.size
        }
        playTrack(queue[nextIndex], queue)
    }

    fun skipPrevious() {
        val player = mediaPlayer
        if (player != null && player.currentPosition > 3_500) {
            seekTo(0L)
            return
        }
        if (queue.isEmpty()) return
        val prevIndex = if (currentIndex - 1 < 0) queue.lastIndex else currentIndex - 1
        playTrack(queue[prevIndex], queue)
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, player.duration.toLong().coerceAtLeast(1L))
        player.seekTo(clamped.toInt())
        _playbackState.update { it.copy(progressMs = clamped) }
    }

    fun setVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val vol = clamped / 100f
        mediaPlayer?.setVolume(vol, vol)
        _playbackState.update { it.copy(volumePercent = clamped) }
    }

    fun toggleShuffle() {
        _playbackState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeat() {
        _playbackState.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun clearLibrary() {
        releasePlayerOnly()
        queue = emptyList()
        currentIndex = -1
        _tracks.value = emptyList()
        _playbackState.value = PlaybackState(source = TrackSource.LOCAL)
    }

    fun release() {
        releasePlayerOnly()
    }

    private fun handleTrackCompletion() {
        val state = _playbackState.value
        when (state.repeatMode) {
            RepeatMode.ONE -> {
                val current = state.currentTrack
                if (current != null) playTrack(current, queue)
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                if (currentIndex + 1 < queue.size || (state.shuffleEnabled && queue.size > 1)) {
                    skipNext()
                } else {
                    _playbackState.update { it.copy(isPlaying = false, progressMs = it.durationMs) }
                    progressJob?.cancel()
                }
            }
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer
                if (player != null && player.isPlaying) {
                    _playbackState.update {
                        it.copy(progressMs = player.currentPosition.toLong())
                    }
                }
                delay(250L)
            }
        }
    }

    private fun releasePlayerOnly() {
        progressJob?.cancel()
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun extractTrackMetadata(uri: Uri): TrackItem? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val displayName = queryDisplayName(uri)
            val fallbackTitle = displayName
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: "Audio Track"

            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() } ?: "Local Artist"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() } ?: "Local Library"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val embeddedArt = retriever.embeddedPicture?.let { bytes ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }

            TrackItem(
                id = uri.toString(),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                localArtwork = embeddedArt,
                localUri = uri.toString(),
                source = TrackSource.LOCAL
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
