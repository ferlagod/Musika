package com.ferlagod.musika.data.repository

import com.ferlagod.musika.data.remote.DeezerSource
import com.ferlagod.musika.data.remote.RemoteArtistIds
import com.ferlagod.musika.core.di.IoDispatcher
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ferlagod.musika.data.discover.FavoritesTaste
import com.ferlagod.musika.data.discover.LibraryAnalyzer
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.local.db.dao.DiscoveredItemDao
import com.ferlagod.musika.data.local.db.dao.DiscoverFeedbackDao
import com.ferlagod.musika.data.local.db.dao.DiscoverImpressionDao
import com.ferlagod.musika.data.local.db.entity.DiscoverFeedbackEntity
import com.ferlagod.musika.data.local.db.entity.FeedbackKind
import com.ferlagod.musika.data.discover.Freshness
import com.ferlagod.musika.data.discover.HiddenFilter
import com.ferlagod.musika.data.discover.TasteModel
import com.ferlagod.musika.data.discover.NewReleases
import com.ferlagod.musika.domain.model.WeightedName
import com.ferlagod.musika.domain.model.HiddenRecommendation
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemEntity
import com.ferlagod.musika.data.local.db.entity.DiscoveredItemType
import com.ferlagod.musika.data.local.db.entity.ReasonType
import com.ferlagod.musika.data.remote.LastFmApi
import com.ferlagod.musika.data.remote.LastFmException
import com.ferlagod.musika.data.remote.ListenBrainzLabsApi
import com.ferlagod.musika.data.remote.MusicBrainzApi
import com.ferlagod.musika.data.remote.youtube.YouTubeMusicSource
import com.ferlagod.musika.domain.model.ArtistNames
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.GenreDiscovery
import com.ferlagod.musika.domain.model.RecommendationReason
import com.ferlagod.musika.domain.model.RemoteResults
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.repository.DiscoverRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiscoverRepositoryImpl @Inject constructor(
    private val dao: DiscoveredItemDao,
    private val library: LibraryRepository,
    private val history: PlayHistoryRepository,
    private val settings: SettingsRepository,
    private val lastFm: LastFmApi,
    private val musicBrainz: MusicBrainzApi,
    private val listenBrainz: ListenBrainzLabsApi,
    private val deezer: DeezerSource,
    private val artistIds: RemoteArtistIds,
    private val youtube: YouTubeMusicSource,
    private val favorites: FavoritesRepository,
    private val feedback: DiscoverFeedbackDao,
    private val impressions: DiscoverImpressionDao,
    private val prefs: DataStore<Preferences>,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DiscoverRepository {

    private val refreshLock = Mutex()
    private val mbLock = Mutex()
    private var lastMbCall = 0L
    /** Peticiones a YouTube a la vez como mucho: más rápido que de una en una sin parecer un robot. */
    private val youtubeGate = Semaphore(YOUTUBE_PARALLEL)
    private val genreCache = ConcurrentHashMap<String, GenreDiscovery>()

    override fun observeRecommendations(): Flow<List<DiscoveredItem>> =
        combine(dao.observeAll(), feedback.observeAll()) { rows, notes ->
            val hidden = hiddenFilter(notes)
            rows.sortedByDescending { it.score }.map { it.toDomain() }.filter(hidden::keep)
        }.flowOn(io)

    private fun hiddenFilter(notes: List<DiscoverFeedbackEntity>) = HiddenFilter(
        hiddenArtists = notes.filter { it.kind == FeedbackKind.HIDDEN_ARTIST }.map { it.target },
        hiddenItems = notes.filter { it.kind == FeedbackKind.HIDDEN_ITEM }.mapTo(HashSet()) { it.target },
    )

    override fun observeHidden(): Flow<List<HiddenRecommendation>> = feedback.observeAll().map { notes ->
        notes.filter { it.kind != FeedbackKind.DOWNLOADED }
            .map { HiddenRecommendation(it.target, it.label, isArtist = it.kind == FeedbackKind.HIDDEN_ARTIST) }
    }

    override suspend fun hideArtist(artist: String) = withContext(io) {
        val name = artist.trim()
        val target = MusicMatching.normalize(name)
        if (target.isEmpty()) return@withContext
        feedback.upsertAll(listOf(DiscoverFeedbackEntity(FeedbackKind.HIDDEN_ARTIST, target, name, name, System.currentTimeMillis())))
    }

    override suspend fun hideItem(item: DiscoveredItem) = withContext(io) {
        val (label, artist) = when (item) {
            is DiscoveredItem.Artist -> item.name to item.name
            is DiscoveredItem.Track -> "${item.title} · ${item.artist}" to item.artist
            is DiscoveredItem.Album -> "${item.title} · ${item.artist}" to item.artist
            is DiscoveredItem.Playlist -> item.title to null
        }
        feedback.upsertAll(listOf(DiscoverFeedbackEntity(FeedbackKind.HIDDEN_ITEM, item.key, label, artist, System.currentTimeMillis())))
    }

    override suspend fun unhide(hidden: HiddenRecommendation) = withContext(io) {
        feedback.delete(if (hidden.isArtist) FeedbackKind.HIDDEN_ARTIST else FeedbackKind.HIDDEN_ITEM, hidden.target)
    }

    override suspend fun clearHidden() = withContext(io) { feedback.clearHidden() }

    override suspend fun markEngaged(key: String) = withContext(io) { impressions.markEngaged(key) }

    override fun trackKey(track: RemoteTrack): String = "youtube_music:track:${MusicMatching.trackKey(track.title, track.artist)}"

    override suspend fun recordDownloaded(tracks: List<RemoteTrack>) = withContext(io) {
        val now = System.currentTimeMillis()
        feedback.upsertAll(tracks.map { t ->
            DiscoverFeedbackEntity(FeedbackKind.DOWNLOADED, MusicMatching.trackKey(t.title, t.artist), t.title, t.artist, now)
        })
    }

    override suspend fun findAlbum(artist: String, title: String): Result<DiscoveredItem.Playlist?> = withContext(io) {
        runCatchingNonCancel {
            val wantedArtist = MusicMatching.artistKey(artist)
            val wantedTitle = MusicMatching.baseTitle(title)
            val found = youtube.searchAlbums("$artist $title", limit = 6)
            // El título tiene que coincidir; el artista va en «owner» si YouTube lo da
            val best = found.firstOrNull { MusicMatching.baseTitle(it.title) == wantedTitle && it.owner?.let { o -> wantedArtist in MusicMatching.normalize(o) } != false }
                ?: found.firstOrNull { MusicMatching.baseTitle(it.title) == wantedTitle }
            best?.let { p ->
                DiscoveredItem.Playlist(
                    key = "youtube_music:album:${p.url.hashCode()}", source = DiscoverySource.YOUTUBE_MUSIC,
                    reason = RecommendationReason.NewRelease(artist), artworkUrl = p.artworkUrl, score = 1f,
                    title = p.title, owner = p.owner ?: artist, url = p.url, trackCount = p.trackCount,
                )
            }
        }
    }

    /**
     * Discos de los últimos meses de los artistas que más escuchas. Un fallo del servicio solo deja la sección vacía: no impide el resto de recomendaciones.
     */
    private suspend fun newReleaseRows(taste: TasteModel.Taste, tracks: List<LocalTrack>, now: Long): List<DiscoveredItemEntity> {
        val artists = taste.artists.take(RELEASE_ARTISTS)
        if (artists.isEmpty()) return emptyList()
        val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val from = today.minusDays(RELEASE_WINDOW_DAYS)
        val names = artists.map { it.name }
        val fromDeezer = coroutineScope {
            names.map { name -> async { runCatchingNonCancel { deezer.releases(name) }.onFailure { android.util.Log.w(TAG, "Novedades de Deezer", it) }.getOrNull() } }.awaitAll()
        }
        // MusicBrainz solo si Deezer no ha contestado para nadie: va muy lento
        val source = if (fromDeezer.any { it != null }) DiscoverySource.DEEZER else DiscoverySource.MUSICBRAINZ
        val candidates = if (source == DiscoverySource.DEEZER) fromDeezer.filterNotNull().flatten() else releasesFromMusicBrainz(names, from, today)
        val releases = NewReleases.select(candidates, artists.associate { it.name to it.weight }, tracks, from, today)
        return releases.take(MAX_RELEASES).map { r ->
            DiscoveredItemEntity(
                key = "${source.name.lowercase()}:release:${r.id}",
                type = DiscoveredItemType.ALBUM,
                source = source,
                reasonType = ReasonType.NEW_RELEASE,
                reasonSeed = r.artist,
                title = r.title,
                subtitle = r.artist,
                album = r.date, year = r.date.take(4).toIntOrNull(), trackCount = null, durationMs = null,
                artworkUrl = r.artworkUrl, externalId = r.id.takeIf { source == DiscoverySource.MUSICBRAINZ }, isrc = null, url = null, tags = r.kind,
                localTrackId = null,
                score = r.score,
                fetchedAtEpochMs = now,
            )
        }
    }

    private suspend fun releasesFromMusicBrainz(artists: List<String>, from: java.time.LocalDate, to: java.time.LocalDate): List<NewReleases.Candidate> =
        coroutineScope {
            NewReleases.queries(artists, from, to).map { q ->
                async {
                    runCatchingNonCancel { musicBrainzThrottled { musicBrainz.searchReleaseGroups(q).releaseGroups } }
                        .onFailure { android.util.Log.w(TAG, "Novedades de MusicBrainz", it) }
                        .getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }.let(NewReleases::fromMusicBrainz)

    /**
     * Una petición nueva por segundo como pide MusicBrainz, sin esperar a que termine la anterior (tarda
     * varios segundos en contestar); si responde «ocupado» (503), un reintento.
     */
    private suspend fun <T> musicBrainzThrottled(block: suspend () -> T): T {
        repeat(2) { attempt ->
            mbLock.withLock {
                val wait = lastMbCall + MB_INTERVAL_MS - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                lastMbCall = System.currentTimeMillis()
            }
            try {
                return block()
            } catch (e: HttpException) {
                if (e.code() != 503 || attempt == 1) throw e
                delay(MB_BUSY_RETRY_MS)
            }
        }
        error("inalcanzable")
    }

    override fun observeTopGenres(limit: Int): Flow<List<String>> {
        val since = System.currentTimeMillis() - TASTE_WINDOW_MS
        return combine(library.observeTracks(), history.observeEventsSince(since), favorites.observeFavorites()) { tracks, events, liked ->
            TasteModel.build(tracks, liked, events, emptyList(), System.currentTimeMillis()).genres.take(limit).map { it.name }
        }
            .flowOn(io)
            .distinctUntilChanged()
    }

    /** Gustos actuales: Favoritas, escuchas recientes, saltos y lo descubierto aquí que has escuchado. */
    private suspend fun currentTaste(tracks: List<LocalTrack>, liked: List<LocalTrack>, hidden: HiddenFilter, now: Long): TasteModel.Taste {
        val since = now - TASTE_WINDOW_MS
        val hits = feedback.byKind(FeedbackKind.DOWNLOADED).mapTo(HashSet()) { it.target }
        return TasteModel.build(
            tracks = tracks,
            liked = liked,
            plays = history.eventsSince(since),
            skips = history.skipsSince(since),
            now = now,
            discoverHits = hits,
            isHidden = hidden::isHiddenArtist,
        )
    }

    override suspend fun refreshRecommendations(force: Boolean): Result<Int> = withContext(io) {
        refreshLock.withLock {
            val now = System.currentTimeMillis()
            val liked = favorites.observeFavorites().first()
            val tracks = library.getAllTracks()
            val hidden = hiddenFilter(feedback.observeAll().first())
            val taste = currentTaste(tracks, liked, hidden, now)
            val topGenres = taste.genres.take(GENRE_SEEDS).map { it.name }
            // Si cambian las Favoritas, tus artistas o tus géneros principales, se recalcula aunque la caché sea reciente.
            val signature = listOf(
                liked.map { it.id }.sorted().hashCode().toString(),
                taste.artists.take(SIGNATURE_ARTISTS).joinToString(",") { MusicMatching.normalize(it.name) },
                topGenres.joinToString(","),
            ).joinToString("|")
            val newest = dao.newestFetchedAt()
            if (!force && newest != null && now - newest < MAX_AGE_MS && signature == storedSignature()) {
                return@withLock Result.success(-1)
            }
            runCatchingNonCancel {
                val index = MusicMatching.LibraryIndex(tracks)
                // Lo que no te interesa cuenta como si ya lo tuvieras: ni se recomienda ni se usa de semilla
                val isKnown: (String) -> Boolean = { index.ownsArtist(it) || hidden.isHiddenArtist(it) }
                val key = settings.settings.first().lastFmApiKey
                val source = if (key != null) DiscoverySource.LASTFM else DiscoverySource.DEEZER

                // Cada recarga parte de tus artistas principales y de otros sorteados entre los que te gustan
                val seeds = TasteModel.pickSeeds(taste.artists, SEEDS, fixed = FIXED_SEEDS, pool = SEED_POOL, random = kotlin.random.Random(now))
                val bySeed = seeds.associateBy { it.name }
                fun reasonFor(seed: String) =
                    if (bySeed[seed]?.fromLikes == true) ReasonType.SIMILAR_TO_LIKED else ReasonType.SIMILAR_TO_ARTIST

                fun mixRows(radios: List<Radio>, similarBySeed: Map<String, List<String>>) = radios.mapIndexed { i, r ->
                    // Debajo del mix, artistas que suenan en él y que no tienes; si la radio no cargó, los parecidos.
                    val names = FavoritesTaste.newArtists(r.tracks, index).filterNot(hidden::isHiddenArtist).ifEmpty {
                        similarBySeed[r.artist].orEmpty().filterNot(isKnown)
                    }.take(3)
                    DiscoveredItemEntity(
                        key = "youtube_music:mix:${MusicMatching.normalize(r.artist)}|${MusicMatching.normalize(r.label)}",
                        type = DiscoveredItemType.PLAYLIST,
                        source = DiscoverySource.YOUTUBE_MUSIC,
                        reasonType = reasonFor(r.artist),
                        reasonSeed = r.artist,
                        title = r.label,
                        subtitle = names.joinToString(", ").ifEmpty { null },
                        album = null, year = null, trackCount = null, durationMs = null,
                        artworkUrl = r.artworkUrl, externalId = null, isrc = null, url = r.url, tags = null,
                        localTrackId = null,
                        score = 1f - i * 0.01f,
                        fetchedAtEpochMs = now,
                    )
                }

                // La primera vez no hay nada en pantalla: cada sección se enseña en cuanto llega. Con
                // recomendaciones anteriores a la vista se cambian todas juntas al final, sin saltos.
                suspend fun show(rows: List<DiscoveredItemEntity>) {
                    if (newest == null && rows.isNotEmpty()) dao.upsertAll(rows.map { it.copy(fetchedAtEpochMs = now - 1) })
                }

                // Todo lo que no depende de otra cosa se pide a la vez
                val rows = coroutineScope {
                    val similar = async {
                        seeds.map { seed ->
                            async {
                                runCatchingNonCancel {
                                    if (key != null) similarFromLastFm(seed.name, key) else similarWithoutKey(seed.name)
                                }.onFailure { if (it is LastFmException && it.isInvalidKey) throw it }
                                    .getOrNull()?.let { WeightedName(seed.name, seed.weight) to it }
                            }
                        }.awaitAll().filterNotNull()
                    }
                    val radiosLoading = async { seedRadios(seeds).also { show(mixRows(it, emptyMap())) } }
                    val genreRows = async { genrePlaylists(topGenres, now).also { show(it) } }
                    val releaseRows = async { newReleaseRows(taste, tracks, now).also { show(it) } }

                    val perSeed = similar.await()
                    val merged = LibraryAnalyzer.mergeSimilar(perSeed, isOwned = isKnown)
                    val artistRows = merged.map { m ->
                        DiscoveredItemEntity(
                            // El prefijo es el de siempre: así se recuerda lo ya mostrado antes de usar Deezer
                            key = "${if (key != null) "lastfm" else "musicbrainz"}:artist:${MusicMatching.normalize(m.name)}",
                            type = DiscoveredItemType.ARTIST,
                            source = source,
                            reasonType = reasonFor(m.seed),
                            reasonSeed = m.seed,
                            title = m.name,
                            subtitle = null, album = null, year = null, trackCount = null, durationMs = null,
                            artworkUrl = null, externalId = null, isrc = null, url = null, tags = null,
                            localTrackId = null,
                            score = m.score,
                            fetchedAtEpochMs = now,
                        )
                    }

                    show(artistRows)
                    val recommended = merged.mapTo(HashSet()) { MusicMatching.normalize(it.name) }
                    val genreArtists = async { genreArtistRows(topGenres, key, { isKnown(it) || MusicMatching.normalize(it) in recommended }, now) }
                    val songArtists = LibraryAnalyzer.diversify(merged, MAX_SONG_ARTISTS_PER_SEED).take(TOP_ARTISTS_FOR_SONGS)
                    val fromArtists = async { topSongsOf(songArtists, index) }

                    val radios = radiosLoading.await()
                    // Las radios suelen estar llenas del propio artista; se completan con lo más popular de
                    // los artistas parecidos que no tienes, con menos peso que lo que sale en las radios.
                    // Para esas canciones se reparten los artistas entre semillas: así no salen todas de la misma.
                    val artistOfRadio = radios.associate { it.label to it.artist }
                    val fromRadios = FavoritesTaste.newTracks(radios.map { it.label to it.tracks }, index, NEW_TRACKS)
                        .map { it.copy(seed = artistOfRadio[it.seed] ?: it.seed) }
                    val newTracks = (fromRadios + fromArtists.await())
                        .filterNot { hidden.isHiddenArtist(it.track.artist) }
                        .distinctBy { MusicMatching.trackKey(it.track.title, it.track.artist) }
                        .sortedByDescending { it.score }
                        .take(NEW_TRACKS)
                    val trackRows = newTracks.map { n ->
                        val t = n.track
                        DiscoveredItemEntity(
                            key = "youtube_music:track:${MusicMatching.trackKey(t.title, t.artist)}",
                            type = DiscoveredItemType.TRACK,
                            source = DiscoverySource.YOUTUBE_MUSIC,
                            reasonType = reasonFor(n.seed),
                            reasonSeed = n.seed,
                            title = t.title,
                            subtitle = t.artist,
                            album = t.album, year = null, trackCount = null, durationMs = t.durationMs,
                            artworkUrl = t.artworkUrl, externalId = null, isrc = null, url = t.sourceUrl, tags = null,
                            localTrackId = null,
                            score = n.score,
                            fetchedAtEpochMs = now,
                        )
                    }

                    show(trackRows)
                    val similarBySeed = perSeed.associate { (seed, list) -> seed.name to list.map { it.first } }
                    artistRows + mixRows(radios, similarBySeed) + trackRows + genreRows.await() + releaseRows.await() + genreArtists.await()
                }
                if (rows.isEmpty() && (seeds.isNotEmpty() || topGenres.isNotEmpty())) {
                    throw java.io.IOException("Sin respuesta del servicio de recomendaciones")
                }
                val previous = impressions.byKeys(rows.map { it.key }).associateBy { it.key }
                val fresh = Freshness.apply(rows, previous, now)
                dao.replaceAll(fresh.rows, now)
                impressions.upsertAll(fresh.impressions)
                impressions.deleteOlderThan(now - IMPRESSIONS_TTL_MS)
                saveSignature(signature)
                fresh.rows.size
            }
        }
    }

    override suspend fun exploreGenre(genre: String): Result<GenreDiscovery> = withContext(io) {
        val clean = genre.trim()
        val key = MusicMatching.normalize(clean)
        if (key.isEmpty()) return@withContext Result.success(GenreDiscovery(clean, emptyList(), emptyList()))

        runCatchingNonCancel {
            val index = MusicMatching.LibraryIndex(library.getAllTracks())
            val hidden = hiddenFilter(feedback.observeAll().first())
            val isKnown: (String) -> Boolean = { index.ownsArtist(it) || hidden.isHiddenArtist(it) }
            genreCache[key]?.let { cached ->
                return@runCatchingNonCancel cached.copy(tracks = cached.tracks.map(index::mark), artists = cached.artists.filterNot(isKnown))
            }
            val apiKey = settings.settings.first().lastFmApiKey
            val (playlists, songs, tagArtists) = coroutineScope {
                val pl = async { runCatchingNonCancel { youtube.searchPlaylists("$clean music", limit = 8) }.getOrDefault(emptyList()) }
                val tr = async { runCatchingNonCancel { youtube.searchSongs("$clean music", limit = 25) }.getOrDefault(emptyList()) }
                val ar = async { apiKey?.let { k -> runCatchingNonCancel { genreArtistsFromLastFm(clean, k) }.getOrNull() }.orEmpty() }
                Triple(pl.await(), tr.await(), ar.await())
            }
            val mappedPlaylists = playlists.mapIndexed { i, p ->
                DiscoveredItem.Playlist(
                    key = "youtube_music:genre_pl:$key:${p.url.hashCode()}",
                    source = DiscoverySource.YOUTUBE_MUSIC,
                    reason = RecommendationReason.PopularInGenre(clean),
                    artworkUrl = p.artworkUrl,
                    score = 1f - i * 0.01f,
                    title = p.title,
                    owner = p.owner,
                    url = p.url,
                    trackCount = p.trackCount,
                )
            }
            val marked = songs
                .distinctBy { MusicMatching.trackKey(it.title, it.artist) }
                .map(index::mark)
                .sortedBy { it.isOwned } // primero las canciones nuevas que no tienes en tu biblioteca
            // Con Last.fm, los artistas más escuchados con esa etiqueta; si no, los de las canciones del género
            val artists = tagArtists.ifEmpty { songs.map { ArtistNames.split(it.artist).first() } }
                .filterNot { isKnown(it) || MusicMatching.normalize(it).isEmpty() }
                .distinctBy { MusicMatching.normalize(it) }
                .take(GENRE_ARTISTS)
            val result = GenreDiscovery(clean, mappedPlaylists, marked, artists)
            if (mappedPlaylists.isNotEmpty() || marked.isNotEmpty()) {
                genreCache[key] = result
            }
            result
        }
    }

    /** Artistas más escuchados con la etiqueta [genre] en Last.fm (sus etiquetas van en minúsculas). */
    private suspend fun genreArtistsFromLastFm(genre: String, apiKey: String): List<String> {
        val response = lastFmCall { lastFm.tagTopArtists(genre.lowercase(), apiKey) }
        response.error?.let { throw LastFmException(it, response.message) }
        return response.topArtists?.artist.orEmpty().map { it.name }
    }

    /**
     * Artistas destacados de tus géneros principales que no tienes (solo con clave de Last.fm: sin
     * ella no hay una fuente fiable de popularidad por género).
     */
    private suspend fun genreArtistRows(genres: List<String>, apiKey: String?, isKnown: (String) -> Boolean, now: Long): List<DiscoveredItemEntity> {
        if (apiKey == null) return emptyList()
        return coroutineScope {
            genres.mapIndexed { gi, genre ->
                async {
                    runCatchingNonCancel { genreArtistsFromLastFm(genre, apiKey) }.getOrDefault(emptyList())
                        .filterNot(isKnown)
                        .take(GENRE_ARTISTS)
                        .mapIndexed { i, name ->
                            DiscoveredItemEntity(
                                key = "lastfm:genre_artist:${MusicMatching.normalize(genre)}:${MusicMatching.normalize(name)}",
                                type = DiscoveredItemType.ARTIST,
                                source = DiscoverySource.LASTFM,
                                reasonType = ReasonType.POPULAR_IN_GENRE,
                                reasonSeed = genre,
                                title = name,
                                subtitle = null, album = null, year = null, trackCount = null, durationMs = null,
                                artworkUrl = null, externalId = null, isrc = null, url = null, tags = null,
                                localTrackId = null,
                                // Por debajo de los parecidos a tus artistas: estos son más genéricos
                                score = 0.5f - gi * 0.05f - i * 0.01f,
                                fetchedAtEpochMs = now,
                            )
                        }
                }
            }.awaitAll().flatten()
        }
    }

    /** Playlists destacadas de los géneros más escuchados para la sección del feed principal. */
    private suspend fun genrePlaylists(genres: List<String>, now: Long): List<DiscoveredItemEntity> = coroutineScope {
        genres.mapIndexed { gi, genre ->
            async {
                val key = MusicMatching.normalize(genre)
                runCatchingNonCancel { youtubeGate.withPermit { youtube.searchPlaylists("$genre music", limit = PLAYLISTS_PER_GENRE) } }
                    .getOrDefault(emptyList())
                    .mapIndexed { pi, p ->
                        DiscoveredItemEntity(
                            key = "youtube_music:genre:$key:${p.url.hashCode()}",
                            type = DiscoveredItemType.PLAYLIST,
                            source = DiscoverySource.YOUTUBE_MUSIC,
                            reasonType = ReasonType.POPULAR_IN_GENRE,
                            reasonSeed = genre,
                            title = p.title,
                            subtitle = p.owner,
                            album = null, year = null, trackCount = p.trackCount, durationMs = null,
                            artworkUrl = p.artworkUrl, externalId = null, isrc = null, url = p.url, tags = null,
                            localTrackId = null,
                            score = 0.85f - gi * 0.05f - pi * 0.01f,
                            fetchedAtEpochMs = now,
                        )
                    }
            }
        }.awaitAll().flatten()
    }

    /** Radio de YouTube Music ya cargada: [label] es la canción (o el artista) de la que parte. */
    private class Radio(val label: String, val artist: String, val url: String, val artworkUrl: String?, val tracks: List<RemoteTrack>)

    /**
     * Un mix por semilla: a partir de su canción que más te gusta o más escuchas; si no hay ninguna
     * clara, de una canción popular del artista. Un fallo en una no impide las demás.
     */
    private suspend fun seedRadios(seeds: List<TasteModel.TasteArtist>): List<Radio> = coroutineScope {
        seeds.map { seed ->
            async {
                val song = seed.bestSong
                val (url, first) = runCatchingNonCancel {
                    youtubeGate.withPermit {
                        if (song != null) youtube.mixForSong(song.title, seed.name, song.durationMs) else youtube.mixFor(seed.name)
                    }
                }.getOrNull() ?: return@async null
                Radio(song?.title ?: seed.name, seed.name, url, first.artworkUrl, radioTracks(url))
            }
        }.awaitAll().filterNotNull()
    }

    /** Las canciones más populares (en YouTube Music) de cada artista recomendado que sean nuevas. */
    private suspend fun topSongsOf(artists: List<LibraryAnalyzer.MergedArtist>, index: MusicMatching.LibraryIndex): List<FavoritesTaste.NewTrack> =
        coroutineScope {
            artists.map { m ->
                async {
                    val wanted = MusicMatching.artistKey(m.name)
                    runCatchingNonCancel { youtubeGate.withPermit { youtube.searchSongs(m.name, limit = 10) } }.getOrDefault(emptyList())
                        .filter { val got = MusicMatching.normalize(it.artist); got == wanted || wanted in got }
                        .filter { FavoritesTaste.isNew(it, index) }
                        .distinctBy { MusicMatching.baseTitle(it.title) }
                        .take(SONGS_PER_ARTIST)
                        .mapIndexed { i, t -> FavoritesTaste.NewTrack(t, m.seed, ARTIST_SONG_WEIGHT * m.score * (1f - 0.1f * i)) }
                }
            }.awaitAll().flatten()
        }

    /** Canciones de una radio; YouTube falla a veces de forma pasajera, así que se reintenta una vez. */
    private suspend fun radioTracks(url: String): List<RemoteTrack> {
        repeat(2) { attempt ->
            runCatchingNonCancel { youtubeGate.withPermit { youtube.playlist(url, maxItems = RADIO_TRACKS).tracks } }
                .onSuccess { if (it.isNotEmpty()) return it }
                .onFailure { android.util.Log.w(TAG, "Radio $url (intento ${attempt + 1})", it) }
            if (attempt == 0) delay(RETRY_DELAY_MS)
        }
        return emptyList()
    }

    private suspend fun storedSignature(): String? = prefs.data.first()[SIGNATURE_KEY]
    private suspend fun saveSignature(value: String) { prefs.edit { it[SIGNATURE_KEY] = value } }

    override suspend fun playlist(url: String): Result<RemoteResults> = withContext(io) {
        runCatchingNonCancel {
            val index = MusicMatching.LibraryIndex(library.getAllTracks())
            val results = youtube.playlist(url)
            results.copy(tracks = results.tracks.map(index::mark))
        }
    }

    private suspend fun similarFromLastFm(artist: String, key: String): List<Pair<String, Float>> {
        val response = lastFmCall { lastFm.similarArtists(artist, key) }
        response.error?.let { throw LastFmException(it, response.message) }
        return response.similar?.artist.orEmpty().map { it.name to (it.match?.toFloatOrNull() ?: 0f) }
    }

    /** Deezer y, si falla o no conoce al artista, ListenBrainz (con un tope de espera si es lo segundo). */
    private suspend fun similarWithoutKey(artist: String): List<Pair<String, Float>> {
        val found = runCatchingNonCancel { deezer.similar(artist) }.onFailure { android.util.Log.w(TAG, "Parecidos de Deezer", it) }
        found.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (found.isFailure) return similarFromListenBrainz(artist)
        return withTimeoutOrNull(RESERVE_TIMEOUT_MS) { similarFromListenBrainz(artist) }.orEmpty()
    }

    private suspend fun similarFromListenBrainz(artist: String): List<Pair<String, Float>> {
        val mbid = mbidFor(artist) ?: return emptyList()
        val list = listenBrainz.similarArtists(mbid).take(30)
        val max = list.maxOfOrNull { it.score }?.takeIf { it > 0 } ?: return emptyList()
        return list.map { it.name to (it.score / max).toFloat() }
    }

    private suspend fun mbidFor(artist: String): String? {
        val norm = MusicMatching.normalize(artist)
        return artistIds.get(RemoteArtistIds.Service.MUSICBRAINZ, norm) {
            val escaped = artist.replace("\"", "\\\"")
            val found = musicBrainzThrottled { musicBrainz.searchArtist("artist:\"$escaped\"").artists }
            (found.firstOrNull { MusicMatching.normalize(it.name) == norm && it.score >= 80 } ?: found.firstOrNull { it.score >= 95 })?.id
        }
    }

    override suspend fun topTracks(artist: String): Result<List<RemoteTrack>> = withContext(io) {
        runCatchingNonCancel {
            val index = MusicMatching.LibraryIndex(library.getAllTracks())
            val key = settings.settings.first().lastFmApiKey
            val fromLastFm = key?.let { k ->
                runCatchingNonCancel {
                    val r = lastFmCall { lastFm.topTracks(artist, k) }
                    r.error?.let { throw LastFmException(it, r.message) }
                    r.topTracks?.track.orEmpty().map { RemoteTrack(title = it.name, artist = it.artist?.name ?: artist) }
                }.getOrNull()
            }
            val tracks = fromLastFm?.takeIf { it.isNotEmpty() } ?: run {
                // Sin Last.fm: canciones de YouTube Music del artista (vienen ordenadas por popularidad).
                val wanted = MusicMatching.artistKey(artist)
                youtube.searchSongs(artist, limit = 40)
                    .filter { val got = MusicMatching.normalize(it.artist); got == wanted || wanted in got }
                    .distinctBy { MusicMatching.baseTitle(it.title) }
                    .take(25)
            }
            tracks.map(index::mark)
        }
    }

    override suspend fun search(query: String): Result<RemoteResults> = withContext(io) {
        runCatchingNonCancel {
            val index = MusicMatching.LibraryIndex(library.getAllTracks())
            val text = query.trim()
            val results = youtube.fromUrl(text) ?: RemoteResults(youtube.searchSongs(text))
            results.copy(tracks = results.tracks.map(index::mark))
        }
    }

    /** Last.fm responde 4xx con el error en el cuerpo; se traduce a [LastFmException]. */
    private suspend fun <T> lastFmCall(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw when (e.code()) {
            403 -> LastFmException(10, "Clave de Last.fm no válida")
            429 -> LastFmException(29, "Límite de Last.fm superado")
            else -> e
        }
    }

    private fun DiscoveredItemEntity.toDomain(): DiscoveredItem {
        val reason = when (reasonType) {
            ReasonType.SIMILAR_TO_LIKED -> RecommendationReason.SimilarToLiked(reasonSeed)
            ReasonType.POPULAR_IN_GENRE -> RecommendationReason.PopularInGenre(reasonSeed)
            ReasonType.NEW_RELEASE -> RecommendationReason.NewRelease(reasonSeed)
            else -> RecommendationReason.SimilarToArtist(reasonSeed)
        }
        return when (type) {
            DiscoveredItemType.PLAYLIST -> DiscoveredItem.Playlist(
                key = key, source = source, reason = reason, artworkUrl = artworkUrl, score = score,
                title = title, owner = subtitle, url = url.orEmpty(), trackCount = trackCount,
            )
            DiscoveredItemType.ALBUM -> DiscoveredItem.Album(
                key = key, source = source, reason = reason, artworkUrl = artworkUrl, score = score,
                title = title, artist = subtitle.orEmpty(), year = year, trackCount = trackCount, musicBrainzId = externalId,
                releaseDate = album, kind = tags,
            )
            DiscoveredItemType.TRACK -> DiscoveredItem.Track(
                key = key, source = source, reason = reason, artworkUrl = artworkUrl, score = score,
                title = title, artist = subtitle.orEmpty(), album = album, durationMs = durationMs, isrc = isrc,
                localTrackId = localTrackId, url = url,
            )
            else -> DiscoveredItem.Artist(
                key = key, source = source, reason = reason, artworkUrl = artworkUrl, score = score,
                name = title, musicBrainzId = externalId, tags = tags?.split('|').orEmpty(),
            )
        }
    }

    private companion object {
        const val SEEDS = 6
        /** Semillas fijas (tus artistas principales); el resto se sortea entre las [SEED_POOL] siguientes. */
        const val FIXED_SEEDS = 2
        const val SEED_POOL = 20
        const val SIGNATURE_ARTISTS = 3
        const val MAX_SONG_ARTISTS_PER_SEED = 3
        const val GENRE_SEEDS = 2
        const val PLAYLISTS_PER_GENRE = 4
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
        /** Escuchas y saltos que cuentan para los gustos (pesan menos cuanto más antiguos). */
        const val TASTE_WINDOW_MS = 180L * 24 * 60 * 60 * 1000
        const val MB_INTERVAL_MS = 1_100L
        const val MB_BUSY_RETRY_MS = 2_500L
        /** Novedades: de tus 30 artistas principales, lo publicado en los últimos 4 meses. */
        const val RELEASE_ARTISTS = 30
        const val RELEASE_WINDOW_DAYS = 120L
        const val MAX_RELEASES = 20
        const val GENRE_ARTISTS = 12
        const val RADIO_TRACKS = 50
        const val RETRY_DELAY_MS = 1_500L
        const val TAG = "DiscoverRepository"
        const val NEW_TRACKS = 30
        /** Lo retirado por repetido vuelve a poder salir pasados dos meses. */
        const val IMPRESSIONS_TTL_MS = 60L * 24 * 60 * 60 * 1000
        const val TOP_ARTISTS_FOR_SONGS = 10
        const val SONGS_PER_ARTIST = 2
        const val ARTIST_SONG_WEIGHT = 0.6f
        const val YOUTUBE_PARALLEL = 8
        const val RESERVE_TIMEOUT_MS = 8_000L
        val SIGNATURE_KEY = stringPreferencesKey("discover_favorites_signature")
    }
}

/** Como [runCatching], pero deja pasar la cancelación de corrutinas. */
internal inline fun <T> runCatchingNonCancel(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
