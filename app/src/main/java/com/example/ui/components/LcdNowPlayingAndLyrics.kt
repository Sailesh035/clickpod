package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.LyricsState
import com.example.data.model.PlaybackState
import com.example.data.model.RepeatMode
import com.example.data.model.TrackItem
import com.example.data.model.TrackSource
import com.example.ui.theme.ClickPodColors
import com.example.ui.theme.LocalLcdPalette

@Composable
fun TrackArtworkThumb(
    track: TrackItem?,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(lcd.surfaceElevated)
            .border(1.dp, lcd.divider, shape),
        contentAlignment = Alignment.Center
    ) {
        when {
            track?.localArtwork != null -> {
                Image(
                    bitmap = track.localArtwork.asImageBitmap(),
                    contentDescription = stringResource(R.string.cd_album_art),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !track?.artworkUrl.isNullOrBlank() -> {
                AsyncImage(
                    model = track?.artworkUrl,
                    contentDescription = stringResource(R.string.cd_album_art),
                    contentScale = ContentScale.Crop,
                    placeholder = painterResource(R.drawable.img_default_album_art_1796303508295),
                    error = painterResource(R.drawable.img_default_album_art_1796303508295),
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Image(
                    painter = painterResource(R.drawable.img_default_album_art_1796303508295),
                    contentDescription = stringResource(R.string.cd_album_art),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun NowPlayingLcdContent(
    playback: PlaybackState,
    scrubMode: Boolean,
    showVolumeOverlay: Boolean,
    compactMode: Boolean,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    val track = playback.currentTrack
    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TrackArtworkThumb(track = null, sizeDp = if (compactMode) 64 else 84)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Nothing Playing",
                    style = MaterialTheme.typography.titleSmall,
                    color = lcd.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Pick a song from Spotify, Downloads, or My Library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = lcd.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val duration = playback.durationMs.coerceAtLeast(1L)
    val progressFraction = (playback.progressMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val artSize = if (compactMode) 68 else 86

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtworkThumb(track = track, sizeDp = artSize)
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val isSpotify = track.source == TrackSource.SPOTIFY
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isSpotify) ClickPodColors.SpotifyEmerald else lcd.highlightTop)
                    )
                    Text(
                        text = if (isSpotify) (playback.activeDeviceName ?: "Spotify") else "Offline Audio",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSpotify) ClickPodColors.SpotifyEmerald else lcd.highlightTop,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = if (compactMode) 13.sp else 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = lcd.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = lcd.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.album,
                    style = MaterialTheme.typography.labelSmall,
                    color = lcd.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactLcdChip(
                    active = playback.shuffleEnabled,
                    onClick = onToggleShuffle,
                    testTag = "now_playing_shuffle_chip"
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = stringResource(R.string.cd_shuffle),
                        tint = if (playback.shuffleEnabled) lcd.onHighlight else lcd.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                CompactLcdChip(
                    active = playback.repeatMode != RepeatMode.OFF,
                    onClick = onCycleRepeat,
                    testTag = "now_playing_repeat_chip"
                ) {
                    Icon(
                        imageVector = if (playback.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = stringResource(R.string.cd_repeat),
                        tint = if (playback.repeatMode != RepeatMode.OFF) lcd.onHighlight else lcd.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(lcd.surfaceElevated)
                    .border(1.dp, lcd.lyricGlow.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("now_playing_lyrics_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lyrics,
                    contentDescription = stringResource(R.string.cd_lyrics_icon),
                    tint = lcd.lyricGlow,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "LYRICS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = lcd.lyricGlow
                )
            }
        }

        if (showVolumeOverlay) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.VolumeUp,
                            contentDescription = null,
                            tint = lcd.highlightTop,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "VOLUME",
                            style = MaterialTheme.typography.labelSmall,
                            color = lcd.textSecondary
                        )
                    }
                    Text(
                        text = "${playback.volumePercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.textPrimary
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                ClassicBarMeter(
                    fraction = playback.volumePercent / 100f,
                    fillColors = listOf(lcd.highlightTop, lcd.highlightBottom)
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (scrubMode) {
                    Slider(
                        value = progressFraction,
                        onValueChange = { onSeekTo((it * duration).toLong()) },
                        colors = SliderDefaults.colors(
                            thumbColor = lcd.lyricGlow,
                            activeTrackColor = lcd.highlightTop,
                            inactiveTrackColor = lcd.divider
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .testTag("now_playing_scrub_slider")
                    )
                } else {
                    ClassicBarMeter(
                        fraction = progressFraction,
                        fillColors = listOf(lcd.highlightTop, lcd.highlightBottom)
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDuration(playback.progressMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.textSecondary
                    )
                    Text(
                        text = if (scrubMode) "SCRUB WHEEL" else "WHEEL: VOL • CENTER: SCRUB",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                        color = if (scrubMode) lcd.lyricGlow else lcd.textMuted
                    )
                    Text(
                        text = "-${formatDuration((duration - playback.progressMs).coerceAtLeast(0L))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun LyricsLcdContent(
    playback: PlaybackState,
    lyricsState: LyricsState,
    activeLineIndex: Int,
    manualScrollIndex: Int?,
    onSeekToTime: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    val track = playback.currentTrack
    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.lyrics_no_track),
                style = MaterialTheme.typography.bodySmall,
                color = lcd.textSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val targetScrollIndex = manualScrollIndex ?: activeLineIndex

    LaunchedEffect(targetScrollIndex, lyricsState) {
        if (lyricsState is LyricsState.Synced && lyricsState.lines.isNotEmpty()) {
            val safe = targetScrollIndex.coerceIn(0, lyricsState.lines.lastIndex)
            listState.animateScrollToItem((safe - 1).coerceAtLeast(0))
        } else if (lyricsState is LyricsState.Plain && manualScrollIndex != null && lyricsState.lines.isNotEmpty()) {
            val safe = manualScrollIndex.coerceIn(0, lyricsState.lines.lastIndex)
            listState.animateScrollToItem(safe)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(lcd.surfaceElevated)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = lcd.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = lcd.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badge = when (lyricsState) {
                    is LyricsState.Synced -> "SYNCED"
                    is LyricsState.Plain -> "PLAIN"
                    is LyricsState.Loading -> "FETCHING"
                    else -> "LRCLIB"
                }
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = if (lyricsState is LyricsState.Synced) lcd.lyricGlow else lcd.textMuted
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRefreshLyrics)
                        .testTag("lyrics_refresh_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh lyrics",
                        tint = lcd.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        when (lyricsState) {
            LyricsState.Idle, LyricsState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = lcd.lyricGlow
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.lyrics_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = lcd.textSecondary
                        )
                    }
                }
            }
            is LyricsState.NotFound -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = lyricsState.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = lcd.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
            is LyricsState.Synced -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("synced_lyrics_list")
                ) {
                    itemsIndexed(lyricsState.lines) { index, line ->
                        val isActive = index == activeLineIndex
                        val isWheelFocused = manualScrollIndex == index
                        val textColor by animateColorAsState(
                            targetValue = when {
                                isActive -> lcd.lyricGlow
                                isWheelFocused -> lcd.textPrimary
                                index < activeLineIndex -> lcd.textMuted
                                else -> lcd.textSecondary
                            },
                            label = "lyric_color"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        isWheelFocused -> lcd.highlightBottom.copy(alpha = 0.25f)
                                        isActive -> lcd.lyricGlow.copy(alpha = 0.14f)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { onSeekToTime(line.timeMs) }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = formatDuration(line.timeMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = if (isActive) lcd.lyricGlow else lcd.textMuted,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = if (isActive) 13.5.sp else 12.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    lineHeight = 16.sp
                                ),
                                color = textColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            is LyricsState.Plain -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("plain_lyrics_list")
                ) {
                    itemsIndexed(lyricsState.lines) { index, line ->
                        val isFocused = manualScrollIndex == index
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal,
                                lineHeight = 16.sp
                            ),
                            color = if (isFocused) lcd.textPrimary else lcd.textSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactLcdChip(
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val lcd = LocalLcdPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) lcd.highlightBottom else lcd.surfaceElevated)
            .border(
                1.dp,
                if (active) lcd.highlightTop else lcd.divider,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ClassicBarMeter(
    fraction: Float,
    fillColors: List<Color>,
    modifier: Modifier = Modifier
) {
    val lcd = LocalLcdPalette.current
    val animated by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f), label = "bar_meter")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(lcd.surfaceElevated)
            .border(1.dp, lcd.divider, RoundedCornerShape(4.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .height(8.dp)
                .background(Brush.horizontalGradient(fillColors))
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
