package fr.grinchtv.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Direct native stream descriptor ready to feed into Media3 ExoPlayer.
 */
data class ExtractedStream(
    val url: String,
    val isHls: Boolean,
    val headers: Map<String, String>,
    val label: String,
    val hoster: String,
    val quality: String = "",
    val language: String = "",
    val usePlatformHttp: Boolean = false
)

/**
 * Raw hoster embed candidate returned by provider APIs (e.g. Nyxora).
 */
data class HosterCandidate(
    val url: String,
    val player: String,
    val quality: String,
    val language: String,
    val label: String
)

/**
 * DNS-over-HTTPS (Cloudflare 1.1.1.1 + Google 8.8.8.8) resolver with in-memory cache
 * and transparent fallback to the device's system DNS. Helps bypass ISP DNS blocks
 * on streaming CDNs and hosters (just like ONYX/StreamFlix).
 */
object GrinchDohDns : Dns {
    private data class CacheEntry(val addrs: List<InetAddress>, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val json = Json { ignoreUnknownKeys = true }

    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private val dohEndpoints = listOf(
        "https://1.1.1.1/dns-query",
        "https://8.8.8.8/resolve"
    )

    override fun lookup(hostname: String): List<InetAddress> {
        val key = hostname.lowercase(Locale.US)
        if (key == "localhost" || key == "127.0.0.1" || key.endsWith(".local")) {
            return Dns.SYSTEM.lookup(hostname)
        }
        val now = System.currentTimeMillis()
        cache[key]?.let { if (it.expiresAt > now && it.addrs.isNotEmpty()) return it.addrs }

        // Try system DNS first if fast and valid; sort IPv4 before IPv6 for TVs with broken IPv6
        val systemResult = runCatching { Dns.SYSTEM.lookup(hostname) }
            .getOrNull()
            ?.sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
        if (!systemResult.isNullOrEmpty() && !looksBlockedIp(systemResult)) {
            cache[key] = CacheEntry(systemResult, now + 5 * 60_000L)
            return systemResult
        }

        val dohResult = resolveViaDoh(key)
        if (dohResult.isNotEmpty()) {
            cache[key] = CacheEntry(dohResult, now + 10 * 60_000L)
            return dohResult
        }

        return systemResult ?: Dns.SYSTEM.lookup(hostname)
    }

    private fun looksBlockedIp(addrs: List<InetAddress>): Boolean {
        return addrs.all { addr ->
            val ip = addr.hostAddress.orEmpty()
            ip == "0.0.0.0" || ip == "127.0.0.1" || ip == "::1" || ip == "::"
        }
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val encoded = runCatching { URLEncoder.encode(hostname, "UTF-8") }.getOrDefault(hostname)
        for (base in dohEndpoints) {
            val res = runCatching {
                val req = Request.Builder()
                    .url("$base?name=$encoded&type=A")
                    .header("Accept", "application/dns-json")
                    .build()
                bootstrapClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    val root = json.parseToJsonElement(body).jsonObject
                    val answers = root["Answer"]?.jsonArray ?: return@use emptyList()
                    answers.mapNotNull { el ->
                        val obj = el.jsonObject
                        val type = obj["type"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                        if (type != 1) return@mapNotNull null
                        val ip = obj["data"]?.jsonPrimitive?.content?.trim().orEmpty()
                        if (ip.isEmpty() || ip == "0.0.0.0" || ip == "127.0.0.1") null
                        else runCatching { InetAddress.getByName(ip) }.getOrNull()
                    }
                }
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }
}

/**
 * Native Kotlin direct stream extraction engine (ONYX/StreamFlix-style).
 * Extracts playable .m3u8 / .mp4 streams + required HTTP headers directly for ExoPlayer
 * without waiting on invisible WebView iframes.
 */
object StreamExtractor {
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(GrinchDohDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val priorityOrder = listOf(
        "vmoly", "vidmoly",
        "uqload",
        "lulu", "luluvdo",
        "filmoon", "filemoon",
        "smoothpre", "streamwish", "streamhg", "vidhide",
        "sendvid",
        "sibnet",
        "voe",
        "goodstream",
        "ddstream", "dood",
        "vidara", "sharecloudy", "oneupload", "vidzy"
    )

    private val badUrlHints = listOf(
        "doubleclick", "googlesyndication", "popads", "adsterra", "monetag",
        "propellerads", "exo", "analytics", "favicon", "trailer", "preview",
        "sample", "sprite", ".vtt", ".srt", ".jpg", ".jpeg", ".png", ".webp",
        ".gif", ".svg", ".css", ".js", ".woff"
    )

    private val m3u8UrlRe = Regex("""https?://[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
    private val mp4UrlRe = Regex("""https?://[^\s"'<>\\]+\.mp4[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
    private val fileFieldRe = Regex("""(?:file|src|hls|source|url)\s*["']?\s*[:=]\s*["'](https?://[^"']+(?:\.m3u8|\.mp4)[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val moviezTokenRe = Regex("window\\.P2\\s*=\\s*\\{[^}]*\"t\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val moviezFallbackTokRe = Regex("\"t\"\\s*:\\s*\"([A-Za-z0-9_.\\-=+/]{20,})\"")
    private val nyxoraTokenRe = Regex("""srcToken\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
    private val packedBlockRe = Regex(
        """eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?\}\('((?:\\'|[^'])*)',\s*(\d+),\s*(\d+),\s*'((?:\\'|[^'])*)'\.split\('\|'\)""",
        RegexOption.IGNORE_CASE
    )
    private val voeRedirectRe = Regex("""window\.location\.href\s*=\s*['"](https?://[^'"]+)['"]""", RegexOption.IGNORE_CASE)
    private val sibnetSrcRe = Regex("""player\.src\(\[\{\s*src:\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val passMd5Re = Regex("""/pass_md5/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val blinkPayloadRe = Regex("""ENCRYPTED_PAYLOAD\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val blinkIvRe = Regex("""ENCRYPTED_IV\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val swiftFlowSignedMp4Re = Regex("""https?://[^\s"'<>\\]+\.mp4\?[^\s"'<>\\]*ff=[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)

    private val swiftFlowProxies = listOf(
        "https://falzey.lol",
        "https://cheksum.lol",
        "https://movix.dog"
    )

    private val noRedirectClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * Resolves all directly playable ExoPlayer streams for the requested PlayerSource.
     * Returns candidates ordered from fastest/highest reliability first.
     */
    suspend fun extractAllForSource(
        source: PlayerSource,
        target: PlaybackTarget,
        config: StreamConfig,
        cookies: String? = null,
        userAgent: String = DESKTOP_UA,
        maxCandidates: Int = 12
    ): List<ExtractedStream> = withContext(Dispatchers.IO) {
        when (source) {
            PlayerSource.MOVIEZ -> extractMoviez(target, config.moviezBaseUrl, userAgent)
            PlayerSource.NYXORA -> extractNyxora(target, config.nyxoraBaseUrl, userAgent, maxCandidates)
            PlayerSource.BLINKFLUX -> extractBlinkFlux(target, config, userAgent)
        }
    }

    // ==================== MOVIEZ (direct JSON API -> master.m3u8) ====================

    private fun extractMoviez(
        target: PlaybackTarget,
        rawBase: String,
        ua: String
    ): List<ExtractedStream> {
        val base = rawBase.trim().trimEnd('/').ifEmpty { DEFAULT_MOVIEZ_BASE_URL }
        val origin = originOf(base) ?: base
        val langs = if (target.lang.equals("vostfr", true)) listOf("vostfr", "vf") else listOf("vf", "vostfr")
        val results = mutableListOf<ExtractedStream>()
        val seenUrls = HashSet<String>()

        for (lang in langs) {
            val langTag = lang.uppercase(Locale.US)
            val pageUrl = if (target.type == "movie") {
                "$base/${target.id}?lang=$lang"
            } else {
                val s = target.season.coerceAtLeast(1)
                val e = target.episode.coerceAtLeast(1)
                "$base/serie/${target.id}/$s/$e?lang=$lang"
            }
            val html = httpGet(pageUrl, mapOf("Referer" to "$origin/", "User-Agent" to ua)) ?: continue
            val token = moviezTokenRe.find(html)?.groupValues?.get(1)
                ?: moviezFallbackTokRe.find(html)?.groupValues?.get(1)
                ?: continue

            val body = """{"t":${quoteJson(token)}}""".toRequestBody("application/json; charset=utf-8".toMediaType())
            val apiResp = httpPost(
                url = "$origin/api/v2/stream",
                body = body,
                headers = mapOf(
                    "Origin" to origin,
                    "Referer" to "$origin/",
                    "Accept" to "application/json",
                    "User-Agent" to ua
                )
            ) ?: continue

            val obj = runCatching { json.parseToJsonElement(apiResp).jsonObject }.getOrNull() ?: continue
            val hls = obj["hls"]?.jsonPrimitive?.content?.trim().orEmpty()
            val mp4 = obj["mp4"]?.jsonPrimitive?.content?.trim().orEmpty()
            val streamHeaders = mapOf(
                "User-Agent" to ua,
                "Referer" to "$origin/",
                "Origin" to origin
            )
            if (hls.startsWith("http") && seenUrls.add(hls)) {
                results.add(
                    ExtractedStream(
                        url = hls,
                        isHls = true,
                        headers = streamHeaders,
                        label = "Moviez · $langTag (HLS)",
                        hoster = "Moviez HLS",
                        quality = "HD",
                        language = langTag
                    )
                )
            }
            if (mp4.startsWith("http") && seenUrls.add(mp4)) {
                results.add(
                    ExtractedStream(
                        url = mp4,
                        isHls = false,
                        headers = streamHeaders,
                        label = "Moviez · $langTag (MP4)",
                        hoster = "Moviez MP4",
                        quality = "HD",
                        language = langTag
                    )
                )
            }
        }
        return results
    }

    // ==================== NYXORA (srcToken -> sources[] -> hoster extractors) ====================

    private fun extractNyxora(
        target: PlaybackTarget,
        rawBase: String,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> {
        val base = rawBase.trim().trimEnd('/').ifEmpty { DEFAULT_NYXORA_BASE_URL }
        val origin = originOf(base) ?: base
        val pageUrl = if (target.type == "movie") {
            "$base/movie/${target.id}"
        } else {
            val s = target.season.coerceAtLeast(1)
            val e = target.episode.coerceAtLeast(1)
            "$base/tv/${target.id}/$s/$e"
        }

        val html = httpGet(pageUrl, mapOf("Referer" to "$origin/", "User-Agent" to ua)) ?: return emptyList()
        val srcToken = nyxoraTokenRe.find(html)?.groupValues?.get(1) ?: return emptyList()

        val form = if (target.type == "movie") {
            ""
        } else {
            "season=${target.season.coerceAtLeast(1)}&episode=${target.episode.coerceAtLeast(1)}"
        }
        val apiResp = httpPost(
            url = "$origin/embed/source/${target.type}/${target.id}",
            body = form.toRequestBody("application/x-www-form-urlencoded".toMediaType()),
            headers = mapOf(
                "x-src-token" to srcToken,
                "Origin" to origin,
                "Referer" to pageUrl,
                "Accept" to "application/json",
                "User-Agent" to ua
            )
        ) ?: return emptyList()

        val sourcesArr = runCatching {
            json.parseToJsonElement(apiResp).jsonObject["sources"]?.jsonArray
        }.getOrNull() ?: return emptyList()

        val candidates = sourcesArr.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val url = o["url"]?.jsonPrimitive?.content?.trim().orEmpty()
            val player = o["player"]?.jsonPrimitive?.content?.trim()?.lowercase(Locale.US).orEmpty()
            val quality = o["quality"]?.jsonPrimitive?.content?.trim().orEmpty()
            val language = o["language"]?.jsonPrimitive?.content?.trim().orEmpty()
            val label = o["label"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { player }
            if (!url.startsWith("http") || player == "nyxie" || player == "nyxr2") null
            else HosterCandidate(url, player, quality, language, label)
        }.sortedWith(
            compareBy<HosterCandidate> { hosterRank(it.player, it.url) }
                .thenBy { if (it.language.equals(target.lang, true)) 0 else 1 }
        )

        val extracted = mutableListOf<ExtractedStream>()
        val seenUrls = HashSet<String>()
        for (cand in candidates) {
            if (extracted.size >= maxCandidates) break
            val displayHost = prettyHosterName(cand.player, cand.label)
            val stream = runCatching {
                extractByHost(
                    embedUrl = cand.url,
                    playerHint = cand.player,
                    quality = cand.quality,
                    language = cand.language,
                    label = "Nyxora · $displayHost",
                    ua = ua
                )
            }.getOrNull() ?: continue
            if (seenUrls.add(stream.url)) {
                extracted.add(stream)
            }
        }
        return extracted
    }

    private fun prettyHosterName(player: String, rawLabel: String): String {
        val p = player.lowercase(Locale.US)
        return when {
            p.contains("vmoly") || p.contains("vidmoly") -> "Vidmoly"
            p.contains("uqload") -> "Uqload"
            p.contains("lulu") -> "LuluVdo"
            p.contains("filmoon") || p.contains("filemoon") -> "Filemoon"
            p.contains("smoothpre") -> "Smoothpre"
            p.contains("streamwish") -> "StreamWish"
            p.contains("streamhg") -> "StreamHG"
            p.contains("vidhide") -> "VidHide"
            p.contains("sendvid") -> "Sendvid"
            p.contains("sibnet") -> "Sibnet"
            p.contains("voe") -> "Voe"
            p.contains("goodstream") -> "Goodstream"
            p.contains("ddstream") || p.contains("dood") -> "DoodStream"
            p.contains("vidara") -> "Vidara"
            p.contains("sharecloudy") -> "ShareCloudy"
            p.contains("oneupload") -> "OneUpload"
            p.contains("vidzy") -> "Vidzy"
            else -> rawLabel.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }
    }

    // ==================== BLINKFLUX / SWIFTFLOW MP4 (ONYX SwiftFlowExtractor logic) ====================

    private fun extractBlinkFlux(
        target: PlaybackTarget,
        config: StreamConfig,
        ua: String
    ): List<ExtractedStream> {
        val base = config.blinkFluxBaseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_BLINKFLUX_BASE_URL }
        val origin = originOf(base) ?: "https://blinkflux.lol"
        val apiKey = config.blinkFluxApiKey.trim().ifEmpty { DEFAULT_BLINKFLUX_API_KEY }
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val sep = if (base.contains("?")) "&" else "?"
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val isSeries = target.type != "movie"

        val baseCandidates = listOf(origin, "https://blinkflux.lol", "https://swiftflow.lol").distinct()
        val apiBaseFor: (String) -> String = { orig ->
            if (orig == origin && base.contains("index.php")) base else "$orig/api/v1/index.php"
        }

        val out = mutableListOf<ExtractedStream>()
        val seenUrls = HashSet<String>()

        // 1) Fetch /stream JSON first for metadata (language, quality, file size) + multi-source list
        data class SwiftMeta(val url: String, val lang: String, val quality: String, val size: String)
        val streamMetaList = mutableListOf<SwiftMeta>()
        val streamRoutes = if (isSeries) {
            listOf("series/${target.id}/stream&season=$s&episode=$e", "series/${target.id}/$s/$e/stream")
        } else {
            listOf("movies/${target.id}/stream")
        }

        run loop@{
            for (orig in baseCandidates) {
                val apiBase = apiBaseFor(orig)
                val apiSep = if (apiBase.contains("?")) "&" else "?"
                for (rt in streamRoutes) {
                    val streamUrl = "$apiBase${apiSep}route=$rt&api_key=$encodedKey"
                    var body = httpGetSwiftFlow(streamUrl, orig, ua)
                    if (body == null) continue
                    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: continue
                    val dataObj = runCatching { root["data"]?.jsonObject }.getOrNull() ?: root
                    val sources = runCatching { dataObj["sources"]?.jsonArray }.getOrNull()
                    if (sources != null && sources.isNotEmpty()) {
                        for (el in sources) {
                            val so = runCatching { el.jsonObject }.getOrNull() ?: continue
                            val u = so["url"]?.jsonPrimitive?.content?.trim().orEmpty()
                            if (!u.startsWith("http")) continue
                            val lang = so["language"]?.jsonPrimitive?.content?.trim().orEmpty().uppercase(Locale.US)
                            val qual = so["quality"]?.jsonPrimitive?.content?.trim().orEmpty()
                                .takeIf { !it.equals("Unknown", true) && it.isNotBlank() }.orEmpty()
                            val size = so["size"]?.jsonPrimitive?.content?.trim().orEmpty()
                            streamMetaList.add(SwiftMeta(u, lang, qual, size))
                        }
                        if (streamMetaList.isNotEmpty()) return@loop
                    }
                }
            }
        }

        val defaultMeta = streamMetaList.firstOrNull()
        val streamHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "$origin/",
            "Origin" to origin
        )

        // 2) ONYX SwiftFlow parUnlock (player HTML -> ENCRYPTED_PAYLOAD + ENCRYPTED_IV -> POST route=unlock)
        val playerRoute = if (isSeries) "series/${target.id}/player" else "movies/${target.id}/player"
        for (orig in baseCandidates) {
            val apiBase = apiBaseFor(orig)
            val apiSep = if (apiBase.contains("?")) "&" else "?"
            val playerUrl = if (isSeries) {
                "$apiBase${apiSep}route=$playerRoute&season=$s&episode=$e&api_key=$encodedKey"
            } else {
                "$apiBase${apiSep}route=$playerRoute&api_key=$encodedKey"
            }
            val html = httpGet(
                playerUrl,
                mapOf(
                    "Accept" to "text/html,application/xhtml+xml,*/*;q=0.8",
                    "User-Agent" to ua,
                    "Referer" to "$orig/"
                )
            ) ?: continue

            val payload = blinkPayloadRe.find(html)?.groupValues?.get(1)?.replace("\\/", "/")
            val iv = blinkIvRe.find(html)?.groupValues?.get(1)
            var unlockedUrl: String? = null

            if (!payload.isNullOrBlank() && !iv.isNullOrBlank()) {
                val unlockUrl = "$apiBase${apiSep}route=unlock&api_key=$encodedKey"
                val unlockBody = """{"token":"","payload":${quoteJson(payload)},"iv":${quoteJson(iv)}}"""
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val unlockResp = httpPost(
                    url = unlockUrl,
                    body = unlockBody,
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Origin" to orig,
                        "Referer" to "$orig/",
                        "User-Agent" to ua
                    )
                )
                if (!unlockResp.isNullOrBlank()) {
                    val u = runCatching { json.parseToJsonElement(unlockResp).jsonObject["url"]?.jsonPrimitive?.content?.trim() }.getOrNull()
                    if (!u.isNullOrBlank() && u.startsWith("http")) {
                        unlockedUrl = u
                    }
                }
            }

            if (unlockedUrl == null) {
                unlockedUrl = swiftFlowSignedMp4Re.find(html.replace("\\/", "/"))?.value?.let(::cleanUrl)
            }

            if (!unlockedUrl.isNullOrBlank() && seenUrls.add(unlockedUrl)) {
                val lang = defaultMeta?.lang?.ifEmpty { target.lang.uppercase(Locale.US) } ?: target.lang.uppercase(Locale.US)
                val qual = defaultMeta?.quality?.ifEmpty { "HD" } ?: "HD"
                val sizeSuffix = defaultMeta?.size?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                out.add(
                    ExtractedStream(
                        url = unlockedUrl,
                        isHls = isHlsUrl(unlockedUrl),
                        headers = mapOf("User-Agent" to ua, "Referer" to "$orig/", "Origin" to orig),
                        label = "BlinkFlux · $lang$sizeSuffix",
                        hoster = "BlinkFlux",
                        quality = qual,
                        language = lang,
                        usePlatformHttp = true
                    )
                )
                break
            }
        }

        // 3) Also unlock any /stream CDN sources via ONYX PROXYS (falzey.lol / cheksum.lol / movix.dog /api/video_proxy.php)
        for (meta in streamMetaList) {
            val lang = meta.lang.ifEmpty { target.lang.uppercase(Locale.US) }
            val qual = meta.quality.ifEmpty { "HD" }
            val sizeSuffix = meta.size.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""

            if (meta.url.contains("ff=", ignoreCase = true)) {
                if (seenUrls.add(meta.url)) {
                    out.add(
                        ExtractedStream(
                            url = meta.url,
                            isHls = isHlsUrl(meta.url),
                            headers = streamHeaders,
                            label = "BlinkFlux · $lang$sizeSuffix",
                            hoster = "BlinkFlux",
                            quality = qual,
                            language = lang,
                            usePlatformHttp = true
                        )
                    )
                }
                continue
            }

            val parsed = meta.url.toHttpUrlOrNull()
            if (parsed != null) {
                val encFile = URLEncoder.encode(parsed.encodedPath, "UTF-8")
                val encCdn = URLEncoder.encode(parsed.host, "UTF-8")
                var resolvedViaProxy: String? = null
                for (proxyOrigin in swiftFlowProxies) {
                    val proxyEndpoint = "$proxyOrigin/api/video_proxy.php?file=$encFile&cdn=$encCdn"
                    val candidate = resolveProxyLocationOrBody(proxyEndpoint, origin, ua)
                    if (!candidate.isNullOrBlank()) {
                        resolvedViaProxy = candidate
                        break
                    }
                }
                if (!resolvedViaProxy.isNullOrBlank() && seenUrls.add(resolvedViaProxy)) {
                    out.add(
                        ExtractedStream(
                            url = resolvedViaProxy,
                            isHls = isHlsUrl(resolvedViaProxy),
                            headers = streamHeaders,
                            label = if (out.isEmpty()) "BlinkFlux · $lang$sizeSuffix" else "BlinkFlux Proxy · $lang$sizeSuffix",
                            hoster = "BlinkFlux",
                            quality = qual,
                            language = lang,
                            usePlatformHttp = true
                        )
                    )
                }
            }
        }

        return out
    }

    private fun httpGetSwiftFlow(url: String, origin: String, ua: String): String? {
        val hdrs = mapOf(
            "Accept" to "application/json",
            "Referer" to "$origin/",
            "Origin" to origin,
            "User-Agent" to ua
        )
        for (attempt in 0..1) {
            val res = runCatching {
                val b = Request.Builder().url(url)
                hdrs.forEach { (k, v) -> b.header(k, v) }
                okHttpClient.newCall(b.build()).execute().use { resp ->
                    if (resp.code == 429 && attempt == 0) {
                        val waitSec = resp.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1L, 3L) ?: 1L
                        return@use Pair(429, waitSec.toString())
                    }
                    if (!resp.isSuccessful) Pair(resp.code, "") else Pair(resp.code, resp.body?.string().orEmpty())
                }
            }.getOrNull() ?: return null
            if (res.first == 429 && attempt == 0) {
                runCatching { Thread.sleep((res.second.toLongOrNull() ?: 1L) * 1000L) }
                continue
            }
            if (res.first in 200..299 && res.second.isNotBlank()) return res.second
            return null
        }
        return null
    }

    private fun resolveProxyLocationOrBody(proxyUrl: String, origin: String, ua: String): String? = runCatching {
        val req = Request.Builder()
            .url(proxyUrl)
            .header("User-Agent", ua)
            .header("Referer", "$origin/")
            .header("Origin", origin)
            .header("Range", "bytes=0-15")
            .build()
        noRedirectClient.newCall(req).execute().use { resp ->
            val loc = resp.header("Location")?.trim().orEmpty()
            if (loc.startsWith("http") && (loc.contains("ff=", true) || loc.contains(".mp4", true) || loc.contains(".m3u8", true))) {
                return@use loc
            }
            if (resp.isSuccessful) {
                val body = resp.body?.string().orEmpty()
                val m = swiftFlowSignedMp4Re.find(body.replace("\\/", "/"))?.value
                if (!m.isNullOrBlank()) return@use cleanUrl(m)
            }
            null
        }
    }.getOrNull()

    // ==================== HOSTER EXTRACTORS (Vidmoly, Uqload, Filemoon, Voe, Dood, etc.) ====================

    fun extractByHost(
        embedUrl: String,
        playerHint: String = "",
        quality: String = "",
        language: String = "",
        label: String = "",
        ua: String = DESKTOP_UA
    ): ExtractedStream? {
        val origin = originOf(embedUrl) ?: return null
        val host = embedUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        val key = "$playerHint $host"

        val baseHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "$origin/",
            "Origin" to origin,
            "Accept" to "text/html,application/xhtml+xml,*/*;q=0.8"
        )

        // 1) Dood / Playmogo special flow (/pass_md5/ + token)
        if (key.contains("dood") || key.contains("playmogo") || key.contains("ddstream")) {
            val html = httpGet(embedUrl, baseHeaders)
            if (html != null) {
                val passPath = passMd5Re.find(html)?.value
                if (passPath != null) {
                    val token = passPath.substringAfterLast("/")
                    val prefix = httpGet("$origin$passPath", mapOf("Referer" to embedUrl, "User-Agent" to ua))
                    if (!prefix.isNullOrBlank() && prefix.startsWith("http")) {
                        val direct = prefix.trim() + randomAlphaNum(10) + "?token=$token&expiry=${System.currentTimeMillis()}"
                        return ExtractedStream(
                            url = direct,
                            isHls = false,
                            headers = mapOf("User-Agent" to ua, "Referer" to "$origin/"),
                            label = label.ifEmpty { "Dood" },
                            hoster = "Dood",
                            quality = quality,
                            language = language
                        )
                    }
                }
            }
        }

        // 2) Fetch embed HTML
        var html = httpGet(embedUrl, baseHeaders) ?: return null
        var activeOrigin = origin
        var activeReferer = embedUrl

        // 3) Voe / redirect wrapper
        if (key.contains("voe")) {
            val redir = voeRedirectRe.find(html)?.groupValues?.get(1)
            if (redir != null) {
                val nextOrigin = originOf(redir) ?: origin
                html = httpGet(redir, mapOf("User-Agent" to ua, "Referer" to embedUrl)) ?: return null
                activeOrigin = nextOrigin
                activeReferer = redir
            }
            // Voe base64-encoded hls/mp4 JSON fallback
            Regex("""['"]([A-Za-z0-9+/=]{40,})['"]""").findAll(html).forEach { m ->
                val decoded = runCatching {
                    String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
                }.getOrNull().orEmpty()
                if (decoded.contains(".m3u8") || decoded.contains(".mp4")) {
                    val u = findBestVideoUrl(decoded)
                    if (u != null) {
                        return ExtractedStream(
                            url = u,
                            isHls = isHlsUrl(u),
                            headers = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/", "Origin" to activeOrigin),
                            label = label.ifEmpty { "Voe" },
                            hoster = "Voe",
                            quality = quality,
                            language = language
                        )
                    }
                }
            }
        }

        // 4) Sibnet direct mp4 regex
        if (key.contains("sibnet")) {
            val rel = sibnetSrcRe.find(html)?.groupValues?.get(1)
            if (!rel.isNullOrBlank()) {
                val full = if (rel.startsWith("http")) rel else "$activeOrigin$rel"
                return ExtractedStream(
                    url = full,
                    isHls = isHlsUrl(full),
                    headers = mapOf("User-Agent" to ua, "Referer" to activeReferer),
                    label = label.ifEmpty { "Sibnet" },
                    hoster = "Sibnet",
                    quality = quality,
                    language = language
                )
            }
        }

        // 5) Direct HTML scan (works directly on Vidmoly, Sendvid, many embeds)
        var best = findBestVideoUrl(html)

        // 6) Unpack Dean Edwards packed JS blocks (Uqload, Filemoon, StreamWish, LuluVdo, Smoothpre, etc.)
        if (best == null) {
            val unpacked = unpackAllJsPacked(html)
            if (unpacked.isNotEmpty()) {
                best = findBestVideoUrl(unpacked)
            }
        }

        if (best == null) return null

        val streamHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "$activeOrigin/",
            "Origin" to activeOrigin
        )
        // Quick lightweight probe to skip dead streams / expired tokens
        if (!probeStream(best, streamHeaders)) {
            // Retry without Origin header (some CDNs reject Origin)
            val noOrigin = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/")
            if (!probeStream(best, noOrigin)) return null
            return ExtractedStream(
                url = best,
                isHls = isHlsUrl(best),
                headers = noOrigin,
                label = label.ifEmpty { host },
                hoster = playerHint.ifEmpty { host },
                quality = quality,
                language = language
            )
        }

        return ExtractedStream(
            url = best,
            isHls = isHlsUrl(best),
            headers = streamHeaders,
            label = label.ifEmpty { host },
            hoster = playerHint.ifEmpty { host },
            quality = quality,
            language = language
        )
    }

    // ==================== DEAN EDWARDS JS UNPACKER ====================

    fun unpackAllJsPacked(html: String): String {
        val sb = StringBuilder()
        packedBlockRe.findAll(html).forEach { m ->
            val payload = m.groupValues[1].replace("\\'", "'").replace("\\\\", "\\")
            val radix = m.groupValues[2].toIntOrNull() ?: return@forEach
            val count = m.groupValues[3].toIntOrNull() ?: return@forEach
            val keywords = m.groupValues[4].split('|')
            if (radix !in 2..62 || count <= 0 || keywords.isEmpty()) return@forEach
            val unpacked = runCatching { unpackSingle(payload, radix, count, keywords) }.getOrNull()
            if (!unpacked.isNullOrBlank()) {
                sb.append(unpacked).append('\n')
            }
        }
        return sb.toString()
    }

    private fun unpackSingle(payload: String, radix: Int, count: Int, keywords: List<String>): String {
        val dict = HashMap<String, String>(count)
        for (i in 0 until count) {
            val token = encodeBase(i, radix)
            val word = keywords.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: token
            dict[token] = word
        }
        return Regex("\\b[0-9a-zA-Z]+\\b").replace(payload) { m ->
            dict[m.value] ?: m.value
        }
    }

    private const val BASE62 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

    private fun encodeBase(num: Int, radix: Int): String {
        if (num == 0) return "0"
        var n = num
        val sb = StringBuilder()
        while (n > 0) {
            sb.append(BASE62[n % radix])
            n /= radix
        }
        return sb.reverse().toString()
    }

    // ==================== HELPERS ====================

    private fun findBestVideoUrl(text: String): String? {
        val candidates = mutableListOf<String>()
        val normalized = text.replace("\\/", "/")

        fileFieldRe.findAll(normalized).forEach { candidates.add(cleanUrl(it.groupValues[1])) }
        m3u8UrlRe.findAll(normalized).forEach { candidates.add(cleanUrl(it.value)) }
        mp4UrlRe.findAll(normalized).forEach { candidates.add(cleanUrl(it.value)) }

        val valid = candidates
            .distinct()
            .filter { isUsefulVideoUrl(it) }

        return valid.firstOrNull { isHlsUrl(it) && it.contains("master", true) }
            ?: valid.firstOrNull { isHlsUrl(it) }
            ?: valid.firstOrNull()
    }

    private fun isUsefulVideoUrl(url: String): Boolean {
        val low = url.lowercase(Locale.US)
        if (!low.startsWith("http://") && !low.startsWith("https://")) return false
        if (badUrlHints.any { low.contains(it) }) return false
        val path = low.substringBefore('?')
        return path.endsWith(".m3u8") || path.endsWith(".mp4") || path.contains("master.m3u8")
    }

    private fun isHlsUrl(url: String): Boolean {
        val low = url.lowercase(Locale.US)
        return low.contains(".m3u8") || low.contains("master") || low.contains("playlist")
    }

    private fun cleanUrl(raw: String): String =
        raw.trim().replace("&amp;", "&").trimEnd('\\', '"', '\'', ',', ';', ')')

    private fun hosterRank(player: String, url: String): Int {
        val h = url.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        val combined = "$player $h"
        val idx = priorityOrder.indexOfFirst { combined.contains(it) }
        return if (idx >= 0) idx else 99
    }

    private fun originOf(url: String): String? {
        val u = url.toHttpUrlOrNull() ?: return null
        val port = if ((u.scheme == "http" && u.port != 80) || (u.scheme == "https" && u.port != 443)) ":${u.port}" else ""
        return "${u.scheme}://${u.host}$port"
    }

    private fun httpGet(url: String, headers: Map<String, String>): String? = runCatching {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun httpPost(url: String, body: okhttp3.RequestBody, headers: Map<String, String>): String? = runCatching {
        val b = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun probeStream(url: String, headers: Map<String, String>): Boolean = runCatching {
        val b = Request.Builder().url(url).header("Range", "bytes=0-1024")
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp ->
            resp.code in 200..299 || resp.code == 206
        }
    }.getOrDefault(false)

    private fun quoteJson(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun randomAlphaNum(len: Int): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return buildString(len) {
            repeat(len) { append(chars[(Math.random() * chars.length).toInt().coerceIn(0, chars.lastIndex)]) }
        }
    }
}
