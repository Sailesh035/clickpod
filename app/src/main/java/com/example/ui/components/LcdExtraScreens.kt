package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.ChassisFinish
import com.example.data.model.TrackItem
import com.example.ui.ClickPodUiState
import com.example.ui.theme.ClickPodColors
import com.example.ui.theme.LocalLcdPalette

@Composable
internal fun DownloadsLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit,
    onDeleteTrack: (TrackItem) -> Unit
) {
    val lcd = LocalLcdPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(lcd.surfaceElevated)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SPOTIFY: ${state.spotifyOfflineTrackCount} • FILES: ${state.downloadedEntries.size}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = lcd.lyricGlow
            )
            Text(
                text = "${state.offlineLyricsCount} LRC • ${state.downloadsStorageLabel}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = lcd.textSecondary
            )
        }

        if (state.activeDownload.isDownloading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(lcd.highlightBottom.copy(alpha = 0.22f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.activeDownload.fileName,
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = state.activeDownload.statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = lcd.lyricGlow
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (state.activeDownload.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = lcd.lyricGlow,
                    trackColor = lcd.divider,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(lcd.divider)
        )

        val listState = rememberLazyListState()
        val totalRows = 4 + state.downloadedEntries.size + if (state.offlineLyricsCount > 0) 1 else 0
        LaunchedEffect(state.selectedIndex, totalRows) {
            if (totalRows > 0) {
                val safe = state.selectedIndex.coerceIn(0, totalRows - 1)
                listState.animateScrollToItem((safe - 1).coerceAtLeast(0))
            }
        }

        val actionRows = listOf(
            MenuRowModel(
                title = stringResource(R.string.spotify_sync_offline),
                subtitle = "Cache Spotify playlists & lyrics for offline downloads",
                trailingBadge = if (state.spotifyOfflineTrackCount > 0) "${state.spotifyOfflineTrackCount}" else "SYNC",
                icon = Icons.Filled.CloudSync,
                accentTint = ClickPodColors.SpotifyEmerald,
                showChevron = false
            ),
            MenuRowModel(
                title = stringResource(R.string.downloads_from_url),
                subtitle = "Save direct https:// MP3/FLAC/M4A offline",
                icon = Icons.Filled.Link,
                accentTint = lcd.highlightTop,
                showChevron = true
            ),
            MenuRowModel(
                title = stringResource(R.string.downloads_scan_folder),
                subtitle = "Sync device Downloads or Music folder",
                icon = Icons.Filled.FolderOpen,
                accentTint = ClickPodColors.SpotifyEmerald,
                showChevron = false
            ),
            MenuRowModel(
                title = stringResource(R.string.downloads_save_lyrics),
                subtitle = "Download synced .lrc lyrics offline",
                trailingBadge = "${state.offlineLyricsCount}",
                icon = Icons.Filled.DownloadDone,
                accentTint = lcd.lyricGlow,
                showChevron = false
            )
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("downloads_menu_list")
        ) {
            itemsIndexed(actionRows) { idx, row ->
                LcdMenuRowItem(
                    row = row,
                    isSelected = state.selectedIndex == idx,
                    onClick = { onItemTap(idx) },
                    testTag = "downloads_action_$idx"
                )
            }

            itemsIndexed(state.downloadedEntries) { idx, entry ->
                val rowIndex = 4 + idx
                val isSelected = state.selectedIndex == rowIndex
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
                        .clickable { onItemTap(rowIndex) }
                        .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                        .testTag("downloaded_track_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AudioFile,
                            contentDescription = null,
                            tint = if (isSelected) lcd.onHighlight else lcd.lyricGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.track.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp
                                ),
                                color = if (isSelected) lcd.onHighlight else lcd.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${entry.track.artist} • ${formatDuration(entry.track.durationMs)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                color = if (isSelected) lcd.onHighlight.copy(alpha = 0.85f) else lcd.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { onDeleteTrack(entry.track) }
                            .testTag("delete_download_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete downloaded track",
                            tint = if (isSelected) lcd.onHighlight else ClickPodColors.ErrorRose,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(lcd.divider.copy(alpha = 0.5f))
                )
            }

            if (state.offlineLyricsCount > 0) {
                val clearIndex = 4 + state.downloadedEntries.size
                item {
                    LcdMenuRowItem(
                        row = MenuRowModel(
                            title = stringResource(R.string.downloads_clear_lyrics),
                            icon = Icons.Filled.DeleteOutline,
                            accentTint = ClickPodColors.ErrorRose,
                            showChevron = false
                        ),
                        isSelected = state.selectedIndex == clearIndex,
                        onClick = { onItemTap(clearIndex) },
                        testTag = "downloads_clear_lyrics_row"
                    )
                }
            }
        }
    }
}

@Composable
internal fun DownloadUrlLcdContent(
    state: ClickPodUiState,
    onUrlChange: (String) -> Unit,
    onStartDownload: () -> Unit
) {
    val lcd = LocalLcdPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Save Direct Audio Link Offline",
            style = MaterialTheme.typography.titleSmall,
            color = lcd.textPrimary
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(lcd.surfaceElevated)
                .border(1.dp, lcd.divider, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (state.downloadUrlInput.isEmpty()) {
                    Text(
                        text = stringResource(R.string.downloads_url_hint),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = lcd.textMuted
                    )
                }
                BasicTextField(
                    value = state.downloadUrlInput,
                    onValueChange = onUrlChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = lcd.textPrimary),
                    cursorBrush = SolidColor(lcd.lyricGlow),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onStartDownload() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_url_input")
                )
            }
        }

        Button(
            onClick = onStartDownload,
            enabled = !state.activeDownload.isDownloading,
            colors = ButtonDefaults.buttonColors(
                containerColor = lcd.highlightTop,
                contentColor = lcd.onHighlight
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .testTag("start_url_download_button")
        ) {
            Text(
                text = if (state.activeDownload.isDownloading) {
                    "Downloading ${state.activeDownload.progressPercent}%…"
                } else {
                    "Download to ClickPod"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        if (state.activeDownload.isDownloading) {
            LinearProgressIndicator(
                progress = { (state.activeDownload.progressPercent / 100f).coerceIn(0f, 1f) },
                color = lcd.lyricGlow,
                trackColor = lcd.divider,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }

        Text(
            text = stringResource(R.string.downloads_spotify_note),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 13.sp),
            color = lcd.textMuted
        )
    }
}

@Composable
internal fun AppsLauncherLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit
) {
    val lcd = LocalLcdPalette.current
    if (state.installedApps.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No launchable apps detected.",
                style = MaterialTheme.typography.bodySmall,
                color = lcd.textSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedIndex, state.installedApps.size) {
        val safe = state.selectedIndex.coerceIn(0, state.installedApps.lastIndex)
        listState.animateScrollToItem((safe - 1).coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("apps_launcher_list")
    ) {
        itemsIndexed(state.installedApps) { index, app ->
            LcdMenuRowItem(
                row = MenuRowModel(
                    title = app.label,
                    subtitle = if (app.isSpotify) "Spotify Offline & Streaming" else null,
                    trailingBadge = if (app.isSpotify) "OPEN" else null,
                    icon = if (app.isSpotify) Icons.Filled.GraphicEq else Icons.Filled.Apps,
                    accentTint = if (app.isSpotify) ClickPodColors.SpotifyEmerald else null,
                    showChevron = true
                ),
                isSelected = index == state.selectedIndex,
                onClick = { onItemTap(index) },
                testTag = "launcher_app_$index"
            )
        }
    }
}

@Composable
internal fun ThemePickerLcdContent(
    state: ClickPodUiState,
    onItemTap: (Int) -> Unit
) {
    val lcd = LocalLcdPalette.current
    val themes = ChassisFinish.entries
    val listState = rememberLazyListState()

    LaunchedEffect(state.selectedIndex) {
        val safe = state.selectedIndex.coerceIn(0, themes.lastIndex)
        listState.animateScrollToItem((safe - 1).coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("theme_picker_list")
    ) {
        itemsIndexed(themes) { index, finish ->
            val isSelected = index == state.selectedIndex
            val isActive = finish == state.settings.chassisFinish
            val previewPalette = ClickPodColors.chassisFor(finish)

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
                    .clickable { onItemTap(index) }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("theme_option_$index"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Dual hardware + wheel swatch
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(previewPalette.swatchPreview)
                            .border(1.5.dp, previewPalette.wheelSurface, CircleShape)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = finish.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp
                            ),
                            color = if (isSelected) lcd.onHighlight else lcd.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = finish.subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.5.sp),
                            color = if (isSelected) lcd.onHighlight.copy(alpha = 0.85f) else lcd.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isActive) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Active theme",
                        tint = if (isSelected) lcd.onHighlight else lcd.lyricGlow,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = if (isSelected) lcd.onHighlight else lcd.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(lcd.divider.copy(alpha = 0.5f))
            )
        }
    }
}
