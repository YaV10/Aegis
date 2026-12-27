package com.thor.silkoverlay.ui.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaMetadata
import com.thor.silkoverlay.R
import com.thor.silkoverlay.music.MusicBrowseItem
import com.thor.silkoverlay.music.MusicConnectionState
import com.thor.silkoverlay.music.MusicFormatters
import com.thor.silkoverlay.music.MusicPlaybackState
import com.thor.silkoverlay.music.MusicRepeatMode
import com.thor.silkoverlay.music.MusicTabNav
import com.thor.silkoverlay.music.SquareMusicController
import com.thor.silkoverlay.ui.components.cocoonBevelSurface
import com.thor.silkoverlay.ui.theme.CocoonTheme
import com.thor.silkoverlay.ui.theme.PoppinsFamily

/**
 * 1/3 Music mini-panel displayed next to the 2/3 Game vignette on the `En cours` tab
 * whenever music is active (`state.music.hasActiveTrack`).
 */
@Composable
fun ActiveMusicMiniPanel(
    music: MusicPlaybackState,
    artworkBitmap: ImageBitmap?,
    isCompactSingleScreen: Boolean,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenMusicTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val hasArt = artworkBitmap != null
    val textPrimary = if (hasArt) Color(0xFFFAFAFA) else palette.textPrimary
    val textMuted = if (hasArt) Color(0xCCFAFAFA) else palette.textMuted
    val progress = MusicFormatters.progressFraction(music.positionMs, music.durationMs)
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = if (isCompactSingleScreen) 24.dp else 26.dp,
                elevation = 16.dp,
                backgroundBrush = palette.panelBrush,
                highlightOverride = if (hasArt) Color(0x50FFFFFF) else null,
                shadowOverride = Color(0xAA0A0A0C)
            )
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = onOpenMusicTab
            )
    ) {
        if (artworkBitmap != null) {
            Image(
                bitmap = artworkBitmap,
                contentDescription = music.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.36f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xCC0D0F14),
                            0.55f to Color(0xD80B0D12),
                            1f to Color(0xF0090B0F)
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            listOf(
                                palette.accentStart.copy(alpha = if (palette.isDark) 0.22f else 0.20f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (isCompactSingleScreen) 13.dp else 15.dp,
                    vertical = if (isCompactSingleScreen) 11.dp else 14.dp
                ),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top badges: status + source
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (hasArt) Color(0x99101217) else palette.pillIdleBg)
                        .border(
                            1.dp,
                            if (hasArt) Color(0x33FFFFFF) else palette.divider,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (music.isPlaying) palette.accentStart else textMuted)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (music.isPlaying) stringResource(R.string.music_status_playing) else stringResource(R.string.music_status_paused),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            letterSpacing = 0.5.sp,
                            color = textPrimary,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = music.sourceLabel,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp,
                    color = palette.accentStart,
                    maxLines = 1
                )
            }

            // Center artwork + title/artist
            if (isCompactSingleScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AlbumArtThumbnail(
                        bitmap = artworkBitmap,
                        sizeDp = 52,
                        cornerDp = 12,
                        iconSizeDp = 24
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = music.title.ifBlank { stringResource(R.string.ov_tab_music) },
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            lineHeight = 15.sp,
                            color = textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (music.artist.isNotBlank()) {
                            Text(
                                text = music.artist,
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.sp,
                                color = textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AlbumArtThumbnail(
                        bitmap = artworkBitmap,
                        sizeDp = 96,
                        cornerDp = 18,
                        iconSizeDp = 40
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = music.title.ifBlank { stringResource(R.string.ov_tab_music) },
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            lineHeight = 17.sp,
                            color = textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (music.artist.isNotBlank()) {
                            Text(
                                text = music.artist,
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                color = textMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Progress bar + timestamps + mini transport
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isCompactSingleScreen) 5.dp else 7.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (hasArt) Color(0x45FFFFFF) else palette.insetFill)
                    ) {
                        if (progress > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progress)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accentBrush)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = MusicFormatters.formatTrackTime(music.positionMs),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 8.5.sp,
                            color = textMuted
                        )
                        Text(
                            text = if (music.durationMs > 0L) {
                                MusicFormatters.formatTrackTime(music.durationMs)
                            } else "--:--",
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 8.5.sp,
                            color = textMuted
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniTransportCircle(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.music_prev_cd),
                        sizeDp = if (isCompactSingleScreen) 28 else 32,
                        iconDp = if (isCompactSingleScreen) 16 else 18,
                        isPrimary = false,
                        onDarkArt = hasArt,
                        onClick = onPrevious
                    )
                    Spacer(modifier = Modifier.width(if (isCompactSingleScreen) 10.dp else 12.dp))
                    MiniTransportCircle(
                        icon = if (music.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (music.isPlaying) stringResource(R.string.music_pause_cd) else stringResource(R.string.music_play_cd),
                        sizeDp = if (isCompactSingleScreen) 34 else 38,
                        iconDp = if (isCompactSingleScreen) 20 else 22,
                        isPrimary = true,
                        onDarkArt = hasArt,
                        onClick = onTogglePlayPause
                    )
                    Spacer(modifier = Modifier.width(if (isCompactSingleScreen) 10.dp else 12.dp))
                    MiniTransportCircle(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.music_next_cd),
                        sizeDp = if (isCompactSingleScreen) 28 else 32,
                        iconDp = if (isCompactSingleScreen) 16 else 18,
                        isPrimary = false,
                        onDarkArt = hasArt,
                        onClick = onNext
                    )
                }
            }
        }
    }
}

/**
 * Top Screen (`Display 0`, 756×300 dp) cinematic Now-Playing showcase when `selectedTab == MUSIC`.
 */
@Composable
fun ShowcaseMusicNowPlayingCard(
    music: MusicPlaybackState,
    artworkBitmap: ImageBitmap?,
    focusedBrowseItem: MusicBrowseItem?,
    focusedBrowseArtwork: ImageBitmap?,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val displayArt = if (music.hasActiveTrack) artworkBitmap else (focusedBrowseArtwork ?: artworkBitmap)
    val hasArt = displayArt != null
    val textPrimary = if (hasArt) Color(0xFFFAFAFA) else palette.textPrimary
    val textMuted = if (hasArt) Color(0xCCFAFAFA) else palette.textMuted
    val progress = MusicFormatters.progressFraction(music.positionMs, music.durationMs)
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .cocoonBevelSurface(
                cornerRadius = 26.dp,
                elevation = 18.dp,
                backgroundBrush = palette.panelBrush,
                highlightOverride = if (hasArt) Color(0x55FFFFFF) else null,
                shadowOverride = Color(0xAA0A0A0C)
            )
            .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
    ) {
        if (displayArt != null) {
            Image(
                bitmap = displayArt,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.45f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xEB0B0D12),
                            0.55f to Color(0xC80D1016),
                            1f to Color(0x9E0B0D12)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x30090B0E),
                            0.5f to Color.Transparent,
                            1f to Color(0xCF090B0E)
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            listOf(
                                palette.accentStart.copy(alpha = if (palette.isDark) 0.22f else 0.18f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            AlbumArtThumbnail(
                bitmap = displayArt,
                sizeDp = 188,
                cornerDp = 22,
                iconSizeDp = 72
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Badges row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val statusText = when {
                        music.isBuffering -> stringResource(R.string.music_status_loading)
                        music.isPlaying -> stringResource(R.string.music_status_now_playing)
                        music.hasActiveTrack -> stringResource(R.string.music_status_in_pause)
                        music.connectionState == MusicConnectionState.NOT_INSTALLED -> stringResource(R.string.music_status_absent)
                        music.connectionState == MusicConnectionState.CONNECTING -> stringResource(R.string.music_status_connecting)
                        else -> stringResource(R.string.music_status_ready)
                    }
                    ShowcaseMusicPill(
                        text = statusText,
                        dotColor = when {
                            music.isPlaying -> palette.accentStart
                            music.hasActiveTrack -> Color(0xCCFFFFFF)
                            else -> palette.accentEnd
                        },
                        onDarkArt = hasArt
                    )
                    ShowcaseMusicPill(
                        text = music.sourceLabel,
                        textColor = if (hasArt) Color(0xFFFAFAFA) else palette.accentStart,
                        onDarkArt = hasArt
                    )
                    if (music.queueSize > 0 && music.queueIndex >= 0) {
                        ShowcaseMusicPill(
                            text = "${music.queueIndex + 1} / ${music.queueSize}",
                            textColor = textMuted,
                            onDarkArt = hasArt
                        )
                    }
                }

                // Title / Artist / Album
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val title = when {
                        music.hasActiveTrack -> music.title
                        focusedBrowseItem != null -> focusedBrowseItem.title
                        music.connectionState == MusicConnectionState.NOT_INSTALLED -> stringResource(R.string.music_not_installed_title)
                        else -> stringResource(R.string.music_no_track)
                    }
                    val subtitle = when {
                        music.hasActiveTrack -> music.artist.ifBlank { music.sourceLabel }
                        focusedBrowseItem != null -> focusedBrowseItem.subtitle
                        music.connectionState == MusicConnectionState.NOT_INSTALLED ->
                            stringResource(R.string.music_not_installed_sub)
                        else -> stringResource(R.string.music_pick_track_hint)
                    }
                    Text(
                        text = title,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        lineHeight = 29.sp,
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (music.hasActiveTrack && music.album.isNotBlank()) {
                        Text(
                            text = music.album,
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = textMuted.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Progress + Up next / modes
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (music.hasActiveTrack) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (hasArt) Color(0x45FFFFFF) else palette.insetFill)
                            ) {
                                if (progress > 0.005f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progress)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(palette.accentBrush)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = MusicFormatters.formatTrackTime(music.positionMs),
                                    fontFamily = PoppinsFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.5.sp,
                                    color = textPrimary
                                )
                                Text(
                                    text = if (music.durationMs > 0L) {
                                        MusicFormatters.formatTrackTime(music.durationMs)
                                    } else "--:--",
                                    fontFamily = PoppinsFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 10.5.sp,
                                    color = textMuted
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!music.upNextTitle.isNullOrBlank()) {
                            ShowcaseMusicPill(
                                text = stringResource(R.string.music_up_next, music.upNextTitle),
                                textColor = textPrimary,
                                onDarkArt = hasArt
                            )
                        } else if (focusedBrowseItem != null && music.hasActiveTrack) {
                            ShowcaseMusicPill(
                                text = stringResource(R.string.music_selected, focusedBrowseItem.title),
                                textColor = textPrimary,
                                onDarkArt = hasArt
                            )
                        }
                        if (music.shuffleEnabled) {
                            ShowcaseMusicPill(
                                text = stringResource(R.string.music_shuffle),
                                textColor = palette.accentStart,
                                onDarkArt = hasArt
                            )
                        }
                        if (music.repeatMode != MusicRepeatMode.OFF) {
                            ShowcaseMusicPill(
                                text = if (music.repeatMode == MusicRepeatMode.ONE) stringResource(R.string.music_repeat_one) else stringResource(R.string.music_repeat_all),
                                textColor = palette.accentEnd,
                                onDarkArt = hasArt
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Music control & Square library browser tab.
 * Used inside the Bottom Control Hub (`isCompactDualScreen = true`) and in Single-Screen mode (`isCompactDualScreen = false`).
 */
@Composable
fun MusicTabContent(
    state: OverlayUiState,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenSquare: () -> Unit,
    onBrowseInto: (MusicBrowseItem) -> Unit,
    onPlayBrowseItem: (MusicBrowseItem) -> Unit,
    onPlayAllFolder: () -> Unit,
    onNavigateUp: () -> Unit,
    onRefreshLibrary: () -> Unit,
    isCompactDualScreen: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = CocoonTheme.palette
    val music = state.music
    val bgInteraction = remember { MutableInteractionSource() }
    val gridCols = if (isCompactDualScreen) 2 else 3
    val inTabContent = !state.isTabBarFocused && !state.isQuickSettingsOpen && state.pendingExitConfirmation == null
    val focusTransport = inTabContent && state.musicSection == MusicTabNav.SECTION_TRANSPORT
    val focusSeek = inTabContent && state.musicSection == MusicTabNav.SECTION_SEEK
    val focusLibrary = inTabContent && state.musicSection == MusicTabNav.SECTION_LIBRARY

    val gridState = rememberLazyGridState()
    LaunchedEffect(focusLibrary, state.musicBrowseIndex, music.browseItems.size) {
        if (focusLibrary && music.browseItems.isNotEmpty()) {
            val safeIdx = state.musicBrowseIndex.coerceIn(0, music.browseItems.lastIndex)
            gridState.animateScrollToItem(safeIdx)
        }
    }

    Column(
        modifier = modifier
            .widthIn(max = if (isCompactDualScreen) 512.dp else 784.dp)
            .fillMaxSize()
            .clickable(interactionSource = bgInteraction, indication = null, onClick = {})
            .padding(vertical = if (isCompactDualScreen) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompactDualScreen) 8.dp else 10.dp)
    ) {
        // Single-screen compact header banner (dual-screen uses Top Showcase instead)
        if (!isCompactDualScreen) {
            SingleScreenMusicHeader(
                music = music,
                artworkBitmap = state.musicArtworkBitmap
            )
        }

        // Zone 0: Transport row (6 buttons)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .cocoonBevelSurface(
                    cornerRadius = 20.dp,
                    elevation = 10.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportButton(
                icon = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.music_shuffle_cd),
                isActive = music.shuffleEnabled,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_SHUFFLE,
                isPrimary = false,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f)
            )
            TransportButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.music_prev_cd),
                isActive = false,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_PREV,
                isPrimary = false,
                onClick = onPrevious,
                modifier = Modifier.weight(1f)
            )
            TransportButton(
                icon = if (music.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (music.isPlaying) stringResource(R.string.music_pause_cd) else stringResource(R.string.music_play_cd),
                isActive = music.isPlaying,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_PLAY_PAUSE,
                isPrimary = true,
                onClick = onTogglePlayPause,
                modifier = Modifier.weight(1.35f)
            )
            TransportButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.music_next_cd),
                isActive = false,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_NEXT,
                isPrimary = false,
                onClick = onNext,
                modifier = Modifier.weight(1f)
            )
            TransportButton(
                icon = if (music.repeatMode == MusicRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = stringResource(R.string.music_repeat_cd),
                isActive = music.repeatMode != MusicRepeatMode.OFF,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_REPEAT,
                isPrimary = false,
                onClick = onCycleRepeat,
                modifier = Modifier.weight(1f)
            )
            TransportButton(
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.music_open_player, music.sourceLabel),
                isActive = false,
                isFocused = focusTransport && state.musicTransportIndex == MusicTabNav.TRANSPORT_OPEN_SQUARE,
                isPrimary = false,
                label = if (isCompactDualScreen) null else music.sourceLabel,
                onClick = onOpenSquare,
                modifier = Modifier.weight(if (isCompactDualScreen) 1f else 1.3f)
            )
        }

        // Zone 1: Interactive seek bar (when active track exists)
        if (music.hasActiveTrack) {
            MusicSeekBarCard(
                positionMs = music.positionMs,
                durationMs = music.durationMs,
                isFocused = focusSeek,
                onSeekTo = onSeekTo
            )
        }

        // Zone 2: Square Library / Queue header + scrollable grid
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .cocoonBevelSurface(
                    cornerRadius = 20.dp,
                    elevation = 8.dp,
                    backgroundBrush = palette.panelBrush
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val hasBack = music.breadcrumbs.size > 1
            val currentCrumbTitle = music.breadcrumbs.lastOrNull()?.title
            val headerTitle = when {
                music.usingQueueFallback -> stringResource(R.string.music_queue_title_for, music.sourceLabel)
                hasBack && !currentCrumbTitle.isNullOrBlank() -> currentCrumbTitle
                !currentCrumbTitle.isNullOrBlank() -> currentCrumbTitle
                else -> stringResource(R.string.music_library_default)
            }
            val hasPlayableTracks = music.browseItems.any { !it.isBrowsable && it.isPlayable }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (hasBack) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.cardTop)
                                .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                                .clickable(onClick = onNavigateUp)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.music_back_cd),
                                tint = palette.accentStart,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "B",
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = palette.accentStart
                            )
                        }
                    } else {
                        Icon(
                            imageVector = if (music.usingQueueFallback) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = palette.accentStart,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = headerTitle,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (music.browseItems.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.pillIdleBg)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "${music.browseItems.size}",
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasPlayableTracks && !music.usingQueueFallback) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.accentBrush)
                                .clickable(onClick = onPlayAllFolder)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.music_play_all),
                                tint = palette.onAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = stringResource(R.string.music_play_all),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                color = palette.onAccent
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.cardTop)
                            .border(1.dp, palette.divider, CircleShape)
                            .clickable(onClick = onRefreshLibrary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.music_refresh),
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    music.isLoadingBrowse -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = palette.accentStart
                            )
                            Text(
                                text = stringResource(R.string.music_loading_player, music.sourceLabel),
                                style = CocoonTheme.typography.caption,
                                color = palette.textSecondary
                            )
                        }
                    }
                    music.connectionState == MusicConnectionState.NOT_INSTALLED -> {
                        MusicEmptyState(
                            message = stringResource(R.string.music_no_player_detected),
                            actionLabel = stringResource(R.string.music_refresh),
                            onAction = onRefreshLibrary
                        )
                    }
                    music.browseItems.isEmpty() -> {
                        val msg = music.browseError
                            ?: if (music.isUsingSystemSession) {
                                stringResource(R.string.music_system_session_hint, music.sourceLabel)
                            } else {
                                stringResource(R.string.music_no_folder_exposed, music.sourceLabel)
                            }
                        MusicEmptyState(
                            message = msg,
                            actionLabel = stringResource(R.string.music_open_player, music.sourceLabel),
                            onAction = onOpenSquare,
                            secondaryLabel = stringResource(R.string.music_refresh),
                            onSecondaryAction = onRefreshLibrary
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(gridCols),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            contentPadding = PaddingValues(bottom = 2.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = music.browseItems,
                                key = { index, item -> "${item.mediaId}_$index" }
                            ) { index, item ->
                                val isFocused = focusLibrary && state.musicBrowseIndex == index
                                val art = state.musicBrowseArtworks[item.mediaId]
                                val isCurrent = if (music.usingQueueFallback) {
                                    index == music.queueIndex
                                } else {
                                    !item.isBrowsable && music.trackId != null && music.trackId == item.mediaId
                                }
                                MusicBrowseItemCard(
                                    item = item,
                                    artworkBitmap = art,
                                    isFocused = isFocused,
                                    isCurrentTrack = isCurrent,
                                    queuePosition = if (music.usingQueueFallback) index + 1 else null,
                                    onClick = {
                                        if (item.isBrowsable) onBrowseInto(item)
                                        else onPlayBrowseItem(item)
                                    }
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
private fun SingleScreenMusicHeader(
    music: MusicPlaybackState,
    artworkBitmap: ImageBitmap?
) {
    val palette = CocoonTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .cocoonBevelSurface(
                cornerRadius = 18.dp,
                elevation = 10.dp,
                backgroundBrush = palette.panelBrush
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AlbumArtThumbnail(
            bitmap = artworkBitmap,
            sizeDp = 50,
            cornerDp = 12,
            iconSizeDp = 24
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (music.hasActiveTrack) music.title else stringResource(R.string.music_no_track),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (music.hasActiveTrack) {
                    listOf(music.artist, music.album).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { music.sourceLabel }
                } else {
                    stringResource(R.string.music_pick_track_hint)
                },
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (music.queueSize > 0 && music.queueIndex >= 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.pillIdleBg)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${music.queueIndex + 1}/${music.queueSize}",
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    isFocused: Boolean,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    val palette = CocoonTheme.palette
    val useAccentBg = isPrimary || isActive
    val fg by animateColorAsState(
        targetValue = when {
            useAccentBg -> palette.onAccent
            isFocused -> palette.accentStart
            else -> palette.textPrimary
        },
        animationSpec = tween(130),
        label = "transportFg"
    )
    val bgBrush = when {
        useAccentBg -> palette.accentBrush
        else -> palette.cardBrush
    }

    Row(
        modifier = modifier
            .height(44.dp)
            .cocoonBevelSurface(
                cornerRadius = 14.dp,
                elevation = if (isFocused || isPrimary) 8.dp else 4.dp,
                backgroundBrush = bgBrush,
                isFocused = isFocused,
                highlightOverride = if (useAccentBg) Color(0x66FFFFFF) else null
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(if (isPrimary) 24.dp else 19.dp)
        )
        if (!label.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MusicSeekBarCard(
    positionMs: Long,
    durationMs: Long,
    isFocused: Boolean,
    onSeekTo: (Long) -> Unit
) {
    val palette = CocoonTheme.palette
    val progress = MusicFormatters.progressFraction(positionMs, durationMs)
    var trackWidthPx by remember { mutableIntStateOf(1) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .cocoonBevelSurface(
                cornerRadius = 14.dp,
                elevation = if (isFocused) 8.dp else 4.dp,
                backgroundBrush = palette.panelBrush,
                isFocused = isFocused
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = MusicFormatters.formatTrackTime(positionMs),
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = if (isFocused) palette.accentStart else palette.textPrimary,
            modifier = Modifier.width(34.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0L) {
                            val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            onSeekTo((frac * durationMs).toLong())
                        }
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (durationMs > 0L) {
                            val frac = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            onSeekTo((frac * durationMs).toLong())
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.insetFill)
            ) {
                if (progress > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentBrush)
                    )
                }
            }
        }
        Text(
            text = if (isFocused) "◀ ▶" else if (durationMs > 0L) MusicFormatters.formatTrackTime(durationMs) else "--:--",
            fontFamily = PoppinsFamily,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            fontSize = 10.sp,
            color = if (isFocused) palette.accentStart else palette.textMuted,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp)
        )
    }
}

@Composable
private fun MusicBrowseItemCard(
    item: MusicBrowseItem,
    artworkBitmap: ImageBitmap?,
    isFocused: Boolean,
    isCurrentTrack: Boolean,
    queuePosition: Int? = null,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val icon = when {
        item.mediaId == SquareMusicController.QUEUE_VIRTUAL_ID -> Icons.AutoMirrored.Rounded.QueueMusic
        item.mediaType == MediaMetadata.MEDIA_TYPE_PLAYLIST -> Icons.AutoMirrored.Rounded.PlaylistPlay
        item.mediaType == MediaMetadata.MEDIA_TYPE_ALBUM -> Icons.Rounded.Album
        item.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC -> Icons.Rounded.MusicNote
        item.isBrowsable -> Icons.Rounded.Folder
        else -> Icons.Rounded.MusicNote
    }
    val displayTitle = if (queuePosition != null) "$queuePosition. ${item.title}" else item.title

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .cocoonBevelSurface(
                cornerRadius = 14.dp,
                elevation = if (isFocused) 8.dp else 3.dp,
                backgroundBrush = if (isCurrentTrack) palette.accentBrush else palette.cardBrush,
                isFocused = isFocused
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AlbumArtThumbnail(
            bitmap = artworkBitmap,
            sizeDp = 42,
            cornerDp = 10,
            iconSizeDp = 20,
            fallbackIcon = icon
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                fontFamily = PoppinsFamily,
                fontWeight = if (isFocused || isCurrentTrack) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 10.5.sp,
                color = if (isCurrentTrack) palette.onAccent else palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 9.sp,
                color = if (isCurrentTrack) palette.onAccent.copy(alpha = 0.8f) else palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (item.isBrowsable) Icons.Rounded.ChevronRight else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (isCurrentTrack) palette.onAccent else if (isFocused) palette.accentStart else palette.textMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun MusicEmptyState(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val palette = CocoonTheme.palette
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(horizontal = 16.dp)
    ) {
        Text(
            text = message,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accentBrush)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    color = palette.onAccent
                )
            }
            if (secondaryLabel != null && onSecondaryAction != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.cardTop)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onSecondaryAction)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = secondaryLabel,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = palette.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumArtThumbnail(
    bitmap: ImageBitmap?,
    sizeDp: Int,
    cornerDp: Int,
    iconSizeDp: Int,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote
) {
    val palette = CocoonTheme.palette
    val shape = RoundedCornerShape(cornerDp.dp)
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .cocoonBevelSurface(
                cornerRadius = cornerDp.dp,
                elevation = 8.dp,
                backgroundBrush = if (bitmap == null) palette.accentBrush else palette.cardBrush
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = palette.onAccent,
                modifier = Modifier.size(iconSizeDp.dp)
            )
        }
    }
}

@Composable
private fun MiniTransportCircle(
    icon: ImageVector,
    contentDescription: String,
    sizeDp: Int,
    iconDp: Int,
    isPrimary: Boolean,
    onDarkArt: Boolean,
    onClick: () -> Unit
) {
    val palette = CocoonTheme.palette
    val bg = when {
        isPrimary -> palette.accentBrush
        onDarkArt -> Brush.verticalGradient(listOf(Color(0x661C2028), Color(0x88101218)))
        else -> palette.cardBrush
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bg)
            .border(
                1.dp,
                if (isPrimary) Color(0x66FFFFFF) else if (onDarkArt) Color(0x33FFFFFF) else palette.divider,
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isPrimary) palette.onAccent else if (onDarkArt) Color(0xFFFAFAFA) else palette.textPrimary,
            modifier = Modifier.size(iconDp.dp)
        )
    }
}

@Composable
private fun ShowcaseMusicPill(
    text: String,
    dotColor: Color? = null,
    textColor: Color = Color(0xFFFAFAFA),
    onDarkArt: Boolean
) {
    val palette = CocoonTheme.palette
    val bg = if (onDarkArt) Color(0x99101217) else palette.pillIdleBg
    val border = if (onDarkArt) Color(0x33FFFFFF) else palette.divider
    val resolvedText = if (!onDarkArt && textColor == Color(0xFFFAFAFA)) palette.textPrimary else textColor

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                color = resolvedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
