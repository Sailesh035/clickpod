package com.example.data.local

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ActiveDownloadState(
    val isDownloading: Boolean = false,
    val fileName: String = "",
    val progressPercent: Int = 0,
    val statusText: String = ""
)

data class DownloadedAudioEntry(
    val track: TrackItem,
    val fileSizeBytes: Long,
    val isManagedAppFile: Boolean
)

class OfflineDownloadManager(private val context: Context) {

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 100L * 1024L * 1024L // 100 MB cap
        private const val MAX_REDIRECTS = 3
        private val ALLOWED_EXTENSIONS = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus")
    }

    private val downloadsDir: File
        get() = File(context.filesDir, "downloads").apply { mkdirs() }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _downloadState = MutableStateFlow(ActiveDownloadState())
    val downloadState: StateFlow<ActiveDownloadState> = _downloadState.asStateFlow()

    suspend fun listManagedDownloads(): List<DownloadedAudioEntry> = withContext(Dispatchers.IO) {
        val dir = downloadsDir
        val dirCanonical = dir.canonicalPath + File.separator
        val files = dir.listFiles().orEmpty()
            .filter { it.isFile && it.canonicalPath.startsWith(dirCanonical) }
            .sortedByDescending { it.lastModified() }

        files.mapNotNull { file ->
            val track = extractTrackFromFile(file) ?: return@mapNotNull null
            DownloadedAudioEntry(
                track = track,
                fileSizeBytes = file.length(),
                isManagedAppFile = true
            )
        }
    }

    suspend fun downloadAudioFromUrl(rawUrl: String): Result<TrackItem> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val initialUrl = trimmed.toHttpUrlOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// audio URL."))

        _downloadState.value = ActiveDownloadState(
            isDownloading = true,
            fileName = initialUrl.pathSegments.lastOrNull().orEmpty().ifBlank { "audio" },
            progressPercent = 0,
            statusText = "Connecting…"
        )

        var tempFile: File? = null
        try {
            var currentUrl = initialUrl
            var redirectCount = 0
            var response: okhttp3.Response? = null

            while (true) {
                validatePublicHttpsUrl(currentUrl)
                val req = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", "ClickPod/1.0")
                    .get()
                    .build()

                val resp = httpClient.newCall(req).execute()
                if (resp.isRedirect) {
                    val location = resp.header("Location")
                    resp.close()
                    if (location.isNullOrBlank() || redirectCount >= MAX_REDIRECTS) {
                        throw IllegalStateException("Too many or invalid redirects.")
                    }
                    currentUrl = currentUrl.resolve(location)
                        ?: throw IllegalArgumentException("Invalid redirect target.")
                    redirectCount++
                } else {
                    response = resp
                    break
                }
            }

            response!!.use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${resp.code}).")
                }

                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val rawLastSegment = currentUrl.pathSegments.lastOrNull().orEmpty()
                val extFromUrl = rawLastSegment.substringAfterLast('.', "").lowercase()
                val ext = resolveAudioExtension(contentType, extFromUrl)
                    ?: throw IllegalArgumentException("URL does not point to a supported audio file (MP3, M4A, FLAC, WAV, OGG).")

                val body = resp.body ?: throw IllegalStateException("Empty download response.")
                val totalBytes = body.contentLength()
                if (totalBytes > MAX_DOWNLOAD_BYTES) {
                    throw IllegalArgumentException("Audio file exceeds the 100 MB limit.")
                }

                val safeBaseName = sanitizeBaseName(rawLastSegment.substringBeforeLast('.'))
                    .ifBlank { "track" }
                val finalName = "${safeBaseName}_${UUID.randomUUID().toString().take(8)}.$ext"
                val dir = downloadsDir
                val dirCanonical = dir.canonicalPath + File.separator
                val targetFile = File(dir, finalName)
                if (!targetFile.canonicalPath.startsWith(dirCanonical)) {
                    throw SecurityException("Invalid download file path.")
                }
                tempFile = File(dir, "$finalName.part")
                if (!tempFile!!.canonicalPath.startsWith(dirCanonical)) {
                    throw SecurityException("Invalid temporary file path.")
                }

                var downloadedBytes = 0L
                val buffer = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(tempFile!!).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            downloadedBytes += read
                            if (downloadedBytes > MAX_DOWNLOAD_BYTES) {
                                throw IllegalArgumentException("Download exceeded 100 MB limit.")
                            }
                            output.write(buffer, 0, read)
                            val pct = if (totalBytes > 0L) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                50
                            }
                            _downloadState.value = ActiveDownloadState(
                                isDownloading = true,
                                fileName = "$safeBaseName.$ext",
                                progressPercent = pct,
                                statusText = if (totalBytes > 0L) "$pct% (${formatBytes(downloadedBytes)})" else formatBytes(downloadedBytes)
                            )
                        }
                    }
                }

                if (!tempFile!!.renameTo(targetFile)) {
                    tempFile!!.copyTo(targetFile, overwrite = true)
                    tempFile!!.delete()
                }
                tempFile = null

                val track = extractTrackFromFile(targetFile)
                    ?: throw IllegalStateException("Saved file is not a valid playable audio track.")
                Result.success(track)
            }
        } catch (e: Exception) {
            tempFile?.delete()
            Result.failure(e)
        } finally {
            _downloadState.value = ActiveDownloadState(isDownloading = false)
        }
    }

    suspend fun deleteManagedDownload(track: TrackItem): Boolean = withContext(Dispatchers.IO) {
        val rawUri = track.localUri ?: return@withContext false
        val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return@withContext false
        if (uri.scheme != "file" || uri.path.isNullOrBlank()) return@withContext false
        val target = File(uri.path!!)
        val dirCanonical = downloadsDir.canonicalPath + File.separator
        if (!target.canonicalPath.startsWith(dirCanonical)) return@withContext false
        target.exists() && target.delete()
    }

    fun persistTreePermission(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    suspend fun scanAudioUrisFromFolder(treeUri: Uri): List<String> = withContext(Dispatchers.IO) {
        if (treeUri.scheme != "content") return@withContext emptyList()
        val result = mutableListOf<String>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext emptyList()

        fun walkFolder(docId: String, depth: Int) {
            if (depth > 3 || result.size >= 250) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext() && result.size < 250) {
                        val childId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1).orEmpty()
                        val mime = cursor.getString(2).orEmpty().lowercase()
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walkFolder(childId, depth + 1)
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (mime.startsWith("audio/") || ext in ALLOWED_EXTENSIONS) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                result.add(docUri.toString())
                            }
                        }
                    }
                }
            }
        }

        walkFolder(rootDocId, 0)
        result
    }

    fun totalManagedBytes(): Long {
        return downloadsDir.listFiles().orEmpty()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun validatePublicHttpsUrl(url: okhttp3.HttpUrl) {
        if (!url.isHttps) {
            throw SecurityException("Only secure https:// audio links are supported.")
        }
        val host = url.host.lowercase()
        if (host.isBlank() || host == "localhost" || host.endsWith(".local")) {
            throw SecurityException("Local or private network hosts are not allowed.")
        }
        val addresses = InetAddress.getAllByName(host)
        if (addresses.isEmpty()) {
            throw IllegalArgumentException("Could not resolve host.")
        }
        for (addr in addresses) {
            if (isDisallowedAddress(addr)) {
                throw SecurityException("Downloads from private or loopback IP addresses are blocked.")
            }
        }
    }

    private fun isDisallowedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8, 169.254.0.0/16, 172.16.0.0/12, 192.168.0.0/16
            if (b0 == 10 || b0 == 127 || b0 == 0) return true
            if (b0 == 169 && b1 == 254) return true
            if (b0 == 172 && b1 in 16..31) return true
            if (b0 == 192 && b1 == 168) return true
            if (b0 == 100 && b1 in 64..127) return true
        } else if (addr is Inet6Address && bytes.size == 16) {
            val firstByte = bytes[0].toInt() and 0xFF
            // fc00::/7 Unique Local Addresses
            if ((firstByte and 0xFE) == 0xFC) return true
        }
        return false
    }

    private fun resolveAudioExtension(contentType: String, extFromUrl: String): String? {
        if (extFromUrl in ALLOWED_EXTENSIONS) return extFromUrl
        return when {
            contentType.contains("mpeg") || contentType.contains("mp3") -> "mp3"
            contentType.contains("mp4") || contentType.contains("m4a") || contentType.contains("aac") -> "m4a"
            contentType.contains("flac") -> "flac"
            contentType.contains("wav") || contentType.contains("x-wav") -> "wav"
            contentType.contains("ogg") || contentType.contains("opus") -> "ogg"
            contentType.startsWith("audio/") -> "mp3"
            else -> null
        }
    }

    private fun sanitizeBaseName(name: String): String {
        return name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .take(40)
    }

    private fun extractTrackFromFile(file: File): TrackItem? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val fallbackTitle = file.nameWithoutExtension
                .replace(Regex("_[a-f0-9]{8}$"), "")
                .replace('_', ' ')
                .ifBlank { "Downloaded Track" }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() } ?: "Offline Download"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() } ?: "Downloads"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val art = retriever.embeddedPicture?.let { bytes ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
            val fileUri = Uri.fromFile(file).toString()
            TrackItem(
                id = fileUri,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                localArtwork = art,
                localUri = fileUri,
                source = TrackSource.LOCAL
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
        }
    }
}
