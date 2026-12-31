package fr.grinchtv.app.ui.players

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import fr.grinchtv.app.data.ExtractedStream
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.data.PlayerSource
import fr.grinchtv.app.data.StreamExtractor
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.util.Locale

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val adBlockHosts = listOf(
    "popads", "popcash", "adsterra", "monetag", "propellerads", "hilltopads",
    "galaksion", "rollerads", "richads", "clickadu", "exoclick", "juicyads",
    "trafficjunky", "mgid", "outbrain", "taboola", "tsyndicate", "magsrv",
    "al5sm", "acscdn", "googletagmanager", "doubleclick", "googlesyndication",
    "pgo99", "autorepairworcester", "tawk.to", "histats", "yandex", "mc.yandex"
)

private val nonVideoExts = listOf(
    ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico",
    ".css", ".js", ".woff", ".woff2", ".ttf", ".otf", ".json", ".xml", ".vtt", ".srt", ".ts"
)

private fun isAdUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    return adBlockHosts.any { lower.contains(it) }
}

private fun isPlayableStreamUrl(url: String): Boolean {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
    if (isAdUrl(url)) return false
    val lower = url.lowercase(Locale.US)
    val pathOnly = lower.substringBefore('?').substringBefore('#')
    if (nonVideoExts.any { pathOnly.endsWith(it) }) return false
    if (lower.contains("trailer") || lower.contains("teaser") || lower.contains("sample") || lower.contains("preview") || lower.contains("blank.mp4") || lower.contains("intro.mp4")) {
        return false
    }
    if (pathOnly.endsWith(".m3u8") || pathOnly.endsWith(".mp4") || pathOnly.endsWith(".mkv")) return true
    if (lower.contains(".m3u8?") || lower.contains(".mp4?") || lower.contains(".mkv?")) return true
    if (lower.contains("/master.txt") || lower.contains("/index.m3u8") || lower.contains("/playlist.m3u8")) return true
    return false
}

private data class SniffedStream(
    val url: String,
    val headers: Map<String, String>,
    val isHls: Boolean,
    val label: String = "Flux direct"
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
 * Hybrid Cinema Player for Android TV & Mobile (like ONYX):
 * 1) Loads the selected embed (HeiwaStream, BlinkFlux MP4, Moviez, Nyxora) inside a hidden background WebView sniffer
 *    to capture the real `.m3u8` / `.mp4` stream URL + required headers (Referer / Origin / Cookie / User-Agent).
 * 2) Hands that stream straight to our 100% NATIVE Media3 ExoPlayer:
 *    - Zero site UI, zero ads, pure Android TV remote UX!
 *    - OK = Pause/Resume, Left/Right = -10s/+10s seek, Up/Down/Menu = HUD overlay
 *    - Native Quality, Audio & Subtitles drawers, 4-source switcher, real exact progress resume!
 * 3) Automatically falls back to the hardened WebView embed player if a host blocks extraction (or user taps "Mode Web").
 */
@OptIn(UnstableApi::class)
@SuppressLint("SetJavaScriptEnabled")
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
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val coroutineScope = rememberCoroutineScope()

    val orderedSources = remember {
        listOf(PlayerSource.MOVIEZ, PlayerSource.NYXORA, PlayerSource.BLINKFLUX, PlayerSource.HEIWA)
    }

    // Default to MOVIEZ first (direct JSON -> master.m3u8 in ~300ms, zero Cloudflare!)
    var activeSource by remember(target.id, target.season, target.episode) { mutableStateOf(PlayerSource.MOVIEZ) }
    var userPickedSource by remember(target.id, target.season, target.episode) { mutableStateOf(false) }
    var antiPopupEnabled by remember { mutableStateOf(true) }
    var forceWebMode by remember(target.id, target.season, target.episode) { mutableStateOf(false) }

    var directExtractionDone by remember(target.id, target.season, target.episode) { mutableStateOf(false) }
    var nativeServers by remember(target.id, target.season, target.episode) { mutableStateOf<List<ExtractedStream>>(emptyList()) }
    var activeServerIndex by remember(target.id, target.season, target.episode) { mutableIntStateOf(0) }

    // ONYX-style Flux menu state & parallel cached streams per provider
    val sourceStreamsMap = remember(target.id, target.season, target.episode) { mutableStateMapOf<PlayerSource, List<ExtractedStream>>() }
    val sourceLoadingMap = remember(target.id, target.season, target.episode) { mutableStateMapOf<PlayerSource, Boolean>() }
    var fluxMenuOpen by remember { mutableStateOf(false) }
    var browsingSource by remember(target.id, target.season, target.episode) { mutableStateOf(PlayerSource.MOVIEZ) }

    var sniffedStream by remember(target.id, target.season, target.episode) { mutableStateOf<SniffedStream?>(null) }
    val failedStreamUrls = remember(target.id, target.season, target.episode) { mutableStateListOf<String>() }
    var sniffingActive by remember(target.id, target.season, target.episode) { mutableStateOf(true) }
    var snifferWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val nativeMode = !forceWebMode && sniffedStream != null
    val showFallbackWeb = forceWebMode && activeSource == PlayerSource.HEIWA

    var overlayVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isBuffering by remember(activeSource, nativeMode) { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var statusText by remember(target.id, target.season, target.episode) { mutableStateOf("Extraction directe du flux…") }

    var qualityDrawerOpen by remember { mutableStateOf(false) }
    var tracksDrawerOpen by remember { mutableStateOf(false) }
    var qualityOptions by remember(sniffedStream?.url) { mutableStateOf<List<CinemaVideoQuality>>(emptyList()) }
    var audioOptions by remember(sniffedStream?.url) { mutableStateOf<List<CinemaTrackChoice>>(emptyList()) }
    var subtitleOptions by remember(sniffedStream?.url) { mutableStateOf<List<CinemaTrackChoice>>(emptyList()) }
    var selectedQualityKey by remember(sniffedStream?.url) { mutableStateOf("auto") }
    var selectedAudioKey by remember(sniffedStream?.url) { mutableStateOf("auto") }
    var selectedSubKey by remember(sniffedStream?.url) { mutableStateOf("off") }

    var flashTick by remember { mutableIntStateOf(0) }
    var flashVisible by remember { mutableStateOf(false) }
    var flashLabel by remember { mutableStateOf("") }
    var isWebPaused by remember(activeSource) { mutableStateOf(true) }

    val availability = remember(target.id, target.season, target.episode) { mutableStateMapOf<PlayerSource, Boolean>() }
    val playBtnFocus = remember { FocusRequester() }
    val qualityActiveFocus = remember { FocusRequester() }
    val tracksActiveFocus = remember { FocusRequester() }
    val fluxProviderFocus = remember { FocusRequester() }
    val fluxStreamFocus = remember { FocusRequester() }

    val sourceUrl = remember(activeSource, target.id, target.season, target.episode, target.lang) {
        viewModel.buildCinemaSourceUrl(activeSource, target)
    }

    // Use DoH-enabled OkHttpClient for ExoPlayer so ISP DNS blocks can't kill HLS segments!
    val okHttpClient: OkHttpClient = StreamExtractor.okHttpClient

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }
    }

    fun bumpOverlay() {
        overlayVisible = true
        viewModel.isCinemaOverlayVisible = true
        interactionTick++
    }

    fun showFlash(label: String) {
        flashLabel = label
        flashTick++
    }

    fun saveExactProgress(ended: Boolean = false) {
        if (!nativeMode) return
        val durMin = if (durationMs > 60_000L) (durationMs / 60_000L).toInt() else target.durationMinutes
        val posMin = (positionMs / 60_000L).toInt().coerceAtLeast(0)
        if (posMin > 0 || ended) {
            viewModel.updatePlaybackProgress(target, posMin, durMin, ended)
        }
    }

    fun toggleWebVideoPlayPause(wv: WebView?) {
        val targetWv = wv ?: return
        targetWv.evaluateJavascript(
            """(function(){
              try{
                var v=document.querySelector('video');
                if(v){
                  if(v.paused){v.play().catch(function(){});return 'playing';}
                  else{v.pause();return 'paused';}
                }
                var sels='button[aria-label*="Play" i],button[aria-label*="Lire" i],button[title*="Play" i],.vds-play-button,.plyr__control--overlaid,.jw-icon-display,.jw-icon-playback,.play-btn,#play-btn,.vjs-big-play-button,[data-plyr="play"],.play-button';
                var btn=document.querySelector(sels);
                if(btn){btn.click();return 'playing';}
                var f=document.querySelector('iframe');
                if(f&&f.contentDocument){
                  var fv=f.contentDocument.querySelector('video');
                  if(fv){if(fv.paused){fv.play().catch(function(){});return 'playing';}else{fv.pause();return 'paused';}}
                  var fb=f.contentDocument.querySelector(sels);
                  if(fb){fb.click();return 'playing';}
                }
                return 'clicked';
              }catch(e){return 'err';}
            })();"""
        ) { res ->
            val clean = res?.trim('"').orEmpty()
            if (clean == "paused") {
                isWebPaused = true
                showFlash("Pause")
            } else if (clean == "playing" || clean == "clicked") {
                isWebPaused = false
                showFlash("Lecture")
            }
        }
    }

    fun tryAcceptSniffedStream(candidateUrl: String, reqHeaders: Map<String, String>?) {
        if (forceWebMode || sniffedStream != null) return
        if (!isPlayableStreamUrl(candidateUrl)) return
        if (failedStreamUrls.contains(candidateUrl)) return
        val lower = candidateUrl.lowercase(Locale.US)
        val isHls = lower.contains(".m3u8") || lower.contains("playlist") || lower.contains("/master")
        val headers = LinkedHashMap<String, String>()
        reqHeaders?.forEach { (k, v) ->
            if (v.isNotBlank() && (
                    k.equals("Referer", true) ||
                        k.equals("Origin", true) ||
                        k.equals("User-Agent", true) ||
                        k.equals("Authorization", true)
                    )
            ) {
                headers[k] = v
            }
        }
        if (!headers.containsKey("User-Agent")) headers["User-Agent"] = DESKTOP_UA
        if (!headers.containsKey("Referer")) {
            val baseOrigin = runCatching {
                val u = Uri.parse(sourceUrl)
                "${u.scheme}://${u.host}/"
            }.getOrDefault("")
            if (baseOrigin.isNotBlank()) headers["Referer"] = baseOrigin
        }
        val cookie = runCatching { CookieManager.getInstance().getCookie(candidateUrl) }.getOrNull()
        if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie

        sniffedStream = SniffedStream(candidateUrl, headers, isHls, activeSource.label)
        sniffingActive = false
        statusText = "ExoPlayer · ${activeSource.label}"
        val existing = sourceStreamsMap[activeSource].orEmpty()
        if (existing.none { it.url == candidateUrl }) {
            val captured = ExtractedStream(
                url = candidateUrl,
                isHls = isHls,
                headers = headers,
                label = "${activeSource.label} · Direct",
                hoster = activeSource.label,
                quality = "HD",
                language = target.lang.uppercase(Locale.US)
            )
            val updated = existing + captured
            sourceStreamsMap[activeSource] = updated
            nativeServers = updated
            activeServerIndex = updated.lastIndex
        }
        runCatching {
            snifferWebViewRef?.stopLoading()
            snifferWebViewRef?.loadUrl("about:blank")
        }
    }

    fun playExtractedStream(src: PlayerSource, streams: List<ExtractedStream>, index: Int) {
        val srv = streams.getOrNull(index) ?: return
        userPickedSource = true
        activeSource = src
        failedStreamUrls.remove(srv.url)
        nativeServers = streams
        activeServerIndex = index
        directExtractionDone = true
        forceWebMode = false
        sniffingActive = false
        sniffedStream = SniffedStream(srv.url, srv.headers, srv.isHls, srv.label)
        statusText = "ExoPlayer · ${srv.label}"
        fluxMenuOpen = false
        bumpOverlay()
    }

    fun openSourceWebMode(src: PlayerSource) {
        userPickedSource = true
        activeSource = src
        sniffedStream = null
        directExtractionDone = true
        sniffingActive = false
        forceWebMode = true
        statusText = "Mode Web · ${src.label}"
        fluxMenuOpen = false
        bumpOverlay()
    }

    fun refreshSourceStreams(src: PlayerSource) {
        if (sourceLoadingMap[src] == true) return
        sourceLoadingMap[src] = true
        coroutineScope.launch {
            val cfg = viewModel.currentStreamConfig()
            val srcUrl = viewModel.buildCinemaSourceUrl(src, target)
            val cookies = runCatching { CookieManager.getInstance().getCookie(srcUrl) }.getOrNull()
            val res = runCatching {
                StreamExtractor.extractAllForSource(
                    source = src,
                    target = target,
                    config = cfg,
                    cookies = cookies,
                    userAgent = DESKTOP_UA
                )
            }.getOrDefault(emptyList())
            sourceStreamsMap[src] = res
            sourceLoadingMap[src] = false
        }
    }

    // Keep MainViewModel updated for MainActivity remote key routing
    LaunchedEffect(nativeMode) {
        viewModel.isCinemaNativeMode = nativeMode
    }

    // Back key closes drawers first, then closes player
    BackHandler(enabled = qualityDrawerOpen || tracksDrawerOpen || fluxMenuOpen) {
        qualityDrawerOpen = false
        tracksDrawerOpen = false
        fluxMenuOpen = false
        interactionTick++
    }

    LaunchedEffect(fluxMenuOpen) {
        if (fluxMenuOpen) {
            delay(80L)
            runCatching { fluxProviderFocus.requestFocus() }
        }
    }

    // Parallel background prefetch for ALL 4 providers (ONYX-style instant Flux menu)
    LaunchedEffect(target.id, target.season, target.episode) {
        val cfg = viewModel.currentStreamConfig()
        orderedSources.forEach { src ->
            launch {
                availability[src] = viewModel.checkPlayerAvailability(src, target)
            }
            sourceLoadingMap[src] = true
            launch {
                val srcUrl = viewModel.buildCinemaSourceUrl(src, target)
                val cookies = runCatching { CookieManager.getInstance().getCookie(srcUrl) }.getOrNull()
                val res = runCatching {
                    StreamExtractor.extractAllForSource(
                        source = src,
                        target = target,
                        config = cfg,
                        cookies = cookies,
                        userAgent = DESKTOP_UA
                    )
                }.getOrDefault(emptyList())
                sourceStreamsMap[src] = res
                sourceLoadingMap[src] = false
            }
        }
    }

    // STEP 1 (ONYX-style): Direct native Kotlin extraction via StreamExtractor (~300–800ms, ZERO WebView!)
    LaunchedEffect(activeSource, target.id, target.season, target.episode, forceWebMode, directExtractionDone) {
        if (forceWebMode || sniffedStream != null || directExtractionDone) return@LaunchedEffect
        sniffingActive = true
        statusText = "Extraction directe (${activeSource.label})…"

        var waitedMs = 0L
        while (sourceLoadingMap[activeSource] == true && waitedMs < 10_000L && !forceWebMode && sniffedStream == null) {
            delay(120L)
            waitedMs += 120L
        }

        val cached = sourceStreamsMap[activeSource]
        val allForSource = if (cached != null) {
            cached
        } else {
            val cfg = viewModel.currentStreamConfig()
            val cookies = runCatching { CookieManager.getInstance().getCookie(sourceUrl) }.getOrNull()
            val fetched = runCatching {
                StreamExtractor.extractAllForSource(
                    source = activeSource,
                    target = target,
                    config = cfg,
                    cookies = cookies,
                    userAgent = DESKTOP_UA
                )
            }.getOrDefault(emptyList())
            sourceStreamsMap[activeSource] = fetched
            sourceLoadingMap[activeSource] = false
            fetched
        }

        val validIdx = allForSource.indexOfFirst { !failedStreamUrls.contains(it.url) }
        if (validIdx >= 0 && !forceWebMode && sniffedStream == null) {
            nativeServers = allForSource
            activeServerIndex = validIdx
            val first = allForSource[validIdx]
            sniffedStream = SniffedStream(first.url, first.headers, first.isHls, first.label)
            sniffingActive = false
            directExtractionDone = true
            statusText = "ExoPlayer · ${first.label}"
            return@LaunchedEffect
        }

        // On initial auto-launch, cascade across ExoPlayer-native sources: Moviez -> Nyxora -> BlinkFlux
        if (!userPickedSource && !forceWebMode) {
            when (activeSource) {
                PlayerSource.MOVIEZ -> {
                    statusText = "Moviez indisponible · essai sur Nyxora…"
                    activeSource = PlayerSource.NYXORA
                    directExtractionDone = false
                    return@LaunchedEffect
                }
                PlayerSource.NYXORA -> {
                    statusText = "Nyxora indisponible · essai sur BlinkFlux MP4…"
                    activeSource = PlayerSource.BLINKFLUX
                    directExtractionDone = false
                    return@LaunchedEffect
                }
                else -> {}
            }
        }

        // Only HeiwaStream / BlinkFlux run hidden JS sniffer; Moviez & Nyxora are 100% API/ExoPlayer (no WebView)
        if (activeSource == PlayerSource.HEIWA || activeSource == PlayerSource.BLINKFLUX) {
            directExtractionDone = true
            statusText = "Analyse du flux (${activeSource.label})…"
        } else {
            directExtractionDone = true
            sniffingActive = false
            forceWebMode = false
            statusText = "Aucun flux ExoPlayer sur ${activeSource.label}"
            overlayVisible = true
        }
    }

    // STEP 2 (Only for HeiwaStream / BlinkFlux when direct extraction found nothing): JS-hooked hidden WebView sniffer with 14s timeout
    LaunchedEffect(activeSource, target.id, target.season, target.episode, forceWebMode, sniffedStream, directExtractionDone) {
        if (forceWebMode || sniffedStream != null || !directExtractionDone) return@LaunchedEffect
        if (activeSource != PlayerSource.HEIWA && activeSource != PlayerSource.BLINKFLUX) return@LaunchedEffect
        sniffingActive = true
        var elapsed = 0L
        while (elapsed < 14_000L && sniffedStream == null && !forceWebMode) {
            delay(1_200L)
            elapsed += 1_200L
            snifferWebViewRef?.evaluateJavascript(
                """(function(){
                  try{
                    if(!window.__grinchHooked){
                      window.__grinchHooked=true;
                      var send=function(u){try{if(u&&typeof u==='string'&&u.indexOf('http')===0&&window.__GrinchSniff)window.__GrinchSniff.onStream(u);}catch(e){}};
                      try{var of=window.fetch;if(of)window.fetch=function(i){var u=typeof i==='string'?i:(i&&i.url?i.url:'');send(u);return of.apply(this,arguments);};}catch(e){}
                      try{var ox=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){send(String(u||''));return ox.apply(this,arguments);};}catch(e){}
                      try{var d=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,'src');if(d&&d.set){Object.defineProperty(HTMLMediaElement.prototype,'src',{set:function(v){send(String(v||''));return d.set.call(this,v);},get:d.get});}}catch(e){}
                      try{var sa=Element.prototype.setAttribute;Element.prototype.setAttribute=function(k,v){if(String(k).toLowerCase()==='src')send(String(v||''));return sa.apply(this,arguments);};}catch(e){}
                    }
                    var v=document.querySelector('video');
                    if(v){
                      var src=v.currentSrc||v.src||'';
                      if(src&&src.indexOf('http')===0) return src;
                      v.muted=true; v.play().catch(function(){});
                    }
                    var sels='button[aria-label*="Play" i],button[aria-label*="Lire" i],.vds-play-button,.plyr__control--overlaid,.jw-icon-display,.vjs-big-play-button,.play-btn,#play-btn,.play-button,#em-play,#em-gate-go';
                    var b=document.querySelector(sels);
                    if(b) b.click();
                    var f=document.querySelector('iframe');
                    if(f&&f.contentDocument){
                      var fv=f.contentDocument.querySelector('video');
                      if(fv){
                        var fsrc=fv.currentSrc||fv.src||'';
                        if(fsrc&&fsrc.indexOf('http')===0) return fsrc;
                        fv.muted=true; fv.play().catch(function(){});
                      }
                      var fb=f.contentDocument.querySelector(sels);
                      if(fb) fb.click();
                    }
                  }catch(e){}
                  return '';
                })();"""
            ) { res ->
                val found = res?.trim('"').orEmpty()
                if (found.startsWith("http", true)) {
                    tryAcceptSniffedStream(found, null)
                }
            }
        }
        if (sniffedStream == null && !forceWebMode) {
            sniffingActive = false
            if (activeSource == PlayerSource.HEIWA) {
                forceWebMode = true
                statusText = "Mode Web actif (flux protégé)"
            } else {
                forceWebMode = false
                statusText = "Aucun flux ExoPlayer sur ${activeSource.label}"
                overlayVisible = true
            }
        }
    }

    // Load captured stream straight into native Media3 ExoPlayer!
    DisposableEffect(sniffedStream?.url, forceWebMode) {
        val stream = sniffedStream
        if (stream == null || forceWebMode) {
            exoPlayer.stop()
            return@DisposableEffect onDispose {}
        }

        isBuffering = true
        val dsFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(stream.headers["User-Agent"] ?: DESKTOP_UA)
            .setDefaultRequestProperties(stream.headers)
        val uri = Uri.parse(stream.url)
        val itemBuilder = MediaItem.Builder().setUri(uri)
        if (stream.isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val mediaSource = if (stream.isHls) {
            HlsMediaSource.Factory(dsFactory).setAllowChunklessPreparation(true).createMediaSource(itemBuilder.build())
        } else {
            ProgressiveMediaSource.Factory(dsFactory).createMediaSource(itemBuilder.build())
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> isBuffering = true
                    Player.STATE_READY -> {
                        isBuffering = false
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        statusText = "ExoPlayer · ${stream.label}"
                    }
                    Player.STATE_ENDED -> {
                        isBuffering = false
                        saveExactProgress(ended = true)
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
                failedStreamUrls.add(stream.url)
                // Auto-failover to next directly extracted native server before touching WebView!
                val nextIdx = nativeServers.indexOfFirst { !failedStreamUrls.contains(it.url) }
                if (nextIdx >= 0) {
                    val next = nativeServers[nextIdx]
                    activeServerIndex = nextIdx
                    sniffedStream = SniffedStream(next.url, next.headers, next.isHls, next.label)
                    statusText = "Bascule auto · ${next.label}"
                    showFlash("Serveur suivant…")
                } else if (!userPickedSource && activeSource == PlayerSource.MOVIEZ) {
                    sniffedStream = null
                    directExtractionDone = false
                    activeSource = PlayerSource.NYXORA
                    showFlash("Essai sur Nyxora…")
                } else if (!userPickedSource && activeSource == PlayerSource.NYXORA) {
                    sniffedStream = null
                    directExtractionDone = false
                    activeSource = PlayerSource.BLINKFLUX
                    showFlash("Essai sur BlinkFlux…")
                } else if (activeSource == PlayerSource.HEIWA) {
                    sniffedStream = null
                    sniffingActive = false
                    forceWebMode = true
                    statusText = "Mode Web actif (flux direct refusé)"
                } else {
                    sniffedStream = null
                    sniffingActive = false
                    forceWebMode = false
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
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        val resumeMs = ((target.progressMinutes ?: 0) * 60_000L).coerceAtLeast(0L)
        if (resumeMs > 30_000L) {
            exoPlayer.seekTo(resumeMs)
        }
        exoPlayer.playWhenReady = true
        overlayVisible = true
        interactionTick++

        onDispose {
            saveExactProgress()
            exoPlayer.removeListener(listener)
        }
    }

    // Track real position/duration while native ExoPlayer is playing
    LaunchedEffect(nativeMode) {
        if (!nativeMode) return@LaunchedEffect
        var tick = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(500L)
            tick++
            if (tick % 60 == 0) saveExactProgress()
        }
    }

    // Fallback progress tracker in WebView mode
    LaunchedEffect(target.id, target.season, target.episode, nativeMode) {
        if (nativeMode) return@LaunchedEffect
        var elapsedMinutes = target.progressMinutes ?: 0
        while (true) {
            delay(60_000L)
            elapsedMinutes += 1
            viewModel.updatePlaybackProgress(target, elapsedMinutes, target.durationMinutes, ended = false)
        }
    }

    // Handle TV remote HUD toggle
    LaunchedEffect(overlayToggleSignal) {
        if (overlayToggleSignal > 0 && !qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen) {
            overlayVisible = !overlayVisible
            viewModel.isCinemaOverlayVisible = overlayVisible
            if (overlayVisible) interactionTick++
        }
    }

    // Handle TV remote OK / Play-Pause when watching
    LaunchedEffect(playPauseSignal) {
        if (playPauseSignal > 0) {
            if (nativeMode) {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                    saveExactProgress()
                    showFlash("Pause")
                } else {
                    exoPlayer.play()
                    showFlash("Lecture")
                }
            } else {
                toggleWebVideoPlayPause(webViewRef)
            }
        }
    }

    // Handle TV remote Left/Right -10s / +10s seek in native ExoPlayer mode
    LaunchedEffect(seekSignal) {
        if (seekSignal > 0 && nativeMode && seekDeltaMs != 0L) {
            val targetPos = (exoPlayer.currentPosition + seekDeltaMs).coerceIn(0L, exoPlayer.duration.coerceAtLeast(Long.MAX_VALUE))
            exoPlayer.seekTo(targetPos)
            positionMs = targetPos
            showFlash(if (seekDeltaMs > 0L) "+10s" else "-10s")
        }
    }

    // Brief centered indicator flash
    LaunchedEffect(flashTick) {
        if (flashTick > 0) {
            flashVisible = true
            delay(850L)
            flashVisible = false
        }
    }

    // Sync overlay visibility with MainActivity + auto-focus Play button / active drawer item
    LaunchedEffect(overlayVisible, qualityDrawerOpen, tracksDrawerOpen, fluxMenuOpen, nativeMode, showFallbackWeb) {
        viewModel.isCinemaOverlayVisible = overlayVisible || qualityDrawerOpen || tracksDrawerOpen || fluxMenuOpen
        delay(90L)
        when {
            fluxMenuOpen -> runCatching { fluxProviderFocus.requestFocus() }
            qualityDrawerOpen -> runCatching { qualityActiveFocus.requestFocus() }
            tracksDrawerOpen -> runCatching { tracksActiveFocus.requestFocus() }
            overlayVisible -> runCatching { playBtnFocus.requestFocus() }
        }
    }

    // Auto-hide HUD after 5s
    LaunchedEffect(overlayVisible, interactionTick, qualityDrawerOpen, tracksDrawerOpen, fluxMenuOpen) {
        if (overlayVisible && !qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen) {
            delay(5000L)
            overlayVisible = false
            viewModel.isCinemaOverlayVisible = false
            if (!nativeMode && showFallbackWeb) {
                webViewRef?.requestFocus()
            }
        }
    }

    // Clean disposal
    DisposableEffect(Unit) {
        onDispose {
            saveExactProgress()
            viewModel.isCinemaOverlayVisible = true
            viewModel.isCinemaNativeMode = false
            runCatching { exoPlayer.release() }
            runCatching {
                snifferWebViewRef?.stopLoading()
                snifferWebViewRef?.loadUrl("about:blank")
                snifferWebViewRef?.destroy()
            }
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.loadUrl("about:blank")
                webViewRef?.destroy()
            }
            snifferWebViewRef = null
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1) Hidden 1×1 background WebView sniffer (only mounted for HeiwaStream / BlinkFlux when direct extraction found nothing)
        if (!forceWebMode && sniffedStream == null && directExtractionDone && sniffingActive && (activeSource == PlayerSource.HEIWA || activeSource == PlayerSource.BLINKFLUX)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            userAgentString = DESKTOP_UA
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onStream(url: String?) {
                                    val u = url.orEmpty()
                                    if (isPlayableStreamUrl(u)) {
                                        mainHandler.post { tryAcceptSniffedStream(u, null) }
                                    }
                                }
                            },
                            "__GrinchSniff"
                        )
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(v: WebView?, isDialog: Boolean, isUserGesture: Boolean, msg: Message?): Boolean = false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                val reqUrl = request?.url?.toString().orEmpty()
                                if (isAdUrl(reqUrl)) {
                                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                if (isPlayableStreamUrl(reqUrl)) {
                                    val hdrs = request?.requestHeaders
                                    mainHandler.post { tryAcceptSniffedStream(reqUrl, hdrs) }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onLoadResource(view: WebView?, url: String?) {
                                super.onLoadResource(view, url)
                                val u = url.orEmpty()
                                if (isPlayableStreamUrl(u)) {
                                    mainHandler.post { tryAcceptSniffedStream(u, null) }
                                }
                            }
                        }
                        tag = sourceUrl
                        snifferWebViewRef = this
                        loadUrl(sourceUrl)
                    }
                },
                update = { wv ->
                    if (wv.tag != sourceUrl) {
                        wv.tag = sourceUrl
                        wv.stopLoading()
                        wv.loadUrl(sourceUrl)
                    }
                },
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
            )
        }

        // 2) Active Video Surface: NATIVE ExoPlayer (preferred!) OR hardened WebView fallback
        if (nativeMode) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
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
        } else if (showFallbackWeb) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        keepScreenOn = true
                        isFocusable = true
                        isFocusableInTouchMode = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            allowFileAccess = false
                            allowContentAccess = false
                            userAgentString = DESKTOP_UA
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(v: WebView?, isDialog: Boolean, isUserGesture: Boolean, msg: Message?): Boolean = false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                val reqUrl = request?.url?.toString().orEmpty()
                                if (antiPopupEnabled && reqUrl.isNotEmpty() && isAdUrl(reqUrl)) {
                                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val reqUrl = request?.url?.toString().orEmpty()
                                if (reqUrl.isEmpty()) return false
                                val lower = reqUrl.lowercase(Locale.US)
                                if (lower.startsWith("intent:") || lower.startsWith("market:") || lower.startsWith("tg:") || lower.startsWith("mailto:")) return true
                                if (antiPopupEnabled && isAdUrl(reqUrl)) return true
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(
                                    """(function(){
                                      try{
                                        if($antiPopupEnabled){
                                          window.open=function(){return null;};
                                          window.alert=function(){};
                                          window.confirm=function(){return true;};
                                        }
                                        if(!document.getElementById('__grinchFocusStyle')){
                                          var st=document.createElement('style');
                                          st.id='__grinchFocusStyle';
                                          st.textContent='button:focus,a:focus,.vds-play-button:focus,.plyr__control--overlaid:focus,.vjs-big-play-button:focus,.play-btn:focus,#play-btn:focus{outline:3px solid #ffffff !important;box-shadow:0 0 0 5px rgba(0,0,0,0.88) !important;border-radius:8px;}';
                                          (document.head||document.documentElement).appendChild(st);
                                        }
                                      }catch(e){}
                                    })();""",
                                    null
                                )
                            }
                        }
                        tag = sourceUrl
                        webViewRef = this
                        loadUrl(sourceUrl)
                    }
                },
                update = { wv ->
                    if (wv.tag != sourceUrl) {
                        wv.tag = sourceUrl
                        wv.stopLoading()
                        wv.loadUrl(sourceUrl)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Touch-only tap layer to wake/hide HUD in native mode (does NOT steal D-pad focus!)
        if (nativeMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(qualityDrawerOpen, tracksDrawerOpen, fluxMenuOpen) {
                        detectTapGestures {
                            if (!qualityDrawerOpen && !tracksDrawerOpen && !fluxMenuOpen) {
                                overlayVisible = !overlayVisible
                                viewModel.isCinemaOverlayVisible = overlayVisible
                                if (overlayVisible) interactionTick++
                            }
                        }
                    }
            )
        } else if (showFallbackWeb && !overlayVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(64.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { bumpOverlay() }
                    }
            )
        }

        // Loading / Sniffing / Buffering indicator
        if ((sniffingActive && !forceWebMode) || (nativeMode && isBuffering)) {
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
                    CircularProgressIndicator(
                        color = GrinchColors.AccentBright,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                }
                if (sniffingActive && !forceWebMode) {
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

        // Clean empty-state notice when a native-only provider has no working ExoPlayer stream
        if (!nativeMode && !showFallbackWeb && !sniffingActive && !fluxMenuOpen) {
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

        // Brief centered feedback flash (Play/Pause / -10s / +10s)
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

        // 3) 100% Native TV-friendly HUD Overlay (wrapped in focusGroup so D-pad stays cleanly inside!)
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
                                Color.Black.copy(alpha = 0.85f),
                                Color.Transparent,
                                Color.Transparent,
                                if (nativeMode) Color.Black.copy(alpha = 0.90f) else Color.Transparent
                            )
                        )
                    )
            ) {
                // Top bar: Back, Play/Pause, Source switcher, Web/Native mode toggle, Title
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

                    // Primary Play/Pause button (universal crisp white+black halo + auto-focused!)
                    Row(
                        modifier = Modifier
                            .focusRequester(playBtnFocus)
                            .tvFocusable(
                                shape = RoundedCornerShape(9.dp),
                                onClick = {
                                    if (nativeMode) {
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                            saveExactProgress()
                                        } else {
                                            exoPlayer.play()
                                        }
                                        bumpOverlay()
                                    } else if (showFallbackWeb) {
                                        toggleWebVideoPlayPause(webViewRef)
                                        viewModel.isCinemaOverlayVisible = false
                                        overlayVisible = false
                                        webViewRef?.requestFocus()
                                    }
                                }
                            )
                            .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val pausedState = if (nativeMode) !isPlaying else isWebPaused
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

                    // Mode toggle: Lecteur natif (ExoPlayer) <-> Mode Web (only exposed for HeiwaStream)
                    if (activeSource == PlayerSource.HEIWA) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(9.dp),
                                    unfocusedBorderColor = if (nativeMode) GrinchColors.AccentBright else GrinchColors.BorderLight,
                                    onClick = {
                                        if (forceWebMode) {
                                            failedStreamUrls.clear()
                                            nativeServers = emptyList()
                                            activeServerIndex = 0
                                            directExtractionDone = false
                                            sniffedStream = null
                                            forceWebMode = false
                                            sniffingActive = true
                                        } else {
                                            forceWebMode = true
                                            sniffingActive = false
                                            statusText = "Mode Web actif"
                                        }
                                        bumpOverlay()
                                    }
                                )
                                .background(
                                    if (nativeMode) GrinchColors.AccentSoft else Color(0xD90E130E),
                                    RoundedCornerShape(9.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                if (nativeMode) Icons.Rounded.Shield else Icons.Rounded.Public,
                                contentDescription = null,
                                tint = if (nativeMode) GrinchColors.AccentBright else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (nativeMode) "Natif" else "Mode Web",
                                color = if (nativeMode) GrinchColors.AccentBright else Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // ONYX-style unified Flux selector button (opens Sources -> All streams per source)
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

                // Bottom Native ExoPlayer Transport Bar (Timeline, -10s/+10s, Quality, Audio/Subtitles)
                if (nativeMode) {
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
                                val totalFlux = orderedSources.sumOf { sourceStreamsMap[it]?.size ?: 0 }.coerceAtLeast(nativeServers.size)
                                CinemaHudButton(
                                    icon = Icons.Rounded.Dns,
                                    label = if (totalFlux > 0) "Flux ($totalFlux)" else "Sources & Flux"
                                ) {
                                    browsingSource = activeSource
                                    fluxMenuOpen = true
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
                                        bumpOverlay()
                                    }
                                }
                                if (audioOptions.size > 1 || subtitleOptions.isNotEmpty()) {
                                    CinemaHudButton(icon = Icons.Rounded.Subtitles, label = "Audio / Sous-titres") {
                                        tracksDrawerOpen = true
                                        qualityDrawerOpen = false
                                        fluxMenuOpen = false
                                        bumpOverlay()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-side Quality Selector Drawer (native ExoPlayer)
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

        // Right-side Audio & Subtitles Drawer (native ExoPlayer)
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

        // ONYX-style 2-level Flux Menu: Providers (Moviez, Nyxora, BlinkFlux MP4, HeiwaStream) -> All streams of selected provider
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
                        .focusGroup()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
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
                                    "Sélectionnez un fournisseur (ex. Moviez) pour voir tous ses flux",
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
                        // Wide / Android TV: 2 columns side by side (Left = Providers, Right = Provider's streams)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Left pane: Providers list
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
                                            src == PlayerSource.HEIWA -> if (availability[src] == true) "Lecteur Web prêt" else "Mode Web"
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

                            // Vertical divider
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(GrinchColors.Border)
                            )

                            // Right pane: All streams of selected provider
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
                                        val isActiveStream = !forceWebMode && activeSource == browsingSource && sniffedStream?.url == srv.url
                                        val isFocusTarget = isActiveStream || (idx == 0 && streamsForBrowsing.none { !forceWebMode && activeSource == browsingSource && sniffedStream?.url == it.url })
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
                                                text = if (browsingSource == PlayerSource.HEIWA) {
                                                    "Aucun flux direct ExoPlayer extrait pour HeiwaStream (protection site). Utilisez le lecteur Web ci-dessous :"
                                                } else {
                                                    "Aucun flux ExoPlayer disponible sur ${browsingSource.label} pour ce titre."
                                                },
                                                color = GrinchColors.TextMuted,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Web fallback ONLY for HeiwaStream (Moviez, Nyxora & BlinkFlux MP4 stay 100% ExoPlayer)
                                    if (browsingSource == PlayerSource.HEIWA) {
                                        item(key = "web-${browsingSource.name}") {
                                            val isWebActive = forceWebMode && activeSource == browsingSource
                                            val attachFocus = streamsForBrowsing.isEmpty()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(if (attachFocus) Modifier.focusRequester(fluxStreamFocus) else Modifier)
                                                    .tvFocusable(
                                                        shape = RoundedCornerShape(10.dp),
                                                        focusedScale = 1.02f,
                                                        unfocusedBorderColor = if (isWebActive) GrinchColors.AccentBright else GrinchColors.BorderLight,
                                                        onClick = { openSourceWebMode(browsingSource) }
                                                    )
                                                    .background(
                                                        if (isWebActive) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .padding(horizontal = 13.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Rounded.Public, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Ouvrir ${browsingSource.label} en Mode Web",
                                                        color = Color.White,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp
                                                    )
                                                    Text("Lecteur intégré du site (si flux protégé)", color = GrinchColors.TextMuted, fontSize = 10.sp)
                                                }
                                                if (isWebActive) {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Narrow mobile: 2x2 provider grid at top + selected provider's streams below
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            orderedSources.chunked(2).forEach { pair ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    pair.forEach { src ->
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
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = src.label,
                                                color = if (isSelected) GrinchColors.AccentBright else Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = if (sourceLoadingMap[src] == true) "…" else if (count > 0) "$count" else if (src == PlayerSource.HEIWA) "Web" else "0",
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
                                val isActiveStream = !forceWebMode && activeSource == browsingSource && sniffedStream?.url == srv.url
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
                            if (!isBrowsingLoading && streamsForBrowsing.isEmpty() && browsingSource != PlayerSource.HEIWA) {
                                item {
                                    Text(
                                        text = "Aucun flux ExoPlayer disponible sur ${browsingSource.label}.",
                                        color = GrinchColors.TextMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                            if (browsingSource == PlayerSource.HEIWA) {
                                item(key = "m-web-${browsingSource.name}") {
                                    val isWebActive = forceWebMode && activeSource == browsingSource
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusable(
                                                shape = RoundedCornerShape(9.dp),
                                                unfocusedBorderColor = if (isWebActive) GrinchColors.AccentBright else GrinchColors.BorderLight,
                                                onClick = { openSourceWebMode(browsingSource) }
                                            )
                                            .background(if (isWebActive) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                            .padding(11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Public, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(17.dp))
                                        Text("Ouvrir ${browsingSource.label} en Mode Web", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                        if (isWebActive) Icon(Icons.Rounded.Check, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(18.dp))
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
