package com.example.ui.screens.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.components.responsiveIconGridColumns
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.data.model.StorageDevice
import com.example.data.music.AllSongsSubTab
import com.example.data.music.MusicAlbum
import com.example.data.music.MusicArtist
import com.example.data.music.MusicFolder
import com.example.data.music.MusicSortOption
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState

private sealed interface AllSongsDrillDown {
    data class Artist(val artist: MusicArtist) : AllSongsDrillDown
    data class Album(val album: MusicAlbum) : AllSongsDrillDown
    data class Folder(val folder: MusicFolder) : AllSongsDrillDown
}

@Composable
fun MusicAllSongsTab(
    state: MusicUiState,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onPlayAll: (List<MusicTrack>, Boolean) -> Unit,
    onMoreTrackClick: (MusicTrack) -> Unit,
    onToggleHideShortClips: (Boolean) -> Unit,
    onToggleHideSmallFiles: (Boolean) -> Unit,
    onToggleExcludeVoice: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {}
) {
    var selectedSubTab by remember { mutableStateOf(AllSongsSubTab.SONGS) }
    var sortOption by remember { mutableStateOf(MusicSortOption.TITLE) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFiltersBar by remember { mutableStateOf(false) }
    var onlyFavoritesFilter by remember { mutableStateOf(false) }
    var drillDown by remember { mutableStateOf<AllSongsDrillDown?>(null) }
    val (musicViewMode, setMusicViewMode) = rememberBrowseViewMode(BrowseViewModePage.MUSIC)

    BackHandler(enabled = drillDown != null) {
        drillDown = null
    }

    val displayedTracks = remember(
        state.allTracks,
        externalSearchQuery,
        sortOption,
        sortAscending,
        onlyFavoritesFilter
    ) {
        val queried = state.allTracks.filter { track ->
            val matchesQuery = UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                track.title,
                track.artist,
                track.album,
                track.folderName,
                track.fileName
            )
            val matchesFav = !onlyFavoritesFilter || track.isFavorite
            matchesQuery && matchesFav
        }
        val comparator = when (sortOption) {
            MusicSortOption.TITLE -> compareBy<MusicTrack> { it.title.lowercase() }
            MusicSortOption.ARTIST -> compareBy<MusicTrack> { it.artist.lowercase() }.thenBy { it.title.lowercase() }
            MusicSortOption.ALBUM -> compareBy<MusicTrack> { it.album.lowercase() }.thenBy { it.title.lowercase() }
            MusicSortOption.DATE_ADDED -> compareBy<MusicTrack> { it.dateModifiedMs }
            MusicSortOption.DURATION -> compareBy<MusicTrack> { it.durationMs }
            MusicSortOption.SIZE -> compareBy<MusicTrack> { it.sizeBytes }
        }
        if (sortAscending) queried.sortedWith(comparator) else queried.sortedWith(comparator.reversed())
    }

    val filteredArtists = remember(state.artists, externalSearchQuery, sortAscending) {
        val base = if (externalSearchQuery.isBlank()) state.artists else state.artists.filter {
            UnifiedSearchMatcher.matchesQuery(it.name, externalSearchQuery) ||
                it.tracks.any { t -> UnifiedSearchMatcher.matchesQuery(t.title, externalSearchQuery) }
        }
        if (sortAscending) base else base.reversed()
    }

    val filteredAlbums = remember(state.albums, externalSearchQuery, sortAscending) {
        val base = if (externalSearchQuery.isBlank()) state.albums else state.albums.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.artist) ||
                it.tracks.any { t -> UnifiedSearchMatcher.matchesQuery(t.title, externalSearchQuery) }
        }
        if (sortAscending) base else base.reversed()
    }

    val filteredFolders = remember(state.folders, externalSearchQuery, sortAscending) {
        val base = if (externalSearchQuery.isBlank()) state.folders else state.folders.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.path) ||
                it.tracks.any { t -> UnifiedSearchMatcher.matchesQuery(t.title, externalSearchQuery) }
        }
        if (sortAscending) base else base.reversed()
    }

    val activeDetail = drillDown
    if (activeDetail != null) {
        AllSongsDetailView(
            detail = activeDetail,
            externalSearchQuery = externalSearchQuery,
            onClearExternalSearch = onClearExternalSearch,
            currentTrackPath = state.currentTrack?.path,
            isPlaying = state.isPlaying,
            onBack = { drillDown = null },
            onPlayTrack = onPlayTrack,
            onPlayAll = onPlayAll,
            onMoreTrackClick = onMoreTrackClick
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 4 Library Sub-Tabs: Songs, Artists, Albums, Folders
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 3.dp)
                .musicCardSurface(shape = RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AllSongsSubTab.entries.forEach { tab ->
                val selected = tab == selectedSubTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MusicPalette.RedAccent else Color.Transparent)
                        .clickable { selectedSubTab = tab }
                        .testTag("music_subtab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(tab.labelRes),
                        color = if (selected) MusicPalette.OnAccent else MusicPalette.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        // Sort + Filter Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = when (selectedSubTab) {
                    AllSongsSubTab.SONGS -> stringResource(
                        if (displayedTracks.size == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                        displayedTracks.size
                    )
                    AllSongsSubTab.ARTISTS -> stringResource(
                        if (filteredArtists.size == 1) R.string.music_artist_count_one else R.string.music_artist_count_many,
                        filteredArtists.size
                    )
                    AllSongsSubTab.ALBUMS -> stringResource(
                        if (filteredAlbums.size == 1) R.string.music_album_count_one else R.string.music_album_count_many,
                        filteredAlbums.size
                    )
                    AllSongsSubTab.FOLDERS -> stringResource(
                        if (filteredFolders.size == 1) R.string.music_folder_count_one else R.string.music_folder_count_many,
                        filteredFolders.size
                    )
                },
                color = MusicPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )

            ViewModeSwitchButton(
                currentMode = musicViewMode,
                onSelectMode = setMusicViewMode,
                tint = MusicPalette.TextPrimary,
                testTag = "music_view_mode_button"
            )

            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier
                        .size(42.dp)
                        .musicCardSurface(shape = RoundedCornerShape(10.dp))
                        .testTag("music_sort_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.music_sort_desc),
                        tint = MusicPalette.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(MusicPalette.SurfaceOpaque)
                ) {
                    MusicSortOption.entries.forEach { option ->
                        val active = option == sortOption
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(option.labelRes),
                                    color = if (active) MusicPalette.RedAccent else MusicPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                sortOption = option
                                showSortMenu = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                    contentDescription = null,
                                    tint = MusicPalette.RedAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(if (sortAscending) R.string.music_sort_ascending else R.string.music_sort_descending),
                                    color = MusicPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            }
                        },
                        onClick = {
                            sortAscending = !sortAscending
                            showSortMenu = false
                        }
                    )
                }
            }

            val filterActive = onlyFavoritesFilter ||
                state.settings.hideShortClipsUnder30s ||
                state.settings.hideSmallFilesUnder100Kb ||
                state.settings.excludeVoiceRecordings

            IconButton(
                onClick = { showFiltersBar = !showFiltersBar },
                modifier = Modifier
                    .size(42.dp)
                    .musicCardSurface(
                        shape = RoundedCornerShape(10.dp),
                        isSelected = filterActive || showFiltersBar
                    )
                    .testTag("music_filter_button")
            ) {
                Icon(
                    Icons.Default.FilterList,
                    contentDescription = stringResource(R.string.music_filter_desc),
                    tint = if (filterActive || showFiltersBar) MusicPalette.RedAccent else MusicPalette.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showFiltersBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MusicFilterChip(
                    label = stringResource(R.string.favorites_title),
                    selected = onlyFavoritesFilter,
                    onClick = { onlyFavoritesFilter = !onlyFavoritesFilter }
                )
                MusicFilterChip(
                    label = stringResource(R.string.music_filter_lt_30s),
                    selected = state.settings.hideShortClipsUnder30s,
                    onClick = { onToggleHideShortClips(!state.settings.hideShortClipsUnder30s) }
                )
                MusicFilterChip(
                    label = stringResource(R.string.music_filter_lt_100kb),
                    selected = state.settings.hideSmallFilesUnder100Kb,
                    onClick = { onToggleHideSmallFiles(!state.settings.hideSmallFilesUnder100Kb) }
                )
                MusicFilterChip(
                    label = stringResource(R.string.music_filter_no_voice),
                    selected = state.settings.excludeVoiceRecordings,
                    onClick = { onToggleExcludeVoice(!state.settings.excludeVoiceRecordings) }
                )
            }
        }

        AnimatedContent(
            targetState = selectedSubTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "music_subtab_content",
            modifier = Modifier.weight(1f)
        ) { subTab ->
            when (subTab) {
                AllSongsSubTab.SONGS -> {
                    if (displayedTracks.isEmpty()) {
                        if (externalSearchQuery.isNotBlank()) {
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = onClearExternalSearch
                                )
                            }
                        } else {
                            MusicEmptyState(
                                icon = Icons.Default.MusicNote,
                                title = stringResource(R.string.music_no_songs_title),
                                subtitle = stringResource(R.string.music_no_songs_sub)
                            )
                        }
                    } else if (musicViewMode == BrowseViewMode.ICON) {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val columns = responsiveIconGridColumns(maxWidth.value)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("music_songs_grid"),
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(displayedTracks, key = { it.path }) { track ->
                                    val isCurrent = track.path == state.currentTrack?.path
                                    BrowseIconGridTile(
                                        title = track.title,
                                        subtitle = track.artist,
                                        icon = Icons.Default.MusicNote,
                                        iconTint = MusicPalette.RedAccent,
                                        isSelected = isCurrent,
                                        accentColor = MusicPalette.RedAccent,
                                        testTag = "music_song_grid_item_${track.fileName}",
                                        onClick = { onPlayTrack(track, displayedTracks) },
                                        onMoreClick = { onMoreTrackClick(track) },
                                        thumbnailSlot = if (!track.artworkCachePath.isNullOrBlank()) {
                                            {
                                                MusicArtworkImage(
                                                    artworkPath = track.artworkCachePath,
                                                    contentDescription = track.title,
                                                    size = 96.dp,
                                                    cornerRadius = 10.dp,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        } else null
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("music_songs_list"),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { onPlayAll(displayedTracks, false) },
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
                                        Text(stringResource(R.string.music_play_all_count_fmt, displayedTracks.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { onPlayAll(displayedTracks, true) },
                                        border = androidx.compose.foundation.BorderStroke(1.dp, musicSecondaryBorderColor()),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = musicSecondaryContainerColor(),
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
                                        Text(stringResource(R.string.music_shuffle), color = MusicPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            items(displayedTracks, key = { it.path }) { track ->
                                MusicTrackRow(
                                    track = track,
                                    isCurrentTrack = track.path == state.currentTrack?.path,
                                    isPlaying = state.isPlaying && track.path == state.currentTrack?.path,
                                    onClick = { onPlayTrack(track, displayedTracks) },
                                    onMoreClick = { onMoreTrackClick(track) }
                                )
                            }
                        }
                    }
                }

                AllSongsSubTab.ARTISTS -> {
                    if (filteredArtists.isEmpty()) {
                        if (externalSearchQuery.isNotBlank()) {
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = onClearExternalSearch
                                )
                            }
                        } else {
                            MusicEmptyState(
                                icon = Icons.Default.Person,
                                title = stringResource(R.string.music_no_artists_title),
                                subtitle = stringResource(R.string.music_no_artists_sub)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredArtists, key = { it.name }) { artist ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .musicCardSurface(shape = RoundedCornerShape(12.dp))
                                        .clickable { drillDown = AllSongsDrillDown.Artist(artist) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MusicArtworkImage(
                                        artworkPath = artist.artworkCachePath,
                                        contentDescription = artist.name,
                                        size = 46.dp,
                                        cornerRadius = 23.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = artist.name,
                                            color = MusicPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(
                                                if (artist.trackCount == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                                                artist.trackCount
                                            ),
                                            color = MusicPalette.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { onPlayAll(artist.tracks, false) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.music_play_item_desc, artist.name), tint = MusicPalette.RedAccent, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                AllSongsSubTab.ALBUMS -> {
                    if (filteredAlbums.isEmpty()) {
                        if (externalSearchQuery.isNotBlank()) {
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = onClearExternalSearch
                                )
                            }
                        } else {
                            MusicEmptyState(
                                icon = Icons.Default.Album,
                                title = stringResource(R.string.music_no_albums_title),
                                subtitle = stringResource(R.string.music_no_albums_sub)
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filteredAlbums, key = { "${it.name}_${it.artist}" }) { album ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .musicCardSurface(shape = RoundedCornerShape(14.dp))
                                        .clickable { drillDown = AllSongsDrillDown.Album(album) }
                                        .padding(8.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        MusicArtworkImage(
                                            artworkPath = album.artworkCachePath,
                                            contentDescription = album.name,
                                            size = 100.dp,
                                            cornerRadius = 10.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1.15f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(MusicPalette.RedAccent)
                                                .clickable { onPlayAll(album.tracks, false) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.music_play_album_desc), tint = MusicPalette.OnAccent, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = album.name,
                                        color = MusicPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val tracksCountLabel = stringResource(
                                        if (album.trackCount == 1) R.string.music_track_count_one else R.string.music_track_count_many,
                                        album.trackCount
                                    )
                                    Text(
                                        text = "${album.artist} • $tracksCountLabel",
                                        color = MusicPalette.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                AllSongsSubTab.FOLDERS -> {
                    if (filteredFolders.isEmpty()) {
                        if (externalSearchQuery.isNotBlank()) {
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = onClearExternalSearch
                                )
                            }
                        } else {
                            MusicEmptyState(
                                icon = Icons.Default.Folder,
                                title = stringResource(R.string.music_no_folders_title),
                                subtitle = stringResource(R.string.music_no_folders_sub)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredFolders, key = { it.path }) { folder ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .musicCardSurface(shape = RoundedCornerShape(12.dp))
                                        .clickable { drillDown = AllSongsDrillDown.Folder(folder) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MusicPalette.RedAccentSoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Folder, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(22.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            color = MusicPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val folderSongsLabel = stringResource(
                                            if (folder.trackCount == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                                            folder.trackCount
                                        )
                                        Text(
                                            text = "$folderSongsLabel • ${StorageDevice.formatBytes(folder.totalBytes)}",
                                            color = MusicPalette.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = folder.path,
                                            color = MusicPalette.TextMuted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onPlayAll(folder.tracks, false) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.music_play_folder_desc), tint = MusicPalette.RedAccent, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllSongsDetailView(
    detail: AllSongsDrillDown,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    currentTrackPath: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onPlayAll: (List<MusicTrack>, Boolean) -> Unit,
    onMoreTrackClick: (MusicTrack) -> Unit
) {
    val (title, subtitle, artwork, rawTracks) = when (detail) {
        is AllSongsDrillDown.Artist -> {
            val countLabel = stringResource(
                if (detail.artist.trackCount == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                detail.artist.trackCount
            )
            Quadruple(
                detail.artist.name,
                stringResource(R.string.music_artist_subtitle_fmt, countLabel),
                detail.artist.artworkCachePath,
                detail.artist.tracks
            )
        }
        is AllSongsDrillDown.Album -> {
            val countLabel = stringResource(
                if (detail.album.trackCount == 1) R.string.music_song_count_one else R.string.music_song_count_many,
                detail.album.trackCount
            )
            Quadruple(
                detail.album.name,
                "${detail.album.artist} • $countLabel",
                detail.album.artworkCachePath,
                detail.album.tracks
            )
        }
        is AllSongsDrillDown.Folder -> Quadruple(
            detail.folder.name,
            detail.folder.path,
            null,
            detail.folder.tracks
        )
    }
    val tracks = remember(rawTracks, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) rawTracks
        else rawTracks.filter {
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = MusicPalette.TextPrimary, modifier = Modifier.size(22.dp))
            }
            MusicArtworkImage(artworkPath = artwork, contentDescription = title, size = 44.dp, cornerRadius = 8.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = MusicPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = MusicPalette.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onPlayAll(tracks, false) },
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
                Text(stringResource(R.string.music_play_all), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onPlayAll(tracks, true) },
                enabled = tracks.isNotEmpty(),
                border = androidx.compose.foundation.BorderStroke(1.dp, musicSecondaryBorderColor()),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = musicSecondaryContainerColor(),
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
                Text(stringResource(R.string.music_shuffle), color = MusicPalette.TextPrimary, fontSize = 13.sp)
            }
        }

        if (tracks.isEmpty() && externalSearchQuery.isNotBlank()) {
            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                UnifiedSearchEmptyState(
                    query = externalSearchQuery,
                    onClearSearch = onClearExternalSearch
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(tracks, key = { it.path }) { track ->
                    MusicTrackRow(
                        track = track,
                        isCurrentTrack = track.path == currentTrackPath,
                        isPlaying = isPlaying && track.path == currentTrackPath,
                        onClick = { onPlayTrack(track, tracks) },
                        onMoreClick = { onMoreTrackClick(track) }
                    )
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun MusicFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .then(
                if (selected) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MusicPalette.RedAccent)
                        .border(1.dp, MusicPalette.RedAccent, RoundedCornerShape(14.dp))
                } else {
                    Modifier.musicCardSurface(shape = RoundedCornerShape(14.dp))
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) MusicPalette.OnAccent else MusicPalette.TextPrimary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
