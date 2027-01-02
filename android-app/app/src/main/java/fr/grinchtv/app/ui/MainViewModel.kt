package fr.grinchtv.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.grinchtv.app.UpdateStatus
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.data.EpgEveningPrograms
import fr.grinchtv.app.data.EpgGuideData
import fr.grinchtv.app.data.EpgNowNext
import fr.grinchtv.app.data.EpgProgramItem
import fr.grinchtv.app.data.FirebaseSync
import fr.grinchtv.app.data.IptvChannel
import fr.grinchtv.app.data.IptvRepository
import fr.grinchtv.app.data.IptvStreamSource
import fr.grinchtv.app.data.LocalStore
import fr.grinchtv.app.data.MediaDetailTarget
import fr.grinchtv.app.data.MovieCamHdEstimate
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.data.PlayerSource
import fr.grinchtv.app.data.PosterBadgeInfo
import fr.grinchtv.app.data.RequestModalTarget
import fr.grinchtv.app.data.SessionState
import fr.grinchtv.app.data.StreamConfig
import fr.grinchtv.app.data.StreamFailureKind
import fr.grinchtv.app.data.StreamHealthStatus
import fr.grinchtv.app.data.TmdbEpisode
import fr.grinchtv.app.data.TmdbGenre
import fr.grinchtv.app.data.TmdbMedia
import fr.grinchtv.app.data.TmdbMediaDetails
import fr.grinchtv.app.data.TmdbPersonDetails
import fr.grinchtv.app.data.TmdbRepository
import fr.grinchtv.app.data.TmdbVideo
import fr.grinchtv.app.data.UpcomingReleaseInfo
import fr.grinchtv.app.data.WatchHistoryItem
import fr.grinchtv.app.data.WatchlistItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeData(
    val loading: Boolean = true,
    val error: String? = null,
    val trending: List<TmdbMedia> = emptyList(),
    val popularMovies: List<TmdbMedia> = emptyList(),
    val nowPlayingMovies: List<TmdbMedia> = emptyList(),
    val topRatedMovies: List<TmdbMedia> = emptyList(),
    val popularSeries: List<TmdbMedia> = emptyList(),
    val topRatedSeries: List<TmdbMedia> = emptyList(),
    val popularAnimes: List<TmdbMedia> = emptyList()
)

data class CatalogState(
    val items: List<TmdbMedia> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val sortBy: String = "recent_popular",
    val selectedProviderId: Int? = null,
    val selectedGenreId: Int? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    val tmdb = TmdbRepository()
    val iptv = IptvRepository(application)
    private val firebase = FirebaseSync()

    @Volatile
    var localServerBaseUrl: String = ""
    @Volatile
    var isTvOverlayVisible: Boolean = true
    @Volatile
    var isCinemaOverlayVisible: Boolean = true
    @Volatile
    var isCinemaNativeMode: Boolean = false
    @Volatile
    var returnFromTopNavHandler: (() -> Boolean)? = null
    var onCheckUpdateRequested: (() -> Unit)? = null
    var onDismissReleaseNotesRequested: (() -> Unit)? = null

    private val _activeTab = MutableStateFlow(AppTab.HOME)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _introVisible = MutableStateFlow(true)
    val introVisible: StateFlow<Boolean> = _introVisible.asStateFlow()

    // Overlays & modals (search ALWAYS starts closed!)
    private val _searchOpen = MutableStateFlow(false)
    val searchOpen: StateFlow<Boolean> = _searchOpen.asStateFlow()

    private val _detailTarget = MutableStateFlow<MediaDetailTarget?>(null)
    val detailTarget: StateFlow<MediaDetailTarget?> = _detailTarget.asStateFlow()

    private val _personTargetId = MutableStateFlow<Int?>(null)
    val personTargetId: StateFlow<Int?> = _personTargetId.asStateFlow()

    private val _requestTarget = MutableStateFlow<RequestModalTarget?>(null)
    val requestTarget: StateFlow<RequestModalTarget?> = _requestTarget.asStateFlow()

    private val _playbackTarget = MutableStateFlow<PlaybackTarget?>(null)
    val playbackTarget: StateFlow<PlaybackTarget?> = _playbackTarget.asStateFlow()

    private val _sessionModalOpen = MutableStateFlow(false)
    val sessionModalOpen: StateFlow<Boolean> = _sessionModalOpen.asStateFlow()

    private val _settingsModalOpen = MutableStateFlow(false)
    val settingsModalOpen: StateFlow<Boolean> = _settingsModalOpen.asStateFlow()

    private val _tvPlayerOpen = MutableStateFlow(false)
    val tvPlayerOpen: StateFlow<Boolean> = _tvPlayerOpen.asStateFlow()

    // Home & Catalogs
    private val _homeData = MutableStateFlow(HomeData())
    val homeData: StateFlow<HomeData> = _homeData.asStateFlow()

    private val _moviesCatalog = MutableStateFlow(CatalogState())
    val moviesCatalog: StateFlow<CatalogState> = _moviesCatalog.asStateFlow()

    private val _seriesCatalog = MutableStateFlow(CatalogState())
    val seriesCatalog: StateFlow<CatalogState> = _seriesCatalog.asStateFlow()

    private val _animesCatalog = MutableStateFlow(CatalogState())
    val animesCatalog: StateFlow<CatalogState> = _animesCatalog.asStateFlow()

    // Live TV & EPG
    private val _channels = MutableStateFlow<List<IptvChannel>>(emptyList())
    val channels: StateFlow<List<IptvChannel>> = _channels.asStateFlow()

    private val _channelsLoading = MutableStateFlow(true)
    val channelsLoading: StateFlow<Boolean> = _channelsLoading.asStateFlow()

    private val _activeChannel = MutableStateFlow<IptvChannel?>(null)
    val activeChannel: StateFlow<IptvChannel?> = _activeChannel.asStateFlow()

    private val _lastWatchedChannelId = MutableStateFlow<String?>(null)
    val lastWatchedChannelId: StateFlow<String?> = _lastWatchedChannelId.asStateFlow()

    private val _restoreChannelFocusId = MutableStateFlow<String?>(null)
    val restoreChannelFocusId: StateFlow<String?> = _restoreChannelFocusId.asStateFlow()

    private var lastOpenedMediaKey: String? = null
    private val _restoreMediaFocusKey = MutableStateFlow<String?>(null)
    val restoreMediaFocusKey: StateFlow<String?> = _restoreMediaFocusKey.asStateFlow()

    private val _epgGuide = MutableStateFlow<EpgGuideData?>(null)
    val epgGuide: StateFlow<EpgGuideData?> = _epgGuide.asStateFlow()

    private val _epgLoading = MutableStateFlow(false)
    val epgLoading: StateFlow<Boolean> = _epgLoading.asStateFlow()

    private val _healthRevision = MutableStateFlow(0)
    val healthRevision: StateFlow<Int> = _healthRevision.asStateFlow()

    private val _delayRevision = MutableStateFlow(0)
    val delayRevision: StateFlow<Int> = _delayRevision.asStateFlow()

    // User state (persisted locally + synced via Firebase REST)
    private val _watchlist = MutableStateFlow(store.loadWatchlist())
    val watchlist: StateFlow<List<WatchlistItem>> = _watchlist.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<WatchHistoryItem>> = _history.asStateFlow()

    private val _tvFavorites = MutableStateFlow(store.loadTvFavorites())
    val tvFavorites: StateFlow<List<String>> = _tvFavorites.asStateFlow()

    private val _searchHistory = MutableStateFlow(store.loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _watchedEpisodes = MutableStateFlow(store.loadWatchedEpisodes())
    val watchedEpisodes: StateFlow<Map<Int, List<String>>> = _watchedEpisodes.asStateFlow()

    private val _episodeProgress = MutableStateFlow(store.loadEpisodeProgress())
    val episodeProgress: StateFlow<Map<Int, Map<String, Int>>> = _episodeProgress.asStateFlow()

    private val _episodeDurations = MutableStateFlow(store.loadEpisodeDurations())
    val episodeDurations: StateFlow<Map<Int, Map<String, Int>>> = _episodeDurations.asStateFlow()

    private val _episodeProgressSeconds = MutableStateFlow(store.loadEpisodeProgressSeconds())
    val episodeProgressSeconds: StateFlow<Map<Int, Map<String, Int>>> = _episodeProgressSeconds.asStateFlow()

    private val _episodeDurationSeconds = MutableStateFlow(store.loadEpisodeDurationSeconds())
    val episodeDurationSeconds: StateFlow<Map<Int, Map<String, Int>>> = _episodeDurationSeconds.asStateFlow()

    private val _movieProgressSeconds = MutableStateFlow(store.loadMovieProgressSeconds())
    val movieProgressSeconds: StateFlow<Map<Int, Int>> = _movieProgressSeconds.asStateFlow()

    private val _movieDurationSeconds = MutableStateFlow(store.loadMovieDurationSeconds())
    val movieDurationSeconds: StateFlow<Map<Int, Int>> = _movieDurationSeconds.asStateFlow()

    private val _streamConfig = MutableStateFlow(store.loadStreamConfig())
    val streamConfig: StateFlow<StreamConfig> = _streamConfig.asStateFlow()

    private val _session = MutableStateFlow(store.loadSession())
    val session: StateFlow<SessionState?> = _session.asStateFlow()

    private val _updateStatus = MutableStateFlow<UpdateStatus?>(null)
    val updateStatus: StateFlow<UpdateStatus?> = _updateStatus.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    init {
        viewModelScope.launch {
            delay(1300)
            _introVisible.value = false
        }
        loadHomeData()
        loadChannels()
        loadEpgGuide()
        refreshAndSyncSession()
    }

    fun hideIntro() {
        _introVisible.value = false
    }

    fun showToast(message: String) {
        _toastMessage.value = message
        viewModelScope.launch {
            delay(2800)
            if (_toastMessage.value == message) _toastMessage.value = null
        }
    }

    fun updateAppUpdateStatus(status: UpdateStatus) {
        _updateStatus.value = status
    }

    fun triggerUpdateCheck() {
        onCheckUpdateRequested?.invoke()
    }

    fun dismissReleaseNotes() {
        onDismissReleaseNotesRequested?.invoke()
    }

    // ==================== NAVIGATION ====================

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
        when (tab) {
            AppTab.MOVIES -> if (_moviesCatalog.value.items.isEmpty() && !_moviesCatalog.value.loading) loadCatalog(AppTab.MOVIES, reset = true)
            AppTab.SERIES -> if (_seriesCatalog.value.items.isEmpty() && !_seriesCatalog.value.loading) loadCatalog(AppTab.SERIES, reset = true)
            AppTab.ANIMES -> if (_animesCatalog.value.items.isEmpty() && !_animesCatalog.value.loading) loadCatalog(AppTab.ANIMES, reset = true)
            AppTab.TV, AppTab.TONIGHT -> {
                if (_channels.value.isEmpty() && !_channelsLoading.value) loadChannels()
                if (_epgGuide.value == null && !_epgLoading.value) loadEpgGuide()
            }
            else -> {}
        }
    }

    fun openSearch() { _searchOpen.value = true }
    fun closeSearch() { _searchOpen.value = false }

    fun openDetail(type: String, id: Int) {
        // Remember the card from the underlying grid/carousel ONLY on initial modal open
        // (chaining to similar titles inside the modal keeps returning to the original card!)
        if (_detailTarget.value == null) {
            lastOpenedMediaKey = "$type:$id"
        }
        _searchOpen.value = false
        _detailTarget.value = MediaDetailTarget(type, id)
    }

    fun closeDetail() {
        _detailTarget.value = null
        lastOpenedMediaKey?.let { _restoreMediaFocusKey.value = it }
    }

    fun consumeRestoreMediaFocus() {
        _restoreMediaFocusKey.value = null
    }

    fun openPerson(personId: Int) { _personTargetId.value = personId }
    fun closePerson() { _personTargetId.value = null }

    fun openRequest(target: RequestModalTarget) { _requestTarget.value = target }
    fun closeRequest() { _requestTarget.value = null }

    fun openSessionModal() { _sessionModalOpen.value = true }
    fun closeSessionModal() { _sessionModalOpen.value = false }

    fun openSettingsModal() { _settingsModalOpen.value = true }
    fun closeSettingsModal() { _settingsModalOpen.value = false }

    fun openTvPlayer(channel: IptvChannel? = null) {
        val target = channel ?: _activeChannel.value ?: _channels.value.firstOrNull()
        if (target != null) {
            _activeChannel.value = target
            _lastWatchedChannelId.value = target.id
            _tvPlayerOpen.value = true
        } else {
            _activeTab.value = AppTab.TV
        }
    }

    fun closeTvPlayer() {
        _restoreChannelFocusId.value = _activeChannel.value?.id ?: _lastWatchedChannelId.value
        _tvPlayerOpen.value = false
    }

    fun consumeRestoreChannelFocus() {
        _restoreChannelFocusId.value = null
    }

    fun playMedia(target: PlaybackTarget) {
        val enriched = enrichTargetWithSavedProgress(target)
        _playbackTarget.value = enriched
        addToHistory(enriched)
    }

    /** Switches directly to another episode/movie while keeping the player open. */
    fun switchPlaybackTarget(target: PlaybackTarget) {
        val enriched = enrichTargetWithSavedProgress(target)
        _playbackTarget.value = enriched
        addToHistory(enriched)
    }

    private fun enrichTargetWithSavedProgress(target: PlaybackTarget): PlaybackTarget {
        if (target.progressSeconds == 0) return target
        val savedSec = if (target.type == "tv") {
            getEpisodeProgressSeconds(target.id, target.season, target.episode)
        } else {
            getMovieProgressSeconds(target.id)
        }
        val savedDurSec = if (target.type == "tv") {
            getEpisodeDurationSeconds(target.id, target.season, target.episode)
        } else {
            getMovieDurationSeconds(target.id)
        }
        val histEntry = _history.value.firstOrNull {
            it.type == target.type && it.id == target.id &&
                (target.type != "tv" || ((it.season ?: 1) == target.season && (it.episode ?: 1) == target.episode))
        }
        val bestSec = when {
            (target.progressSeconds ?: 0) > 0 -> target.progressSeconds!!
            savedSec > 0 -> savedSec
            (histEntry?.progressSeconds ?: 0) > 0 -> histEntry!!.progressSeconds!!
            (target.progressMinutes ?: 0) > 0 -> target.progressMinutes!! * 60
            (histEntry?.progressMinutes ?: 0) > 0 -> histEntry!!.progressMinutes!! * 60
            else -> 0
        }
        val bestDurSec = when {
            (target.durationSeconds ?: 0) > 0 -> target.durationSeconds!!
            savedDurSec > 0 -> savedDurSec
            (histEntry?.durationSeconds ?: 0) > 0 -> histEntry!!.durationSeconds!!
            (target.durationMinutes ?: 0) > 0 -> target.durationMinutes!! * 60
            else -> 0
        }
        return target.copy(
            progressSeconds = bestSec.takeIf { it > 0 },
            durationSeconds = bestDurSec.takeIf { it > 0 },
            progressMinutes = (bestSec / 60).takeIf { it > 0 } ?: target.progressMinutes,
            durationMinutes = (bestDurSec / 60).takeIf { it > 0 } ?: target.durationMinutes
        )
    }

    /** Single source of truth for exact cross-stream/cross-provider resume position in milliseconds. */
    fun getResumePositionMs(target: PlaybackTarget): Long {
        if (target.progressSeconds == 0) return 0L
        val savedSec = if (target.type == "tv") {
            getEpisodeProgressSeconds(target.id, target.season, target.episode)
        } else {
            getMovieProgressSeconds(target.id)
        }
        val savedDurSec = if (target.type == "tv") {
            getEpisodeDurationSeconds(target.id, target.season, target.episode)
        } else {
            getMovieDurationSeconds(target.id)
        }
        val histEntry = _history.value.firstOrNull {
            it.type == target.type && it.id == target.id &&
                (target.type != "tv" || ((it.season ?: 1) == target.season && (it.episode ?: 1) == target.episode))
        }
        val sec = when {
            savedSec > 0 -> savedSec
            (target.progressSeconds ?: 0) > 0 -> target.progressSeconds!!
            (histEntry?.progressSeconds ?: 0) > 0 -> histEntry!!.progressSeconds!!
            (target.progressMinutes ?: 0) > 0 -> target.progressMinutes!! * 60
            (histEntry?.progressMinutes ?: 0) > 0 -> histEntry!!.progressMinutes!! * 60
            else -> 0
        }
        val dur = savedDurSec.takeIf { it > 0 } ?: target.durationSeconds ?: 0
        // If already finished (>= 96%), restart cleanly at 0 unless user is actively resuming earlier
        if (dur > 60 && sec >= (dur * 0.96f).toInt()) return 0L
        return if (sec >= 3) sec.toLong() * 1000L else 0L
    }

    fun closeCinemaPlayer() { _playbackTarget.value = null }

    /** Handles Android Back button in strict overlay priority order. Returns true if consumed. */
    fun handleBack(): Boolean {
        return when {
            _playbackTarget.value != null -> { _playbackTarget.value = null; true }
            _tvPlayerOpen.value -> { closeTvPlayer(); true }
            _requestTarget.value != null -> { _requestTarget.value = null; true }
            _personTargetId.value != null -> { _personTargetId.value = null; true }
            _settingsModalOpen.value -> { _settingsModalOpen.value = false; true }
            _sessionModalOpen.value -> { _sessionModalOpen.value = false; true }
            _detailTarget.value != null -> { closeDetail(); true }
            _searchOpen.value -> { _searchOpen.value = false; true }
            _activeTab.value != AppTab.HOME -> { _activeTab.value = AppTab.HOME; true }
            else -> false
        }
    }

    // ==================== HOME & CATALOG ====================

    fun loadHomeData() {
        viewModelScope.launch {
            _homeData.update { it.copy(loading = true, error = null) }
            if (!tmdb.isConfigured) {
                _homeData.value = HomeData(
                    loading = false,
                    error = "Clé TMDB manquante dans ce build APK."
                )
                return@launch
            }
            try {
                val trendingDef = async { tmdb.fetchTrending(1) }
                val popMoviesDef = async { tmdb.fetchMoviesCategory("popular", 1).results }
                val nowPlayingDef = async { tmdb.fetchMoviesCategory("now_playing", 1).results }
                val topMoviesDef = async { tmdb.fetchMoviesCategory("top_rated", 1).results }
                val popSeriesDef = async { tmdb.fetchSeriesCategory("popular", 1).results }
                val topSeriesDef = async { tmdb.fetchSeriesCategory("top_rated", 1).results }
                val popAnimesDef = async { tmdb.discoverMedia("tv", 1, animeOnly = true, sortBy = "popularity.desc").results }

                _homeData.value = HomeData(
                    loading = false,
                    trending = trendingDef.await(),
                    popularMovies = popMoviesDef.await(),
                    nowPlayingMovies = nowPlayingDef.await(),
                    topRatedMovies = topMoviesDef.await(),
                    popularSeries = popSeriesDef.await(),
                    topRatedSeries = topSeriesDef.await(),
                    popularAnimes = popAnimesDef.await()
                )
            } catch (e: Exception) {
                _homeData.update { it.copy(loading = false, error = e.message ?: "Erreur réseau TMDB") }
            }
        }
    }

    private fun catalogFlowFor(tab: AppTab): MutableStateFlow<CatalogState> = when (tab) {
        AppTab.MOVIES -> _moviesCatalog
        AppTab.SERIES -> _seriesCatalog
        else -> _animesCatalog
    }

    fun updateCatalogFilter(
        tab: AppTab,
        sortBy: String? = null,
        providerId: Int? = null,
        updateProvider: Boolean = false,
        genreId: Int? = null,
        updateGenre: Boolean = false
    ) {
        val flow = catalogFlowFor(tab)
        flow.update { cur ->
            cur.copy(
                sortBy = sortBy ?: cur.sortBy,
                selectedProviderId = if (updateProvider) providerId else cur.selectedProviderId,
                selectedGenreId = if (updateGenre) genreId else cur.selectedGenreId
            )
        }
        loadCatalog(tab, reset = true)
    }

    fun loadCatalog(tab: AppTab, reset: Boolean) {
        val flow = catalogFlowFor(tab)
        val current = flow.value
        val nextPage = if (reset) 1 else current.page + 1
        if (!reset && (current.loading || current.loadingMore || nextPage > current.totalPages)) return

        val type = if (tab == AppTab.MOVIES) "movie" else "tv"
        val animeOnly = tab == AppTab.ANIMES

        viewModelScope.launch {
            flow.update {
                it.copy(
                    loading = reset,
                    loadingMore = !reset,
                    error = null
                )
            }
            try {
                if (current.genres.isEmpty()) {
                    val g = runCatching { tmdb.fetchGenres(type) }.getOrDefault(emptyList())
                    flow.update { it.copy(genres = g) }
                }
                val res = tmdb.discoverMedia(
                    type = type,
                    page = nextPage,
                    genreId = flow.value.selectedGenreId,
                    providerId = flow.value.selectedProviderId,
                    animeOnly = animeOnly,
                    sortBy = flow.value.sortBy
                )
                flow.update { state ->
                    val merged = if (reset) {
                        res.results
                    } else {
                        val existingIds = state.items.mapTo(HashSet()) { it.id }
                        state.items + res.results.filter { existingIds.add(it.id) }
                    }
                    state.copy(
                        items = merged,
                        page = res.page,
                        totalPages = res.total_pages.coerceAtLeast(1),
                        loading = false,
                        loadingMore = false
                    )
                }
            } catch (e: Exception) {
                flow.update {
                    it.copy(
                        loading = false,
                        loadingMore = false,
                        error = e.message ?: "Impossible de charger le catalogue."
                    )
                }
            }
        }
    }

    // ==================== LIVE TV & EPG ====================

    fun loadChannels() {
        viewModelScope.launch {
            if (_channels.value.isEmpty()) {
                _channelsLoading.value = true
                val instant = runCatching { iptv.loadCachedOrBundledChannels() }.getOrDefault(emptyList())
                if (instant.isNotEmpty()) {
                    _channels.value = instant
                    if (_activeChannel.value == null) {
                        _activeChannel.value = instant.first()
                    }
                    _channelsLoading.value = false
                }
            }
            val fresh = runCatching { iptv.loadAllChannels() }.getOrDefault(emptyList())
            if (fresh.isNotEmpty()) {
                _channels.value = fresh
                if (_activeChannel.value == null) {
                    _activeChannel.value = fresh.first()
                } else {
                    _activeChannel.value?.let { cur ->
                        fresh.firstOrNull { it.id == cur.id }?.let { _activeChannel.value = it }
                    }
                }
            }
            _channelsLoading.value = false
        }
    }

    fun loadEpgGuide() {
        viewModelScope.launch {
            _epgLoading.value = true
            val guide = runCatching { iptv.loadEpgGuide() }.getOrNull()
            if (guide != null) _epgGuide.value = guide
            _epgLoading.value = false
        }
    }

    fun selectChannel(channel: IptvChannel, openFullscreen: Boolean = false) {
        _activeChannel.value = channel
        _lastWatchedChannelId.value = channel.id
        if (openFullscreen) _tvPlayerOpen.value = true
    }

    fun zapChannel(delta: Int) {
        val list = _channels.value
        if (list.isEmpty()) return
        val curIdx = _activeChannel.value?.let { cur -> list.indexOfFirst { it.id == cur.id } } ?: -1
        val nextIdx = if (curIdx == -1) 0 else ((curIdx + delta) % list.size + list.size) % list.size
        val next = list[nextIdx]
        _activeChannel.value = next
        _lastWatchedChannelId.value = next.id
    }

    fun getNowNext(channel: IptvChannel, nowMs: Long = System.currentTimeMillis()): EpgNowNext =
        iptv.getNowNext(channel, _epgGuide.value, nowMs)

    fun getTonightProgram(channel: IptvChannel, targetMs: Long): EpgProgramItem? =
        iptv.getTonightProgram(channel, _epgGuide.value, targetMs)

    fun getEveningPrograms(channel: IptvChannel, nowMs: Long = System.currentTimeMillis()): EpgEveningPrograms =
        iptv.getChannelEveningPrograms(channel, _epgGuide.value, nowMs)

    fun getChannelLogo(channel: IptvChannel): String =
        channel.logo.ifBlank { iptv.getChannelEpgLogo(channel, _epgGuide.value) }

    fun getChannelFallbackLogo(channel: IptvChannel): String =
        iptv.getChannelEpgLogo(channel, _epgGuide.value)

    fun getSortedStreams(channel: IptvChannel): List<IptvStreamSource> =
        store.sortStreamsByHealth(channel.allStreams)

    fun getStreamHealth(url: String): StreamHealthStatus =
        store.getStreamHealthStatus(url)

    fun recordStreamHealthy(url: String) {
        if (store.recordStreamHealthy(url)) _healthRevision.value++
    }

    fun recordStreamFailure(url: String, kind: StreamFailureKind) {
        if (store.recordStreamFailure(url, kind)) _healthRevision.value++
    }

    fun clearChannelHealth(urls: List<String>) {
        store.clearChannelHealth(urls)
        _healthRevision.value++
    }

    fun recordAutoStreamDelayMs(url: String?, measuredMs: Long): Long {
        val prev = store.getStreamDelayMs(url)
        val smoothed = store.recordAutoStreamDelayMs(url, measuredMs)
        if (kotlin.math.abs(smoothed - prev) >= 1500L) {
            _delayRevision.value++
        }
        return smoothed
    }

    fun getStreamDelayMs(url: String?): Long = store.getStreamDelayMs(url)

    fun estimateDelayMs(url: String?): Long = store.estimateDelayMs(url)

    fun toggleTvFavorite(channelId: String) {
        val cur = _tvFavorites.value.toMutableList()
        if (cur.contains(channelId)) {
            cur.remove(channelId)
        } else {
            cur.add(0, channelId)
        }
        val clean = cur.distinct().take(200)
        _tvFavorites.value = clean
        store.saveTvFavorites(clean)
        _session.value?.let { s ->
            viewModelScope.launch { firebase.upsertUserProfile(s, clean) }
        }
    }

    // ==================== WATCHLIST, HISTORY & PROGRESS ====================

    fun isInWatchlist(type: String, id: Int): Boolean =
        _watchlist.value.any { it.type == type && it.id == id }

    fun toggleWatchlist(item: WatchlistItem) {
        val exists = _watchlist.value.any { it.type == item.type && it.id == item.id }
        val next = if (exists) {
            _watchlist.value.filterNot { it.type == item.type && it.id == item.id }
        } else {
            listOf(item.copy(addedAt = System.currentTimeMillis())) +
                _watchlist.value.filterNot { it.type == item.type && it.id == item.id }
        }.take(200)
        _watchlist.value = next
        store.saveWatchlist(next)
        showToast(if (exists) "Retiré de Ma liste" else "Ajouté à Ma liste")
        _session.value?.let { s ->
            viewModelScope.launch {
                if (exists) firebase.deleteWatchlistItem(s, item.type, item.id)
                else firebase.upsertWatchlistItem(s, item)
            }
        }
    }

    fun removeFromHistory(type: String, id: Int) {
        val next = _history.value.filterNot { it.type == type && it.id == id }
        _history.value = next
        store.saveHistory(next)
        _session.value?.let { s ->
            viewModelScope.launch { firebase.deleteHistoryItem(s, type, id) }
        }
    }

    fun clearHistory() {
        val old = _history.value
        _history.value = emptyList()
        store.saveHistory(emptyList())
        _session.value?.let { s ->
            viewModelScope.launch {
                old.forEach { firebase.deleteHistoryItem(s, it.type, it.id) }
            }
        }
    }

    fun addSearchHistory(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + _searchHistory.value.filterNot { it.equals(clean, ignoreCase = true) }).take(12)
        _searchHistory.value = next
        store.saveSearchHistory(next)
    }

    fun removeSearchHistoryItem(rawQuery: String) {
        val next = _searchHistory.value.filterNot { it.equals(rawQuery.trim(), ignoreCase = true) }
        _searchHistory.value = next
        store.saveSearchHistory(next)
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        store.saveSearchHistory(emptyList())
    }

    private fun addToHistory(target: PlaybackTarget) {
        val existing = _history.value.firstOrNull { it.type == target.type && it.id == target.id }
        val sameEpisode = target.type != "tv" ||
            ((existing?.season ?: 1) == target.season && (existing?.episode ?: 1) == target.episode)
        val keepSec = target.progressSeconds
            ?: if (sameEpisode) existing?.progressSeconds else null
        val keepDurSec = target.durationSeconds
            ?: if (sameEpisode) existing?.durationSeconds else null
        val keepMin = target.progressMinutes
            ?: (keepSec?.div(60)?.takeIf { it > 0 })
            ?: if (sameEpisode) existing?.progressMinutes else null

        val entry = WatchHistoryItem(
            id = target.id,
            type = target.type,
            title = target.title,
            poster_path = target.posterPath,
            backdrop_path = target.backdropPath,
            release_year = target.releaseYear,
            season = if (target.type == "tv") target.season else null,
            episode = if (target.type == "tv") target.episode else null,
            progressMinutes = keepMin,
            progressSeconds = keepSec?.takeIf { it > 0 },
            durationSeconds = keepDurSec?.takeIf { it > 0 },
            lang = target.lang,
            isAnime = if (target.isAnime) true else null,
            updatedAt = System.currentTimeMillis()
        )
        val next = (listOf(entry) + _history.value.filterNot { it.type == entry.type && it.id == entry.id }).take(30)
        _history.value = next
        store.saveHistory(next)
        _session.value?.let { s ->
            viewModelScope.launch { firebase.upsertHistoryItem(s, entry) }
        }
    }

    fun updatePlaybackProgress(
        target: PlaybackTarget,
        minutesWatched: Int,
        durationMinutes: Int?,
        ended: Boolean
    ) {
        updatePlaybackProgressSeconds(
            target = target,
            secondsWatched = minutesWatched.coerceAtLeast(0) * 60,
            durationSeconds = durationMinutes?.takeIf { it > 0 }?.times(60),
            ended = ended,
            syncRemote = true
        )
    }

    fun updatePlaybackProgressSeconds(
        target: PlaybackTarget,
        secondsWatched: Int,
        durationSeconds: Int?,
        ended: Boolean,
        syncRemote: Boolean = true
    ) {
        val safeSec = secondsWatched.coerceAtLeast(0)
        val safeDurSec = durationSeconds?.takeIf { it > 0 }
        val safeMin = safeSec / 60
        val safeDurMin = safeDurSec?.div(60)?.takeIf { it > 0 }

        val nextHist = _history.value.toMutableList()
        val idx = nextHist.indexOfFirst { it.type == target.type && it.id == target.id }
        val prev = if (idx >= 0) nextHist[idx] else null
        val sameEp = target.type != "tv" ||
            ((prev?.season ?: 1) == target.season && (prev?.episode ?: 1) == target.episode)
        val storedSec = when {
            ended -> safeDurSec ?: safeSec.takeIf { it > 0 }
            safeSec > 0 -> safeSec
            sameEp -> prev?.progressSeconds
            else -> null
        }
        val storedDur = safeDurSec ?: if (sameEp) prev?.durationSeconds else null
        val storedMin = (storedSec?.div(60))?.takeIf { it > 0 } ?: if (sameEp) prev?.progressMinutes else null

        val updated = if (prev != null) {
            prev.copy(
                season = if (target.type == "tv") target.season else null,
                episode = if (target.type == "tv") target.episode else null,
                progressMinutes = storedMin,
                progressSeconds = storedSec,
                durationSeconds = storedDur,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            WatchHistoryItem(
                id = target.id,
                type = target.type,
                title = target.title,
                poster_path = target.posterPath,
                backdrop_path = target.backdropPath,
                release_year = target.releaseYear,
                season = if (target.type == "tv") target.season else null,
                episode = if (target.type == "tv") target.episode else null,
                progressMinutes = storedMin,
                progressSeconds = storedSec,
                durationSeconds = storedDur,
                lang = target.lang,
                isAnime = if (target.isAnime) true else null,
                updatedAt = System.currentTimeMillis()
            )
        }
        if (idx >= 0) nextHist.removeAt(idx)
        nextHist.add(0, updated)
        val trimmed = nextHist.take(30)
        _history.value = trimmed
        store.saveHistory(trimmed)

        if (target.type == "tv") {
            val key = LocalStore.makeEpisodeKey(target.season, target.episode)
            val savedSecVal = if (ended && safeDurSec != null) safeDurSec else safeSec

            val progSecMap = _episodeProgressSeconds.value.toMutableMap()
            val innerSec = progSecMap[target.id].orEmpty().toMutableMap()
            if (savedSecVal > 0 || ended) {
                innerSec[key] = savedSecVal
                progSecMap[target.id] = innerSec
                _episodeProgressSeconds.value = progSecMap
                store.saveEpisodeProgressSeconds(progSecMap)
            }

            if (safeDurSec != null) {
                val durSecMap = _episodeDurationSeconds.value.toMutableMap()
                val innerDurSec = durSecMap[target.id].orEmpty().toMutableMap()
                innerDurSec[key] = safeDurSec
                durSecMap[target.id] = innerDurSec
                _episodeDurationSeconds.value = durSecMap
                store.saveEpisodeDurationSeconds(durSecMap)
            }

            val progMap = _episodeProgress.value.toMutableMap()
            val inner = progMap[target.id].orEmpty().toMutableMap()
            inner[key] = if (ended && safeDurMin != null) safeDurMin else safeMin
            progMap[target.id] = inner
            _episodeProgress.value = progMap
            store.saveEpisodeProgress(progMap)

            if (safeDurMin != null) {
                val durMap = _episodeDurations.value.toMutableMap()
                val innerDur = durMap[target.id].orEmpty().toMutableMap()
                innerDur[key] = safeDurMin
                durMap[target.id] = innerDur
                _episodeDurations.value = durMap
                store.saveEpisodeDurations(durMap)
            }

            if (ended || (safeDurSec != null && safeDurSec > 60 && safeSec.toFloat() / safeDurSec >= 0.90f)) {
                markEpisodeWatched(target.id, target.season, target.episode, true)
            }
        } else {
            val savedSecVal = if (ended && safeDurSec != null) safeDurSec else safeSec
            if (savedSecVal > 0 || ended) {
                val map = _movieProgressSeconds.value.toMutableMap()
                map[target.id] = savedSecVal
                _movieProgressSeconds.value = map
                store.saveMovieProgressSeconds(map)
            }
            if (safeDurSec != null) {
                val map = _movieDurationSeconds.value.toMutableMap()
                map[target.id] = safeDurSec
                _movieDurationSeconds.value = map
                store.saveMovieDurationSeconds(map)
            }
        }

        if (syncRemote) {
            _session.value?.let { s ->
                viewModelScope.launch { firebase.upsertHistoryItem(s, updated) }
            }
        }
    }

    fun isEpisodeWatched(tvId: Int, season: Int, episode: Int): Boolean {
        val key = LocalStore.makeEpisodeKey(season, episode)
        return _watchedEpisodes.value[tvId]?.contains(key) == true
    }

    fun toggleEpisodeWatched(tvId: Int, season: Int, episode: Int) {
        val watched = isEpisodeWatched(tvId, season, episode)
        markEpisodeWatched(tvId, season, episode, !watched)
    }

    fun markEpisodeWatched(tvId: Int, season: Int, episode: Int, watched: Boolean) {
        val key = LocalStore.makeEpisodeKey(season, episode)
        val map = _watchedEpisodes.value.toMutableMap()
        val list = map[tvId].orEmpty().toMutableList()
        if (watched) {
            if (!list.contains(key)) list.add(key)
        } else {
            list.remove(key)
        }
        map[tvId] = list
        _watchedEpisodes.value = map
        store.saveWatchedEpisodes(map)
        _session.value?.let { s ->
            viewModelScope.launch { firebase.saveWatchedEpisodes(s, tvId, list) }
        }
    }

    fun markSeasonWatched(tvId: Int, season: Int, episodeNumbers: List<Int>, watched: Boolean) {
        val map = _watchedEpisodes.value.toMutableMap()
        val set = map[tvId].orEmpty().toMutableSet()
        episodeNumbers.forEach { ep ->
            val key = LocalStore.makeEpisodeKey(season, ep)
            if (watched) set.add(key) else set.remove(key)
        }
        val list = set.toList()
        map[tvId] = list
        _watchedEpisodes.value = map
        store.saveWatchedEpisodes(map)
        _session.value?.let { s ->
            viewModelScope.launch { firebase.saveWatchedEpisodes(s, tvId, list) }
        }
    }

    fun getEpisodeProgressMinutes(tvId: Int, season: Int, episode: Int): Int =
        _episodeProgress.value[tvId]?.get(LocalStore.makeEpisodeKey(season, episode)) ?: 0

    fun getEpisodeDurationMinutes(tvId: Int, season: Int, episode: Int): Int =
        _episodeDurations.value[tvId]?.get(LocalStore.makeEpisodeKey(season, episode)) ?: 0

    fun getEpisodeProgressSeconds(tvId: Int, season: Int, episode: Int): Int {
        val key = LocalStore.makeEpisodeKey(season, episode)
        val exact = _episodeProgressSeconds.value[tvId]?.get(key) ?: 0
        if (exact > 0) return exact
        return (_episodeProgress.value[tvId]?.get(key) ?: 0) * 60
    }

    fun getEpisodeDurationSeconds(tvId: Int, season: Int, episode: Int): Int {
        val key = LocalStore.makeEpisodeKey(season, episode)
        val exact = _episodeDurationSeconds.value[tvId]?.get(key) ?: 0
        if (exact > 0) return exact
        return (_episodeDurations.value[tvId]?.get(key) ?: 0) * 60
    }

    fun getMovieProgressSeconds(movieId: Int): Int =
        _movieProgressSeconds.value[movieId] ?: 0

    fun getMovieDurationSeconds(movieId: Int): Int =
        _movieDurationSeconds.value[movieId] ?: 0

    // ==================== STREAM CONFIG & SETTINGS ====================

    fun saveStreamConfig(config: StreamConfig) {
        val clean = config.copy(
            blinkFluxBaseUrl = config.blinkFluxBaseUrl.trim().trimEnd('/'),
            blinkFluxApiKey = config.blinkFluxApiKey.trim(),
            moviezBaseUrl = config.moviezBaseUrl.trim().trimEnd('/'),
            nyxoraBaseUrl = config.nyxoraBaseUrl.trim().trimEnd('/')
        )
        _streamConfig.value = clean
        store.saveStreamConfig(clean)
        showToast("Paramètres des lecteurs enregistrés")
    }

    // ==================== FIREBASE SESSION SYNC ====================

    private fun refreshAndSyncSession() {
        val existing = _session.value ?: return
        viewModelScope.launch {
            val refreshed = firebase.refreshToken(existing) ?: existing
            _session.value = refreshed
            store.saveSession(refreshed)
            applyCloudSnapshot(refreshed)
        }
    }

    private suspend fun applyCloudSnapshot(session: SessionState) {
        val snap = firebase.fetchSnapshot(session) ?: return
        if (snap.tvFavorites.isNotEmpty()) {
            val merged = (snap.tvFavorites + _tvFavorites.value).distinct().take(200)
            _tvFavorites.value = merged
            store.saveTvFavorites(merged)
        }
        if (snap.watchlist.isNotEmpty()) {
            val map = LinkedHashMap<String, WatchlistItem>()
            snap.watchlist.forEach { map["${it.type}_${it.id}"] = it }
            _watchlist.value.forEach {
                val key = "${it.type}_${it.id}"
                if (!map.containsKey(key)) map[key] = it
            }
            val merged = map.values.sortedByDescending { it.addedAt }.take(200)
            _watchlist.value = merged
            store.saveWatchlist(merged)
        }
        if (snap.history.isNotEmpty()) {
            val map = LinkedHashMap<String, WatchHistoryItem>()
            snap.history.forEach { map["${it.type}_${it.id}"] = it }
            _history.value.forEach {
                val key = "${it.type}_${it.id}"
                if (!map.containsKey(key)) map[key] = it
            }
            val merged = map.values.sortedByDescending { it.updatedAt }.take(30)
            _history.value = merged
            store.saveHistory(merged)
        }
        if (snap.watchedEpisodes.isNotEmpty()) {
            val merged = _watchedEpisodes.value.toMutableMap()
            snap.watchedEpisodes.forEach { (tvId, eps) ->
                merged[tvId] = (merged[tvId].orEmpty() + eps).distinct()
            }
            _watchedEpisodes.value = merged
            store.saveWatchedEpisodes(merged)
        }
    }

    suspend fun signInSession(username: String, password: String): Result<Unit> {
        val res = firebase.signIn(username, password)
        return res.map { s ->
            _session.value = s
            store.saveSession(s)
            viewModelScope.launch { applyCloudSnapshot(s) }
            showToast("Connecté : ${s.username}")
        }
    }

    suspend fun signUpSession(username: String, password: String): Result<Unit> {
        val res = firebase.signUp(
            username = username,
            password = password,
            localFavorites = _tvFavorites.value,
            localWatchlist = _watchlist.value,
            localHistory = _history.value
        )
        return res.map { s ->
            _session.value = s
            store.saveSession(s)
            showToast("Compte créé : ${s.username}")
        }
    }

    fun signOutSession() {
        _session.value = null
        store.saveSession(null)
        showToast("Session déconnectée")
    }

    // ==================== PLAYER & DETAIL HELPERS ====================

    suspend fun fetchDetails(type: String, id: Int): Result<TmdbMediaDetails> =
        runCatching { tmdb.fetchMediaDetails(type, id) }

    suspend fun fetchEpisodes(tvId: Int, season: Int): List<TmdbEpisode> =
        runCatching { tmdb.fetchSeasonEpisodes(tvId, season) }.getOrDefault(emptyList())

    suspend fun fetchCollection(id: Int): Pair<String, List<TmdbMedia>>? =
        runCatching { tmdb.fetchCollectionParts(id) }.getOrNull()

    suspend fun fetchTrailer(type: String, id: Int): TmdbVideo? =
        runCatching { tmdb.fetchTrailer(type, id) }.getOrNull()

    suspend fun fetchPerson(id: Int): Result<TmdbPersonDetails> =
        runCatching { tmdb.fetchPersonDetails(id) }

    suspend fun searchTmdb(query: String): List<TmdbMedia> =
        runCatching { tmdb.searchMulti(query, 1) }.getOrDefault(emptyList())

    fun currentStreamConfig(): fr.grinchtv.app.data.StreamConfig = _streamConfig.value

    suspend fun checkPlayerAvailability(source: PlayerSource, target: PlaybackTarget): Boolean =
        tmdb.checkAvailability(source, target, _streamConfig.value)

    suspend fun resolveUpcomingRelease(details: TmdbMediaDetails, type: String): UpcomingReleaseInfo? =
        runCatching { tmdb.resolveUpcomingFranceRelease(details, type, _streamConfig.value, localServerBaseUrl) }.getOrNull()

    suspend fun resolveMovieCamHd(details: TmdbMediaDetails): MovieCamHdEstimate? =
        runCatching { tmdb.resolveMovieCamHdEstimate(details, _streamConfig.value, localServerBaseUrl) }.getOrNull()

    suspend fun resolvePosterBadges(media: TmdbMedia, type: String): PosterBadgeInfo =
        runCatching { tmdb.resolvePosterBadgeInfo(media, type, _streamConfig.value) }.getOrDefault(PosterBadgeInfo())

    suspend fun sendDiscordRequest(target: RequestModalTarget, note: String): Result<Unit> =
        tmdb.sendDiscordRequest(target, note)

    fun buildCinemaSourceUrl(source: PlayerSource, target: PlaybackTarget): String {
        val cfg = _streamConfig.value
        val local = localServerBaseUrl.trimEnd('/')
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        return when (source) {
            PlayerSource.BLINKFLUX -> {
                val route = if (target.type == "movie") "movies/${target.id}/player" else "series/${target.id}/player"
                val baseEncoded = java.net.URLEncoder.encode(cfg.blinkFluxBaseUrl, "UTF-8")
                val keyEncoded = java.net.URLEncoder.encode(cfg.blinkFluxApiKey, "UTF-8")
                if (local.isNotEmpty()) {
                    val qs = if (target.type == "movie") {
                        "base=$baseEncoded&route=$route&api_key=$keyEncoded"
                    } else {
                        "base=$baseEncoded&route=$route&api_key=$keyEncoded&season=$s&episode=$e"
                    }
                    "$local/api/blinkflux/player?$qs"
                } else {
                    val qs = if (target.type == "movie") {
                        "route=$route&api_key=$keyEncoded"
                    } else {
                        "route=$route&api_key=$keyEncoded&season=$s&episode=$e"
                    }
                    "${cfg.blinkFluxBaseUrl}?$qs"
                }
            }
            PlayerSource.MOVIEZ -> {
                val baseEncoded = java.net.URLEncoder.encode(cfg.moviezBaseUrl, "UTF-8")
                if (local.isNotEmpty()) {
                    "$local/api/moviez/player?base=$baseEncoded&type=${target.type}&id=${target.id}&season=$s&episode=$e&lang=${target.lang}"
                } else {
                    val base = cfg.moviezBaseUrl.trimEnd('/')
                    if (target.type == "movie") "$base/${target.id}?lang=${target.lang}&color=22c55e"
                    else "$base/serie/${target.id}/$s/$e?next=1&lang=${target.lang}&color=22c55e"
                }
            }
            PlayerSource.NYXORA -> {
                if (local.isNotEmpty()) {
                    "$local/api/nyxora/player?type=${target.type}&id=${target.id}&season=$s&episode=$e"
                } else {
                    val base = cfg.nyxoraBaseUrl.trimEnd('/')
                    if (target.type == "movie") "$base/movie/${target.id}"
                    else "$base/tv/${target.id}/$s/$e"
                }
            }
            PlayerSource.MOVIX -> {
                if (target.type == "movie") "https://movix.taxi/movie/${target.id}"
                else "https://movix.taxi/tv/${target.id}"
            }
            PlayerSource.WIFLIX -> "https://flemmix.mobi/"
            PlayerSource.FRENCHSTREAM -> "https://fs2.site/"
            PlayerSource.FREMBED -> {
                val s = target.season.coerceAtLeast(1)
                val e = target.episode.coerceAtLeast(1)
                if (target.type == "movie") "https://frembed.blog/embed/movie/${target.id}"
                else "https://frembed.blog/embed/serie/${target.id}?sa=$s&epi=$e"
            }
            PlayerSource.WAVEWATCH -> {
                val s = target.season.coerceAtLeast(1)
                val e = target.episode.coerceAtLeast(1)
                if (target.type == "movie") "https://apis.wavewatch.bond/playix7.php?type=movie&id=${target.id}"
                else "https://apis.wavewatch.bond/playix7.php?type=tv&id=${target.id}&s=$s&e=$e"
            }
        }
    }

    fun buildProxiedIptvUrl(rawUrl: String): String {
        val local = localServerBaseUrl.trimEnd('/')
        if (local.isEmpty()) return rawUrl
        val encoded = java.net.URLEncoder.encode(rawUrl, "UTF-8")
        return "$local/api/iptv/stream?url=$encoded"
    }
}
