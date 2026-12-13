package com.example.data.spotify

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class SpotifyImageDto(
    val url: String,
    val width: Int? = null,
    val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class SpotifyArtistDto(
    val id: String? = null,
    val name: String = ""
)

@JsonClass(generateAdapter = true)
data class SpotifyAlbumSimpleDto(
    val id: String = "",
    val name: String = "",
    val uri: String = "",
    @Json(name = "total_tracks") val totalTracks: Int = 0,
    val artists: List<SpotifyArtistDto> = emptyList(),
    val images: List<SpotifyImageDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SpotifyTrackDto(
    val id: String? = null,
    val name: String = "",
    val uri: String = "",
    @Json(name = "duration_ms") val durationMs: Long = 0L,
    val artists: List<SpotifyArtistDto> = emptyList(),
    val album: SpotifyAlbumSimpleDto? = null
)

@JsonClass(generateAdapter = true)
data class SavedTrackWrapperDto(
    val track: SpotifyTrackDto? = null
)

@JsonClass(generateAdapter = true)
data class SavedTracksResponseDto(
    val items: List<SavedTrackWrapperDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaylistOwnerDto(
    @Json(name = "display_name") val displayName: String? = null
)

@JsonClass(generateAdapter = true)
data class PlaylistTracksCountDto(
    val total: Int = 0
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistDto(
    val id: String = "",
    val name: String = "",
    val uri: String = "",
    val owner: PlaylistOwnerDto? = null,
    val images: List<SpotifyImageDto>? = null,
    val tracks: PlaylistTracksCountDto? = null
)

@JsonClass(generateAdapter = true)
data class UserPlaylistsResponseDto(
    val items: List<SpotifyPlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaylistTrackItemDto(
    val track: SpotifyTrackDto? = null
)

@JsonClass(generateAdapter = true)
data class PlaylistTracksResponseDto(
    val items: List<PlaylistTrackItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SavedAlbumWrapperDto(
    val album: SpotifyAlbumSimpleDto? = null
)

@JsonClass(generateAdapter = true)
data class SavedAlbumsResponseDto(
    val items: List<SavedAlbumWrapperDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AlbumTracksResponseDto(
    val items: List<SpotifyTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlayHistoryItemDto(
    val track: SpotifyTrackDto? = null
)

@JsonClass(generateAdapter = true)
data class RecentlyPlayedResponseDto(
    val items: List<PlayHistoryItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SpotifyDeviceDto(
    val id: String? = null,
    val name: String? = null,
    @Json(name = "volume_percent") val volumePercent: Int? = null,
    @Json(name = "is_active") val isActive: Boolean = false
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaybackResponseDto(
    val device: SpotifyDeviceDto? = null,
    @Json(name = "shuffle_state") val shuffleState: Boolean = false,
    @Json(name = "repeat_state") val repeatState: String = "off",
    @Json(name = "progress_ms") val progressMs: Long? = 0L,
    @Json(name = "is_playing") val isPlaying: Boolean = false,
    val item: SpotifyTrackDto? = null
)

@JsonClass(generateAdapter = true)
data class SpotifyUserDto(
    val id: String = "",
    @Json(name = "display_name") val displayName: String? = null,
    val product: String? = null
)

@JsonClass(generateAdapter = true)
data class SearchTracksPageDto(
    val items: List<SpotifyTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SpotifySearchResponseDto(
    val tracks: SearchTracksPageDto? = null
)

@JsonClass(generateAdapter = true)
data class SpotifyPlayRequestDto(
    @Json(name = "context_uri") val contextUri: String? = null,
    val uris: List<String>? = null,
    val offset: SpotifyPlayOffsetDto? = null,
    @Json(name = "position_ms") val positionMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class SpotifyPlayOffsetDto(
    val uri: String? = null,
    val position: Int? = null
)

interface SpotifyApiService {

    @GET("me")
    suspend fun getCurrentUser(
        @Header("Authorization") authHeader: String
    ): Response<SpotifyUserDto>

    @GET("me/tracks")
    suspend fun getSavedTracks(
        @Header("Authorization") authHeader: String,
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): Response<SavedTracksResponseDto>

    @GET("me/playlists")
    suspend fun getUserPlaylists(
        @Header("Authorization") authHeader: String,
        @Query("limit") limit: Int = 50
    ): Response<UserPlaylistsResponseDto>

    @GET("playlists/{playlist_id}/tracks")
    suspend fun getPlaylistTracks(
        @Header("Authorization") authHeader: String,
        @Path("playlist_id") playlistId: String,
        @Query("limit") limit: Int = 50
    ): Response<PlaylistTracksResponseDto>

    @GET("me/albums")
    suspend fun getSavedAlbums(
        @Header("Authorization") authHeader: String,
        @Query("limit") limit: Int = 50
    ): Response<SavedAlbumsResponseDto>

    @GET("albums/{album_id}/tracks")
    suspend fun getAlbumTracks(
        @Header("Authorization") authHeader: String,
        @Path("album_id") albumId: String,
        @Query("limit") limit: Int = 50
    ): Response<AlbumTracksResponseDto>

    @GET("me/player/recently-played")
    suspend fun getRecentlyPlayed(
        @Header("Authorization") authHeader: String,
        @Query("limit") limit: Int = 30
    ): Response<RecentlyPlayedResponseDto>

    @GET("me/player")
    suspend fun getPlaybackState(
        @Header("Authorization") authHeader: String
    ): Response<SpotifyPlaybackResponseDto>

    @GET("search")
    suspend fun searchTracks(
        @Header("Authorization") authHeader: String,
        @Query("q") query: String,
        @Query("type") type: String = "track",
        @Query("limit") limit: Int = 25
    ): Response<SpotifySearchResponseDto>

    @PUT("me/player/play")
    suspend fun startPlayback(
        @Header("Authorization") authHeader: String,
        @Body body: SpotifyPlayRequestDto? = null
    ): Response<Unit>

    @PUT("me/player/pause")
    suspend fun pausePlayback(
        @Header("Authorization") authHeader: String
    ): Response<Unit>

    @POST("me/player/next")
    suspend fun skipToNext(
        @Header("Authorization") authHeader: String
    ): Response<Unit>

    @POST("me/player/previous")
    suspend fun skipToPrevious(
        @Header("Authorization") authHeader: String
    ): Response<Unit>

    @PUT("me/player/seek")
    suspend fun seekToPosition(
        @Header("Authorization") authHeader: String,
        @Query("position_ms") positionMs: Long
    ): Response<Unit>

    @PUT("me/player/volume")
    suspend fun setVolume(
        @Header("Authorization") authHeader: String,
        @Query("volume_percent") volumePercent: Int
    ): Response<Unit>

    @PUT("me/player/shuffle")
    suspend fun setShuffle(
        @Header("Authorization") authHeader: String,
        @Query("state") state: Boolean
    ): Response<Unit>

    @PUT("me/player/repeat")
    suspend fun setRepeat(
        @Header("Authorization") authHeader: String,
        @Query("state") state: String
    ): Response<Unit>
}
