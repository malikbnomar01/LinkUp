package com.example.ui.screens.music

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher

@Composable
fun MusicPlaylistsTab(
    state: MusicUiState,
    resolvePlaylistTracks: (MusicPlaylist) -> List<MusicTrack>,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onMoveTrackInPlaylist: (String, Int, Int) -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onPlayAll: (List<MusicTrack>, Boolean) -> Unit,
    onMoreTrackClick: (MusicTrack, MusicPlaylist?) -> Unit,
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {}
) {
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<MusicPlaylist?>(null) }
    var deleteTarget by remember { mutableStateOf<MusicPlaylist?>(null) }

    val openPlaylist = remember(selectedPlaylistId, state.playlists) {
        state.playlists.firstOrNull { it.id == selectedPlaylistId }
    }
    val filteredPlaylists = remember(state.playlists, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) state.playlists
        else state.playlists.filter { playlist ->
            UnifiedSearchMatcher.matchesQuery(playlist.name, externalSearchQuery) ||
                resolvePlaylistTracks(playlist).any { trk ->
                    UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, trk.title, trk.artist, trk.fileName)
                }
        }
    }

    BackHandler(enabled = openPlaylist != null) {
        selectedPlaylistId = null
    }

    if (openPlaylist != null) {
        val tracks = resolvePlaylistTracks(openPlaylist)
        PlaylistDetailScreen(
            playlist = openPlaylist,
            tracks = tracks,
            externalSearchQuery = externalSearchQuery,
            onClearExternalSearch = onClearExternalSearch,
            allAvailableTracks = state.allTracks,
            currentTrackPath = state.currentTrack?.path,
            isPlaying = state.isPlaying,
            onBack = { selectedPlaylistId = null },
            onPlayAll = { shuffle -> onPlayAll(tracks, shuffle) },
            onPlayTrack = { track -> onPlayTrack(track, tracks) },
            onAddTrack = { path -> onAddTrackToPlaylist(openPlaylist.id, path) },
            onRemoveTrack = { path -> onRemoveTrackFromPlaylist(openPlaylist.id, path) },
            onMoveTrack = { from, to -> onMoveTrackInPlaylist(openPlaylist.id, from, to) },
            onMoreTrackClick = { track -> onMoreTrackClick(track, openPlaylist) }
        )
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Playlists", color = MusicPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${state.playlists.size} playlists", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                }
                Button(
                    onClick = { showCreateDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("music_create_playlist_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create Playlist", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            if (filteredPlaylists.isEmpty()) {
                if (externalSearchQuery.isNotBlank()) {
                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = onClearExternalSearch
                        )
                    }
                } else {
                    MusicEmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        title = "No Playlists",
                        subtitle = "Create a playlist to group your tracks.",
                        actionLabel = "Create Playlist",
                        onAction = { showCreateDialog = true }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredPlaylists, key = { it.id }) { playlist ->
                        val resolved = resolvePlaylistTracks(playlist)
                        val coverArt = resolved.firstOrNull { it.artworkCachePath != null }?.artworkCachePath
                        var menuOpen by remember { mutableStateOf(false) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MusicPalette.SurfaceDark)
                                .border(1.dp, MusicPalette.BorderSubtle, RoundedCornerShape(12.dp))
                                .clickable { selectedPlaylistId = playlist.id }
                                .padding(10.dp)
                                .testTag("music_playlist_card_${playlist.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkImage(
                                artworkPath = coverArt,
                                contentDescription = playlist.name,
                                size = 48.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    color = MusicPalette.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${resolved.size} ${if (resolved.size == 1) "song" else "songs"}",
                                    color = MusicPalette.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Playlist Options", tint = MusicPalette.TextSecondary, modifier = Modifier.size(20.dp))
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    modifier = Modifier.background(MusicPalette.SurfaceOpaque)
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Play All", color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                        onClick = {
                                            menuOpen = false
                                            onPlayAll(resolved, false)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Rename", color = MusicPalette.TextPrimary, fontSize = 14.sp) },
                                        onClick = {
                                            menuOpen = false
                                            renameTarget = playlist
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MusicPalette.RedAccent, fontSize = 14.sp) },
                                        onClick = {
                                            menuOpen = false
                                            deleteTarget = playlist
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

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "Create Playlist",
            initialName = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    renameTarget?.let { pl ->
        PlaylistNameDialog(
            title = "Rename Playlist",
            initialName = pl.name,
            confirmLabel = "Save",
            onConfirm = { newName ->
                onRenamePlaylist(pl.id, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }

    deleteTarget?.let { pl ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            textContentColor = MusicPalette.TextSecondary,
            title = { Text("Delete Playlist?", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Delete '${pl.name}'? Audio files stay safe.", fontSize = 14.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePlaylist(pl.id)
                        deleteTarget = null
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Delete", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = MusicPalette.TextSecondary, fontSize = 13.sp)
                }
            }
        )
    }
}

@Composable
private fun PlaylistDetailScreen(
    playlist: MusicPlaylist,
    tracks: List<MusicTrack>,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    allAvailableTracks: List<MusicTrack>,
    currentTrackPath: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onAddTrack: (String) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onMoreTrackClick: (MusicTrack) -> Unit
) {
    var showAddTracksDialog by remember { mutableStateOf(false) }
    val filteredTracks = remember(tracks, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) tracks
        else tracks.filter {
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                it.title,
                it.artist,
                it.album,
                it.fileName
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MusicPalette.TextPrimary, modifier = Modifier.size(22.dp))
            }
            MusicArtworkImage(
                artworkPath = tracks.firstOrNull { it.artworkCachePath != null }?.artworkCachePath,
                contentDescription = playlist.name,
                size = 44.dp,
                cornerRadius = 8.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(playlist.name, color = MusicPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${tracks.size} ${if (tracks.size == 1) "song" else "songs"}", color = MusicPalette.TextSecondary, fontSize = 12.sp)
            }
            IconButton(onClick = { showAddTracksDialog = true }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add Songs", tint = MusicPalette.RedAccent, modifier = Modifier.size(22.dp))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onPlayAll(false) },
                enabled = tracks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MusicPalette.RedAccent,
                    contentColor = MusicPalette.OnAccent
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play All", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onPlayAll(true) },
                enabled = tracks.isNotEmpty(),
                border = androidx.compose.foundation.BorderStroke(1.dp, MusicPalette.BorderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MusicPalette.SurfaceDark,
                    contentColor = MusicPalette.TextPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Shuffle", color = MusicPalette.TextPrimary, fontSize = 13.sp)
            }
        }

        if (filteredTracks.isEmpty()) {
            if (externalSearchQuery.isNotBlank()) {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch
                    )
                }
            } else {
                MusicEmptyState(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    title = "Empty Playlist",
                    subtitle = "Add songs from your library.",
                    actionLabel = "Add Songs",
                    onAction = { showAddTracksDialog = true }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filteredTracks, key = { idx, t -> "${t.path}_$idx" }) { index, track ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MusicPalette.SurfaceDark)
                            .border(
                                1.dp,
                                if (track.path == currentTrackPath) MusicPalette.RedAccent else MusicPalette.BorderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                    ) {
                        MusicTrackRow(
                            track = track,
                            isCurrentTrack = track.path == currentTrackPath,
                            isPlaying = isPlaying && track.path == currentTrackPath,
                            showCardContainer = false,
                            onClick = { onPlayTrack(track) },
                            onMoreClick = { onMoreTrackClick(track) }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (index > 0) {
                                TextButton(onClick = { onMoveTrack(index, index - 1) }) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = MusicPalette.TextSecondary, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Up", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            if (index < tracks.lastIndex) {
                                TextButton(onClick = { onMoveTrack(index, index + 1) }) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = MusicPalette.TextSecondary, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Down", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            TextButton(onClick = { onRemoveTrack(track.path) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove from Playlist", tint = MusicPalette.RedAccent, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove", color = MusicPalette.RedAccent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTracksDialog) {
        AlertDialog(
            onDismissRequest = { showAddTracksDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            title = { Text("Add to ${playlist.name}", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                if (allAvailableTracks.isEmpty()) {
                    Text("No songs available.", color = MusicPalette.TextSecondary, fontSize = 14.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(allAvailableTracks, key = { it.path }) { trk ->
                            val added = playlist.trackPaths.contains(trk.path)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MusicPalette.SurfaceElevated)
                                    .clickable {
                                        if (added) onRemoveTrack(trk.path) else onAddTrack(trk.path)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(trk.title, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(trk.artist, color = MusicPalette.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(
                                    imageVector = if (added) Icons.Default.Check else Icons.Default.Add,
                                    contentDescription = if (added) "In Playlist" else "Add",
                                    tint = if (added) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddTracksDialog = false }) {
                    Text("Done", color = MusicPalette.RedAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicPalette.SurfaceOpaque,
        titleContentColor = MusicPalette.TextPrimary,
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name", fontSize = 12.sp) },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("music_playlist_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MusicPalette.RedAccent,
                    contentColor = MusicPalette.OnAccent
                ),
                modifier = Modifier.height(36.dp)
            ) {
                Text(confirmLabel, fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MusicPalette.TextSecondary, fontSize = 13.sp)
            }
        }
    )
}

@Composable
fun MusicFavoritesTab(
    state: MusicUiState,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onPlayAll: (List<MusicTrack>, Boolean) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onMoreTrackClick: (MusicTrack) -> Unit,
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {}
) {
    val favorites = remember(state.favoriteTracks, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) state.favoriteTracks
        else state.favoriteTracks.filter {
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                it.title,
                it.artist,
                it.album,
                it.fileName
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MusicPalette.RedAccentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Favorite, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Favorites", color = MusicPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${favorites.size} ${if (favorites.size == 1) "song" else "songs"}", color = MusicPalette.TextSecondary, fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onPlayAll(favorites, false) },
                enabled = favorites.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MusicPalette.RedAccent,
                    contentColor = MusicPalette.OnAccent
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .testTag("music_favorites_play_all")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play All", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onPlayAll(favorites, true) },
                enabled = favorites.isNotEmpty(),
                border = androidx.compose.foundation.BorderStroke(1.dp, MusicPalette.BorderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MusicPalette.SurfaceDark,
                    contentColor = MusicPalette.TextPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .testTag("music_favorites_shuffle")
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Shuffle", color = MusicPalette.TextPrimary, fontSize = 13.sp)
            }
        }

        if (favorites.isEmpty()) {
            if (externalSearchQuery.isNotBlank()) {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch
                    )
                }
            } else {
                MusicEmptyState(
                    icon = Icons.Default.Favorite,
                    title = "No Favorites",
                    subtitle = "Tap the heart on any song to save it here."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(favorites, key = { it.path }) { track ->
                    MusicTrackRow(
                        track = track,
                        isCurrentTrack = track.path == state.currentTrack?.path,
                        isPlaying = state.isPlaying && track.path == state.currentTrack?.path,
                        showFavoriteHeart = true,
                        onClick = { onPlayTrack(track, favorites) },
                        onMoreClick = { onMoreTrackClick(track) },
                        onFavoriteClick = { onToggleFavorite(track) }
                    )
                }
            }
        }
    }
}

@Composable
fun MusicRecentlyPlayedTab(
    state: MusicUiState,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onClearHistory: () -> Unit,
    onMoreTrackClick: (MusicTrack) -> Unit,
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {}
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val filteredRecent = remember(state.recentlyPlayed, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) state.recentlyPlayed
        else state.recentlyPlayed.filter { item ->
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                item.track.title,
                item.track.artist,
                item.track.album,
                item.track.fileName
            )
        }
    }
    val historyTracks = remember(filteredRecent) { filteredRecent.map { it.track } }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MusicPalette.RedAccentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("Recently Played", color = MusicPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${filteredRecent.size} tracks", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                }
            }

            if (state.recentlyPlayed.isNotEmpty()) {
                TextButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.testTag("music_clear_recent_button")
                ) {
                    Text("Clear", color = MusicPalette.RedAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (filteredRecent.isEmpty()) {
            if (externalSearchQuery.isNotBlank()) {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch
                    )
                }
            } else {
                MusicEmptyState(
                    icon = Icons.Default.History,
                    title = "No History",
                    subtitle = "Played songs appear here."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredRecent, key = { "${it.track.path}_${it.playedAtMs}" }) { item ->
                    val relTime = formatMusicRelativeTime(item.playedAtMs)
                    MusicTrackRow(
                        track = item.track,
                        isCurrentTrack = item.track.path == state.currentTrack?.path,
                        isPlaying = state.isPlaying && item.track.path == state.currentTrack?.path,
                        subtitleOverride = "${item.track.artist} • $relTime",
                        onClick = { onPlayTrack(item.track, historyTracks) },
                        onMoreClick = { onMoreTrackClick(item.track) }
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            textContentColor = MusicPalette.TextSecondary,
            title = { Text("Clear History?", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Clears Recently Played without deleting files.", fontSize = 14.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearConfirm = false
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Clear", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = MusicPalette.TextSecondary, fontSize = 13.sp)
                }
            }
        )
    }
}
