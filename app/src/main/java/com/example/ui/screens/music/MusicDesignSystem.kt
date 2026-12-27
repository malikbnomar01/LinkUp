package com.example.ui.screens.music

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.StorageDevice
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicTrack
import com.example.ui.components.glassmorphicSurface
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import java.io.File
import java.util.Locale

/**
 * Theme-adaptive visual tokens for LinkUp's Music Player UI.
 * Automatically tracks Light, Dark/Black, System, and custom accent settings from LinkUpTheme.
 */
object MusicPalette {
    val Background: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background

    val SurfaceDark: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface

    val SurfaceOpaque: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface

    val SurfaceElevated: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceVariant

    val BorderSubtle: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline

    val RedAccent: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary

    val RedAccentSoft: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)

    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimary

    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface

    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = com.example.ui.theme.LocalIsDarkTheme.current ||
            MaterialTheme.colorScheme.background.luminance() < 0.5f

    val TextMuted: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
}

@Composable
fun Modifier.musicCardSurface(
    shape: Shape = RoundedCornerShape(14.dp),
    isSelected: Boolean = false
): Modifier {
    val isDark = MusicPalette.isDark
    val prefs = LocalAppPreferences.current
    return glassmorphicSurface(
        isDark = isDark,
        shape = shape,
        isSelected = isSelected,
        accentColor = if (prefs.isGoldenTheme) com.example.ui.theme.GoldenPrimary else MusicPalette.RedAccent,
        frostedEnabled = prefs.frostedGlassEnabled,
        isGolden = prefs.isGoldenTheme
    )
}

@Composable
@ReadOnlyComposable
fun musicSecondaryContainerColor(): Color {
    val isDark = MusicPalette.isDark
    val prefs = LocalAppPreferences.current
    val frosted = prefs.frostedGlassEnabled
    return when {
        prefs.isGoldenTheme -> com.example.ui.theme.GoldenSurface.copy(alpha = if (frosted) 0.88f else 0.97f)
        isDark -> Color(0xFF0E2A4C).copy(alpha = if (frosted) 0.65f else 0.95f)
        else -> Color.White.copy(alpha = if (frosted) 0.45f else 0.92f)
    }
}

@Composable
@ReadOnlyComposable
fun musicSecondaryBorderColor(): Color {
    val isDark = MusicPalette.isDark
    val prefs = LocalAppPreferences.current
    return when {
        prefs.isGoldenTheme -> com.example.ui.theme.GoldenDivider
        isDark -> Color(0xFF1E3A8A).copy(alpha = 0.5f)
        else -> Color.White.copy(alpha = 0.85f)
    }
}

fun formatMusicDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

fun formatMusicRelativeTime(context: Context, playedAtMs: Long): String {
    if (playedAtMs <= 0L) return context.getString(R.string.music_just_now)
    val diff = System.currentTimeMillis() - playedAtMs
    return if (diff < 60_000L) {
        context.getString(R.string.music_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(
            playedAtMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
}

@Composable
fun MusicArtworkImage(
    artworkPath: String?,
    contentDescription: String?,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    isPlayingPulse: Boolean = false,
    useMinimalIconFallback: Boolean = false,
    modifier: Modifier = Modifier.size(size)
) {
    val imageModel: Any? = remember(artworkPath) {
        when {
            artworkPath.isNullOrBlank() -> null
            artworkPath.startsWith("content://") ||
                artworkPath.startsWith("file://") ||
                artworkPath.startsWith("http://") ||
                artworkPath.startsWith("https://") -> Uri.parse(artworkPath)
            else -> File(artworkPath).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val animationsAllowed = com.example.util.LocalAppPreferences.current.animationsEnabled
    val scaleState = if (isPlayingPulse && animationsAllowed) {
        val transition = rememberInfiniteTransition(label = "art_pulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "art_pulse_scale"
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState?.value ?: 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(cornerRadius))
            .background(MusicPalette.SurfaceElevated)
            .border(1.dp, MusicPalette.BorderSubtle, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else if (useMinimalIconFallback) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = contentDescription,
                tint = MusicPalette.TextSecondary,
                modifier = Modifier.size(size * 0.45f)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_music_default_cover),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
fun MusicEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .musicCardSurface(shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MusicPalette.RedAccent,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            color = MusicPalette.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            color = MusicPalette.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MusicPalette.RedAccent,
                    contentColor = MusicPalette.OnAccent
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Text(actionLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun MusicTrackRow(
    track: MusicTrack,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    subtitleOverride: String? = null,
    showFavoriteHeart: Boolean = false,
    showCardContainer: Boolean = true,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    onFavoriteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (showCardContainer) {
                    Modifier.musicCardSurface(
                        shape = RoundedCornerShape(14.dp),
                        isSelected = isCurrentTrack
                    )
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            MusicArtworkImage(
                artworkPath = track.artworkCachePath,
                contentDescription = track.title,
                size = 46.dp,
                cornerRadius = 10.dp,
                useMinimalIconFallback = true
            )
            if (isCurrentTrack) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.GraphicEq else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.status_playing else R.string.common_selected),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        val unknownAlbumLabel = stringResource(R.string.music_unknown_album)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrentTrack) MusicPalette.RedAccent else MusicPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val secondary = subtitleOverride ?: buildString {
                append(track.artist)
                if (track.album.isNotBlank() && track.album != "Unknown Album" && track.album != unknownAlbumLabel) {
                    append(" • ")
                    append(track.album)
                }
                if (track.durationMs > 0L) {
                    append(" • ")
                    append(formatMusicDuration(track.durationMs))
                }
            }
            Text(
                text = secondary,
                color = MusicPalette.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showFavoriteHeart && onFavoriteClick != null) {
            IconButton(
                onClick = onFavoriteClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(if (track.isFavorite) R.string.music_remove_favorite_desc else R.string.music_add_favorite_desc),
                    tint = if (track.isFavorite) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        IconButton(
            onClick = onMoreClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("music_track_more_${track.fileName}")
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.music_track_options_desc),
                tint = MusicPalette.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicTrackMenuSheet(
    track: MusicTrack,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onPlayNow: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onShowInfo: () -> Unit,
    onRename: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        contentColor = MusicPalette.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                MusicArtworkImage(
                    artworkPath = track.artworkCachePath,
                    contentDescription = track.title,
                    size = 48.dp,
                    cornerRadius = 10.dp,
                    useMinimalIconFallback = true
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = MusicPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        color = MusicPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MusicPalette.BorderSubtle)
            Spacer(modifier = Modifier.height(8.dp))

            SheetActionRow(Icons.Default.PlayArrow, stringResource(R.string.music_play_now), iconTint = MusicPalette.RedAccent) {
                onPlayNow()
                onDismiss()
            }
            SheetActionRow(Icons.Default.QueuePlayNext, stringResource(R.string.music_play_next)) {
                onPlayNext()
                onDismiss()
            }
            SheetActionRow(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.music_add_to_queue)) {
                onAddToQueue()
                onDismiss()
            }
            SheetActionRow(
                icon = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                label = stringResource(if (track.isFavorite) R.string.music_remove_from_favorites else R.string.music_add_to_favorites),
                iconTint = MusicPalette.RedAccent
            ) {
                onToggleFavorite()
                onDismiss()
            }
            SheetActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.music_add_to_playlist)) {
                onDismiss()
                onAddToPlaylist()
            }
            if (!extraActionLabel.isNullOrBlank() && onExtraAction != null) {
                SheetActionRow(Icons.Default.MoreVert, extraActionLabel, iconTint = MusicPalette.RedAccent) {
                    onExtraAction()
                    onDismiss()
                }
            }
            SheetActionRow(Icons.Default.Share, stringResource(R.string.music_share_audio_file)) {
                onShare()
                onDismiss()
            }
            onRename?.let { renameAction ->
                SheetActionRow(
                    icon = Icons.Default.DriveFileRenameOutline,
                    label = stringResource(R.string.file_action_rename),
                    testTag = "music_menu_rename"
                ) {
                    onDismiss()
                    renameAction()
                }
            }
            onMove?.let { moveAction ->
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = stringResource(R.string.file_action_move),
                    testTag = "music_menu_move"
                ) {
                    onDismiss()
                    moveAction()
                }
            }
            onCopy?.let { copyAction ->
                SheetActionRow(
                    icon = Icons.Default.ContentCopy,
                    label = stringResource(R.string.files_action_copy),
                    testTag = "music_menu_copy"
                ) {
                    onDismiss()
                    copyAction()
                }
            }
            onDelete?.let { deleteAction ->
                SheetActionRow(
                    icon = Icons.Default.Delete,
                    label = stringResource(R.string.action_delete),
                    iconTint = MaterialTheme.colorScheme.error,
                    labelColor = MaterialTheme.colorScheme.error,
                    testTag = "music_menu_delete"
                ) {
                    onDismiss()
                    deleteAction()
                }
            }
            SheetActionRow(Icons.Default.Info, stringResource(R.string.music_track_details)) {
                onDismiss()
                onShowInfo()
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = MusicPalette.TextPrimary,
    labelColor: Color = MusicPalette.TextPrimary,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .let { mod -> if (testTag != null) mod.testTag(testTag) else mod }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, color = labelColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun MusicAddToPlaylistDialog(
    track: MusicTrack,
    playlists: List<MusicPlaylist>,
    onAddTrackToExisting: (MusicPlaylist) -> Unit,
    onCreatePlaylistAndAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var showCreateInput by remember { mutableStateOf(playlists.isEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        titleContentColor = MusicPalette.TextPrimary,
        textContentColor = MusicPalette.TextPrimary,
        title = { Text(stringResource(R.string.music_add_to_playlist), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = track.title,
                    color = MusicPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (playlists.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.height(180.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            val alreadyIn = pl.trackPaths.contains(track.path)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MusicPalette.SurfaceElevated)
                                    .clickable {
                                        onAddTrackToExisting(pl)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = stringResource(
                                            if (pl.trackPaths.size == 1) R.string.music_track_count_one else R.string.music_track_count_many,
                                            pl.trackPaths.size
                                        ),
                                        color = MusicPalette.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                if (alreadyIn) {
                                    Icon(Icons.Default.Check, contentDescription = stringResource(R.string.music_added_badge), tint = MusicPalette.RedAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (showCreateInput) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.music_playlist_name_label), fontSize = 12.sp) },
                        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MusicPalette.RedAccent,
                            unfocusedBorderColor = MusicPalette.BorderSubtle,
                            focusedTextColor = MusicPalette.TextPrimary,
                            unfocusedTextColor = MusicPalette.TextPrimary,
                            focusedLabelColor = MusicPalette.RedAccent,
                            unfocusedLabelColor = MusicPalette.TextSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedButton(
                        onClick = { showCreateInput = true },
                        border = BorderStroke(1.dp, MusicPalette.BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MusicPalette.SurfaceElevated,
                            contentColor = MusicPalette.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.music_new_playlist), color = MusicPalette.TextPrimary, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (showCreateInput) {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreatePlaylistAndAdd(newName.trim())
                            onDismiss()
                        }
                    },
                    enabled = newName.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(stringResource(R.string.action_add), fontSize = 13.sp)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = MusicPalette.TextSecondary, fontSize = 13.sp)
            }
        }
    )
}

@Composable
fun MusicTrackInfoDialog(
    track: MusicTrack,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        titleContentColor = MusicPalette.TextPrimary,
        textContentColor = MusicPalette.TextSecondary,
        title = { Text(stringResource(R.string.music_track_info_title), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPairRow(stringResource(R.string.music_info_title_label), track.title)
                InfoPairRow(stringResource(R.string.music_info_artist_label), track.artist)
                InfoPairRow(stringResource(R.string.music_info_album_label), track.album)
                InfoPairRow(stringResource(R.string.music_info_duration_label), formatMusicDuration(track.durationMs))
                InfoPairRow(stringResource(R.string.music_info_format_label), track.mimeType)
                if (track.bitrateBps > 0L) {
                    InfoPairRow(stringResource(R.string.music_info_bitrate_label), stringResource(R.string.music_bitrate_kbps_fmt, track.bitrateBps / 1000))
                }
                InfoPairRow(stringResource(R.string.music_info_size_label), StorageDevice.formatBytes(track.sizeBytes))
                InfoPairRow(stringResource(R.string.music_info_folder_label), track.folderPath)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok), color = MusicPalette.RedAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun InfoPairRow(label: String, value: String) {
    Column {
        Text(label, color = MusicPalette.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Text(value, color = MusicPalette.TextPrimary, fontSize = 13.sp)
    }
}
