package com.ferlagod.musika.ui.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.ShimmerTrackList
import com.ferlagod.musika.ui.common.ArtistAvatar
import com.ferlagod.musika.ui.common.EmptyState
import com.ferlagod.musika.ui.library.BackTopBar

@Composable
fun DiscoverArtistScreen(onBack: () -> Unit, vm: DiscoverArtistViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requestDownload = rememberDownloadRequester(vm)
    ProvideTrackPreview(vm) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar("", onBack)
        when (val s = state) {
            ArtistTracksState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is ArtistTracksState.Error -> ErrorState(s.message, onRetry = vm::load)
            is ArtistTracksState.Loaded -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ArtistAvatar(vm.route.name, 168.dp, inDiscover = true)
                        Spacer(Modifier.height(12.dp))
                        Text(vm.route.name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        vm.route.seed?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.discover_because, it),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (s.tracks.isEmpty()) {
                    item { EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Search) }
                } else {
                    item {
                        DownloadAllHeader(
                            title = stringResource(R.string.discover_popular),
                            pending = vm.downloadable(s.tracks).size,
                            onDownloadAll = { requestDownload(s.tracks, null) },
                        )
                    }
                    remoteTracks(s.tracks, statuses, onDownload = { requestDownload(listOf(it), null) }, onPlayLocal = vm::playLocal, numbered = true)
                }
            }
        }
    }
    }
    DownloadNotice(vm)
}

/** Canciones de un mix o lista de YouTube Music, con cabecera grande y «Descargar N». */
@Composable
fun DiscoverPlaylistScreen(onBack: () -> Unit, vm: DiscoverPlaylistViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requestDownload = rememberDownloadRequester(vm)
    val route = vm.route
    ProvideTrackPreview(vm) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar("", onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    RemoteArtwork(route.artworkUrl, Modifier.size(220.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (route.isMix) stringResource(R.string.discover_mix_of, route.title) else route.title, style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    route.subtitle?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            when (val s = state) {
                ArtistTracksState.Loading -> item { ShimmerTrackList(rows = 5) }
                is ArtistTracksState.Error -> item { ErrorState(s.message, onRetry = vm::load) }
                is ArtistTracksState.Loaded -> if (s.tracks.isEmpty()) {
                    item { EmptyState(stringResource(R.string.discover_no_results), icon = Icons.Default.Search) }
                } else {
                    item {
                        DownloadAllHeader(
                            title = pluralStringResource(R.plurals.discover_mix_songs, s.tracks.size, s.tracks.size),
                            pending = vm.downloadable(s.tracks).size,
                            onDownloadAll = { requestDownload(s.tracks, route.url) },
                        )
                    }
                    remoteTracks(s.tracks, statuses, onDownload = { requestDownload(listOf(it), route.url) }, onPlayLocal = vm::playLocal)
                }
            }
        }
    }
    }
    DownloadNotice(vm)
}
