package com.example.data.spotify

import android.content.Context
import com.example.data.model.AlbumItem
import com.example.data.model.PlaylistItem
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@JsonClass(generateAdapter = true)
data class CachedTrackDto(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String? = null,
    val spotifyUri: String? = null
)

@JsonClass(generateAdapter = true)
data class CachedPlaylistDto(
    val id: String,
    val name: String,
    val ownerName: String,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val uri: String,
    val tracks: List<CachedTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CachedAlbumDto(
    val id: String,
    val name: String,
    val artist: String,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val uri: String,
    val tracks: List<CachedTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SpotifyOfflineSnapshot(
    val syncedAtMs: Long = 0L,
    val likedTracks: List<CachedTrackDto> = emptyList(),
    val playlists: List<CachedPlaylistDto> = emptyList(),
    val albums: List<CachedAlbumDto> = emptyList(),
    val recentTracks: List<CachedTrackDto> = emptyList()
)

class SpotifyOfflineCache(private val context: Context) {

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(SpotifyOfflineSnapshot::class.java)

    private val cacheFile: File
        get() = File(context.filesDir, "spotify_offline_snapshot.json")

    suspend fun loadSnapshot(): SpotifyOfflineSnapshot = withContext(Dispatchers.IO) {
        val file = cacheFile
        if (!file.exists()) return@withContext SpotifyOfflineSnapshot()
        runCatching {
            adapter.fromJson(file.readText(Charsets.UTF_8)) ?: SpotifyOfflineSnapshot()
        }.getOrDefault(SpotifyOfflineSnapshot())
    }

    suspend fun saveSnapshot(snapshot: SpotifyOfflineSnapshot) = withContext(Dispatchers.IO) {
        runCatching {
            val file = cacheFile
            val parentCanonical = context.filesDir.canonicalPath + File.separator
            if (!file.canonicalPath.startsWith(parentCanonical)) return@runCatching
            file.writeText(adapter.toJson(snapshot), Charsets.UTF_8)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { cacheFile.delete() }
    }

    companion object {
        fun TrackItem.toCachedDto(): CachedTrackDto = CachedTrackDto(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            spotifyUri = spotifyUri
        )

        fun CachedTrackDto.toDomainTrack(): TrackItem = TrackItem(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = artworkUrl?.takeIf { it.startsWith("https://") },
            spotifyUri = spotifyUri,
            source = TrackSource.SPOTIFY
        )

        fun PlaylistItem.toCachedDto(tracks: List<TrackItem>): CachedPlaylistDto = CachedPlaylistDto(
            id = id,
            name = name,
            ownerName = ownerName,
            trackCount = trackCount,
            artworkUrl = artworkUrl,
            uri = uri,
            tracks = tracks.map { it.toCachedDto() }
        )

        fun CachedPlaylistDto.toDomainPlaylist(): PlaylistItem = PlaylistItem(
            id = id,
            name = name,
            ownerName = ownerName,
            trackCount = trackCount,
            artworkUrl = artworkUrl?.takeIf { it.startsWith("https://") },
            uri = uri
        )

        fun AlbumItem.toCachedDto(tracks: List<TrackItem>): CachedAlbumDto = CachedAlbumDto(
            id = id,
            name = name,
            artist = artist,
            trackCount = trackCount,
            artworkUrl = artworkUrl,
            uri = uri,
            tracks = tracks.map { it.toCachedDto() }
        )

        fun CachedAlbumDto.toDomainAlbum(): AlbumItem = AlbumItem(
            id = id,
            name = name,
            artist = artist,
            trackCount = trackCount,
            artworkUrl = artworkUrl?.takeIf { it.startsWith("https://") },
            uri = uri
        )
    }
}
