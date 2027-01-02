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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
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
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import fr.grinchtv.app.R
import fr.grinchtv.app.data.GrinchDohDns
import fr.grinchtv.app.data.IptvChannel
import fr.grinchtv.app.data.StreamFailureKind
import fr.grinchtv.app.data.StreamHealthStatus
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.ChannelLogoBox
import fr.grinchtv.app.ui.components.GrinchSpinner
import fr.grinchtv.app.ui.components.LiveEpgProgressBar
import fr.grinchtv.app.ui.components.NativeInputField
import fr.grinchtv.app.ui.components.formatEpgTime
import fr.grinchtv.app.ui.components.formatRemaining
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.isTvDevice
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private data class VideoQualityOption(
    val key: String,
    val label: String,
    val subLabel: String,
    val height: Int,
    val bitrate: Int,
    val group: androidx.media3.common.TrackGroup,
    val trackIndex: Int
)

@OptIn(UnstableApi::class)
@Composable
fun LiveTvPlayerScreen(
    viewModel: MainViewModel,
    overlayToggleSignal: Int,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember { isTvDevice(context) }
    val channels by viewModel.channels.collectAsState()
    val activeChannel by viewModel.activeChannel.collectAsState()
    val favorites by viewModel.tvFavorites.collectAsState()
    val epgGuide by viewModel.epgGuide.collectAsState()
    val healthRev by viewModel.healthRevision.collectAsState()
    val delayRev by viewModel.delayRevision.collectAsState()

    val channel = activeChannel ?: channels.firstOrNull()
    if (channel == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text("Aucune chaîne disponible", color = GrinchColors.TextSecondary)
        }
        return
    }

    // Snapshot stream list per channel session so health demotions NEVER reorder and skip the next stream during failover!
    val sortedStreams = remember(channel.id) { viewModel.getSortedStreams(channel) }
    var streamIndex by remember(channel.id) { mutableIntStateOf(0) }
    var usePlatformHttp by remember(channel.id, streamIndex) { mutableStateOf(false) }
    var useProxyFallback by remember(channel.id, streamIndex) { mutableStateOf(false) }
    var isBuffering by remember(channel.id, streamIndex) { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var streamError by remember(channel.id, streamIndex) { mutableStateOf<String?>(null) }
    var failoverMessage by remember(channel.id) { mutableStateOf<String?>(null) }
    var retryToken by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback) { mutableIntStateOf(0) }

    var overlayVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var channelsDrawerOpen by remember { mutableStateOf(false) }
    var fluxDrawerOpen by remember { mutableStateOf(false) }
    var qualityDrawerOpen by remember { mutableStateOf(false) }
    var drawerQuery by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val hudPlayFocus = remember { FocusRequester() }
    val fluxActiveFocus = remember { FocusRequester() }
    val fluxDrawerCloseFocus = remember { FocusRequester() }
    val qualityActiveFocus = remember { FocusRequester() }
    val qualityDrawerCloseFocus = remember { FocusRequester() }
    val channelsDrawerCloseFocus = remember { FocusRequester() }

    val activeStream = sortedStreams.getOrNull(streamIndex) ?: channel.allStreams.first()
    var liveMeasuredDelayMs by remember(activeStream.url) { mutableStateOf<Long?>(null) }
    var allQualityTracks by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var qualityOptions by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var selectedQualityKey by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableStateOf("auto") }
    var triedQualityKeys by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableStateOf<Set<String>>(emptySet()) }
    var hasRenderedFirstFrame by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableStateOf(false) }
    var qualityAttemptToken by remember(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) { mutableIntStateOf(0) }

    val activeDelayMs = remember(activeStream.url, liveMeasuredDelayMs, delayRev) {
        liveMeasuredDelayMs ?: viewModel.getStreamDelayMs(activeStream.url)
    }
    val effectiveNowMs = nowMs - activeDelayMs

    val channelIdx = remember(channel.id, channels) { channels.indexOfFirst { it.id == channel.id }.coerceAtLeast(0) }
    val isFav = favorites.contains(channel.id)
    val nowNext = remember(channel.id, epgGuide, effectiveNowMs) { viewModel.getNowNext(channel, effectiveNowMs) }
    val logoUrl = remember(channel.id, epgGuide) { viewModel.getChannelLogo(channel) }
    val fallbackLogoUrl = remember(channel.id, epgGuide) { viewModel.getChannelFallbackLogo(channel) }

    fun advanceToNextStream(reason: String, kind: StreamFailureKind) {
        // Step 1: try OkHttp+DoH (IPv4-first) first; on failure, retry direct with Android platform HTTP stack
        if (!usePlatformHttp &&
            !useProxyFallback &&
            !activeStream.url.startsWith("http://127.0.0.1") &&
            (kind == StreamFailureKind.HTTP_HARD || kind == StreamFailureKind.HTTP_BLOCKED || kind == StreamFailureKind.TIMEOUT)
        ) {
            failoverMessage = "Essai moteur HTTP Android…"
            usePlatformHttp = true
            return
        }
        // Step 2: try local proxy relay (rewrites HLS manifest cleanly & forces APPLICATION_M3U8)
        val canTryProxy = !useProxyFallback &&
            !activeStream.url.startsWith("http://127.0.0.1") &&
            viewModel.localServerBaseUrl.isNotBlank() &&
            (kind == StreamFailureKind.HTTP_HARD || kind == StreamFailureKind.HTTP_BLOCKED || kind == StreamFailureKind.TIMEOUT)
        if (canTryProxy) {
            failoverMessage = if (kind == StreamFailureKind.TIMEOUT) {
                "Flux lent · essai via relais…"
            } else {
                "Essai via relais…"
            }
            usePlatformHttp = false
            useProxyFallback = true
            return
        }
        // Only record a stream failure AFTER all 3 engines (OkHttp, DefaultHttp, proxy) failed
        viewModel.recordStreamFailure(activeStream.url, kind)
        if (streamIndex + 1 < sortedStreams.size) {
            val nextIdx = streamIndex + 1
            failoverMessage = "Passage au flux ${nextIdx + 1}/${sortedStreams.size}…"
            streamError = null
            isBuffering = true
            usePlatformHttp = false
            useProxyFallback = false
            streamIndex = nextIdx
        } else {
            failoverMessage = null
            isBuffering = false
            streamError = "Tous les flux de cette chaîne sont indisponibles pour le moment."
        }
    }

    // Back key closes open drawer before closing the Live TV player
    BackHandler(enabled = channelsDrawerOpen || fluxDrawerOpen || qualityDrawerOpen) {
        channelsDrawerOpen = false
        fluxDrawerOpen = false
        qualityDrawerOpen = false
        interactionTick++
    }

    // Clear brief failover banner once playback stabilizes
    LaunchedEffect(isBuffering, isPlaying, streamError) {
        if (!isBuffering && isPlaying && streamError == null && failoverMessage != null) {
            delay(1800L)
            failoverMessage = null
        }
    }

    // Real-time 1s clock tick for smooth live EPG progress bar synced with per-stream delay
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Respond to TV remote OK / Menu toggle signal from MainActivity
    LaunchedEffect(overlayToggleSignal) {
        if (overlayToggleSignal > 0 && !channelsDrawerOpen && !fluxDrawerOpen && !qualityDrawerOpen) {
            overlayVisible = !overlayVisible
            viewModel.isTvOverlayVisible = overlayVisible
            if (overlayVisible) interactionTick++
        }
    }

    // Keep MainActivity informed synchronously so OK/Enter always clicks buttons when overlay/drawer is open
    LaunchedEffect(overlayVisible, channelsDrawerOpen, fluxDrawerOpen, qualityDrawerOpen) {
        viewModel.isTvOverlayVisible = overlayVisible || channelsDrawerOpen || fluxDrawerOpen || qualityDrawerOpen
    }

    // Auto-focus an interactive control whenever the HUD overlay or any drawer opens (critical for TV remote!)
    LaunchedEffect(overlayVisible, channelsDrawerOpen, fluxDrawerOpen, qualityDrawerOpen) {
        delay(90L)
        when {
            fluxDrawerOpen -> {
                if (runCatching { fluxActiveFocus.requestFocus() }.isFailure) {
                    runCatching { fluxDrawerCloseFocus.requestFocus() }
                }
            }
            qualityDrawerOpen -> {
                if (runCatching { qualityActiveFocus.requestFocus() }.isFailure) {
                    runCatching { qualityDrawerCloseFocus.requestFocus() }
                }
            }
            channelsDrawerOpen -> runCatching { channelsDrawerCloseFocus.requestFocus() }
            overlayVisible -> runCatching { hudPlayFocus.requestFocus() }
        }
    }

    // Auto-hide after 5s on ALL devices (plenty of time to navigate & click HUD buttons on TV)
    LaunchedEffect(overlayVisible, interactionTick, channelsDrawerOpen, fluxDrawerOpen, qualityDrawerOpen) {
        if (overlayVisible && !channelsDrawerOpen && !fluxDrawerOpen && !qualityDrawerOpen) {
            delay(5000L)
            overlayVisible = false
            viewModel.isTvOverlayVisible = false
        }
    }

    val okHttpClient = remember {
        OkHttpClient.Builder()
            .dns(GrinchDohDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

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

    fun bumpOverlay() {
        viewModel.isTvOverlayVisible = true
        overlayVisible = true
        interactionTick++
    }

    fun loadCurrentSource(url: String, originalUrl: String) {
        isBuffering = true
        streamError = null
        try {
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            val uri = Uri.parse(url)
            val reqProps = mapOf(
                "Accept" to "*/*",
                "User-Agent" to ua
            )
            // Primary: OkHttpDataSource + GrinchDohDns (IPv4-first & modern TLS); fallback: Android DefaultHttpDataSource
            val dsFactory: HttpDataSource.Factory = if (usePlatformHttp) {
                DefaultHttpDataSource.Factory()
                    .setUserAgent(ua)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(12_000)
                    .setReadTimeoutMs(20_000)
                    .setDefaultRequestProperties(reqProps)
            } else {
                OkHttpDataSource.Factory(okHttpClient)
                    .setUserAgent(ua)
                    .setDefaultRequestProperties(reqProps)
            }
            // Detect HLS from the ORIGINAL stream URL too, because local proxy URLs have path /api/iptv/stream
            val origLower = originalUrl.lowercase(java.util.Locale.US)
            val pathLower = (uri.path ?: url).lowercase(java.util.Locale.US)
            val isLikelyHls = origLower.contains(".m3u8") ||
                origLower.contains("m3u") ||
                pathLower.contains(".m3u8") ||
                !origLower.contains(Regex("\\.(mp4|webm|mkv|avi|mov)(\\?|$)"))
            val itemBuilder = MediaItem.Builder().setUri(uri)
            if (isLikelyHls) {
                itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            val item = itemBuilder.build()
            val mediaSource = if (isLikelyHls) {
                HlsMediaSource.Factory(dsFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(item)
            } else {
                // Auto-detect MPEG-TS, MP4, MKV & redirects
                DefaultMediaSourceFactory(dsFactory).createMediaSource(item)
            }
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (t: Throwable) {
            isBuffering = false
            val errMsg = t.message?.take(60)?.ifBlank { t.javaClass.simpleName } ?: t.javaClass.simpleName
            advanceToNextStream("Flux ${streamIndex + 1} ($errMsg)", StreamFailureKind.FATAL)
        }
    }

    fun videoFormatBaseKey(fmt: Format?): String? {
        if (fmt == null || fmt.height <= 0) return null
        val br = fmt.bitrate.coerceAtLeast(0)
        return "${fmt.width}x${fmt.height}@$br"
    }

    // Step down across available adaptive HLS variants (e.g. 1080p -> 720p -> 540p -> 360p)
    // before failing over to another HTTP engine or stream URL.
    fun tryNextLowerQuality(failedTrackKey: String? = null): Boolean {
        if (allQualityTracks.size <= 1) return false
        val updatedTried = triedQualityKeys.toMutableSet()

        val currentKey = failedTrackKey
            ?: (if (selectedQualityKey != "auto") selectedQualityKey else null)
            ?: exoPlayer.videoFormat?.let { vf ->
                val fk = videoFormatBaseKey(vf)
                allQualityTracks.firstOrNull {
                    it.key == fk || it.key.startsWith("${fk}_") ||
                        (it.height == vf.height && (vf.bitrate <= 0 || it.bitrate == vf.bitrate.coerceAtLeast(0)))
                }?.key
            }

        if (currentKey != null) {
            updatedTried.add(currentKey)
            val curIdx = allQualityTracks.indexOfFirst { it.key == currentKey }
            // Only step DOWN (skip variants strictly higher than the failed one)
            if (curIdx > 0) {
                for (i in 0 until curIdx) {
                    updatedTried.add(allQualityTracks[i].key)
                }
            }
        } else {
            // Auto never picked a decodable format: mark the top variant tried to begin stepping down
            updatedTried.add(allQualityTracks.first().key)
        }

        val next = allQualityTracks.firstOrNull { it.key !in updatedTried } ?: return false

        triedQualityKeys = updatedTried
        selectedQualityKey = next.key
        isBuffering = true
        streamError = null
        failoverMessage = "Test qualité ${next.label}…"
        qualityAttemptToken++

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(next.group, next.trackIndex))
            .build()

        if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playerError != null) {
            exoPlayer.prepare()
        } else if (!exoPlayer.currentTimeline.isEmpty) {
            // Flush stuck non-IDR buffer so ExoPlayer immediately fetches segments of the lower variant
            exoPlayer.seekToDefaultPosition()
        }
        exoPlayer.playWhenReady = true
        return true
    }

    // Per-quality watchdog: catches silent broken variants (e.g. HTTP 200 segments with no SPS/PPS/IDR)
    // that never trigger onPlayerError and would otherwise stay stuck in STATE_BUFFERING forever.
    LaunchedEffect(
        channel.id,
        streamIndex,
        usePlatformHttp,
        useProxyFallback,
        retryToken,
        qualityAttemptToken,
        allQualityTracks.size
    ) {
        if (allQualityTracks.size <= 1 || streamError != null) return@LaunchedEffect
        val isInitialAuto = triedQualityKeys.isEmpty() && selectedQualityKey == "auto"
        delay(if (isInitialAuto) 7_000L else 6_000L)
        if (streamError != null || !exoPlayer.playWhenReady) return@LaunchedEffect
        val stalled = if (!hasRenderedFirstFrame) {
            true
        } else {
            exoPlayer.playbackState != Player.STATE_READY || !exoPlayer.isPlaying
        }
        if (stalled) {
            if (!tryNextLowerQuality()) {
                advanceToNextStream("Flux ${streamIndex + 1} indisponible", StreamFailureKind.TIMEOUT)
            }
        }
    }

    // Watchdog timeout increased to 24s direct / 30s via proxy so slower live streams aren't killed prematurely on Mi Box
    LaunchedEffect(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) {
        delay(if (useProxyFallback) 30_000L else 24_000L)
        // While an adaptive stream is actively stepping down through untried qualities, let the per-quality watchdog finish first
        if (allQualityTracks.size > 1 && !hasRenderedFirstFrame) return@LaunchedEffect
        if (streamError == null && (exoPlayer.playbackState != Player.STATE_READY || !exoPlayer.isPlaying)) {
            if (exoPlayer.playWhenReady) {
                advanceToNextStream("Flux ${streamIndex + 1} trop lent", StreamFailureKind.TIMEOUT)
            }
        }
    }

    // Measure real per-stream live delay from ExoPlayer (PDT / live offset) every 2s
    LaunchedEffect(activeStream.url, channel.id, streamIndex, usePlatformHttp, useProxyFallback) {
        val tmpWindow = Timeline.Window()
        while (true) {
            delay(2_000L)
            runCatching {
                if (exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying) {
                    var measured: Long? = null
                    val liveOffset = exoPlayer.currentLiveOffset
                    if (liveOffset != C.TIME_UNSET && liveOffset in 0L..180_000L) {
                        measured = liveOffset
                    } else {
                        val tl = exoPlayer.currentTimeline
                        if (!tl.isEmpty && exoPlayer.currentMediaItemIndex in 0 until tl.windowCount) {
                            tl.getWindow(exoPlayer.currentMediaItemIndex, tmpWindow)
                            if (tmpWindow.isLive && tmpWindow.windowStartTimeMs != C.TIME_UNSET && tmpWindow.windowStartTimeMs > 1_000_000_000_000L) {
                                val streamWallMs = tmpWindow.windowStartTimeMs + exoPlayer.currentPosition
                                val diff = System.currentTimeMillis() - streamWallMs
                                if (diff in 0L..180_000L) {
                                    measured = diff
                                }
                            }
                        }
                    }
                    if (measured != null) {
                        liveMeasuredDelayMs = viewModel.recordAutoStreamDelayMs(activeStream.url, measured)
                    }
                }
            }
        }
    }

    // Attach ExoPlayer state, HLS track quality extraction, & automatic failover listener
    DisposableEffect(channel.id, streamIndex, usePlatformHttp, useProxyFallback, retryToken) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                isBuffering = false
                streamError = null
                failoverMessage = null
                viewModel.recordStreamHealthy(activeStream.url)
            }

            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> isBuffering = true
                    Player.STATE_READY -> {
                        if (hasRenderedFirstFrame || allQualityTracks.size <= 1) {
                            isBuffering = false
                            streamError = null
                            failoverMessage = null
                            viewModel.recordStreamHealthy(activeStream.url)
                        }
                    }
                    Player.STATE_ENDED -> {
                        isBuffering = false
                        if (!tryNextLowerQuality()) {
                            advanceToNextStream("Flux ${streamIndex + 1} interrompu", StreamFailureKind.HTTP_HARD)
                        }
                    }
                    else -> {}
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val parsed = mutableListOf<VideoQualityOption>()
                val seenKeys = mutableSetOf<String>()
                for (gIdx in 0 until tracks.groups.size) {
                    val tg = tracks.groups[gIdx]
                    if (tg.type != C.TRACK_TYPE_VIDEO) continue
                    for (tIdx in 0 until tg.length) {
                        if (!tg.isTrackSupported(tIdx)) continue
                        val fmt = tg.getTrackFormat(tIdx)
                        val h = fmt.height
                        if (h <= 0) continue
                        val br = fmt.bitrate.coerceAtLeast(0)
                        val baseKey = "${fmt.width}x${h}@$br"
                        val key = if (seenKeys.add(baseKey)) baseKey else "${baseKey}_${gIdx}_$tIdx"
                        val label = "${h}p"
                        val mbps = if (br > 0) String.format(java.util.Locale.US, "%.1f Mbps", br / 1_000_000.0) else "Adaptatif"
                        parsed.add(
                            VideoQualityOption(
                                key = key,
                                label = label,
                                subLabel = if (fmt.width > 0) "${fmt.width}×$h · $mbps" else mbps,
                                height = h,
                                bitrate = br,
                                group = tg.mediaTrackGroup,
                                trackIndex = tIdx
                            )
                        )
                    }
                }
                val sortedAll = parsed.sortedWith(
                    compareByDescending<VideoQualityOption> { it.height }.thenByDescending { it.bitrate }
                )
                // Preserve the full adaptive variant list even after applying a TrackSelectionOverride
                if (sortedAll.size >= allQualityTracks.size) {
                    allQualityTracks = sortedAll
                    qualityOptions = sortedAll.distinctBy { it.label }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                if (tryNextLowerQuality()) return
                val cause = error.cause
                val kind = when {
                    cause is HttpDataSource.InvalidResponseCodeException -> when {
                        cause.responseCode == 404 || cause.responseCode == 410 -> StreamFailureKind.HTTP_HARD
                        cause.responseCode == 429 -> StreamFailureKind.TIMEOUT
                        cause.responseCode == 401 || cause.responseCode == 403 || cause.responseCode >= 500 -> StreamFailureKind.HTTP_BLOCKED
                        else -> StreamFailureKind.HTTP_BLOCKED
                    }
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                        cause is java.net.SocketTimeoutException -> StreamFailureKind.TIMEOUT
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                        cause is HttpDataSource.HttpDataSourceException -> StreamFailureKind.HTTP_BLOCKED
                    else -> StreamFailureKind.FATAL
                }
                advanceToNextStream("Flux ${streamIndex + 1} indisponible", kind)
            }
        }
        exoPlayer.addListener(listener)
        val targetUrl = if (useProxyFallback) viewModel.buildProxiedIptvUrl(activeStream.url) else activeStream.url
        loadCurrentSource(targetUrl, activeStream.url)

        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.isTvOverlayVisible = true
            exoPlayer.release()
        }
    }

    // Show overlay briefly when changing channel
    LaunchedEffect(channel.id) {
        overlayVisible = true
        interactionTick++
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Native Media3 ExoPlayer surface (non-focusable so D-pad NEVER gets trapped on it!)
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

        // Touch/mouse-only tap toggle layer (pointerInput does NOT steal D-pad focus on Android TV!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(channelsDrawerOpen, fluxDrawerOpen, qualityDrawerOpen) {
                    detectTapGestures {
                        if (!channelsDrawerOpen && !fluxDrawerOpen && !qualityDrawerOpen) {
                            overlayVisible = !overlayVisible
                            viewModel.isTvOverlayVisible = overlayVisible
                            if (overlayVisible) interactionTick++
                        }
                    }
                }
        )

        // Buffering spinner + live failover banner (non-blocking)
        if (isBuffering || failoverMessage != null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isBuffering) {
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.58f), CircleShape)
                            .padding(14.dp)
                    ) {
                        GrinchSpinner(
                            color = GrinchColors.AccentBright,
                            strokeWidth = 3.dp,
                            size = 34.dp
                        )
                    }
                }
                failoverMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = GrinchColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Color(0xD90E130E), RoundedCornerShape(9.dp))
                            .border(1.dp, GrinchColors.Warning.copy(alpha = 0.65f), RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Error pill (non-blocking)
        if (streamError != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(GrinchColors.Surface.copy(alpha = 0.92f))
                    .border(1.dp, GrinchColors.Danger.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(streamError!!, color = GrinchColors.TextPrimary, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = {
                            viewModel.clearChannelHealth(channel.allStreams.map { it.url })
                            streamIndex = 0
                            usePlatformHttp = false
                            useProxyFallback = false
                            failoverMessage = null
                            streamError = null
                            retryToken++
                        })
                        .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(15.dp))
                    Text("Réessayer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Auto-hiding broadcast HUD overlay
        AnimatedVisibility(
            visible = overlayVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusGroup()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.88f)
                            )
                        )
                    )
            ) {
                // Top action bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HudButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = "Fermer",
                            onClick = onClose
                        )
                        HudButton(
                            icon = Icons.AutoMirrored.Rounded.List,
                            label = "Chaînes",
                            onClick = {
                                channelsDrawerOpen = true
                                fluxDrawerOpen = false
                                bumpOverlay()
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton(
                            icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            tint = if (isFav) GrinchColors.Danger else Color.White,
                            onClick = {
                                viewModel.toggleTvFavorite(channel.id)
                                bumpOverlay()
                            }
                        )
                        HudButton(
                            icon = Icons.Rounded.Refresh,
                            onClick = {
                                viewModel.clearChannelHealth(channel.allStreams.map { it.url })
                                useProxyFallback = !useProxyFallback
                                retryToken++
                                bumpOverlay()
                            }
                        )
                    }
                }

                // Bottom EPG broadcast card
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xD90E130E))
                        .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ChannelLogoBox(
                            name = channel.name,
                            logoUrl = logoUrl,
                            fallbackLogoUrl = fallbackLogoUrl,
                            size = 56.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    channel.channelNumber?.let {
                                        Text("#$it", color = GrinchColors.AccentBright, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    }
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(GrinchColors.Danger))
                                    val delaySec = (activeDelayMs / 1000L).coerceAtLeast(0L)
                                    Text(
                                        text = if (delaySec > 0L) "EN DIRECT · -${delaySec}s" else "EN DIRECT",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            val currentProg = nowNext.current
                            Text(
                                text = currentProg?.title ?: "Programme en direct",
                                color = GrinchColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (currentProg != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${formatEpgTime(currentProg.start)} - ${formatEpgTime(currentProg.stop)}",
                                        color = GrinchColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = formatRemaining(currentProg.stop, effectiveNowMs),
                                        color = GrinchColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                LiveEpgProgressBar(progress = nowNext.progress, height = 6.dp)
                            }

                            nowNext.next?.let { next ->
                                Text(
                                    text = "À SUIVRE  ${formatEpgTime(next.start)}  ${next.title}",
                                    color = GrinchColors.AccentBright,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom control row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            HudButton(
                                icon = Icons.Rounded.ChevronLeft,
                                onClick = {
                                    viewModel.zapChannel(-1)
                                    bumpOverlay()
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .focusRequester(hudPlayFocus)
                                    .tvFocusable(shape = RoundedCornerShape(9.dp), onClick = {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        bumpOverlay()
                                    })
                                    .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Lecture/Pause",
                                    tint = GrinchColors.OnAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            HudButton(
                                icon = Icons.Rounded.ChevronRight,
                                onClick = {
                                    viewModel.zapChannel(1)
                                    bumpOverlay()
                                }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${channelIdx + 1} / ${channels.size}",
                                color = GrinchColors.TextSecondary,
                                fontSize = 12.sp
                            )
                            if (qualityOptions.isNotEmpty()) {
                                val curLabel = if (selectedQualityKey == "auto") "Auto" else {
                                    allQualityTracks.firstOrNull { it.key == selectedQualityKey }?.label
                                        ?: qualityOptions.firstOrNull { it.key == selectedQualityKey }?.label
                                        ?: "Auto"
                                }
                                HudButton(
                                    icon = Icons.Rounded.Tune,
                                    label = "Qualité · $curLabel",
                                    onClick = {
                                        qualityDrawerOpen = true
                                        fluxDrawerOpen = false
                                        channelsDrawerOpen = false
                                        bumpOverlay()
                                    }
                                )
                            }
                            HudButton(
                                icon = Icons.Rounded.Layers,
                                label = "Flux ${streamIndex + 1}/${sortedStreams.size}",
                                onClick = {
                                    fluxDrawerOpen = true
                                    qualityDrawerOpen = false
                                    channelsDrawerOpen = false
                                    bumpOverlay()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Right-side Flux Selector Drawer
        if (fluxDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) { detectTapGestures { fluxDrawerOpen = false } }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(310.dp)
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight)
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
                        Text("Flux (${sortedStreams.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Box(
                            modifier = Modifier
                                .focusRequester(fluxDrawerCloseFocus)
                                .tvFocusable(shape = CircleShape, onClick = { fluxDrawerOpen = false })
                                .padding(4.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(sortedStreams.size) { idx ->
                            val s = sortedStreams[idx]
                            val health = viewModel.getStreamHealth(s.url)
                            val active = idx == streamIndex
                            val dotColor = when (health) {
                                StreamHealthStatus.OK -> GrinchColors.AccentBright
                                StreamHealthStatus.DEMOTED -> GrinchColors.Danger
                                StreamHealthStatus.UNKNOWN -> GrinchColors.Warning
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (active) Modifier.focusRequester(fluxActiveFocus) else Modifier)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(9.dp),
                                        focusedScale = 1.02f,
                                        unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                        onClick = {
                                            failoverMessage = null
                                            streamError = null
                                            isBuffering = true
                                            usePlatformHttp = false
                                            useProxyFallback = false
                                            streamIndex = idx
                                            retryToken++
                                            fluxDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(s.rawName, color = GrinchColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (active) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Actif", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-side HLS Quality Selector Drawer (for adaptive iptv-org & multi-bitrate streams)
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
                        Box(
                            modifier = Modifier
                                .focusRequester(qualityDrawerCloseFocus)
                                .tvFocusable(shape = CircleShape, onClick = { qualityDrawerOpen = false })
                                .padding(4.dp)
                        ) {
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
                                            triedQualityKeys = emptySet()
                                            selectedQualityKey = "auto"
                                            failoverMessage = null
                                            streamError = null
                                            isBuffering = !hasRenderedFirstFrame || exoPlayer.playbackState != Player.STATE_READY
                                            qualityAttemptToken++
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .build()
                                            if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playerError != null) {
                                                exoPlayer.prepare()
                                            }
                                            exoPlayer.playWhenReady = true
                                            qualityDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto (Recommandé)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("Adapte la qualité selon le débit", color = GrinchColors.TextMuted, fontSize = 10.sp)
                                }
                                if (active) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Actif", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        items(qualityOptions, key = { it.key }) { opt ->
                            val selectedLabel = allQualityTracks.firstOrNull { it.key == selectedQualityKey }?.label
                            val active = selectedQualityKey == opt.key || (selectedQualityKey != "auto" && selectedLabel == opt.label)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (active) Modifier.focusRequester(qualityActiveFocus) else Modifier)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(9.dp),
                                        focusedScale = 1.02f,
                                        unfocusedBorderColor = if (active) GrinchColors.AccentBright else GrinchColors.Border,
                                        onClick = {
                                            triedQualityKeys = emptySet()
                                            selectedQualityKey = opt.key
                                            failoverMessage = null
                                            streamError = null
                                            isBuffering = !hasRenderedFirstFrame || exoPlayer.playbackState != Player.STATE_READY
                                            qualityAttemptToken++
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                .build()
                                            if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playerError != null) {
                                                exoPlayer.prepare()
                                            }
                                            exoPlayer.playWhenReady = true
                                            qualityDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (active) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(opt.subLabel, color = GrinchColors.TextMuted, fontSize = 10.sp)
                                }
                                if (active) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Actif", tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Left-side Channels Drawer
        if (channelsDrawerOpen) {
            val filtered = remember(channels, drawerQuery, favorites) {
                val q = drawerQuery.trim().lowercase()
                if (q.isEmpty()) channels else channels.filter {
                    it.name.lowercase().contains(q) || it.group.lowercase().contains(q) || it.channelNumber?.toString() == q
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) { detectTapGestures { channelsDrawerOpen = false } }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(320.dp)
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight)
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Chaînes (${filtered.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Box(
                            modifier = Modifier
                                .focusRequester(channelsDrawerCloseFocus)
                                .tvFocusable(shape = CircleShape, onClick = { channelsDrawerOpen = false })
                                .padding(4.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                        }
                    }
                    NativeInputField(
                        value = drawerQuery,
                        onValueChange = { drawerQuery = it },
                        placeholder = "Filtrer une chaîne…",
                        isTv = isTv
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filtered, key = { it.id }) { ch ->
                            val selected = ch.id == channel.id
                            val prog = remember(ch.id, epgGuide) { viewModel.getNowNext(ch, nowMs).current }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusable(
                                        shape = RoundedCornerShape(9.dp),
                                        focusedScale = 1.02f,
                                        unfocusedBorderColor = if (selected) GrinchColors.AccentBright else GrinchColors.Border,
                                        onClick = {
                                            viewModel.selectChannel(ch)
                                            channelsDrawerOpen = false
                                            bumpOverlay()
                                        }
                                    )
                                    .background(if (selected) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                    .padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ChannelLogoBox(
                                    name = ch.name,
                                    logoUrl = viewModel.getChannelLogo(ch),
                                    fallbackLogoUrl = viewModel.getChannelFallbackLogo(ch),
                                    size = 38.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${ch.channelNumber?.let { "$it. " } ?: ""}${ch.name}",
                                        color = if (selected) GrinchColors.AccentBright else Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = prog?.title ?: ch.group,
                                        color = GrinchColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
private fun HudButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String? = null,
    tint: Color = Color.White,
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
            .padding(horizontal = if (label != null) 12.dp else 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        if (!label.isNullOrBlank()) {
            Text(label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
