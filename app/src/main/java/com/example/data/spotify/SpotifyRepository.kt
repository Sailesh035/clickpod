package com.example.data.spotify

import com.example.data.model.AlbumItem
import com.example.data.model.PlaybackState
import com.example.data.model.PlaylistItem
import com.example.data.model.RepeatMode
import com.example.data.model.SpotifyUserProfile
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class SpotifyRepository(
    private val authManager: SpotifyAuthManager
) {
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: SpotifyApiService = Retrofit.Builder()
        .baseUrl("https://api.spotify.com/v1/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(SpotifyApiService::class.java)

    private suspend fun bearerHeader(): String? {
        val token = authManager.getValidAccessToken() ?: return null
        return "Bearer $token"
    }

    suspend fun getProfile(): Result<SpotifyUserProfile> = authorizedCall { auth ->
        api.getCurrentUser(auth)
    }.map { dto ->
        SpotifyUserProfile(
            id = dto.id,
            displayName = dto.displayName?.takeIf { it.isNotBlank() } ?: dto.id,
            product = dto.product
        )
    }

    suspend fun getLikedTracks(): Result<List<TrackItem>> = authorizedCall { auth ->
        api.getSavedTracks(auth)
    }.map { response ->
        response.items.mapNotNull { it.track?.toDomain() }
    }

    suspend fun getPlaylists(): Result<List<PlaylistItem>> = authorizedCall { auth ->
        api.getUserPlaylists(auth)
    }.map { response ->
        response.items.map { dto ->
            PlaylistItem(
                id = dto.id,
                name = dto.name.ifBlank { "Untitled Playlist" },
                ownerName = dto.owner?.displayName ?: "Spotify",
                trackCount = dto.tracks?.total ?: 0,
                artworkUrl = dto.images?.firstOrNull()?.url?.takeIf { it.startsWith("https://") },
                uri = dto.uri
            )
        }
    }

    suspend fun getPlaylistTracks(playlistId: String): Result<List<TrackItem>> = authorizedCall { auth ->
        api.getPlaylistTracks(auth, playlistId)
    }.map { response ->
        response.items.mapNotNull { it.track?.toDomain() }
    }

    suspend fun getSavedAlbums(): Result<List<AlbumItem>> = authorizedCall { auth ->
        api.getSavedAlbums(auth)
    }.map { response ->
        response.items.mapNotNull { wrapper ->
            val album = wrapper.album ?: return@mapNotNull null
            AlbumItem(
                id = album.id,
                name = album.name.ifBlank { "Unknown Album" },
                artist = album.artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
                trackCount = album.totalTracks,
                artworkUrl = album.images.firstOrNull()?.url?.takeIf { it.startsWith("https://") },
                uri = album.uri
            )
        }
    }

    suspend fun getAlbumTracks(album: AlbumItem): Result<List<TrackItem>> = authorizedCall { auth ->
        api.getAlbumTracks(auth, album.id)
    }.map { response ->
        response.items.mapNotNull { dto ->
            val id = dto.id ?: return@mapNotNull null
            TrackItem(
                id = id,
                title = dto.name.ifBlank { "Untitled Track" },
                artist = dto.artists.joinToString(", ") { it.name }.ifBlank { album.artist },
                album = album.name,
                durationMs = dto.durationMs,
                artworkUrl = album.artworkUrl,
                spotifyUri = dto.uri,
                source = TrackSource.SPOTIFY
            )
        }
    }

    suspend fun getRecentlyPlayed(): Result<List<TrackItem>> = authorizedCall { auth ->
        api.getRecentlyPlayed(auth)
    }.map { response ->
        response.items
            .mapNotNull { it.track?.toDomain() }
            .distinctBy { it.id }
    }

    suspend fun searchTracks(query: String): Result<List<TrackItem>> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return Result.success(emptyList())
        return authorizedCall { auth ->
            api.searchTracks(auth, trimmed)
        }.map { response ->
            response.tracks?.items?.mapNotNull { it.toDomain() } ?: emptyList()
        }
    }

    suspend fun getPlaybackState(): Result<PlaybackState?> {
        val auth = bearerHeader() ?: return Result.failure(IllegalStateException("Not connected to Spotify."))
        return runCatching {
            val response = api.getPlaybackState(auth)
            if (response.code() == 204) {
                return@runCatching null
            }
            if (!response.isSuccessful) {
                throw mapSpotifyHttpError(response.code())
            }
            val dto = response.body() ?: return@runCatching null
            val track = dto.item?.toDomain()
            PlaybackState(
                currentTrack = track,
                isPlaying = dto.isPlaying,
                progressMs = dto.progressMs ?: 0L,
                durationMs = track?.durationMs ?: 0L,
                shuffleEnabled = dto.shuffleState,
                repeatMode = when (dto.repeatState) {
                    "track" -> RepeatMode.ONE
                    "context" -> RepeatMode.ALL
                    else -> RepeatMode.OFF
                },
                volumePercent = dto.device?.volumePercent ?: 75,
                activeDeviceName = dto.device?.name,
                source = TrackSource.SPOTIFY
            )
        }
    }

    suspend fun playTrack(trackUri: String, contextUri: String? = null): Result<Unit> =
        authorizedCommand { auth ->
            val payload = if (!contextUri.isNullOrBlank()) {
                SpotifyPlayRequestDto(
                    contextUri = contextUri,
                    offset = SpotifyPlayOffsetDto(uri = trackUri)
                )
            } else {
                SpotifyPlayRequestDto(uris = listOf(trackUri))
            }
            api.startPlayback(auth, payload)
        }

    suspend fun resumePlayback(): Result<Unit> = authorizedCommand { auth ->
        api.startPlayback(auth, null)
    }

    suspend fun pausePlayback(): Result<Unit> = authorizedCommand { auth ->
        api.pausePlayback(auth)
    }

    suspend fun skipNext(): Result<Unit> = authorizedCommand { auth ->
        api.skipToNext(auth)
    }

    suspend fun skipPrevious(): Result<Unit> = authorizedCommand { auth ->
        api.skipToPrevious(auth)
    }

    suspend fun seekTo(positionMs: Long): Result<Unit> = authorizedCommand { auth ->
        api.seekToPosition(auth, positionMs.coerceAtLeast(0L))
    }

    suspend fun setVolume(percent: Int): Result<Unit> = authorizedCommand { auth ->
        api.setVolume(auth, percent.coerceIn(0, 100))
    }

    suspend fun setShuffle(enabled: Boolean): Result<Unit> = authorizedCommand { auth ->
        api.setShuffle(auth, enabled)
    }

    suspend fun setRepeat(mode: RepeatMode): Result<Unit> = authorizedCommand { auth ->
        val state = when (mode) {
            RepeatMode.OFF -> "off"
            RepeatMode.ALL -> "context"
            RepeatMode.ONE -> "track"
        }
        api.setRepeat(auth, state)
    }

    private suspend fun <T> authorizedCall(
        block: suspend (String) -> Response<T>
    ): Result<T> {
        val auth = bearerHeader() ?: return Result.failure(IllegalStateException("Connect Spotify to access your library."))
        return runCatching {
            val response = block(auth)
            if (!response.isSuccessful) {
                throw mapSpotifyHttpError(response.code())
            }
            response.body() ?: throw IllegalStateException("Empty response from Spotify.")
        }
    }

    private suspend fun authorizedCommand(
        block: suspend (String) -> Response<Unit>
    ): Result<Unit> {
        val auth = bearerHeader() ?: return Result.failure(IllegalStateException("Connect Spotify first."))
        return runCatching {
            val response = block(auth)
            if (!response.isSuccessful && response.code() != 204) {
                throw mapSpotifyHttpError(response.code())
            }
        }
    }

    private fun mapSpotifyHttpError(code: Int): IllegalStateException = when (code) {
        401 -> IllegalStateException("Spotify session expired. Please reconnect.")
        403 -> IllegalStateException("Spotify Premium is required for remote playback control.")
        404 -> IllegalStateException("No active Spotify device found. Open Spotify on this device first.")
        429 -> IllegalStateException("Spotify rate limit reached. Try again in a moment.")
        else -> IllegalStateException("Spotify request failed (HTTP $code).")
    }

    private fun SpotifyTrackDto.toDomain(): TrackItem? {
        val trackId = id?.takeIf { it.isNotBlank() } ?: return null
        val imageUrl = album?.images?.firstOrNull()?.url?.takeIf { it.startsWith("https://") }
        return TrackItem(
            id = trackId,
            title = name.ifBlank { "Untitled Track" },
            artist = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
            album = album?.name?.ifBlank { "Unknown Album" } ?: "Unknown Album",
            durationMs = durationMs,
            artworkUrl = imageUrl,
            spotifyUri = uri.takeIf { it.isNotBlank() },
            source = TrackSource.SPOTIFY
        )
    }
}
