package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DisplayMode
import com.example.ui.ClickPodUiState
import com.example.ui.ClickPodViewModel
import com.example.ui.UiEvent
import com.example.ui.components.ClassicLcdViewport
import com.example.ui.components.TactileClickWheel
import com.example.ui.theme.ChassisPalette
import com.example.ui.theme.ClickPodColors
import com.example.ui.theme.ClickPodTheme
import com.example.ui.theme.LocalLcdPalette

class MainActivity : ComponentActivity() {

    private val viewModel: ClickPodViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.handleOAuthIntent(intent)

        setContent {
            ClickPodTheme {
                ClickPodAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLauncherState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleOAuthIntent(intent)
    }
}

@Composable
private fun ClickPodAppRoot(viewModel: ClickPodViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.onLocalAudioFilesPicked(uris)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.onDownloadsFolderPicked(treeUri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.OpenExternalUri -> {
                    val browseIntent = Intent(Intent.ACTION_VIEW, event.uri).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    }
                    runCatching { context.startActivity(browseIntent) }
                }
                is UiEvent.LaunchActivityIntent -> {
                    runCatching { context.startActivity(event.intent) }
                        .onFailure {
                            Toast.makeText(context, event.fallbackMessage, Toast.LENGTH_SHORT).show()
                        }
                }
                UiEvent.LaunchLocalAudioPicker -> {
                    audioPickerLauncher.launch(arrayOf("audio/*"))
                }
                UiEvent.LaunchDownloadsFolderPicker -> {
                    folderPickerLauncher.launch(null)
                }
            }
        }
    }

    BackHandler(enabled = state.canNavigateBack) {
        viewModel.navigateBack()
    }

    val palette = ClickPodColors.chassisFor(state.settings.chassisFinish)

    CompositionLocalProvider(LocalLcdPalette provides palette.lcd) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E1015)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.bodyTop, palette.bodyBottom)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.Center
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                ) {
                    val containerW = maxWidth
                    val containerH = maxHeight
                    val isUltraCompact32 = containerH < 560.dp || containerW < 350.dp
                    val isWideLandscape = containerW >= 600.dp
                    val outerPad = if (isUltraCompact32) 8.dp else 14.dp

                    if (state.settings.displayMode == DisplayMode.FULL_LCD) {
                        FullLcdLayout(
                            state = state,
                            activeLyricIndex = viewModel.currentActiveLyricIndex(),
                            compactMode = isUltraCompact32,
                            palette = palette,
                            viewModel = viewModel,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(outerPad)
                        )
                    } else if (isWideLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(outerPad),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            ClassicLcdViewport(
                                state = state,
                                activeLyricIndex = viewModel.currentActiveLyricIndex(),
                                compactMode = false,
                                onItemTap = viewModel::onListItemTap,
                                onConnectSpotify = viewModel::startSpotifySignIn,
                                onOpenSpotifyApp = viewModel::openSpotifyApp,
                                onImportLocalAudio = viewModel::requestImportLocalFiles,
                                onDownloadUrlChange = viewModel::updateDownloadUrlInput,
                                onStartUrlDownload = viewModel::startUrlAudioDownload,
                                onDeleteDownloadedTrack = viewModel::deleteDownloadedTrack,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSearchSubmit = viewModel::executeSearch,
                                onSeekTo = viewModel::seekTo,
                                onToggleShuffle = viewModel::toggleShuffle,
                                onCycleRepeat = viewModel::cycleRepeat,
                                onOpenLyrics = viewModel::openLyricsScreen,
                                onRefreshLyrics = viewModel::refreshLyrics,
                                onDismissBanner = viewModel::dismissBanner,
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight()
                            )
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                val wheelDiameter = min(containerW * 0.36f, containerH * 0.82f).coerceIn(168.dp, 260.dp)
                                TactileClickWheel(
                                    diameter = wheelDiameter,
                                    palette = palette,
                                    isPlaying = state.playback.isPlaying,
                                    onWheelStep = viewModel::onWheelScroll,
                                    onMenuClick = viewModel::navigateBack,
                                    onCenterClick = viewModel::onCenterPress,
                                    onNextClick = viewModel::skipNext,
                                    onPrevClick = viewModel::skipPrevious,
                                    onPlayPauseClick = viewModel::togglePlayPause
                                )
                            }
                        }
                    } else {
                        val lcdWeight = if (isUltraCompact32) 0.50f else 0.48f
                        val wheelWeight = 1f - lcdWeight
                        val approxWheelSpaceH = (containerH - outerPad * 2) * wheelWeight
                        val availW = containerW - outerPad * 2
                        val wheelDiameter = min(availW * 0.82f, approxWheelSpaceH * 0.88f)
                            .coerceIn(148.dp, 268.dp)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(outerPad),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ClassicLcdViewport(
                                state = state,
                                activeLyricIndex = viewModel.currentActiveLyricIndex(),
                                compactMode = isUltraCompact32,
                                onItemTap = viewModel::onListItemTap,
                                onConnectSpotify = viewModel::startSpotifySignIn,
                                onOpenSpotifyApp = viewModel::openSpotifyApp,
                                onImportLocalAudio = viewModel::requestImportLocalFiles,
                                onDownloadUrlChange = viewModel::updateDownloadUrlInput,
                                onStartUrlDownload = viewModel::startUrlAudioDownload,
                                onDeleteDownloadedTrack = viewModel::deleteDownloadedTrack,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSearchSubmit = viewModel::executeSearch,
                                onSeekTo = viewModel::seekTo,
                                onToggleShuffle = viewModel::toggleShuffle,
                                onCycleRepeat = viewModel::cycleRepeat,
                                onOpenLyrics = viewModel::openLyricsScreen,
                                onRefreshLyrics = viewModel::refreshLyrics,
                                onDismissBanner = viewModel::dismissBanner,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(lcdWeight)
                                    .shadow(6.dp, RoundedCornerShape(14.dp))
                            )

                            Spacer(modifier = Modifier.height(if (isUltraCompact32) 8.dp else 14.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(wheelWeight),
                                contentAlignment = Alignment.Center
                            ) {
                                TactileClickWheel(
                                    diameter = wheelDiameter,
                                    palette = palette,
                                    isPlaying = state.playback.isPlaying,
                                    onWheelStep = viewModel::onWheelScroll,
                                    onMenuClick = viewModel::navigateBack,
                                    onCenterClick = viewModel::onCenterPress,
                                    onNextClick = viewModel::skipNext,
                                    onPrevClick = viewModel::skipPrevious,
                                    onPlayPauseClick = viewModel::togglePlayPause
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullLcdLayout(
    state: ClickPodUiState,
    activeLyricIndex: Int,
    compactMode: Boolean,
    palette: ChassisPalette,
    viewModel: ClickPodViewModel,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClassicLcdViewport(
            state = state,
            activeLyricIndex = activeLyricIndex,
            compactMode = compactMode,
            onItemTap = viewModel::onListItemTap,
            onConnectSpotify = viewModel::startSpotifySignIn,
            onOpenSpotifyApp = viewModel::openSpotifyApp,
            onImportLocalAudio = viewModel::requestImportLocalFiles,
            onDownloadUrlChange = viewModel::updateDownloadUrlInput,
            onStartUrlDownload = viewModel::startUrlAudioDownload,
            onDeleteDownloadedTrack = viewModel::deleteDownloadedTrack,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSearchSubmit = viewModel::executeSearch,
            onSeekTo = viewModel::seekTo,
            onToggleShuffle = viewModel::toggleShuffle,
            onCycleRepeat = viewModel::cycleRepeat,
            onOpenLyrics = viewModel::openLyricsScreen,
            onRefreshLyrics = viewModel::refreshLyrics,
            onDismissBanner = viewModel::dismissBanner,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.wheelSurface)
                .border(1.dp, palette.wheelRim, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockActionButton(
                onClick = viewModel::navigateBack,
                testTag = "dock_menu_button"
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = palette.wheelGlyph,
                    modifier = Modifier.size(20.dp)
                )
            }
            DockActionButton(
                onClick = viewModel::skipPrevious,
                testTag = "dock_prev_button"
            ) {
                Icon(
                    imageVector = Icons.Filled.FastRewind,
                    contentDescription = stringResource(R.string.cd_previous_track),
                    tint = palette.wheelGlyph,
                    modifier = Modifier.size(20.dp)
                )
            }
            DockActionButton(
                onClick = viewModel::togglePlayPause,
                testTag = "dock_play_pause_button"
            ) {
                Icon(
                    imageVector = if (state.playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_pause),
                    tint = palette.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            DockActionButton(
                onClick = viewModel::skipNext,
                testTag = "dock_next_button"
            ) {
                Icon(
                    imageVector = Icons.Filled.FastForward,
                    contentDescription = stringResource(R.string.cd_next_track),
                    tint = palette.wheelGlyph,
                    modifier = Modifier.size(20.dp)
                )
            }
            DockActionButton(
                onClick = viewModel::openLyricsScreen,
                testTag = "dock_lyrics_button"
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = stringResource(R.string.cd_lyrics_icon),
                        tint = palette.wheelGlyph,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = "LRC",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.wheelGlyph
                    )
                }
            }
        }
    }
}

@Composable
private fun DockActionButton(
    onClick: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
