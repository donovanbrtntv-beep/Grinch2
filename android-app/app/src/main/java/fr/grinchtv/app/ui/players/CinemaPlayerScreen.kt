package fr.grinchtv.app.ui.players

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import fr.grinchtv.app.R
import fr.grinchtv.app.data.ExtractedStream
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.data.PlayerSource
import fr.grinchtv.app.data.StreamExtractor
import fr.grinchtv.app.data.TmdbEpisode
import fr.grinchtv.app.data.TmdbSeasonSummary
import fr.grinchtv.app.data.formatTimestampSeconds
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.GrinchSpinner
import fr.grinchtv.app.ui.components.LiveEpgProgressBar
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private data class ActiveNativeStream(
    val url: String,
    val headers: Map<String, String>,
    val isHls: Boolean,
    val label: String,
    val usePlatformHttp: Boolean = true
)

private data class CinemaVideoQuality(
    val key: String,
    val label: String,
    val subLabel: String,
    val height: Int,
    val bitrate: Int,
    val group: TrackGroup,
    val trackIndex: Int
)

private data class CinemaTrackChoice(
    val key: String,
    val label: String,
    val subLabel: String,
    val group: TrackGroup,
    val trackIndex: Int
)

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

private fun langDisplayName(code: String?): String {
    if (code.isNullOrBlank()) return "Inconnu"
    val c = code.lowercase(Locale.US).substringBefore('-').substringBefore('_')
    return when (c) {
        "fr", "fre", "fra" -> "Français"
        "en", "eng" -> "Anglais"
        "ja", "jpn" -> "Japonais"
        "es", "spa" -> "Espagnol"
        "de", "deu", "ger" -> "Allemand"
        "it", "ita" -> "Italien"
        "pt", "por" -> "Portugais"
        "ar", "ara" -> "Arabe"
        "ru", "rus" -> "Russe"
        "und" -> "Piste"
        else -> code.uppercase(Locale.US)
    }
}

/**
 * 100% Native Media3 ExoPlayer Cinema Player (ONYX-style):
 * - Direct Kotlin extraction for Moviez, Nyxora & BlinkFlux / SwiftFlow (Zero WebView, zero Mode Web!)
 * - ONYX 2-level "Sources & Flux" menu: select a provider -> browse all extracted streams for that provider.
 * - Uses Android platform HttpURLConnection stack (Conscrypt TLS) for Cloudflare CDNs like BlinkFlux
 *   and DoH-enabled OkHttpClient for ISP-blocked HLS hosters, with automatic transport fallback.
 */
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@OptIn(UnstableApi::class)
@Composable
fun CinemaPlayerScreen(
    target: PlaybackTarget,
    viewModel: MainViewModel,
    overlayToggleSignal: Int,
    playPauseSignal: Int = 0,
    seekSignal: Int = 0,
    seekDeltaMs: Long = 0L,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val orderedSources = remember {
        listOf(
            PlayerSource.NYXORA,
            PlayerSource.BLINKFLUX,
            PlayerSource.MOVIEZ,
            PlayerSource.MOVIX,
            PlayerSource.WAVEWATCH,
            PlayerSource.WIFLIX,
            PlayerSource.FRENCHSTREAM,
            PlayerSource.FREMBED
        )
    }

    val watchedMap by viewModel.watchedEpisodes.collectAsState()
    val epProgMinMap by viewModel.episodeProgress.collectAsState()
    val epDurMinMap by viewModel.episodeDurations.collectAsState()
    val epProgSecMap by viewModel.episodeProgressSeconds.collectAsState()
    val epDurSecMap by viewModel.episodeDurationSeconds.collectAsState()

    val latestTarget by rememberUpdatedState(target)
    val initialResumeMs = remember(target.id, target.type, target.season, target.episode) {
        viewModel.getResumePositionMs(target)
    }
    var liveResumeMs by remember(target.id, target.type, target.season, target.episode) {
        mutableLongStateOf(initialResumeMs)
    }
    var pendingResumeNotice by remember(target.id, target.type, target.season, target.episode) {
        mutableStateOf(initialResumeMs > 5_000L)
    }

    var activeSource by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(PlayerSource.NYXORA) }
    var userPickedSource by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(false) }

    var directExtractionDone by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(false) }
    var nativeServers by remember(target.id, target.type, target.season, target.episode) { mutableStateOf<List<ExtractedStream>>(emptyList()) }
    var activeServerIndex by remember(target.id, target.type, target.season, target.episode) { mutableIntStateOf(0) }

    // ONYX-style Flux menu state & parallel cached streams per provider
    val sourceStreamsMap = remember(target.id, target.type, target.season, target.episode) { mutableStateMapOf<PlayerSource, List<ExtractedStream>>() }
    val sourceLoadingMap = remember(target.id, target.type, target.season, target.episode) { mutableStateMapOf<PlayerSource, Boolean>() }
    var fluxMenuOpen by remember { mutableStateOf(false) }
    var browsingSource by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(PlayerSource.NYXORA) }

    // Season/Episode picker & Next Episode state (for series & animes)
    var episodesMenuOpen by remember { mutableStateOf(false) }
    var tvSeasons by remember(target.id, target.type) { mutableStateOf<List<TmdbSeasonSummary>>(emptyList()) }
    var browsingSeason by remember(target.id, target.type, target.season) { mutableIntStateOf(target.season) }
    val seasonEpisodesMap = remember(target.id, target.type) { mutableStateMapOf<Int, List<TmdbEpisode>>() }
    val seasonLoadingMap = remember(target.id, target.type) { mutableStateMapOf<Int, Boolean>() }
    var nextEpisodeTarget by remember(target.id, target.type, target.season, target.episode) { mutableStateOf<PlaybackTarget?>(null) }
    var nextEpisodeTitle by remember(target.id, target.type, target.season, target.episode) { mutableStateOf<String?>(null) }
    var nextPromptOpen by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(false) }
    var nextCountdown by remember(target.id, target.type, target.season, target.episode) { mutableIntStateOf(8) }

    var activeStream by remember(target.id, target.type, target.season, target.episode) { mutableStateOf<ActiveNativeStream?>(null) }
    val failedStreamKeys = remember(target.id, target.type, target.season, target.episode) { mutableStateListOf<String>() }
    var extractingActive by remember(target.id, target.type, target.season, target.episode) { mutableStateOf(true) }

    var overlayVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isBuffering by remember(activeSource, activeStream?.url) { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember(target.id, target.type, target.season, target.episode) { mutableLongStateOf(initialResumeMs) }
    var durationMs by remember(target.id, target.type, target.season, target.episode) { mutableLongStateOf(0L) }
    var statusText by remember(target.id, target.type, target.season, target.episode) { mutableStateOf("Extraction directe du flux…") }

    var qualityDrawerOpen by remember { mutableStateOf(false) }
    var tracksDrawerOpen by remember { mutableStateOf(false) }
    var qualityOptions by remember(activeStream?.url) { mutableStateOf<List<CinemaVideoQuality>>(emptyList()) }
    var audioOptions by remember(activeStream?.url) { mutableStateOf<List<CinemaTrackChoice>>(emptyList()) }
    var subtitleOptions by remember(activeStream?.url) { mutableStateOf<List<CinemaTrackChoice>>(emptyList()) }
    var selectedQualityKey by remember(activeStream?.url) { mutableStateOf("auto") }
    var selectedAudioKey by remember(activeStream?.url) { mutableStateOf("auto") }
    var selectedSubKey by remember(activeStream?.url) { mutableStateOf("off") }

    var flashTick by remember { mutableIntStateOf(0) }
    var flashVisible by remember { mutableStateOf(false) }
    var flashLabel by remember { mutableStateOf("") }

    val playBtnFocus = remember { FocusRequester() }
    val qualityActiveFocus = remember { FocusRequester() }
    val tracksActiveFocus = remember { FocusRequester() }
    val fluxProviderFocus = remember { FocusRequester() }
    val fluxStreamFocus = remember { FocusRequester() }
    val episodeSeasonFocus = remember { FocusRequester() }
    val episodeRowFocus = remember { FocusRequester() }
    val nextPlayBtnFocus = remember { FocusRequester() }

    val okHttpClient: OkHttpClient = StreamExtractor.okHttpClient

    val exoPlayer = remember {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .build()
            .apply {
                playWhenReady = true
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            }
    }

    val latestActiveStream by rememberUpdatedState(activeStream)

    fun bumpOverlay() {
        overlayVisible = true
        viewModel.isCinemaOverlayVisible = true
        interactionTick++
    }

    fun showFlash(label: String) {
        flashLabel = label
        flashTick++
    }

    fun saveExactProgress(ended: Boolean = false, syncRemote: Boolean = true, overridePosMs: Long? = null) {
        val curTarget = latestTarget
        val currentStream = latestActiveStream
        if (currentStream == null && !ended && overridePosMs == null) return
        val currentPosMs = (overridePosMs ?: runCatching { exoPlayer.currentPosition }.getOrDefault(positionMs)).coerceAtLeast(0L)
        val currentDurMs = runCatching { exoPlayer.duration }.getOrDefault(durationMs).coerceAtLeast(0L)
        if (!ended && currentPosMs > 1_000L) {
            liveResumeMs = currentPosMs
        }
        val posSec = (currentPosMs / 1000L).toInt().coerceAtLeast(0)
        val durSec = when {
            currentDurMs > 10_000L -> (currentDurMs / 1000L).toInt()
            else -> curTarget.durationSeconds?.takeIf { it > 0 }
                ?: curTarget.durationMinutes?.takeIf { it > 0 }?.times(60)
        }
        if (posSec >= 2 || ended) {
            runCatching {
                viewModel.updatePlaybackProgressSeconds(
                    target = curTarget,
                    secondsWatched = posSec,
                    durationSeconds = durSec,
                    ended = ended,
                    syncRemote = syncRemote
                )
            }
        }
    }

    fun launchTargetEpisode(next: PlaybackTarget) {
        saveExactProgress(ended = false, syncRemote = true)
        nextPromptOpen = false
        episodesMenuOpen = false
        fluxMenuOpen = false
        qualityDrawerOpen = false
        tracksDrawerOpen = false
        viewModel.switchPlaybackTarget(next)
    }

    fun playExtractedStream(src: PlayerSource, streams: List<ExtractedStream>, index: Int) {
        val srv = streams.getOrNull(index) ?: return
        val curPos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
        if (activeStream != null && curPos > 1_000L) {
            liveResumeMs = curPos
            saveExactProgress(ended = false, syncRemote = false, overridePosMs = curPos)
        }
        pendingResumeNotice = liveResumeMs > 5_000L
        userPickedSource = true
        activeSource = src
        failedStreamKeys.remove(srv.url)
        failedStreamKeys.remove("${srv.url}#platform")
        nativeServers = streams
        activeServerIndex = index
        directExtractionDone = true
        extractingActive = false
        activeStream = ActiveNativeStream(srv.url, srv.headers, srv.isHls, srv.label, srv.usePlatformHttp)
        statusText = "ExoPlayer · ${srv.label}"
        fluxMenuOpen = false
        bumpOverlay()
    }

    fun refreshSourceStreams(src: PlayerSource) {
        if (sourceLoadingMap[src] == true) return
        sourceLoadingMap[src] = true
        coroutineScope.launch {
            val cfg = viewModel.currentStreamConfig()
            val res = runCatching {
                StreamExtractor.extractAllForSource(
                    source = src,
                    target = target,
                    config = cfg,
                    cookies = null,
                    userAgent = DESKTOP_UA
                )
            }.getOrDefault(emptyList())
            sourceStreamsMap[src] = res
            sourceLoadingMap[src] = false
        }
    }

    // Reset transient UI when switching episode inside the player
    LaunchedEffect(target.id, target.type, target.season, target.episode) {
        episodesMenuOpen = false
        fluxMenuOpen = false
        qualityDrawerOpen = false
        tracksDrawerOpen = false
        nextPromptOpen = false
        overlayVisible = true
        interactionTick++
    }

    // Load TV seasons list once per show
    LaunchedEffect(target.id, target.type) {
        if (target.type != "tv") return@LaunchedEffect
        val res = viewModel.fetchDetails("tv", target.id)
        res.onSuccess { d ->
            tvSeasons = d.seasons.filter { it.season_number >= 1 }.sortedBy { it.season_number }
        }
    }

    // Fetch episodes for browsingSeason when opening picker
    LaunchedEffect(target.id, target.type, episodesMenuOpen, browsingSeason) {
        if (target.type != "tv" || !episodesMenuOpen) return@LaunchedEffect
        if (seasonEpisodesMap[browsingSeason] != null || seasonLoadingMap[browsingSeason] == true) return@LaunchedEffect
        seasonLoadingMap[browsingSeason] = true
        val list = runCatching { viewModel.fetchEpisodes(target.id, browsingSeason) }.getOrDefault(emptyList())
        seasonEpisodesMap[browsingSeason] = list
        seasonLoadingMap[browsingSeason] = false
    }

    // Fetch current season episodes & compute next episode target (E+1 or S+1 E1)
    LaunchedEffect(target.id, target.type, target.season, target.episode, tvSeasons.size) {
        if (target.type != "tv") {
            nextEpisodeTarget = null
            nextEpisodeTitle = null
            return@LaunchedEffect
        }
        val curList = seasonEpisodesMap[target.season] ?: run {
            val fetched = runCatching { viewModel.fetchEpisodes(target.id, target.season) }.getOrDefault(emptyList())
            seasonEpisodesMap[target.season] = fetched
            fetched
        }
        val nextInSeason = curList.firstOrNull { it.episode_number > target.episode }
        if (nextInSeason != null) {
            nextEpisodeTitle = nextInSeason.name.ifBlank { "Épisode ${nextInSeason.episode_number}" }
            nextEpisodeTarget = target.copy(
                season = target.season,
                episode = nextInSeason.episode_number,
                progressMinutes = 0,
                durationMinutes = nextInSeason.runtime,
                progressSeconds = 0,
                durationSeconds = nextInSeason.runtime?.times(60)
            )
            return@LaunchedEffect
        }
        val nextSeason = tvSeasons.firstOrNull { it.season_number > target.season }
        if (nextSeason != null) {
            val nextSeasonList = seasonEpisodesMap[nextSeason.season_number] ?: run {
                val fetched = runCatching { viewModel.fetchEpisodes(target.id, nextSeason.season_number) }.getOrDefault(emptyList())
                seasonEpisodesMap[nextSeason.season_number] = fetched
                fetched
            }
            val firstEp = nextSeasonList.firstOrNull()
            val epNum = firstEp?.episode_number ?: 1
            nextEpisodeTitle = firstEp?.name?.takeIf { it.isNotBlank() } ?: "Épisode $epNum"
            nextEpisodeTarget = target.copy(
                season = nextSeason.season_number,
                episode = epNum,
                progressMinutes = 0,
                durationMinutes = firstEp?.runtime,
                progressSeconds = 0,
                durationSeconds = firstEp?.runtime?.times(60)
            )
        } else {
            nextEpisodeTarget = null
            nextEpisodeTitle = null
        }
    }

    // End-of-episode auto-advance countdown
    LaunchedEffect(nextPromptOpen, nextEpisodeTarget) {
        if (!nextPromptOpen) return@LaunchedEffect
        val nxt = nextEpisodeTarget ?: return@LaunchedEffect
        while (nextPromptOpen && nextCountdown > 0) {
            delay(1000L)
            nextCountdown--
        }
        if (nextPromptOpen && nextCountdown <= 0) {
            launchTargetEpisode(nxt)
        }
    }

    LaunchedEffect(activeStream != null) {
        viewModel.isCinemaNativeMode = activeStream != null
    }

    BackHandler(enabled = qualityDrawerOpen || tracksDrawerOpen || fluxMenuOpen || episodesMenuOpen || nextPromptOpen) {
        qualityDrawerOpen = false
        tracksDrawerOpen = false
        fluxMenuOpen = false
        episodesMenuOpen = false
        nextPromptOpen = false
        interactionTick++
    }

    LaunchedEffect(fluxMenuOpen, episodesMenuOpen, qualityDrawerOpen, tracksDrawerOpen, nextPromptOpen) {
        delay(90L)
        when {
            nextPromptOpen -> runCatching { nextPlayBtnFocus.requestFocus() }
            episodesMenuOpen -> runCatching { episodeSeasonFocus.requestFocus() }
            fluxMenuOpen -> runCatching { fluxProviderFocus.requestFocus() }
            qualityDrawerOpen -> runCatching { qualityActiveFocus.requestFocus() }
            tracksDrawerOpen -> runCatching { tracksActiveFocus.requestFocus() }
        }
    }

    // Parallel background prefetch for ALL providers (ONYX-style instant Flux menu)
    LaunchedEffect(target.id, target.type, target.season, target.episode) {
        val cfg = viewModel.currentStreamConfig()
        orderedSources.forEach { src ->
            sourceLoadingMap[src] = true
            launch {
                val res = runCatching {
                    StreamExtractor.extractAllForSource(
                        source = src,
                        target = target,
                        config = cfg,
                        cookies = null,
                        userAgent = DESKTOP_UA
                    )
                }.getOrDefault(emptyList())
                sourceStreamsMap[src] = res
                sourceLoadingMap[src] = false
            }
        }
    }

    // Native extraction for activeSource with auto-cascade: Moviez -> Nyxora -> BlinkFlux MP4
    LaunchedEffect(activeSource, target.id, target.type, target.season, target.episode, directExtractionDone) {
        if (activeStream != null || directExtractionDone) return@LaunchedEffect
        extractingActive = true
        statusText = "Extraction directe (${activeSource.label})…"

        var waitedMs = 0L
        while (sourceLoadingMap[activeSource] == true && waitedMs < 12_000L && activeStream == null) {
            delay(120L)
            waitedMs += 120L
        }

        val cached = sourceStreamsMap[activeSource]
        val allForSource = if (cached != null) {
            cached
        } else {
            val cfg = viewModel.currentStreamConfig()
            val fetched = runCatching {
                StreamExtractor.extractAllForSource(
                    source = activeSource,
                    target = target,
                    config = cfg,
                    cookies = null,
                    userAgent = DESKTOP_UA
                )
            }.getOrDefault(emptyList())
            sourceStreamsMap[activeSource] = fetched
            sourceLoadingMap[activeSource] = false
            fetched
        }

        val validIdx = allForSource.indexOfFirst { !failedStreamKeys.contains(it.url) }
        if (validIdx >= 0 && activeStream == null) {
            nativeServers = allForSource
            activeServerIndex = validIdx
            val first = allForSource[validIdx]
            activeStream = ActiveNativeStream(first.url, first.headers, first.isHls, first.label, first.usePlatformHttp)
            extractingActive = false
            directExtractionDone = true
            statusText = "ExoPlayer · ${first.label}"
            return@LaunchedEffect
        }

        if (!userPickedSource) {
            val nextIdx = orderedSources.indexOf(activeSource) + 1
            if (nextIdx in orderedSources.indices) {
                val nextSrc = orderedSources[nextIdx]
                statusText = "${activeSource.label} indisponible · essai sur ${nextSrc.label}…"
                activeSource = nextSrc
                directExtractionDone = false
                return@LaunchedEffect
            }
        }

        directExtractionDone = true
        extractingActive = false
        statusText = "Aucun flux ExoPlayer sur ${activeSource.label}"
        overlayVisible = true
    }

    // Feed active stream straight into Media3 ExoPlayer (uses platform HttpURLConnection/Conscrypt when flagged or on retry)
    DisposableEffect(target.id, target.type, target.season, target.episode, activeStream?.url, activeStream?.usePlatformHttp) {
        val stream = activeStream
        if (stream == null) {
            exoPlayer.stop()
            return@DisposableEffect onDispose {}
        }

        isBuffering = true
        var hasAppliedResume = false
        val ua = stream.headers["User-Agent"] ?: DESKTOP_UA
        val filteredHeaders = stream.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        val dsFactory: androidx.media3.datasource.HttpDataSource.Factory = if (stream.usePlatformHttp) {
            DefaultHttpDataSource.Factory()
                .setUserAgent(ua)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12_000)
                .setReadTimeoutMs(20_000)
                .setDefaultRequestProperties(filteredHeaders)
        } else {
            OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(ua)
                .setDefaultRequestProperties(filteredHeaders)
        }

        val uri = Uri.parse(stream.url)
        val itemBuilder = MediaItem.Builder().setUri(uri)
        if (stream.isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val mediaSource = if (stream.isHls) {
            HlsMediaSource.Factory(dsFactory).setAllowChunklessPreparation(false).createMediaSource(itemBuilder.build())
        } else {
            DefaultMediaSourceFactory(dsFactory).createMediaSource(itemBuilder.build())
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> isBuffering = true
                    Player.STATE_READY -> {
                        isBuffering = false
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        statusText = "ExoPlayer · ${stream.label}"
                        if (!hasAppliedResume) {
                            hasAppliedResume = true
                            val seekTargetMs = liveResumeMs
                            if (seekTargetMs > 3_000L && exoPlayer.isCurrentMediaItemSeekable) {
                                val dur = exoPlayer.duration
                                val safeTarget = if (dur > 10_000L) {
                                    seekTargetMs.coerceIn(0L, (dur - 2_000L).coerceAtLeast(0L))
                                } else {
                                    seekTargetMs
                                }
                                if (safeTarget > 3_000L) {
                                    runCatching {
                                        exoPlayer.seekTo(safeTarget)
                                        positionMs = safeTarget
                                        if (pendingResumeNotice) {
                                            pendingResumeNotice = false
                                            showFlash("Reprise à ${formatTimestampSeconds((safeTarget / 1000L).toInt())}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Player.STATE_ENDED -> {
                        isBuffering = false
                        saveExactProgress(ended = true, syncRemote = true)
                        if (latestTarget.type == "tv" && nextEpisodeTarget != null) {
                            nextCountdown = 8
                            nextPromptOpen = true
                            overlayVisible = false
                        } else {
                            overlayVisible = true
                        }
                    }
                    else -> {}
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                val vids = mutableListOf<CinemaVideoQuality>()
                val auds = mutableListOf<CinemaTrackChoice>()
                val subs = mutableListOf<CinemaTrackChoice>()

                for (gIdx in 0 until tracks.groups.size) {
                    val tg = tracks.groups[gIdx]
                    for (tIdx in 0 until tg.length) {
                        if (!tg.isTrackSupported(tIdx)) continue
                        val fmt = tg.getTrackFormat(tIdx)
                        when (tg.type) {
                            C.TRACK_TYPE_VIDEO -> {
                                val h = fmt.height
                                if (h <= 0) continue
                                val br = fmt.bitrate.coerceAtLeast(0)
                                val mbps = if (br > 0) String.format(Locale.US, "%.1f Mbps", br / 1_000_000.0) else "Adaptatif"
                                vids.add(
                                    CinemaVideoQuality(
                                        key = "$gIdx:$tIdx",
                                        label = "${h}p",
                                        subLabel = if (fmt.width > 0) "${fmt.width}×$h · $mbps" else mbps,
                                        height = h,
                                        bitrate = br,
                                        group = tg.mediaTrackGroup,
                                        trackIndex = tIdx
                                    )
                                )
                            }
                            C.TRACK_TYPE_AUDIO -> {
                                val lang = langDisplayName(fmt.language)
                                val desc = fmt.label?.takeIf { it.isNotBlank() } ?: lang
                                auds.add(
                                    CinemaTrackChoice(
                                        key = "$gIdx:$tIdx",
                                        label = desc,
                                        subLabel = if (fmt.channelCount > 0) "$lang · ${fmt.channelCount} ch" else lang,
                                        group = tg.mediaTrackGroup,
                                        trackIndex = tIdx
                                    )
                                )
                            }
                            C.TRACK_TYPE_TEXT -> {
                                val lang = langDisplayName(fmt.language)
                                val desc = fmt.label?.takeIf { it.isNotBlank() } ?: lang
                                subs.add(
                                    CinemaTrackChoice(
                                        key = "$gIdx:$tIdx",
                                        label = desc,
                                        subLabel = lang,
                                        group = tg.mediaTrackGroup,
                                        trackIndex = tIdx
                                    )
                                )
                            }
                        }
                    }
                }
                qualityOptions = vids.sortedWith(compareByDescending<CinemaVideoQuality> { it.height }.thenByDescending { it.bitrate }).distinctBy { it.label }
                audioOptions = auds
                subtitleOptions = subs
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                val curPos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
                if (curPos > 1_000L) {
                    liveResumeMs = curPos
                    saveExactProgress(ended = false, syncRemote = false, overridePosMs = curPos)
                    pendingResumeNotice = liveResumeMs > 5_000L
                }
                val causeMsg = error.cause?.message?.take(55)?.trim().takeIf { !it.isNullOrEmpty() }
                val errCode = if (causeMsg != null) "${error.errorCodeName}: $causeMsg" else error.errorCodeName
                // If OkHttp failed (e.g. Cloudflare TLS check), retry once with Android platform HTTP stack!
                if (!stream.usePlatformHttp && !failedStreamKeys.contains("${stream.url}#platform")) {
                    failedStreamKeys.add("${stream.url}#platform")
                    activeStream = stream.copy(usePlatformHttp = true)
                    return
                }
                failedStreamKeys.add(stream.url)
                val nextIdx = nativeServers.indexOfFirst { !failedStreamKeys.contains(it.url) }
                if (nextIdx >= 0) {
                    val next = nativeServers[nextIdx]
                    activeServerIndex = nextIdx
                    activeStream = ActiveNativeStream(next.url, next.headers, next.isHls, next.label, next.usePlatformHttp)
                    statusText = "Bascule auto · ${next.label}"
                    showFlash("Serveur suivant…")
                } else if (!userPickedSource) {
                    val nextSrcIdx = orderedSources.indexOf(activeSource) + 1
                    if (nextSrcIdx in orderedSources.indices) {
                        val nextSrc = orderedSources[nextSrcIdx]
                        activeStream = null
                        directExtractionDone = false
                        activeSource = nextSrc
                        showFlash("Essai sur ${nextSrc.label}…")
                    } else {
                        activeStream = null
                        extractingActive = false
                        statusText = "Flux indisponible sur ${activeSource.label} — changez dans Flux"
                        showFlash("Flux indisponible")
                        overlayVisible = true
                    }
                } else {
                    activeStream = null
                    extractingActive = false
                    statusText = "Flux indisponible sur ${activeSource.label} — changez dans Flux"
                    showFlash("Flux indisponible")
                    overlayVisible = true
                }
            }
        }

        exoPlayer.addListener(listener)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
        try {
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (t: Throwable) {
            isBuffering = false
            extractingActive = false
            statusText = "Erreur lecteur: ${t.message?.take(60) ?: t.javaClass.simpleName}"
        }
        overlayVisible = true
        interactionTick++

        onDispose {
            val curPos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
            if (curPos > 1_000L) {
                liveResumeMs = curPos
                saveExactProgress(ended = false, syncRemote = false, overridePosMs = curPos)
            }
            exoPlayer.removeListener(listener)
        }
    }

    // Track real position/duration while native ExoPlayer is playing (save locally every 5s, sync remote every 30s)
    LaunchedEffect(target.id, target.type, target.season, target.episode, activeStream?.url) {
        if (activeStream == null) return@LaunchedEffect
        var tick = 0
        while (true) {
            val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val curDur = exoPlayer.duration.coerceAtLeast(0L)
            if (curPos > 1_000L) {
                positionMs = curPos
                liveResumeMs = curPos
            } else if (curPos == 0L) {
                positionMs = 0L
            }
            if (curDur > 0L) {
                durationMs = curDur
            }
            delay(500L)
            tick++
            if (tick % 10 == 0 && exoPlayer.isPlaying && curPos > 1_000L) {
                saveExactProgress(ended = false, syncRemote = (tick % 60 == 0), overridePosMs = curPos)
            }
        }
    }

    // Watchdog timeout for VOD/Cinema streams (15s): if buffering takes too long, auto-failover to next server/source
    LaunchedEffect(activeStream?.url, isBuffering) {
        if (activeStream != null && isBuffering) {
            delay(15_000L)
            if (activeStream != null && isBuffering && exoPlayer.playbackState != Player.STATE_READY) {
                val cur = activeStream
                if (cur != null) {
                    failedStreamKeys.add(cur.url)
                    val nextIdx = nativeServers.indexOfFirst { !failedStreamKeys.contains(it.url) }
                    if (nextIdx >= 0) {
                        val next = nativeServers[nextIdx]
                        activeServerIndex = nextIdx
                        activeStream = ActiveNativeStream(next.url, next.headers, next.isHls, next.label, next.usePlatformHttp)
                        showFlash("Serveur suivant (délai)…")
                    } else {
                        val nextSrcIdx = orderedSources.indexOf(activeSource) + 1
                        if (nextSrcIdx in orderedSources.indices) {
                            activeSource = orderedSources[nextSrcIdx]
                            activeStream = null
                            directExtractionDone = false
                            showFlash("Essai sur ${activeSource.label}…")
                        } else {
                            activeStream = null
                            extractingActive = false
                            statusText = "Flux trop lent ou indisponible"
                            showFlash("Flux indisponible")
                            overlayVisible = true
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(overlayToggleSignal) {
        if (overlayToggleSignal > 0 && !qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen && !episodesMenuOpen && !nextPromptOpen) {
            overlayVisible = !overlayVisible
            viewModel.isCinemaOverlayVisible = overlayVisible
            if (overlayVisible) interactionTick++
        }
    }

    LaunchedEffect(playPauseSignal) {
        if (playPauseSignal > 0 && activeStream != null && !nextPromptOpen) {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
                saveExactProgress(syncRemote = true)
                showFlash("Pause")
            } else {
                exoPlayer.play()
                showFlash("Lecture")
            }
        }
    }

    LaunchedEffect(seekSignal) {
        if (seekSignal > 0 && activeStream != null && seekDeltaMs != 0L && !nextPromptOpen) {
            val targetPos = (exoPlayer.currentPosition + seekDeltaMs).coerceIn(0L, exoPlayer.duration.coerceAtLeast(Long.MAX_VALUE))
            exoPlayer.seekTo(targetPos)
            positionMs = targetPos
            liveResumeMs = targetPos
            showFlash(if (seekDeltaMs > 0L) "+10s" else "-10s")
        }
    }

    LaunchedEffect(flashTick) {
        if (flashTick > 0) {
            flashVisible = true
            delay(1100L)
            flashVisible = false
        }
    }

    val anyModalOpen = qualityDrawerOpen || tracksDrawerOpen || fluxMenuOpen || episodesMenuOpen || nextPromptOpen

    LaunchedEffect(overlayVisible, anyModalOpen) {
        viewModel.isCinemaOverlayVisible = overlayVisible || anyModalOpen
        if (overlayVisible && !anyModalOpen) {
            delay(90L)
            runCatching { playBtnFocus.requestFocus() }
        }
    }

    LaunchedEffect(overlayVisible, interactionTick, qualityDrawerOpen, tracksDrawerOpen, fluxMenuOpen, episodesMenuOpen, nextPromptOpen) {
        if (overlayVisible && !qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen && !episodesMenuOpen && !nextPromptOpen) {
            delay(5000L)
            overlayVisible = false
            viewModel.isCinemaOverlayVisible = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            saveExactProgress(syncRemote = true)
            viewModel.isCinemaOverlayVisible = true
            viewModel.isCinemaNativeMode = false
            runCatching { exoPlayer.release() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (activeStream == null) Modifier.background(Color.Black) else Modifier)
    ) {
        // 1) Pure Native Media3 ExoPlayer surface
        if (activeStream != null) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.grinch_player_view, null) as PlayerView).apply {
                        player = exoPlayer
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setKeepContentOnPlayerReset(false)
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player != exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            // Touch-only tap layer to wake/hide HUD
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(qualityDrawerOpen, tracksDrawerOpen, fluxMenuOpen, episodesMenuOpen, nextPromptOpen) {
                        detectTapGestures {
                            if (!qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen && !episodesMenuOpen && !nextPromptOpen) {
                                overlayVisible = !overlayVisible
                                viewModel.isCinemaOverlayVisible = overlayVisible
                                if (overlayVisible) interactionTick++
                            }
                        }
                    }
            )
        }

        // Loading / Buffering indicator
        if (extractingActive || (activeStream != null && isBuffering)) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                        .padding(16.dp)
                ) {
                    GrinchSpinner(
                        color = GrinchColors.AccentBright,
                        strokeWidth = 3.dp,
                        size = 36.dp
                    )
                }
                if (extractingActive) {
                    Text(
                        text = statusText,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Color(0xD90E130E), RoundedCornerShape(9.dp))
                            .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Empty state when provider has no ExoPlayer stream
        if (activeStream == null && !extractingActive && !fluxMenuOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xD90E130E))
                    .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = statusText,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Ouvrez le menu Flux pour choisir un autre fournisseur ou serveur",
                    color = GrinchColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        // Centered Play/Pause/Seek feedback flash
        AnimatedVisibility(
            visible = flashVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(flashLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

        // 2) 100% Native TV-friendly HUD Overlay (hidden & non-focusable whenever a modal/flux picker is open)
        AnimatedVisibility(
            visible = overlayVisible && !anyModalOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = !anyModalOpen }
                    .focusGroup()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.85f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.90f)
                            )
                        )
                    )
            ) {
                // Top bar: Back, Play/Pause, Flux Menu, Title
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = RoundedCornerShape(9.dp),
                                unfocusedBorderColor = GrinchColors.BorderLight,
                                onClick = {
                                    saveExactProgress()
                                    onClose()
                                }
                            )
                            .background(Color(0xD90E130E), RoundedCornerShape(9.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = Color.White, modifier = Modifier.size(17.dp))
                        Text("Retour", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier
                            .focusRequester(playBtnFocus)
                            .tvFocusable(
                                shape = RoundedCornerShape(9.dp),
                                onClick = {
                                    if (activeStream != null) {
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                            saveExactProgress()
                                        } else {
                                            exoPlayer.play()
                                        }
                                        bumpOverlay()
                                    } else {
                                        browsingSource = activeSource
                                        fluxMenuOpen = true
                                        bumpOverlay()
                                    }
                                }
                            )
                            .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val pausedState = !isPlaying
                        Icon(
                            imageVector = if (pausedState) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (pausedState) "Lire" else "Pause",
                            tint = GrinchColors.OnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (pausedState) "Lire" else "Pause",
                            color = GrinchColors.OnAccent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }

                    // ONYX-style unified Flux selector button
                    val activeFluxCount = sourceStreamsMap[activeSource]?.size ?: 0
                    val totalFluxCount = orderedSources.sumOf { sourceStreamsMap[it]?.size ?: 0 }
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = RoundedCornerShape(9.dp),
                                unfocusedBorderColor = GrinchColors.AccentBright,
                                onClick = {
                                    browsingSource = activeSource
                                    fluxMenuOpen = true
                                    episodesMenuOpen = false
                                    qualityDrawerOpen = false
                                    tracksDrawerOpen = false
                                    bumpOverlay()
                                }
                            )
                            .background(Color(0xD90E130E), RoundedCornerShape(9.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Flux · ${activeSource.label}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                        if (activeFluxCount > 0 || totalFluxCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(GrinchColors.AccentSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (activeFluxCount > 0) "$activeFluxCount" else "$totalFluxCount disp.",
                                    color = GrinchColors.AccentBright,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = GrinchColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }

                    if (target.type == "tv") {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(9.dp),
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    onClick = {
                                        browsingSeason = target.season
                                        episodesMenuOpen = true
                                        fluxMenuOpen = false
                                        qualityDrawerOpen = false
                                        tracksDrawerOpen = false
                                        bumpOverlay()
                                    }
                                )
                                .background(Color(0xD90E130E), RoundedCornerShape(9.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Épisodes · S${target.season}E${target.episode}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = target.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (target.type == "tv") "S${target.season} · E${target.episode}" else "Film${if (target.releaseYear.isNotBlank()) " · ${target.releaseYear}" else ""}",
                            color = GrinchColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }

                // Bottom Native ExoPlayer Transport Bar
                if (activeStream != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xD90E130E))
                            .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(formatDurationMs(positionMs), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.2f))
                            ) {
                                if (progress > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progress)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(GrinchColors.AccentBright)
                                    )
                                }
                            }
                            Text(formatDurationMs(durationMs), color = GrinchColors.TextSecondary, fontSize = 11.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CinemaHudButton(icon = Icons.Rounded.Replay10, label = "-10s") {
                                    val p = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(p)
                                    positionMs = p
                                    bumpOverlay()
                                }
                                CinemaHudButton(icon = Icons.Rounded.Forward10, label = "+10s") {
                                    val p = (exoPlayer.currentPosition + 10_000L).coerceAtMost(exoPlayer.duration.coerceAtLeast(Long.MAX_VALUE))
                                    exoPlayer.seekTo(p)
                                    positionMs = p
                                    bumpOverlay()
                                }
                                Text(
                                    text = "OK : Pause · ←/→ : ±10s",
                                    color = GrinchColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (target.type == "tv") {
                                    CinemaHudButton(
                                        icon = Icons.Rounded.VideoLibrary,
                                        label = "Épisodes"
                                    ) {
                                        browsingSeason = target.season
                                        episodesMenuOpen = true
                                        fluxMenuOpen = false
                                        qualityDrawerOpen = false
                                        tracksDrawerOpen = false
                                        bumpOverlay()
                                    }
                                }
                                val totalFlux = orderedSources.sumOf { sourceStreamsMap[it]?.size ?: 0 }.coerceAtLeast(nativeServers.size)
                                CinemaHudButton(
                                    icon = Icons.Rounded.Dns,
                                    label = if (totalFlux > 0) "Flux ($totalFlux)" else "Sources & Flux"
                                ) {
                                    browsingSource = activeSource
                                    fluxMenuOpen = true
                                    episodesMenuOpen = false
                                    qualityDrawerOpen = false
                                    tracksDrawerOpen = false
                                    bumpOverlay()
                                }
                                if (qualityOptions.isNotEmpty()) {
                                    val qLabel = if (selectedQualityKey == "auto") "Auto" else {
                                        qualityOptions.firstOrNull { it.key == selectedQualityKey }?.label ?: "Auto"
                                    }
                                    CinemaHudButton(icon = Icons.Rounded.Tune, label = "Qualité · $qLabel") {
                                        qualityDrawerOpen = true
                                        tracksDrawerOpen = false
                                        fluxMenuOpen = false
                                        episodesMenuOpen = false
                                        bumpOverlay()
                                    }
                                }
                                if (audioOptions.size > 1 || subtitleOptions.isNotEmpty()) {
                                    CinemaHudButton(icon = Icons.Rounded.Subtitles, label = "Audio / Sous-titres") {
                                        tracksDrawerOpen = true
                                        qualityDrawerOpen = false
                                        fluxMenuOpen = false
                                        episodesMenuOpen = false
                                        bumpOverlay()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-side Quality Selector Drawer
        if (qualityDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) { detectTapGestures { qualityDrawerOpen = false } }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(290.dp)
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight)
                        .focusProperties { exit = { FocusRequester.Cancel } }
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Qualité vidéo", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Box(modifier = Modifier.tvFocusable(shape = CircleShape, onClick = { qualityDrawerOpen = false }).padding(4.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            val active = selectedQualityKey == "auto"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (active) Modifier.focusRequester(qualityActiveFocus) else Modifier)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(9.dp),
                                        focusedScale = 1.02f,
                                        unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                        onClick = {
                                            selectedQualityKey = "auto"
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .build()
                                            qualityDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto (Recommandé)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Adapte la qualité au débit", color = GrinchColors.TextMuted, fontSize = 10.sp)
                                }
                                if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                            }
                        }
                        items(qualityOptions, key = { it.key }) { opt ->
                            val active = selectedQualityKey == opt.key
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (active) Modifier.focusRequester(qualityActiveFocus) else Modifier)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(9.dp),
                                        focusedScale = 1.02f,
                                        unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                        onClick = {
                                            selectedQualityKey = opt.key
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                .build()
                                            qualityDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(opt.subLabel, color = GrinchColors.TextMuted, fontSize = 10.sp)
                                }
                                if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Right-side Audio & Subtitles Drawer
        if (tracksDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) { detectTapGestures { tracksDrawerOpen = false } }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(310.dp)
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight)
                        .focusProperties { exit = { FocusRequester.Cancel } }
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Audio & Sous-titres", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Box(modifier = Modifier.tvFocusable(shape = CircleShape, onClick = { tracksDrawerOpen = false }).padding(4.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (audioOptions.isNotEmpty()) {
                            item { Text("AUDIO", color = GrinchColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            items(audioOptions, key = { "a-${it.key}" }) { opt ->
                                val active = selectedAudioKey == opt.key || (selectedAudioKey == "auto" && opt == audioOptions.first())
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (active) Modifier.focusRequester(tracksActiveFocus) else Modifier)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.02f,
                                            unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = {
                                                selectedAudioKey = opt.key
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                    .build()
                                                tracksDrawerOpen = false
                                                bumpOverlay()
                                            }
                                        )
                                        .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(opt.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(opt.subLabel, color = GrinchColors.TextMuted, fontSize = 10.sp)
                                    }
                                    if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (subtitleOptions.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text("SOUS-TITRES", color = GrinchColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            item {
                                val offActive = selectedSubKey == "off"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (audioOptions.isEmpty() && offActive) Modifier.focusRequester(tracksActiveFocus) else Modifier)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.02f,
                                            unfocusedBorderColor = if (offActive) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = {
                                                selectedSubKey = "off"
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                    .build()
                                                tracksDrawerOpen = false
                                                bumpOverlay()
                                            }
                                        )
                                        .background(if (offActive) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Désactivés", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    if (offActive) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                            items(subtitleOptions, key = { "s-${it.key}" }) { opt ->
                                val active = selectedSubKey == opt.key
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.02f,
                                            unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = {
                                                selectedSubKey = opt.key
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                    .build()
                                                tracksDrawerOpen = false
                                                bumpOverlay()
                                            }
                                        )
                                        .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(opt.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(opt.subLabel, color = GrinchColors.TextMuted, fontSize = 10.sp)
                                    }
                                    if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // ONYX-style 2-level Flux Menu: Moviez, Nyxora, BlinkFlux MP4 -> All streams of selected provider
        if (fluxMenuOpen) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .pointerInput(Unit) { detectTapGestures { fluxMenuOpen = false } }
            ) {
                val isWide = maxWidth >= 600.dp
                val streamsForBrowsing = sourceStreamsMap[browsingSource].orEmpty()
                val isBrowsingLoading = sourceLoadingMap[browsingSource] == true

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(if (isWide) 0.88f else 0.94f)
                        .widthIn(max = 820.dp)
                        .fillMaxHeight(if (isWide) 0.82f else 0.88f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(16.dp))
                        .focusProperties { exit = { FocusRequester.Cancel } }
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GrinchColors.AccentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Dns, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Sources & Flux", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                Text(
                                    "Sélectionnez un fournisseur pour parcourir tous ses flux ExoPlayer",
                                    color = GrinchColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .tvFocusable(shape = CircleShape, onClick = { fluxMenuOpen = false })
                                .padding(6.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(240.dp)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("FOURNISSEURS", color = GrinchColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(orderedSources, key = { it.name }) { src ->
                                        val isSelected = src == browsingSource
                                        val isPlayingThis = src == activeSource
                                        val srcStreams = sourceStreamsMap[src].orEmpty()
                                        val srcLoading = sourceLoadingMap[src] == true
                                        val subLabel = when {
                                            srcLoading -> "Analyse en cours…"
                                            srcStreams.isNotEmpty() -> "${srcStreams.size} flux ExoPlayer"
                                            else -> "Aucun flux direct"
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(if (isSelected) Modifier.focusRequester(fluxProviderFocus) else Modifier)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.02f,
                                                    unfocusedBorderColor = if (isSelected) GrinchColors.AccentBright else GrinchColors.Border,
                                                    onClick = {
                                                        browsingSource = src
                                                        coroutineScope.launch {
                                                            delay(60L)
                                                            runCatching { fluxStreamFocus.requestFocus() }
                                                        }
                                                    }
                                                )
                                                .background(
                                                    if (isSelected) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 12.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (isPlayingThis) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(GrinchColors.AccentBright)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = src.label,
                                                    color = if (isSelected) GrinchColors.AccentBright else Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = subLabel,
                                                    color = GrinchColors.TextMuted,
                                                    fontSize = 10.sp,
                                                    maxLines = 1
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = if (isSelected) GrinchColors.AccentBright else GrinchColors.TextMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(GrinchColors.Border)
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "FLUX DE ${browsingSource.label.uppercase(Locale.US)}",
                                        color = GrinchColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = RoundedCornerShape(7.dp),
                                                unfocusedBorderColor = GrinchColors.Border,
                                                onClick = { refreshSourceStreams(browsingSource) }
                                            )
                                            .background(GrinchColors.SurfaceElevated, RoundedCornerShape(7.dp))
                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = GrinchColors.TextSecondary, modifier = Modifier.size(13.dp))
                                        Text("Actualiser", color = GrinchColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isBrowsingLoading && streamsForBrowsing.isEmpty()) {
                                        item {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(GrinchColors.SurfaceElevated)
                                                    .padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    color = GrinchColors.AccentBright,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = "Recherche de tous les flux ${browsingSource.label}…",
                                                    color = GrinchColors.TextSecondary,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }

                                    items(streamsForBrowsing.indices.toList(), key = { "${browsingSource.name}-$it-${streamsForBrowsing[it].url}" }) { idx ->
                                        val srv = streamsForBrowsing[idx]
                                        val isActiveStream = activeSource == browsingSource && activeStream?.url == srv.url
                                        val isFocusTarget = isActiveStream || (idx == 0 && streamsForBrowsing.none { activeSource == browsingSource && activeStream?.url == it.url })
                                        val meta = listOfNotNull(
                                            if (srv.isHls) "HLS · ExoPlayer" else "MP4 · ExoPlayer",
                                            srv.quality.takeIf { it.isNotBlank() },
                                            srv.language.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(if (isFocusTarget) Modifier.focusRequester(fluxStreamFocus) else Modifier)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.02f,
                                                    unfocusedBorderColor = if (isActiveStream) GrinchColors.AccentBright else GrinchColors.Border,
                                                    onClick = { playExtractedStream(browsingSource, streamsForBrowsing, idx) }
                                                )
                                                .background(
                                                    if (isActiveStream) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 13.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = if (isActiveStream) GrinchColors.AccentBright else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = srv.label,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(meta, color = GrinchColors.TextMuted, fontSize = 10.sp, maxLines = 1)
                                            }
                                            if (isActiveStream) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    if (!isBrowsingLoading && streamsForBrowsing.isEmpty()) {
                                        item {
                                            Text(
                                                text = "Aucun flux ExoPlayer disponible sur ${browsingSource.label} pour ce titre.",
                                                color = GrinchColors.TextMuted,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            orderedSources.chunked(3).forEach { rowSources ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowSources.forEach { src ->
                                        val isSelected = src == browsingSource
                                        val count = sourceStreamsMap[src]?.size ?: 0
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .then(if (isSelected) Modifier.focusRequester(fluxProviderFocus) else Modifier)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(9.dp),
                                                    unfocusedBorderColor = if (isSelected) GrinchColors.AccentBright else GrinchColors.Border,
                                                    onClick = { browsingSource = src }
                                                )
                                                .background(if (isSelected) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                                .padding(horizontal = 9.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = src.label.substringBefore(' '),
                                                color = if (isSelected) GrinchColors.AccentBright else Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = if (sourceLoadingMap[src] == true) "…" else "$count",
                                                color = GrinchColors.TextMuted,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isBrowsingLoading && streamsForBrowsing.isEmpty()) {
                                item {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(color = GrinchColors.AccentBright, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                        Text("Extraction ${browsingSource.label}…", color = GrinchColors.TextSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                            items(streamsForBrowsing.indices.toList(), key = { "m-${browsingSource.name}-$it-${streamsForBrowsing[it].url}" }) { idx ->
                                val srv = streamsForBrowsing[idx]
                                val isActiveStream = activeSource == browsingSource && activeStream?.url == srv.url
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            unfocusedBorderColor = if (isActiveStream) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = { playExtractedStream(browsingSource, streamsForBrowsing, idx) }
                                        )
                                        .background(if (isActiveStream) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(srv.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val meta = listOfNotNull(
                                            if (srv.isHls) "HLS" else "MP4",
                                            srv.quality.takeIf { it.isNotBlank() },
                                            srv.language.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        Text(meta, color = GrinchColors.TextMuted, fontSize = 10.sp)
                                    }
                                    if (isActiveStream) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (!isBrowsingLoading && streamsForBrowsing.isEmpty()) {
                                item {
                                    Text(
                                        text = "Aucun flux ExoPlayer disponible sur ${browsingSource.label}.",
                                        color = GrinchColors.TextMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Season & Episode Picker Overlay (Series & Animes)
        if (episodesMenuOpen && target.type == "tv") {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .pointerInput(Unit) { detectTapGestures { episodesMenuOpen = false } }
            ) {
                val isWide = maxWidth >= 600.dp
                val seasonsToDisplay = if (tvSeasons.isNotEmpty()) tvSeasons else listOf(
                    TmdbSeasonSummary(id = target.season, season_number = target.season, name = "Saison ${target.season}")
                )
                val epsForSeason = seasonEpisodesMap[browsingSeason].orEmpty()
                val isSeasonLoading = seasonLoadingMap[browsingSeason] == true
                val watchedList = watchedMap[target.id].orEmpty()
                val epProgSec = epProgSecMap[target.id].orEmpty()
                val epDurSec = epDurSecMap[target.id].orEmpty()
                val epProgMin = epProgMinMap[target.id].orEmpty()
                val epDurMin = epDurMinMap[target.id].orEmpty()

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(if (isWide) 0.90f else 0.95f)
                        .widthIn(max = 860.dp)
                        .fillMaxHeight(if (isWide) 0.84f else 0.90f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(16.dp))
                        .focusProperties { exit = { FocusRequester.Cancel } }
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GrinchColors.AccentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Saisons & Épisodes", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                Text(
                                    text = "${target.title} · Progression synchronisée sur tous les flux",
                                    color = GrinchColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .tvFocusable(shape = CircleShape, onClick = { episodesMenuOpen = false })
                                .padding(6.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(210.dp)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("SAISONS", color = GrinchColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(seasonsToDisplay, key = { it.season_number }) { s ->
                                        val isSelected = s.season_number == browsingSeason
                                        val isPlayingSeason = s.season_number == target.season
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(if (isSelected) Modifier.focusRequester(episodeSeasonFocus) else Modifier)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.02f,
                                                    unfocusedBorderColor = if (isSelected) GrinchColors.AccentBright else GrinchColors.Border,
                                                    onClick = {
                                                        browsingSeason = s.season_number
                                                        coroutineScope.launch {
                                                            delay(80L)
                                                            runCatching { episodeRowFocus.requestFocus() }
                                                        }
                                                    }
                                                )
                                                .background(
                                                    if (isSelected) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (isPlayingSeason) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(GrinchColors.AccentBright)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Saison ${s.season_number}",
                                                    color = if (isSelected) GrinchColors.AccentBright else Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1
                                                )
                                                if (s.episode_count > 0) {
                                                    Text(
                                                        text = "${s.episode_count} ép.",
                                                        color = GrinchColors.TextMuted,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = if (isSelected) GrinchColors.AccentBright else GrinchColors.TextMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(GrinchColors.Border)
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "ÉPISODES · SAISON $browsingSeason",
                                    color = GrinchColors.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isSeasonLoading && epsForSeason.isEmpty()) {
                                        item {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(color = GrinchColors.AccentBright, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                                Text("Chargement des épisodes…", color = GrinchColors.TextSecondary, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                    items(epsForSeason, key = { "p-${browsingSeason}x${it.episode_number}" }) { ep ->
                                        val epKey = "${browsingSeason}x${ep.episode_number}"
                                        val isCurrent = browsingSeason == target.season && ep.episode_number == target.episode
                                        val isWatched = watchedList.contains(epKey)
                                        val secProg = epProgSec[epKey] ?: ((epProgMin[epKey] ?: 0) * 60)
                                        val secDur = epDurSec[epKey]?.takeIf { it > 0 } ?: ((epDurMin[epKey] ?: ep.runtime ?: 0) * 60)
                                        val isDoneByPos = secDur > 0 && secProg >= (secDur * 0.96f).toInt()
                                        val frac = when {
                                            isWatched -> 1f
                                            secDur > 0 && secProg > 0 -> (secProg.toFloat() / secDur.toFloat()).coerceIn(0.03f, 1f)
                                            else -> 0f
                                        }
                                        val isFocusTarget = isCurrent || (ep == epsForSeason.firstOrNull() && !(browsingSeason == target.season))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(if (isFocusTarget) Modifier.focusRequester(episodeRowFocus) else Modifier)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.015f,
                                                    unfocusedBorderColor = if (isCurrent) GrinchColors.AccentBright else if (isWatched) GrinchColors.Accent.copy(alpha = 0.4f) else GrinchColors.Border,
                                                    onClick = {
                                                        if (isCurrent) {
                                                            episodesMenuOpen = false
                                                        } else {
                                                            launchTargetEpisode(
                                                                target.copy(
                                                                    season = browsingSeason,
                                                                    episode = ep.episode_number,
                                                                    progressSeconds = if (isWatched && isDoneByPos) 0 else secProg.takeIf { it > 0 },
                                                                    durationSeconds = secDur.takeIf { it > 0 },
                                                                    progressMinutes = if (isWatched && isDoneByPos) 0 else (secProg / 60).takeIf { it > 0 },
                                                                    durationMinutes = (secDur / 60).takeIf { it > 0 }
                                                                )
                                                            )
                                                        }
                                                    }
                                                )
                                                .background(
                                                    if (isCurrent) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(42.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(if (isCurrent) GrinchColors.Accent else GrinchColors.Surface)
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "E${ep.episode_number}",
                                                    color = if (isCurrent) GrinchColors.OnAccent else Color.White,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = ep.name.ifBlank { "Épisode ${ep.episode_number}" },
                                                    color = if (isCurrent || isWatched) GrinchColors.AccentBright else Color.White,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (frac > 0f) {
                                                    LiveEpgProgressBar(progress = frac, height = 3.dp)
                                                }
                                                val meta = when {
                                                    isCurrent -> "En lecture"
                                                    isWatched && secDur > 0 -> "Vu · ${secDur / 60} min"
                                                    isWatched -> "Vu"
                                                    secProg > 0 && secDur > 0 -> "Reprise à ${formatTimestampSeconds(secProg)} / ${formatTimestampSeconds(secDur)}"
                                                    secProg > 0 -> "Arrêté à ${formatTimestampSeconds(secProg)}"
                                                    ep.runtime != null && ep.runtime > 0 -> "${ep.runtime} min"
                                                    else -> ""
                                                }
                                                if (meta.isNotEmpty()) {
                                                    Text(
                                                        text = meta,
                                                        color = if (isCurrent || isWatched || secProg > 0) GrinchColors.AccentBright else GrinchColors.TextMuted,
                                                        fontSize = 10.sp,
                                                        fontWeight = if (isCurrent || secProg > 0) FontWeight.SemiBold else FontWeight.Normal
                                                    )
                                                }
                                            }
                                            if (isWatched) {
                                                Icon(Icons.Rounded.Check, contentDescription = "Vu", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                            } else if (isCurrent) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "En lecture", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(seasonsToDisplay, key = { "ms-${it.season_number}" }) { s ->
                                val isSelected = s.season_number == browsingSeason
                                Box(
                                    modifier = Modifier
                                        .then(if (isSelected) Modifier.focusRequester(episodeSeasonFocus) else Modifier)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(8.dp),
                                            unfocusedBorderColor = if (isSelected) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = { browsingSeason = s.season_number }
                                        )
                                        .background(if (isSelected) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = "S${s.season_number}",
                                        color = if (isSelected) GrinchColors.AccentBright else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isSeasonLoading && epsForSeason.isEmpty()) {
                                item {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(color = GrinchColors.AccentBright, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                        Text("Chargement…", color = GrinchColors.TextSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                            items(epsForSeason, key = { "pm-${browsingSeason}x${it.episode_number}" }) { ep ->
                                val epKey = "${browsingSeason}x${ep.episode_number}"
                                val isCurrent = browsingSeason == target.season && ep.episode_number == target.episode
                                val isWatched = watchedList.contains(epKey)
                                val secProg = epProgSec[epKey] ?: ((epProgMin[epKey] ?: 0) * 60)
                                val secDur = epDurSec[epKey]?.takeIf { it > 0 } ?: ((epDurMin[epKey] ?: ep.runtime ?: 0) * 60)
                                val isDoneByPos = secDur > 0 && secProg >= (secDur * 0.96f).toInt()
                                val frac = when {
                                    isWatched -> 1f
                                    secDur > 0 && secProg > 0 -> (secProg.toFloat() / secDur.toFloat()).coerceIn(0.03f, 1f)
                                    else -> 0f
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            unfocusedBorderColor = if (isCurrent) GrinchColors.AccentBright else GrinchColors.Border,
                                            onClick = {
                                                if (isCurrent) {
                                                    episodesMenuOpen = false
                                                } else {
                                                    launchTargetEpisode(
                                                        target.copy(
                                                            season = browsingSeason,
                                                            episode = ep.episode_number,
                                                            progressSeconds = if (isWatched && isDoneByPos) 0 else secProg.takeIf { it > 0 },
                                                            durationSeconds = secDur.takeIf { it > 0 },
                                                            progressMinutes = if (isWatched && isDoneByPos) 0 else (secProg / 60).takeIf { it > 0 },
                                                            durationMinutes = (secDur / 60).takeIf { it > 0 }
                                                        )
                                                    )
                                                }
                                            }
                                        )
                                        .background(if (isCurrent) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = "E${ep.episode_number} · ${ep.name.ifBlank { "Épisode ${ep.episode_number}" }}",
                                            color = if (isCurrent || isWatched) GrinchColors.AccentBright else Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (frac > 0f) {
                                            LiveEpgProgressBar(progress = frac, height = 3.dp)
                                        }
                                        if (!isWatched && secProg > 0) {
                                            Text(
                                                text = if (secDur > 0) "Reprise ${formatTimestampSeconds(secProg)} / ${formatTimestampSeconds(secDur)}" else "Arrêté à ${formatTimestampSeconds(secProg)}",
                                                color = GrinchColors.AccentBright,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    if (isWatched) {
                                        Icon(Icons.Rounded.Check, contentDescription = "Vu", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // End-of-Episode Next Episode Prompt (Series & Animes)
        if (nextPromptOpen && nextEpisodeTarget != null) {
            val nxt = nextEpisodeTarget!!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(min = 300.dp, max = 460.dp)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.AccentBright.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .focusProperties { exit = { FocusRequester.Cancel } }
                        .focusGroup()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = GrinchColors.AccentBright,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "Épisode terminé · Suite disponible",
                        color = GrinchColors.AccentBright,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "S${nxt.season} E${nxt.episode}${nextEpisodeTitle?.let { " · $it" } ?: ""}",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Lancement automatique dans ${nextCountdown}s",
                        color = GrinchColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .focusRequester(nextPlayBtnFocus)
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = { launchTargetEpisode(nxt) }
                                )
                                .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(18.dp))
                            Text("Lancer", color = GrinchColors.OnAccent, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    onClick = {
                                        nextPromptOpen = false
                                        liveResumeMs = 0L
                                        positionMs = 0L
                                        exoPlayer.seekTo(0L)
                                        exoPlayer.play()
                                        bumpOverlay()
                                    }
                                )
                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Text("Revoir", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    onClick = {
                                        nextPromptOpen = false
                                        bumpOverlay()
                                    }
                                )
                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Fermer", color = GrinchColors.TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CinemaHudButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = RoundedCornerShape(9.dp),
                unfocusedBorderColor = GrinchColors.BorderLight,
                onClick = onClick
            )
            .background(Color(0xB80E130E), RoundedCornerShape(9.dp))
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(17.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
