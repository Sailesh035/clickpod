package com.example.data.lyrics

import android.content.Context
import com.example.data.model.LyricLine
import com.example.data.model.LyricsState
import com.example.data.model.TrackItem
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class LrcLibTrackDto(
    val id: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean? = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

interface LrcLibApiService {
    @GET("api/get")
    suspend fun getLyrics(
        @Header("User-Agent") userAgent: String = "ClickPod/1.0",
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String,
        @Query("album_name") albumName: String? = null,
        @Query("duration") durationSeconds: Int? = null
    ): Response<LrcLibTrackDto>

    @GET("api/search")
    suspend fun searchLyrics(
        @Header("User-Agent") userAgent: String = "ClickPod/1.0",
        @Query("q") query: String
    ): Response<List<LrcLibTrackDto>>
}

class LyricsRepository(private val context: Context) {

    private val lyricsCacheDir: File
        get() = File(context.filesDir, "lyrics_cache").apply { mkdirs() }

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: LrcLibApiService = Retrofit.Builder()
        .baseUrl("https://lrclib.net/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(LrcLibApiService::class.java)

    private val memoryCache = mutableMapOf<String, LyricsState>()

    fun trackKeyFor(track: TrackItem): String = "${track.artist.lowercase()}|${track.title.lowercase()}"

    fun isSavedOffline(track: TrackItem): Boolean {
        val file = safeCacheFile(trackKeyFor(track)) ?: return false
        return file.exists() && file.length() > 0L
    }

    fun offlineLyricsCount(): Int {
        return lyricsCacheDir.listFiles().orEmpty().count { it.isFile && it.name.endsWith(".lrc") }
    }

    suspend fun fetchLyrics(track: TrackItem, forceNetwork: Boolean = false): LyricsState {
        val key = trackKeyFor(track)
        if (!forceNetwork) {
            memoryCache[key]?.let { return it }
            readFromDiskCache(key)?.let { cached ->
                memoryCache[key] = cached
                return cached
            }
        }

        val cleanTitle = stripTitleDecorations(track.title)
        val primaryArtist = track.artist.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
        val durationSec = (track.durationMs / 1000L).toInt().takeIf { it > 0 }

        val resolved = runCatching {
            val direct = api.getLyrics(
                trackName = cleanTitle,
                artistName = primaryArtist.ifBlank { track.artist },
                albumName = track.album.takeIf { it.isNotBlank() && it != "Unknown Album" && it != "Downloads" },
                durationSeconds = durationSec
            )
            val dto = if (direct.isSuccessful && direct.body() != null) {
                direct.body()
            } else {
                val searchQuery = "$cleanTitle $primaryArtist".trim()
                val searchResp = api.searchLyrics(query = searchQuery)
                searchResp.body()?.firstOrNull {
                    !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
                }
            }

            if (dto != null) {
                val parsed = parseDto(dto, key)
                if (parsed is LyricsState.Synced || parsed is LyricsState.Plain) {
                    writeToDiskCache(key, dto)
                }
                parsed
            } else {
                LyricsState.NotFound("No lyrics found for \"${track.title}\".", key)
            }
        }.getOrElse {
            readFromDiskCache(key)
                ?: LyricsState.NotFound("Offline or unable to reach LRCLIB lyrics server.", key)
        }

        if (resolved is LyricsState.Synced || resolved is LyricsState.Plain) {
            memoryCache[key] = resolved
        }
        return resolved
    }

    suspend fun downloadLyricsBatch(tracks: List<TrackItem>): Int {
        var saved = 0
        for (track in tracks) {
            val state = fetchLyrics(track, forceNetwork = false)
            if (state is LyricsState.Synced || state is LyricsState.Plain) {
                saved++
            }
        }
        return saved
    }

    suspend fun clearOfflineLyricsCache() = withContext(Dispatchers.IO) {
        memoryCache.clear()
        lyricsCacheDir.listFiles().orEmpty().forEach { it.delete() }
    }

    private suspend fun writeToDiskCache(key: String, dto: LrcLibTrackDto) = withContext(Dispatchers.IO) {
        val file = safeCacheFile(key) ?: return@withContext
        val content = when {
            !dto.syncedLyrics.isNullOrBlank() -> "SYNCED\n${dto.syncedLyrics}"
            !dto.plainLyrics.isNullOrBlank() -> "PLAIN\n${dto.plainLyrics}"
            else -> return@withContext
        }
        runCatching { file.writeText(content, Charsets.UTF_8) }
    }

    private suspend fun readFromDiskCache(key: String): LyricsState? = withContext(Dispatchers.IO) {
        val file = safeCacheFile(key) ?: return@withContext null
        if (!file.exists()) return@withContext null
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val mode = raw.substringBefore('\n')
            val body = raw.substringAfter('\n', "")
            when (mode) {
                "SYNCED" -> {
                    val lines = parseLrcTimestamped(body)
                    if (lines.isNotEmpty()) LyricsState.Synced(lines, key) else null
                }
                "PLAIN" -> {
                    val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (lines.isNotEmpty()) LyricsState.Plain(lines, key) else null
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun safeCacheFile(key: String): File? {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val dir = lyricsCacheDir
        val dirCanonical = dir.canonicalPath + File.separator
        val file = File(dir, "$digest.lrc")
        return if (file.canonicalPath.startsWith(dirCanonical)) file else null
    }

    private fun parseDto(dto: LrcLibTrackDto, key: String): LyricsState {
        if (dto.instrumental == true && dto.syncedLyrics.isNullOrBlank() && dto.plainLyrics.isNullOrBlank()) {
            return LyricsState.NotFound("Instrumental track — no lyrics.", key)
        }
        val synced = dto.syncedLyrics
        if (!synced.isNullOrBlank()) {
            val parsed = parseLrcTimestamped(synced)
            if (parsed.isNotEmpty()) {
                return LyricsState.Synced(parsed, key)
            }
        }
        val plain = dto.plainLyrics
        if (!plain.isNullOrBlank()) {
            val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                return LyricsState.Plain(lines, key)
            }
        }
        return LyricsState.NotFound("No lyrics available for this track.", key)
    }

    companion object {
        private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]\s*(.*)""")

        fun parseLrcTimestamped(lrcContent: String): List<LyricLine> {
            val result = mutableListOf<LyricLine>()
            lrcContent.lineSequence().forEach { rawLine ->
                val match = LRC_LINE_REGEX.find(rawLine.trim()) ?: return@forEach
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    result.add(LyricLine(timeMs = minutes * 60_000L + seconds * 1000L + millis, text = text))
                }
            }
            return result.sortedBy { it.timeMs }
        }

        private fun stripTitleDecorations(title: String): String {
            return title
                .replace(Regex("""\s*\((?:feat\.|ft\.|Remastered|Deluxe|Radio Edit)[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*-\s*(?:Remastered|Radio Edit|Single Version).*$""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { title }
        }
    }
}
