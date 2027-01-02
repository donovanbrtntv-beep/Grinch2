package fr.grinchtv.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.URLEncoder
import java.text.Normalizer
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
            return runCatching { Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
        }
        val now = System.currentTimeMillis()
        cache[key]?.let { if (it.expiresAt > now && it.addrs.isNotEmpty()) return it.addrs }

        // Try system DNS first
        val systemResult = runCatching { Dns.SYSTEM.lookup(hostname) }
            .getOrNull()
            ?.sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
        if (!systemResult.isNullOrEmpty() && !looksBlockedIp(systemResult)) {
            cache[key] = CacheEntry(systemResult, now + 5 * 60_000L)
            return systemResult
        }

        val dohResult = runCatching { resolveViaDoh(key) }.getOrDefault(emptyList())
        if (dohResult.isNotEmpty()) {
            cache[key] = CacheEntry(dohResult, now + 10 * 60_000L)
            return dohResult
        }

        val fallback = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
        if (fallback.isNotEmpty()) {
            cache[key] = CacheEntry(fallback, now + 2 * 60_000L)
            return fallback
        }
        return systemResult ?: listOf(InetAddress.getByName("127.0.0.1"))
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

    private data class HlsSignParams(val s: String, val e: String, val i: String)

    private val vidzySignByHost = ConcurrentHashMap<String, HlsSignParams>()

    @Volatile
    private var cachedMovixApiBase: String = "https://api.movix.taxi"

    @Volatile
    private var cachedFsMirror: String = "https://fs2.site"

    @Volatile
    private var cachedFsMirrorFetchedAt: Long = 0L

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(GrinchDohDns)
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url
                val path = url.encodedPath
                if ((path.contains("/hls/") || path.contains("/hls-vod-") || path.contains("/vodmaster-")) &&
                    url.queryParameter("s") == null
                ) {
                    val sign = vidzySignByHost[url.host.lowercase(Locale.US)]
                    if (sign != null) {
                        val b = url.newBuilder()
                            .addQueryParameter("s", sign.s)
                            .addQueryParameter("e", sign.e)
                        if (sign.i.isNotBlank()) {
                            b.addQueryParameter("i", sign.i)
                        }
                        return@addInterceptor chain.proceed(req.newBuilder().url(b.build()).build())
                    }
                }
                chain.proceed(req)
            }
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val priorityOrder = listOf(
        "purstream", "direct", "blinkflux", "swiftflow",
        "vidara", "vidzy",
        "vmoly", "vidmoly",
        "uqload",
        "voe",
        "mixdrop", "mixdroop", "miixdrop", "mxdrop",
        "lumacdn",
        "lulu", "lulustream", "luluvdo",
        "filmoon", "filemoon", "filmonn", "bysebuho", "byse",
        "smoothpre", "streamwish", "streamhg", "vidhide", "morencius", "hanerix",
        "vidoza", "videzz", "veev",
        "seekplayer", "superplayer", "turboembed", "embedorigin",
        "sendvid", "sibnet", "goodstream",
        "ddstream", "dood", "playmogo", "ds2play", "d000d", "d0000d",
        "trakx", "coflix", "upn", "frstream", "anonmp4",
        "zenitude", "ofbax", "my3cloud", "dr0pstream", "tapirov", "astra",
        "sharecloudy", "oneupload"
    )

    private val badUrlHints = listOf(
        "doubleclick", "googlesyndication", "popads", "adsterra", "monetag",
        "propellerads", "analytics", "favicon", "trailer", "preview",
        "sample", "sprite", ".vtt", ".srt", ".jpg", ".jpeg", ".png", ".webp",
        ".gif", ".svg", ".css", ".js", ".woff", "test-videos.co.uk",
        "bigbuckbunny", "big_buck_bunny", "/troll/", "commondatastorage.googleapis.com"
    )

    private val vidaraHosts = listOf(
        "vidara.", "ykfrtza.com", "h308sa.com", "viewdara.com", "ano.cx",
        "bufsao.com", "vidaraa.", "vidvara.", "vidar.cc", "gaqghe.com"
    )

    private val voeHosts = listOf(
        "voe.", "michelewrongrise.com", "sxlzbz.com",
        "brittanytotalunder.com", "sandratableother.com", "jilliandescribecompany.com",
        "lauradaydo.com", "dianaavoidthey.com", "lancewhosedifficult.com", "juliewomanwish.com",
        "jessicachoosemake.com", "rebeccacostthousand.com", "bryantenunder.com", "jessicayeahcatch.com",
        "johnbeyondnation.com", "rebeccapracticeloss.com", "richardquestionbuilding.com", "jamesbornmain.com",
        "mikaylaarealike.com", "christopheruntilpoint.com", "walterprettytheir.com", "crystaltreatmenteast.com",
        "jefferycontrolmodel.com", "marissasharecareer.com", "ralphysuccessfull.org", "charlestoughrace.com",
        "timmaybealready.com", "maryspecialwatch.com"
    )

    private val mixdropHosts = listOf(
        "mixdrop", "mixdroop", "miixdrop", "mxdrop"
    )

    private val skipEmbedHints = listOf(
        "nyxie", "nyxr2", "netu.", "waaw.", "evoload.", "hqq.", "fsvid."
    )

    private val m3u8UrlRe = Regex("""(?:https?:)?//[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
    private val mp4UrlRe = Regex("""(?:https?:)?//[^\s"'<>\\]+\.mp4[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
    private val fileFieldRe = Regex("""(?:file|src|hls\d*|source|url|streaming_url|wurl)\s*["']?\s*[:=]\s*["']((?:https?:)?//[^"']+(?:\.m3u8|\.mp4|/hls/|/master|/playlist|mime=video)[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val mdCoreWurlRe = Regex("""MDCore\.wurl\s*=\s*["']((?:https?:)?//[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val htmlSourceSrcRe = Regex("""<source[^>]+src\s*=\s*["']((?:https?:)?//[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val iframeSrcRe = Regex("""<iframe[^>]+(?:data-src|src)\s*=\s*["']((?:https?:)?//[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val anyIframeSrcRe = Regex("""<iframe[^>]+(?:data-src|src)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val frembedApiStreamRe = Regex("""/api/stream\?[^"'<>\s\\]+""", RegexOption.IGNORE_CASE)
    private val frembedServerIdRe = Regex("""(?:server\s*[=:]\s*["']?|["']?id["']?\s*[:=]\s*["']?)(id:\d+)""", RegexOption.IGNORE_CASE)
    private val dataLinkAttrRe = Regex("""data-(?:link|url|embed|src|player)\s*=\s*["']((?:https?:)?//[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val metaRefreshRe = Regex("""<meta[^>]+http-equiv\s*=\s*["']refresh["'][^>]+content\s*=\s*["'][^"']*url\s*=\s*([^"'\s>]+)""", RegexOption.IGNORE_CASE)
    private val atobCallRe = Regex("""atob\(\s*["']([A-Za-z0-9+/=]{24,})["']\s*\)""", RegexOption.IGNORE_CASE)
    private val moviezTokenRe = Regex("window\\.P2\\s*=\\s*\\{[^}]*\"t\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val moviezFallbackTokRe = Regex("\"t\"\\s*:\\s*\"([A-Za-z0-9_.\\-=+/]{20,})\"")
    private val nyxoraTokenRe = Regex("""srcToken\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
    private val packedBlockRe = Regex(
        """eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?\}\('((?:\\'|[^'])*)',\s*(\d+),\s*(\d+),\s*'((?:\\'|[^'])*)'\.split\('\|'\)""",
        RegexOption.IGNORE_CASE
    )
    private val voeRedirectRe = Regex("""(?:window\.)?(?:top\.)?location(?:\.href)?\s*=\s*['"]((?:https?:)?//[^'"]+)['"]""", RegexOption.IGNORE_CASE)
    private val voeReplaceRe = Regex("""location\.replace\(\s*['"]((?:https?:)?//[^'"]+)['"]\s*\)""", RegexOption.IGNORE_CASE)
    private val voeJsonScriptRe = Regex("""<script[^>]*type\s*=\s*["']application/json["'][^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
    private val vidzyTokRe = Regex("""var\s+TOK\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val vidzyExpRe = Regex("""EXP\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val vidzyIbRe = Regex("""IB\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val vidzySrcRe = Regex("""\bSRC\s*=\s*["']([^"']+)["']""")
    private val sibnetSrcRe = Regex("""player\.src\(\[\{\s*src:\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val passMd5Re = Regex("""/pass_md5/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val blinkPayloadRe = Regex("""ENCRYPTED_PAYLOAD\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val blinkIvRe = Regex("""ENCRYPTED_IV\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val swiftFlowSignedMp4Re = Regex("""https?://[^\s"'<>\\]+\.mp4\?[^\s"'<>\\]*ff=[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val fsMirrorRe = Regex("""FS_MIRROR\s*=\s*["']([^"']+)["']""")
    private val fsAjaxMovieRe = Regex("""onclick\s*=\s*["']location\.href\s*=\s*'([^']+)'["'][\s\S]{0,600}?class\s*=\s*['"]search-title['"][^>]*>([^<]+)""", RegexOption.IGNORE_CASE)
    private val fsAjaxSeriesRe = Regex("""data-seasons\s*=\s*['"]([^'"]+)['"][\s\S]{0,700}?class\s*=\s*['"]search-title['"][^>]*>([^<]+)""", RegexOption.IGNORE_CASE)

    private val swiftFlowProxies = listOf(
        "https://falzey.lol",
        "https://cheksum.lol",
        "https://movix.dog"
    )

    private val movixApiBases = listOf(
        "https://api.movix.taxi",
        "https://api.movix.fun"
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
        maxCandidates: Int = 50
    ): List<ExtractedStream> = withContext(Dispatchers.IO) {
        when (source) {
            PlayerSource.MOVIEZ -> extractMoviez(target, config.moviezBaseUrl, userAgent)
            PlayerSource.NYXORA -> extractNyxora(target, config.nyxoraBaseUrl, userAgent, maxCandidates)
            PlayerSource.BLINKFLUX -> extractBlinkFlux(target, config, userAgent)
            PlayerSource.MOVIX -> extractMovix(target, userAgent, maxCandidates)
            PlayerSource.WIFLIX -> extractWiflix(target, userAgent, maxCandidates)
            PlayerSource.FRENCHSTREAM -> extractFrenchStream(target, userAgent, maxCandidates)
            PlayerSource.FREMBED -> extractFrembed(target, userAgent, maxCandidates)
            PlayerSource.WAVEWATCH -> extractWaveWatch(target, userAgent, maxCandidates)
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

    private suspend fun extractNyxora(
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
            val url = normalizeCandidateUrl(o["url"]?.jsonPrimitive?.content.orEmpty())
            val player = o["player"]?.jsonPrimitive?.content?.trim()?.lowercase(Locale.US).orEmpty()
            val quality = o["quality"]?.jsonPrimitive?.content?.trim().orEmpty()
            val language = o["language"]?.jsonPrimitive?.content?.trim().orEmpty()
            val label = o["label"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { player }
            if (!url.startsWith("http") || player == "nyxie" || player == "nyxr2") null
            else HosterCandidate(url, player, quality, normalizeLangLabel(language, target.lang), label)
        }

        return extractCandidatesParallel(
            candidates = candidates,
            prefix = "Nyxora",
            preferredLang = target.lang,
            ua = ua,
            maxCandidates = maxCandidates
        )
    }

    private fun prettyHosterName(player: String, rawLabel: String, url: String = ""): String {
        val h = url.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        val p = "${player.lowercase(Locale.US)} ${rawLabel.lowercase(Locale.US)} $h"
        return when {
            p.contains("purstream") -> "Purstream"
            p.contains("blinkflux") || p.contains("swiftflow") -> "BlinkFlux"
            p.contains("vmoly") || p.contains("vidmoly") -> "Vidmoly"
            p.contains("uqload") -> "Uqload"
            p.contains("mixdrop") || p.contains("mixdroop") || p.contains("miixdrop") || p.contains("mxdrop") -> "MixDrop"
            p.contains("lulustream") || p.contains("luluvdo") || p.contains("lulu") -> "LuluStream"
            p.contains("lumacdn") -> "LumaCDN"
            p.contains("bysebuho") || p.contains("byse") -> "ByseBuho"
            p.contains("filmoon") || p.contains("filemoon") || p.contains("filmonn") -> "Filemoon"
            p.contains("morencius") -> "Morencius"
            p.contains("hanerix") -> "Hanerix"
            p.contains("smoothpre") -> "Smoothpre"
            p.contains("streamwish") -> "StreamWish"
            p.contains("streamhg") -> "StreamHG"
            p.contains("vidhide") -> "VidHide"
            p.contains("vidoza") || p.contains("videzz") -> "Vidoza"
            p.contains("veev") -> "Veev"
            p.contains("trakx") -> "Trakx"
            p.contains("coflix") || p.contains("upn.") -> "Coflix"
            p.contains("seekplayer") -> "SeekPlayer"
            p.contains("superplayer") -> "SuperPlayer"
            p.contains("turboembed") -> "TurboEmbed"
            p.contains("embedorigin") -> "EmbedOrigin"
            p.contains("zenitude") -> "Zenitude"
            p.contains("ofbax") -> "Ofbax"
            p.contains("my3cloud") -> "My3Cloud"
            p.contains("dr0pstream") -> "Dr0pStream"
            p.contains("frstream") -> "FRStream"
            p.contains("anonmp4") -> "AnonMP4"
            p.contains("tapirov") -> "Tapirov"
            p.contains("astra") -> "Astra"
            p.contains("frembed") -> "Frembed"
            p.contains("sendvid") -> "Sendvid"
            p.contains("sibnet") -> "Sibnet"
            p.contains("voe") || voeHosts.any { p.contains(it) } -> "VOE"
            p.contains("goodstream") -> "Goodstream"
            p.contains("ddstream") || p.contains("dood") || p.contains("playmogo") || p.contains("ds2play") || p.contains("d000") -> "DoodStream"
            p.contains("vidara") || vidaraHosts.any { p.contains(it) } -> "Vidara"
            p.contains("sharecloudy") -> "ShareCloudy"
            p.contains("oneupload") -> "OneUpload"
            p.contains("vidzy") -> "Vidzy"
            else -> rawLabel.trim()
                .ifBlank { h.removePrefix("www.").substringBefore('.') }
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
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

    // ==================== MOVIX (Purstream HLS + Curated Links + TMDB Aggregator) ====================

    private fun fetchMovixApi(path: String, ua: String): String? {
        val orderedBases = listOf(cachedMovixApiBase) + movixApiBases.filter { it != cachedMovixApiBase }
        for (base in orderedBases) {
            val origin = base.replace("https://api.", "https://")
            val body = httpGet(
                url = "$base/$path",
                headers = mapOf(
                    "Origin" to origin,
                    "Referer" to "$origin/",
                    "Accept" to "application/json, text/plain, */*",
                    "User-Agent" to ua
                )
            )
            if (!body.isNullOrBlank() && body.trimStart().startsWith("{")) {
                cachedMovixApiBase = base
                return body
            }
        }
        return null
    }

    private suspend fun extractMovix(
        target: PlaybackTarget,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> = coroutineScope {
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val directStreams = mutableListOf<ExtractedStream>()
        val embedCandidates = mutableListOf<HosterCandidate>()
        val seenUrls = HashSet<String>()

        val purstreamDef = if (target.type == "movie") {
            async(Dispatchers.IO) { fetchMovixApi("api/purstream/movie/${target.id}/stream", ua) }
        } else null
        val linksDef = async(Dispatchers.IO) {
            val p = if (target.type == "movie") "api/links/movie/${target.id}" else "api/links/tv/${target.id}"
            fetchMovixApi(p, ua)
        }
        val tmdbDef = async(Dispatchers.IO) {
            val p = if (target.type == "movie") "api/tmdb/movie/${target.id}" else "api/tmdb/tv/${target.id}?season=$s&episode=$e"
            fetchMovixApi(p, ua)
        }

        // 1) Purstream direct HLS
        purstreamDef?.await()?.let { raw ->
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val sources = root?.get("sources") as? JsonArray
            sources?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val u = (obj["url"] as? JsonPrimitive)?.content?.trim().orEmpty()
                val nm = (obj["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                val fmt = (obj["format"] as? JsonPrimitive)?.content?.trim().orEmpty()
                if (u.startsWith("http") && seenUrls.add(u)) {
                    directStreams.add(
                        ExtractedStream(
                            url = u,
                            isHls = fmt.equals("m3u8", true) || isHlsUrl(u),
                            headers = mapOf("User-Agent" to ua, "Referer" to "https://purstream.store/"),
                            label = if (nm.isNotBlank()) "Movix · Purstream ($nm)" else "Movix · Purstream",
                            hoster = "Purstream",
                            quality = if (nm.contains("1080")) "1080p" else if (nm.contains("720")) "720p" else "HD",
                            language = if (nm.contains("MULTI", true)) "MULTI" else "VF"
                        )
                    )
                }
            }
        }

        // 2) Curated links (/api/links)
        linksDef.await()?.let { raw ->
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val rawLinks = mutableListOf<Triple<String, String, String>>()
            fun collectLinkElement(item: kotlinx.serialization.json.JsonElement, fallbackLang: String) {
                when (item) {
                    is JsonPrimitive -> {
                        val u = normalizeCandidateUrl(item.content)
                        if (u.startsWith("http")) rawLinks.add(Triple(u, "HD", fallbackLang))
                    }
                    is JsonObject -> {
                        val u = normalizeCandidateUrl(
                            (item["decoded_url"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                                ?: (item["url"] as? JsonPrimitive)?.content
                                ?: (item["link"] as? JsonPrimitive)?.content
                                ?: (item["src"] as? JsonPrimitive)?.content.orEmpty()
                        )
                        val q = (item["quality"] as? JsonPrimitive)?.content?.trim().orEmpty().ifBlank { "HD" }
                        val l = normalizeLangLabel(
                            (item["language"] as? JsonPrimitive)?.content
                                ?: (item["lang"] as? JsonPrimitive)?.content.orEmpty(),
                            fallbackLang
                        )
                        if (u.startsWith("http")) rawLinks.add(Triple(u, q, l))
                    }
                    else -> {}
                }
            }
            if (target.type == "movie") {
                val dataObj = root?.get("data") as? JsonObject
                (dataObj?.get("links") as? JsonArray)?.forEach { collectLinkElement(it, target.lang.uppercase(Locale.US)) }
                (root?.get("links") as? JsonArray)?.forEach { collectLinkElement(it, target.lang.uppercase(Locale.US)) }
            } else {
                (root?.get("data") as? JsonArray)?.forEach { epEl ->
                    val epObj = epEl as? JsonObject ?: return@forEach
                    val sn = (epObj["season_number"] as? JsonPrimitive)?.content?.toIntOrNull()
                    val en = (epObj["episode_number"] as? JsonPrimitive)?.content?.toIntOrNull()
                    if (sn == s && en == e) {
                        (epObj["links"] as? JsonArray)?.forEach { collectLinkElement(it, target.lang.uppercase(Locale.US)) }
                    }
                }
            }
            for ((u, qual, lang) in rawLinks) {
                if (!u.startsWith("http") || !seenUrls.add(u)) continue
                if (isUsefulVideoUrl(u)) {
                    directStreams.add(
                        ExtractedStream(
                            url = u,
                            isHls = isHlsUrl(u),
                            headers = mapOf("User-Agent" to ua, "Referer" to "https://movix.taxi/"),
                            label = "Movix · Direct ($lang)",
                            hoster = "Direct",
                            quality = qual,
                            language = lang
                        )
                    )
                } else {
                    val host = u.toHttpUrlOrNull()?.host.orEmpty()
                    embedCandidates.add(HosterCandidate(u, host, qual, lang, host))
                }
            }
        }

        // 3) TMDB aggregator (/api/tmdb)
        tmdbDef.await()?.let { raw ->
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val playerLinks = if (target.type == "movie") {
                root?.get("player_links") as? JsonArray
            } else {
                (root?.get("current_episode") as? JsonObject)?.get("player_links") as? JsonArray
            }
            playerLinks?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val u = normalizeCandidateUrl(
                    (obj["decoded_url"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotBlank() }
                        ?: (obj["url"] as? JsonPrimitive)?.content?.trim()
                        ?: (obj["link"] as? JsonPrimitive)?.content?.trim()
                        ?: (obj["src"] as? JsonPrimitive)?.content?.trim().orEmpty()
                )
                if (!u.startsWith("http") || !seenUrls.add(u)) return@forEach
                val qual = (obj["quality"] as? JsonPrimitive)?.content?.trim().orEmpty()
                val langRaw = (obj["language"] as? JsonPrimitive)?.content?.trim()
                    ?: (obj["lang"] as? JsonPrimitive)?.content?.trim().orEmpty()
                val normLang = normalizeLangLabel(langRaw, target.lang)
                val playerHint = (obj["player"] as? JsonPrimitive)?.content?.trim()
                    ?: (obj["hoster"] as? JsonPrimitive)?.content?.trim()
                    ?: (obj["name"] as? JsonPrimitive)?.content?.trim()
                    ?: u.toHttpUrlOrNull()?.host.orEmpty()
                if (isUsefulVideoUrl(u)) {
                    directStreams.add(
                        ExtractedStream(
                            url = u,
                            isHls = isHlsUrl(u),
                            headers = mapOf("User-Agent" to ua, "Referer" to "https://movix.taxi/"),
                            label = "Movix · Direct ($normLang)",
                            hoster = "Direct",
                            quality = qual.ifBlank { "HD" },
                            language = normLang
                        )
                    )
                } else {
                    val host = u.toHttpUrlOrNull()?.host.orEmpty()
                    embedCandidates.add(HosterCandidate(u, playerHint, qual, normLang, host.ifBlank { playerHint }))
                }
            }
            // Recursive fallback scan for any other nested link arrays/objects (players, sources, embeds, vf/vostfr, etc.)
            if (root != null) {
                scanJsonForEmbedUrls(root, target.lang.uppercase(Locale.US)) { foundUrl, keyHint, langHint ->
                    if (!seenUrls.add(foundUrl)) return@scanJsonForEmbedUrls
                    if (isUsefulVideoUrl(foundUrl)) {
                        directStreams.add(
                            ExtractedStream(
                                url = foundUrl,
                                isHls = isHlsUrl(foundUrl),
                                headers = mapOf("User-Agent" to ua, "Referer" to "https://movix.taxi/"),
                                label = "Movix · Direct ($langHint)",
                                hoster = "Direct",
                                quality = "HD",
                                language = langHint
                            )
                        )
                    } else {
                        val host = foundUrl.toHttpUrlOrNull()?.host.orEmpty()
                        embedCandidates.add(HosterCandidate(foundUrl, keyHint.ifBlank { host }, "HD", langHint, host.ifBlank { keyHint }))
                    }
                }
            }
        }

        // Also run recursive scan on /api/links JSON in case links sit under non-standard keys
        linksDef.await()?.let { raw ->
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return@let
            if (target.type == "movie") {
                scanJsonForEmbedUrls(root, target.lang.uppercase(Locale.US)) { foundUrl, keyHint, langHint ->
                    if (!seenUrls.add(foundUrl)) return@scanJsonForEmbedUrls
                    if (isUsefulVideoUrl(foundUrl)) {
                        directStreams.add(
                            ExtractedStream(
                                url = foundUrl,
                                isHls = isHlsUrl(foundUrl),
                                headers = mapOf("User-Agent" to ua, "Referer" to "https://movix.taxi/"),
                                label = "Movix · Direct ($langHint)",
                                hoster = "Direct",
                                quality = "HD",
                                language = langHint
                            )
                        )
                    } else {
                        val host = foundUrl.toHttpUrlOrNull()?.host.orEmpty()
                        embedCandidates.add(HosterCandidate(foundUrl, keyHint.ifBlank { host }, "HD", langHint, host.ifBlank { keyHint }))
                    }
                }
            }
        }

        val extractedEmbeds = extractCandidatesParallel(
            candidates = embedCandidates,
            prefix = "Movix",
            preferredLang = target.lang,
            ua = ua,
            maxCandidates = (maxCandidates - directStreams.size).coerceAtLeast(24)
        )
        (directStreams + extractedEmbeds).distinctBy { it.url }.take(maxCandidates)
    }

    // ==================== WIFLIX / FLEMMIX (via Movix Wiflix endpoint -> Vidara/VOE/Uqload) ====================

    private suspend fun extractWiflix(
        target: PlaybackTarget,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> {
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val path = if (target.type == "movie") "api/wiflix/movie/${target.id}" else "api/wiflix/tv/${target.id}/$s"
        val raw = fetchMovixApi(path, ua) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyList()
        if ((root["success"] as? JsonPrimitive)?.content == "false") return emptyList()

        val playersObj: JsonObject? = if (target.type == "movie") {
            root["players"] as? JsonObject
        } else {
            (root["episodes"] as? JsonObject)?.get(e.toString()) as? JsonObject
        }
        if (playersObj == null) return emptyList()

        val candidates = mutableListOf<HosterCandidate>()
        val seenUrls = HashSet<String>()
        for ((langKey, arrEl) in playersObj) {
            val arr = arrEl as? JsonArray ?: continue
            val normLang = normalizeLangLabel(langKey, target.lang)
            for (el in arr) {
                val o = el as? JsonObject ?: continue
                val u = (o["url"] as? JsonPrimitive)?.content?.trim().orEmpty()
                if (!u.startsWith("http") || !seenUrls.add(u)) continue
                val name = (o["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                val typ = (o["type"] as? JsonPrimitive)?.content?.trim().orEmpty()
                candidates.add(
                    HosterCandidate(
                        url = u,
                        player = name,
                        quality = "HD",
                        language = normalizeLangLabel(typ.ifBlank { langKey }, normLang),
                        label = name
                    )
                )
            }
        }
        return extractCandidatesParallel(candidates, "Wiflix", target.lang, ua, maxCandidates)
    }

    // ==================== FRENCHSTREAM / FS2.SITE (Movix FStream + Direct fs2.site fallback) ====================

    private suspend fun extractFrenchStream(
        target: PlaybackTarget,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> {
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val path = if (target.type == "movie") "api/fstream/movie/${target.id}" else "api/fstream/tv/${target.id}/season/$s"
        val raw = fetchMovixApi(path, ua)
        val candidates = mutableListOf<HosterCandidate>()
        val seenUrls = HashSet<String>()

        if (!raw.isNullOrBlank()) {
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            if (root != null && (root["success"] as? JsonPrimitive)?.content != "false") {
                val langMap: JsonObject? = if (target.type == "movie") {
                    root["players"] as? JsonObject
                } else {
                    ((root["episodes"] as? JsonObject)?.get(e.toString()) as? JsonObject)?.get("languages") as? JsonObject
                }
                if (langMap != null) {
                    for ((langKey, arrEl) in langMap) {
                        val arr = arrEl as? JsonArray ?: continue
                        val normLang = normalizeLangLabel(langKey, target.lang)
                        for (el in arr) {
                            val o = el as? JsonObject ?: continue
                            val u = (o["url"] as? JsonPrimitive)?.content?.trim().orEmpty()
                            if (!u.startsWith("http") || !seenUrls.add(u)) continue
                            val player = (o["player"] as? JsonPrimitive)?.content?.trim().orEmpty()
                            val quality = (o["quality"] as? JsonPrimitive)?.content?.trim().orEmpty()
                            candidates.add(HosterCandidate(u, player, quality, normLang, player))
                        }
                    }
                }
            }
        }

        // Always merge direct FrenchStream mirror candidates so hosters missing from Movix's mirror are recovered
        val directFallback = runCatching { fetchFrenchStreamDirectCandidates(target, ua) }.getOrDefault(emptyList())
        for (c in directFallback) {
            val u = normalizeCandidateUrl(c.url)
            if (u.startsWith("http") && seenUrls.add(u)) {
                candidates.add(c.copy(url = u))
            }
        }

        return extractCandidatesParallel(candidates, "FrenchStream", target.lang, ua, maxCandidates)
    }

    private fun discoverFsMirror(ua: String): String {
        val now = System.currentTimeMillis()
        if (now - cachedFsMirrorFetchedAt < 10 * 60_000L && cachedFsMirror.startsWith("http")) {
            return cachedFsMirror
        }
        val html = httpGet("https://fstream.website/", mapOf("User-Agent" to ua))
        val found = html?.let { fsMirrorRe.find(it)?.groupValues?.get(1)?.trim()?.trimEnd('/') }
        if (!found.isNullOrBlank() && found.startsWith("http")) {
            cachedFsMirror = found
            cachedFsMirrorFetchedAt = now
        }
        return cachedFsMirror
    }

    private fun fetchFrenchStreamDirectCandidates(target: PlaybackTarget, ua: String): List<HosterCandidate> {
        val mirror = discoverFsMirror(ua)
        val queryTitle = target.title.trim()
        if (queryTitle.isBlank()) return emptyList()
        val formBody = FormBody.Builder().add("query", queryTitle).build()
        val searchHtml = httpPost(
            url = "$mirror/engine/ajax/search.php",
            body = formBody,
            headers = mapOf(
                "User-Agent" to ua,
                "Referer" to "$mirror/",
                "Origin" to mirror,
                "X-Requested-With" to "XMLHttpRequest"
            )
        ) ?: return emptyList()

        val normTargetTitle = normalizeTitleForMatch(queryTitle)
        val candidates = mutableListOf<HosterCandidate>()
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)

        if (target.type == "movie") {
            val matches = fsAjaxMovieRe.findAll(searchHtml).map { m ->
                val rel = m.groupValues[1].trim()
                val foundTitle = m.groupValues[2].trim()
                val score = scoreTitleMatch(normTargetTitle, foundTitle, target.releaseYear)
                Triple(score, rel, foundTitle)
            }.sortedByDescending { it.first }.toList()

            val bestRel = matches.firstOrNull { it.first > 0 }?.second ?: return emptyList()
            val newsId = Regex("""(\d+)-""").find(bestRel)?.groupValues?.get(1) ?: return emptyList()
            val fullPage = if (bestRel.startsWith("http")) bestRel else "$mirror/${bestRel.trimStart('/')}"
            val jsonRaw = httpGet(
                url = "$mirror/engine/ajax/film_api.php?id=$newsId",
                headers = mapOf(
                    "User-Agent" to ua,
                    "Referer" to fullPage,
                    "X-Requested-With" to "XMLHttpRequest"
                )
            ) ?: return emptyList()
            val obj = runCatching { json.parseToJsonElement(jsonRaw) as? JsonObject }.getOrNull() ?: return emptyList()
            val tagz = ((obj["meta"] as? JsonObject)?.get("tagz") as? JsonPrimitive)?.content.orEmpty()
            if (tagz.startsWith("f-") && tagz != "f-${target.id}") {
                // Tag mismatch: check second candidate if any
                return emptyList()
            }
            val playersObj = obj["players"] as? JsonObject ?: return emptyList()
            for ((playerName, langsEl) in playersObj) {
                val langsObj = langsEl as? JsonObject ?: continue
                for ((langKey, urlEl) in langsObj) {
                    val u = (urlEl as? JsonPrimitive)?.content?.trim().orEmpty()
                    if (!u.startsWith("http")) continue
                    val normLang = normalizeLangLabel(langKey, target.lang)
                    candidates.add(HosterCandidate(u, playerName, "HD", normLang, playerName))
                }
            }
        } else {
            val matches = fsAjaxSeriesRe.findAll(searchHtml).map { m ->
                val rawSeasons = m.groupValues[1].replace("&quot;", "\"").replace("\\/", "/")
                val foundTitle = m.groupValues[2].trim()
                val score = scoreTitleMatch(normTargetTitle, foundTitle, target.releaseYear)
                Triple(score, rawSeasons, foundTitle)
            }.sortedByDescending { it.first }.toList()

            val bestSeasonsRaw = matches.firstOrNull { it.first > 0 }?.second ?: return emptyList()
            val seasonsArr = runCatching { json.parseToJsonElement(bestSeasonsRaw) as? JsonArray }.getOrNull() ?: return emptyList()
            var seasonPath: String? = null
            for (el in seasonsArr) {
                val o = el as? JsonObject ?: continue
                val n = (o["n"] as? JsonPrimitive)?.content?.toIntOrNull()
                if (n == s) {
                    seasonPath = (o["l"] as? JsonPrimitive)?.content?.trim()
                    break
                }
            }
            val rel = seasonPath ?: return emptyList()
            val seasonId = Regex("""(\d+)-""").find(rel)?.groupValues?.get(1) ?: return emptyList()
            val fullPage = if (rel.startsWith("http")) rel else "$mirror/${rel.trimStart('/')}"
            val sxRaw = httpGet(
                url = "$mirror/engine/ajax/sx.php?id=$seasonId&ep=$e",
                headers = mapOf(
                    "User-Agent" to ua,
                    "Referer" to fullPage,
                    "X-Requested-With" to "XMLHttpRequest"
                )
            ) ?: return emptyList()
            val sxObj = runCatching { json.parseToJsonElement(sxRaw) as? JsonObject }.getOrNull() ?: return emptyList()
            for ((langKey, epsEl) in sxObj) {
                val epsObj = epsEl as? JsonObject ?: continue
                val epMap = epsObj[e.toString()] as? JsonObject ?: continue
                val normLang = normalizeLangLabel(langKey, target.lang)
                for ((playerName, urlEl) in epMap) {
                    val u = (urlEl as? JsonPrimitive)?.content?.trim().orEmpty()
                    if (!u.startsWith("http")) continue
                    candidates.add(HosterCandidate(u, playerName, "HD", normLang, playerName))
                }
            }
        }
        return candidates
    }

    private suspend fun extractCandidatesParallel(
        candidates: List<HosterCandidate>,
        prefix: String,
        preferredLang: String,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> = coroutineScope {
        val sorted = candidates
            .map { it.copy(url = normalizeCandidateUrl(it.url)) }
            .filter { cand ->
                val low = "${cand.player} ${cand.url}".lowercase(Locale.US)
                cand.url.startsWith("http") && skipEmbedHints.none { low.contains(it) }
            }
            .distinctBy { it.url }
            .sortedWith(
                compareBy<HosterCandidate> { if (langMatchesPref(it.language, preferredLang)) 0 else 1 }
                    .thenBy { hosterRank(it.player, it.url) }
            )
            .take(maxCandidates.coerceAtLeast(30).coerceAtMost(50))

        val sem = Semaphore(6)
        val resolved = sorted.map { cand ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val displayHost = prettyHosterName(
                        cand.player,
                        cand.label.ifBlank { cand.url.toHttpUrlOrNull()?.host.orEmpty() },
                        cand.url
                    )
                    val langTag = if (cand.language.isNotBlank()) " (${cand.language})" else ""
                    runCatching {
                        extractByHost(
                            embedUrl = cand.url,
                            playerHint = cand.player,
                            quality = cand.quality,
                            language = cand.language,
                            label = "$prefix · $displayHost$langTag",
                            ua = ua,
                            depth = 0
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()

        resolved.distinctBy { it.url }.take(maxCandidates)
    }

    private fun normalizeLangLabel(raw: String, fallback: String): String {
        val up = raw.trim().uppercase(Locale.US)
        return when {
            up.contains("VOST") || up == "VO" -> "VOSTFR"
            up.contains("VFF") -> "VFF"
            up.contains("VFQ") -> "VFQ"
            up.contains("MULTI") -> "MULTI"
            up.contains("FRENCH") || up.contains("FRAN") || up == "VF" || up == "DEFAULT" -> "VF"
            up.isBlank() -> fallback.uppercase(Locale.US)
            else -> up
        }
    }

    private fun langMatchesPref(lang: String, pref: String): Boolean {
        val l = lang.lowercase(Locale.US)
        return if (pref.equals("vostfr", true)) {
            l.contains("vost") || l == "vo"
        } else {
            l.contains("vf") || l.contains("french") || l.contains("multi")
        }
    }

    private fun normalizeTitleForMatch(raw: String): String {
        val clean = Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("""\(\s*(?:19|20)\d{2}\s*\)"""), " ")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        return clean
    }

    private fun scoreTitleMatch(normTarget: String, foundRaw: String, expectedYear: String): Int {
        val normFound = normalizeTitleForMatch(foundRaw)
        if (normFound.isBlank()) return 0
        var score = when {
            normFound == normTarget -> 100
            normFound.startsWith("$normTarget ") || normTarget.startsWith("$normFound ") -> 60
            normFound.contains(normTarget) || normTarget.contains(normFound) -> 30
            else -> 0
        }
        if (score == 0) return 0
        if (expectedYear.length == 4 && foundRaw.contains(expectedYear)) score += 25
        return score
    }

    // ==================== HOSTER EXTRACTORS (Vidara, Vidzy, VOE, Vidmoly, Uqload, Filemoon, Dood, etc.) ====================

    fun extractByHost(
        embedUrl: String,
        playerHint: String = "",
        quality: String = "",
        language: String = "",
        label: String = "",
        ua: String = DESKTOP_UA,
        depth: Int = 0,
        refererOverride: String? = null
    ): ExtractedStream? {
        val cleanEmbed = normalizeCandidateUrl(embedUrl)
        val origin = originOf(cleanEmbed) ?: return null
        val host = cleanEmbed.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        val key = "${playerHint.lowercase(Locale.US)} $host"

        if (skipEmbedHints.any { key.contains(it) }) return null

        // 0) Direct media URL already passed in
        if (isUsefulVideoUrl(cleanEmbed)) {
            return ExtractedStream(
                url = cleanEmbed,
                isHls = isHlsUrl(cleanEmbed),
                headers = mapOf("User-Agent" to ua, "Referer" to "$origin/", "Origin" to origin),
                label = label.ifEmpty { prettyHosterName(playerHint, host, cleanEmbed) },
                hoster = prettyHosterName(playerHint, host, cleanEmbed),
                quality = quality,
                language = language
            )
        }

        // 1) Vidara direct JSON API (/api/stream) — skip for frembed's own /api/stream redirector!
        if ((key.contains("vidara") || vidaraHosts.any { host.contains(it) }) && !host.contains("frembed.")) {
            extractVidaraStream(cleanEmbed, origin, quality, language, label, ua)?.let { return it }
        }

        val initialReferer = refererOverride?.takeIf { it.isNotBlank() } ?: "$origin/"
        val initialOrigin = originOf(initialReferer) ?: origin
        val baseHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to initialReferer,
            "Origin" to initialOrigin,
            "Accept" to "text/html,application/xhtml+xml,*/*;q=0.8"
        )

        // 2) Fetch embed HTML while capturing FINAL URL after HTTP 301/302 redirects (e.g. uqload.is -> uqload.vc, frembed /api/stream -> michelewrongrise.com)
        val firstResp = httpGetWithFinalUrl(cleanEmbed, baseHeaders) ?: return null
        var html = firstResp.first
        var activeReferer = firstResp.second.ifBlank { cleanEmbed }
        var activeOrigin = originOf(activeReferer) ?: origin
        var activeHost = activeReferer.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        var activeKey = "${playerHint.lowercase(Locale.US)} $host $activeHost"

        // If a redirector endpoint returned a direct media URL or redirected straight to Vidara
        if (isUsefulVideoUrl(activeReferer)) {
            val pretty = prettyHosterName(playerHint, activeHost, activeReferer)
            return ExtractedStream(
                url = activeReferer,
                isHls = isHlsUrl(activeReferer),
                headers = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/", "Origin" to activeOrigin),
                label = label.ifEmpty { pretty },
                hoster = pretty,
                quality = quality,
                language = language
            )
        }
        if (activeHost != host && (activeHost.contains("vidara") || vidaraHosts.any { activeHost.contains(it) })) {
            extractVidaraStream(activeReferer, activeOrigin, quality, language, label, ua)?.let { return it }
        }

        repeat(2) {
            val metaRedir = metaRefreshRe.find(html)?.groupValues?.get(1)?.trim()?.trim('"', '\'')
                ?.let { resolveRelativeUrl(activeReferer, it) }
            if (!metaRedir.isNullOrBlank() && metaRedir != activeReferer && metaRedir.startsWith("http")) {
                val nextResp = httpGetWithFinalUrl(metaRedir, mapOf("User-Agent" to ua, "Referer" to activeReferer))
                if (nextResp != null) {
                    html = nextResp.first
                    activeReferer = nextResp.second.ifBlank { metaRedir }
                    activeOrigin = originOf(activeReferer) ?: activeOrigin
                    activeHost = activeReferer.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
                    activeKey = "${playerHint.lowercase(Locale.US)} $host $activeHost"
                }
            }
        }

        // Helper to replace generic "Frembed · Frembed" / "Frembed · Server" labels with the real redirected hoster name
        fun resolvedLabel(detectedHost: String): String {
            return when {
                label.isBlank() -> detectedHost
                label.startsWith("Frembed ·", ignoreCase = true) &&
                    (label.contains("Frembed", ignoreCase = true) && label.substringAfter("·").trim().let { it.startsWith("Frembed", true) || it.startsWith("id:", true) || it.startsWith("stream", true) }) -> {
                    val langSuffix = if (language.isNotBlank()) " ($language)" else ""
                    "Frembed · $detectedHost$langSuffix"
                }
                else -> label
            }
        }

        // 3) Dood / Playmogo / rotating Dood mirrors (/pass_md5/ + token)
        if (activeKey.contains("dood") || activeKey.contains("playmogo") || activeKey.contains("ddstream") ||
            activeKey.contains("ds2play") || activeKey.contains("d000") || html.contains("/pass_md5/", ignoreCase = true)
        ) {
            val passPath = passMd5Re.find(html)?.value
            if (passPath != null) {
                val token = passPath.substringAfterLast("/")
                val prefix = httpGet("$activeOrigin$passPath", mapOf("Referer" to activeReferer, "User-Agent" to ua))
                if (!prefix.isNullOrBlank() && prefix.startsWith("http")) {
                    val direct = prefix.trim() + randomAlphaNum(10) + "?token=$token&expiry=${System.currentTimeMillis()}"
                    return ExtractedStream(
                        url = direct,
                        isHls = false,
                        headers = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/"),
                        label = resolvedLabel("DoodStream"),
                        hoster = "DoodStream",
                        quality = quality,
                        language = language
                    )
                }
            }
        }

        // 4) Vidzy HLS + segment token registration (s, e, i query params)
        if (activeKey.contains("vidzy") || html.contains("var TOK=") || html.contains("vidzy.org/hls")) {
            val normalized = html.replace("\\/", "/")
            val srcUrl = vidzySrcRe.find(normalized)?.groupValues?.get(1)?.trim()
                ?.let { normalizeCandidateUrl(it) }
                ?: findBestVideoUrl(normalized)
            if (!srcUrl.isNullOrBlank() && srcUrl.startsWith("http")) {
                val tok = vidzyTokRe.find(normalized)?.groupValues?.get(1)
                    ?: srcUrl.toHttpUrlOrNull()?.queryParameter("s")
                val exp = vidzyExpRe.find(normalized)?.groupValues?.get(1)
                    ?: srcUrl.toHttpUrlOrNull()?.queryParameter("e")
                val ib = vidzyIbRe.find(normalized)?.groupValues?.get(1)
                    ?: srcUrl.toHttpUrlOrNull()?.queryParameter("i").orEmpty()
                val streamHost = srcUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.US)
                if (!streamHost.isNullOrBlank() && !tok.isNullOrBlank() && !exp.isNullOrBlank()) {
                    vidzySignByHost[streamHost] = HlsSignParams(tok, exp, ib)
                }
                val vidzyHeaders = mapOf(
                    "User-Agent" to ua,
                    "Referer" to "$activeOrigin/",
                    "Origin" to activeOrigin
                )
                return ExtractedStream(
                    url = srcUrl,
                    isHls = isHlsUrl(srcUrl),
                    headers = vidzyHeaders,
                    label = resolvedLabel("Vidzy"),
                    hoster = "Vidzy",
                    quality = quality,
                    language = language,
                    usePlatformHttp = false
                )
            }
        }

        // 5) VOE + rotating VOE domains (location redirect + DecryptHelper + base64 fallback)
        val looksLikeVoe = activeKey.contains("voe") ||
            voeHosts.any { activeHost.contains(it) || host.contains(it) } ||
            html.contains(" - VOE", ignoreCase = true) ||
            (html.contains("application/json", ignoreCase = true) && html.contains("^^"))
        if (looksLikeVoe) {
            repeat(3) {
                val redir = (voeRedirectRe.find(html)?.groupValues?.get(1)
                    ?: voeReplaceRe.find(html)?.groupValues?.get(1))
                    ?.let { resolveRelativeUrl(activeReferer, it) }
                if (!redir.isNullOrBlank() && redir != activeReferer && redir.startsWith("http")) {
                    val nextResp = httpGetWithFinalUrl(redir, mapOf("User-Agent" to ua, "Referer" to activeReferer))
                    if (nextResp != null) {
                        html = nextResp.first
                        activeReferer = nextResp.second.ifBlank { redir }
                        activeOrigin = originOf(activeReferer) ?: activeOrigin
                        activeHost = activeReferer.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
                        activeKey = "${playerHint.lowercase(Locale.US)} $host $activeHost"
                    }
                }
            }
            // Modern VOE DecryptHelper (<script type="application/json">["..."]</script>)
            voeJsonScriptRe.findAll(html).forEach { m ->
                val rawArr = m.groupValues[1].trim()
                val encoded = runCatching {
                    (json.parseToJsonElement(rawArr) as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull()
                if (!encoded.isNullOrBlank()) {
                    decryptVoePayload(encoded)?.let { streamUrl ->
                        return ExtractedStream(
                            url = streamUrl,
                            isHls = isHlsUrl(streamUrl),
                            headers = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/", "Origin" to activeOrigin),
                            label = resolvedLabel("VOE"),
                            hoster = "VOE",
                            quality = quality,
                            language = language
                        )
                    }
                }
            }
            // Legacy VOE base64 JSON fallback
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
                            label = resolvedLabel("VOE"),
                            hoster = "VOE",
                            quality = quality,
                            language = language
                        )
                    }
                }
            }
        }

        // 6) Sibnet direct mp4 regex
        if (activeKey.contains("sibnet")) {
            val rel = sibnetSrcRe.find(html)?.groupValues?.get(1)
            if (!rel.isNullOrBlank()) {
                val full = resolveRelativeUrl(activeReferer, rel)
                return ExtractedStream(
                    url = full,
                    isHls = isHlsUrl(full),
                    headers = mapOf("User-Agent" to ua, "Referer" to activeReferer),
                    label = resolvedLabel("Sibnet"),
                    hoster = "Sibnet",
                    quality = quality,
                    language = language
                )
            }
        }

        // 7) MixDrop / MixDroop / MiixDrop (MDCore.wurl, often protocol-relative inside packed JS)
        val unpacked = unpackAllJsPacked(html)
        val combinedText = if (unpacked.isNotEmpty()) "$html\n$unpacked" else html

        if (mixdropHosts.any { activeKey.contains(it) } || combinedText.contains("MDCore.wurl", ignoreCase = true)) {
            val wurl = mdCoreWurlRe.find(combinedText)?.groupValues?.get(1)?.let { normalizeCandidateUrl(it) }
            if (!wurl.isNullOrBlank() && wurl.startsWith("http")) {
                return ExtractedStream(
                    url = wurl,
                    isHls = isHlsUrl(wurl),
                    headers = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/"),
                    label = resolvedLabel("MixDrop"),
                    hoster = "MixDrop",
                    quality = quality,
                    language = language
                )
            }
        }

        // 8) Direct HTML + unpacked JS scan (Vidmoly, Sendvid, LumaCDN, Uqload, Filemoon, StreamWish, LuluStream, Vidoza, etc.)
        var best = findBestVideoUrl(combinedText)

        // 9) Check simple atob('...') encoded video URLs inside scripts
        if (best == null) {
            for (m in atobCallRe.findAll(combinedText)) {
                val decoded = runCatching {
                    String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
                }.getOrNull().orEmpty()
                if (decoded.contains(".m3u8") || decoded.contains(".mp4") || decoded.contains("/hls/")) {
                    best = findBestVideoUrl(decoded)
                    if (best != null) break
                }
            }
        }

        // 10) Check nested wrapper iframes (BOTH absolute & relative like /api/stream?...) and data-link redirects (up to depth < 2)
        if (best == null && depth < 2) {
            val nestedUrls = mutableListOf<String>()
            anyIframeSrcRe.findAll(combinedText).forEach { m ->
                val rawAttr = m.groupValues[1].trim()
                if (rawAttr.isBlank() || rawAttr.startsWith("about:") || rawAttr.startsWith("javascript:")) return@forEach
                val nu = resolveRelativeUrl(activeReferer, rawAttr)
                if (nu.startsWith("http") && nu != activeReferer && !badUrlHints.any { nu.contains(it, true) }) {
                    nestedUrls.add(nu)
                }
            }
            dataLinkAttrRe.findAll(combinedText).forEach { m ->
                val nu = resolveRelativeUrl(activeReferer, m.groupValues[1])
                if (nu.startsWith("http") && nu != activeReferer && !badUrlHints.any { nu.contains(it, true) }) {
                    nestedUrls.add(nu)
                }
            }
            for (nested in nestedUrls.distinct().take(4)) {
                val resolved = runCatching {
                    extractByHost(
                        embedUrl = nested,
                        playerHint = playerHint,
                        quality = quality,
                        language = language,
                        label = label,
                        ua = ua,
                        depth = depth + 1,
                        refererOverride = activeReferer
                    )
                }.getOrNull()
                if (resolved != null) return resolved
            }
        }

        if (best == null) return null

        val streamHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "$activeOrigin/",
            "Origin" to activeOrigin
        )
        val noOrigin = mapOf("User-Agent" to ua, "Referer" to "$activeOrigin/")
        val probeStatus = probeStreamStatus(best, streamHeaders)
        // Drop ONLY explicitly missing/removed URLs (404 / 410). Do NOT discard working CDNs that reject Range probes!
        if (probeStatus == 404 || probeStatus == 410) return null
        val chosenHeaders = if (probeStatus in 200..299 || probeStatus == 206) {
            streamHeaders
        } else {
            val noOriginStatus = probeStreamStatus(best, noOrigin)
            if (noOriginStatus == 404 || noOriginStatus == 410) return null
            noOrigin
        }

        val prettyName = prettyHosterName(playerHint, activeHost.ifBlank { host }, activeReferer)
        return ExtractedStream(
            url = best,
            isHls = isHlsUrl(best),
            headers = chosenHeaders,
            label = resolvedLabel(prettyName),
            hoster = prettyName,
            quality = quality,
            language = language
        )
    }

    private fun extractVidaraStream(
        embedUrl: String,
        origin: String,
        quality: String,
        language: String,
        label: String,
        ua: String
    ): ExtractedStream? {
        val filecode = Regex("""/e/([A-Za-z0-9_-]+)""").find(embedUrl)?.groupValues?.get(1)
            ?: embedUrl.trimEnd('/').substringAfterLast('/').substringBefore('?')
        if (filecode.isBlank()) return null

        val reqBody = """{"filecode":${quoteJson(filecode)},"device":"android"}"""
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val resp = httpPost(
            url = "$origin/api/stream",
            body = reqBody,
            headers = mapOf(
                "User-Agent" to ua,
                "Referer" to embedUrl,
                "Origin" to origin,
                "Accept" to "application/json, text/plain, */*",
                "X-Requested-With" to "XMLHttpRequest"
            )
        ) ?: return null

        val obj = runCatching { json.parseToJsonElement(resp) as? JsonObject }.getOrNull() ?: return null
        val streamUrl = (obj["streaming_url"] as? JsonPrimitive)?.content?.trim()
            ?: findBestVideoUrl(resp)
            ?: return null
        if (!streamUrl.startsWith("http")) return null

        return ExtractedStream(
            url = streamUrl,
            isHls = isHlsUrl(streamUrl),
            headers = mapOf("User-Agent" to ua, "Referer" to "$origin/", "Origin" to origin),
            label = label.ifEmpty { "Vidara" },
            hoster = "Vidara",
            quality = quality,
            language = language
        )
    }

    private fun decryptVoePayload(encoded: String): String? = runCatching {
        // 1) ROT13
        val rot13 = buildString(encoded.length) {
            for (ch in encoded) {
                when (ch) {
                    in 'A'..'Z' -> append((((ch.code - 65 + 13) % 26) + 65).toChar())
                    in 'a'..'z' -> append((((ch.code - 97 + 13) % 26) + 97).toChar())
                    else -> append(ch)
                }
            }
        }
        // 2) Remove delimiter tokens
        var cleaned = rot13
        for (tok in listOf("@$", "^^", "~@", "#&", "!!", "*~", "%?", "_")) {
            cleaned = cleaned.replace(tok, "")
        }
        // 3) Base64 decode -> shift -3 -> reverse -> Base64 decode
        val step3 = String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
        val shifted = buildString(step3.length) {
            for (ch in step3) append((ch.code - 3).toChar())
        }
        val reversed = shifted.reversed()
        val jsonStr = String(Base64.decode(reversed, Base64.DEFAULT), Charsets.UTF_8)
        val obj = json.parseToJsonElement(jsonStr) as? JsonObject ?: return@runCatching null
        val src = (obj["source"] as? JsonPrimitive)?.content?.trim()
            ?: (obj["direct_access_url"] as? JsonPrimitive)?.content?.trim()
        src?.takeIf { it.startsWith("http") && !badUrlHints.any { h -> it.contains(h, true) } }
    }.getOrNull()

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
        val normalized = text
            .replace("\\/", "/")
            .replace("\\u002F", "/", ignoreCase = true)
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\x2F", "/", ignoreCase = true)

        mdCoreWurlRe.findAll(normalized).forEach { candidates.add(normalizeCandidateUrl(it.groupValues[1])) }
        fileFieldRe.findAll(normalized).forEach { candidates.add(normalizeCandidateUrl(it.groupValues[1])) }
        htmlSourceSrcRe.findAll(normalized).forEach { candidates.add(normalizeCandidateUrl(it.groupValues[1])) }
        m3u8UrlRe.findAll(normalized).forEach { candidates.add(normalizeCandidateUrl(it.value)) }
        mp4UrlRe.findAll(normalized).forEach { candidates.add(normalizeCandidateUrl(it.value)) }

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
        if (path.endsWith(".html") || path.endsWith(".htm") || path.endsWith(".json") || path.endsWith(".php")) {
            return low.contains(".m3u8") || low.contains(".mp4") || low.contains("mime=video")
        }
        return path.endsWith(".m3u8") ||
            path.endsWith(".mp4") ||
            path.contains("master.m3u8") ||
            path.contains("/master") ||
            path.contains("/hls/") ||
            low.contains(".m3u8") ||
            low.contains(".mp4") ||
            low.contains("mime=video")
    }

    private fun isHlsUrl(url: String): Boolean {
        val low = url.lowercase(Locale.US)
        return low.contains(".m3u8") || low.contains("master") || low.contains("playlist") || low.contains("/hls/")
    }

    private fun normalizeCandidateUrl(raw: String): String {
        var cleaned = cleanUrl(raw)
        if (cleaned.startsWith("http%3A", true) || cleaned.startsWith("https%3A", true)) {
            cleaned = runCatching { java.net.URLDecoder.decode(cleaned, "UTF-8") }.getOrDefault(cleaned)
        }
        return when {
            cleaned.startsWith("//") -> "https:$cleaned"
            else -> cleaned
        }
    }

    private fun isIgnoredMetaUrl(url: String): Boolean {
        val low = url.lowercase(Locale.US)
        val ignoredHints = listOf(
            "image.tmdb.org", "themoviedb.org", "imdb.com", "youtube.com", "youtu.be",
            "twitter.com", "x.com/", "facebook.com", "instagram.com", "tiktok.com",
            "discord.", "github.com", "google.com", "googleapis.com", "gstatic.com",
            "fonts.", "jsdelivr.net", "cdnjs.cloudflare.com", "unpkg.com", "jquery",
            "bootstrap", "w3.org", "schema.org", "movix.taxi", "movix.fun", "gravatar.com"
        )
        if (ignoredHints.any { low.contains(it) }) return true
        return badUrlHints.any { low.contains(it) }
    }

    private fun scanJsonForEmbedUrls(
        element: kotlinx.serialization.json.JsonElement,
        langHint: String,
        keyHint: String = "",
        depth: Int = 0,
        onFound: (url: String, keyHint: String, langHint: String) -> Unit
    ) {
        if (depth > 6) return
        when (element) {
            is JsonPrimitive -> {
                if (!element.isString) return
                val u = normalizeCandidateUrl(element.content)
                if ((u.startsWith("http://") || u.startsWith("https://")) && !isIgnoredMetaUrl(u)) {
                    onFound(u, keyHint, langHint)
                }
            }
            is JsonArray -> element.forEach { child ->
                scanJsonForEmbedUrls(child, langHint, keyHint, depth + 1, onFound)
            }
            is JsonObject -> {
                val objLang = (element["language"] as? JsonPrimitive)?.content
                    ?: (element["lang"] as? JsonPrimitive)?.content
                val nextLangBase = if (!objLang.isNullOrBlank()) normalizeLangLabel(objLang, langHint) else langHint
                val objPlayer = (element["player"] as? JsonPrimitive)?.content
                    ?: (element["hoster"] as? JsonPrimitive)?.content
                    ?: (element["name"] as? JsonPrimitive)?.content
                for ((k, v) in element) {
                    val kl = k.lowercase(Locale.US)
                    if (kl in setOf("poster_path", "backdrop_path", "profile_path", "logo_path", "still_path", "homepage", "trailer")) continue
                    val nextLang = when {
                        kl.contains("vost") || kl == "vo" -> "VOSTFR"
                        kl.contains("vff") -> "VFF"
                        kl.contains("vfq") -> "VFQ"
                        kl.contains("multi") -> "MULTI"
                        kl == "vf" || kl.contains("french") -> "VF"
                        else -> nextLangBase
                    }
                    scanJsonForEmbedUrls(v, nextLang, objPlayer ?: k, depth + 1, onFound)
                }
            }
        }
    }

    private fun resolveRelativeUrl(baseUrl: String, ref: String): String {
        val trimmed = ref.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (trimmed.startsWith("//")) return "https:$trimmed"
        val parsed = baseUrl.toHttpUrlOrNull() ?: return trimmed
        return parsed.resolve(trimmed)?.toString() ?: trimmed
    }

    private fun cleanUrl(raw: String): String =
        raw.trim().replace("&amp;", "&").trimEnd('\\', '"', '\'', ',', ';', ')')

    private fun hosterRank(player: String, url: String): Int {
        val h = url.toHttpUrlOrNull()?.host?.lowercase(Locale.US).orEmpty()
        val combined = "${player.lowercase(Locale.US)} $h"
        val idx = priorityOrder.indexOfFirst { combined.contains(it) }
        return if (idx >= 0) idx else 99
    }

    private fun originOf(url: String): String? {
        val u = url.toHttpUrlOrNull() ?: return null
        val port = if ((u.scheme == "http" && u.port != 80) || (u.scheme == "https" && u.port != 443)) ":${u.port}" else ""
        return "${u.scheme}://${u.host}$port"
    }

    private fun httpGet(url: String, headers: Map<String, String>): String? =
        httpGetWithFinalUrl(url, headers)?.first

    private fun httpGetWithFinalUrl(url: String, headers: Map<String, String>): Pair<String, String>? = runCatching {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else Pair(resp.body?.string().orEmpty(), resp.request.url.toString())
        }
    }.getOrNull()

    private fun httpPost(url: String, body: okhttp3.RequestBody, headers: Map<String, String>): String? = runCatching {
        val b = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun probeStreamStatus(url: String, headers: Map<String, String>): Int = runCatching {
        val b = Request.Builder().url(url).header("Range", "bytes=0-1024")
        headers.forEach { (k, v) -> b.header(k, v) }
        okHttpClient.newCall(b.build()).execute().use { resp -> resp.code }
    }.getOrDefault(-1)

    private fun quoteJson(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private suspend fun extractFrembed(
        target: PlaybackTarget,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> = coroutineScope {
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val isMovie = target.type == "movie"
        val bases = listOf(
            "https://frembed.blog",
            "https://frembed.live",
            "https://frembed.pro",
            "https://frembed.fun",
            "https://frembed.com"
        )
        data class FrembedEntry(val url: String, val player: String, val lang: String, val referer: String)
        val entries = mutableListOf<FrembedEntry>()
        val seenUrls = HashSet<String>()
        val rawScriptUrlRe = Regex("""["']((?:https?:)?//[^"'\s<>]{12,})["']""", RegexOption.IGNORE_CASE)

        fun addEntry(rawUrl: String, player: String, lang: String, sourcePageUrl: String) {
            val u = resolveRelativeUrl(sourcePageUrl, rawUrl.trim())
            if (!u.startsWith("http") || u == sourcePageUrl) return
            val low = u.lowercase(Locale.US)
            val isFrembedStreamRedirect = low.contains("frembed.") && low.contains("/api/stream")
            if (!isFrembedStreamRedirect) {
                if (isIgnoredMetaUrl(u)) return
                if (low.contains("frembed.") && !low.contains("redirect") && !low.contains("url=") && !low.contains("link=")) return
            }
            if (!seenUrls.add(u)) return
            val host = u.toHttpUrlOrNull()?.host.orEmpty()
            entries.add(
                FrembedEntry(
                    url = u,
                    player = player.ifBlank { if (isFrembedStreamRedirect) "Frembed" else host },
                    lang = normalizeLangLabel(lang, target.lang),
                    referer = sourcePageUrl
                )
            )
        }

        for (base in bases) {
            val pageUrl = if (isMovie) {
                "$base/embed/movie/${target.id}"
            } else {
                "$base/embed/serie/${target.id}?sa=$s&epi=$e"
            }
            val htmlResp = httpGetWithFinalUrl(pageUrl, mapOf("Referer" to "$base/", "User-Agent" to ua))
            val activePageUrl = htmlResp?.second?.ifBlank { pageUrl } ?: pageUrl
            val activeBase = originOf(activePageUrl) ?: base

            if (htmlResp != null && htmlResp.first.isNotBlank()) {
                val normHtml = htmlResp.first.replace("\\/", "/").replace("&amp;", "&")
                // 1) Match relative OR absolute iframe src (crucial for src="/api/stream?type=movie&tmdb=...&server=id:...")
                anyIframeSrcRe.findAll(normHtml).forEach { m ->
                    val rawAttr = m.groupValues[1].trim()
                    if (rawAttr.isNotBlank() && !rawAttr.startsWith("about:") && !rawAttr.startsWith("javascript:")) {
                        addEntry(rawAttr, "", target.lang.uppercase(Locale.US), activePageUrl)
                    }
                }
                // 2) Match any /api/stream?... URLs inside HTML / inline JSON / scripts
                frembedApiStreamRe.findAll(normHtml).forEach { m ->
                    addEntry(m.value, "Frembed", target.lang.uppercase(Locale.US), activePageUrl)
                }
                // 3) Match server=id:1234 references embedded in JS button configs
                frembedServerIdRe.findAll(normHtml).forEach { m ->
                    val srv = m.groupValues[1]
                    val streamUrl = if (isMovie) {
                        "$activeBase/api/stream?type=movie&tmdb=${target.id}&server=$srv"
                    } else {
                        "$activeBase/api/stream?type=tv&tmdb=${target.id}&season=$s&episode=$e&server=$srv"
                    }
                    addEntry(streamUrl, srv, target.lang.uppercase(Locale.US), activePageUrl)
                }
                // 4) Match data-link / data-url / data-embed attributes
                dataLinkAttrRe.findAll(normHtml).forEach {
                    addEntry(it.groupValues[1], "", target.lang.uppercase(Locale.US), activePageUrl)
                }
            }

            // 5) Also check Frembed JSON API endpoints as backup/supplement
            val apiPaths = if (isMovie) {
                listOf("$activeBase/api/films?id=${target.id}", "$activeBase/api/film/${target.id}")
            } else {
                listOf("$activeBase/api/series?id=${target.id}&sa=$s&epi=$e", "$activeBase/api/serie/${target.id}/$s/$e")
            }
            for (apiUrl in apiPaths) {
                val apiRaw = httpGet(apiUrl, mapOf("Referer" to activePageUrl, "Accept" to "application/json", "User-Agent" to ua))
                    ?.trimStart()
                    ?: continue
                if (apiRaw.startsWith("{") || apiRaw.startsWith("[")) {
                    val el = runCatching { json.parseToJsonElement(apiRaw) }.getOrNull()
                    if (el != null) {
                        scanJsonForEmbedUrls(el, target.lang.uppercase(Locale.US)) { foundUrl, keyHint, langHint ->
                            addEntry(foundUrl, keyHint, langHint, activePageUrl)
                        }
                    }
                }
            }

            if (entries.isEmpty() && htmlResp != null && htmlResp.first.isNotBlank()) {
                rawScriptUrlRe.findAll(htmlResp.first.replace("\\/", "/")).forEach { m ->
                    addEntry(m.groupValues[1], "", target.lang.uppercase(Locale.US), activePageUrl)
                }
            }

            if (entries.isNotEmpty()) break
        }

        val sem = Semaphore(6)
        val resolved = entries.distinctBy { it.url }.take(maxCandidates.coerceAtLeast(24).coerceAtMost(50)).map { entry ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val langTag = if (entry.lang.isNotBlank()) " (${entry.lang})" else ""
                    val initHost = prettyHosterName(entry.player, entry.player, entry.url)
                    runCatching {
                        extractByHost(
                            embedUrl = entry.url,
                            playerHint = entry.player,
                            quality = "HD",
                            language = entry.lang,
                            label = "Frembed · $initHost$langTag",
                            ua = ua,
                            depth = 0,
                            refererOverride = entry.referer
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()

        resolved.distinctBy { it.url }.take(maxCandidates)
    }

    // ==================== WAVEWATCH (playix7 + playix3 ?api=custom-sources) ====================

    private suspend fun extractWaveWatch(
        target: PlaybackTarget,
        ua: String,
        maxCandidates: Int
    ): List<ExtractedStream> = coroutineScope {
        val s = target.season.coerceAtLeast(1)
        val e = target.episode.coerceAtLeast(1)
        val query = if (target.type == "movie") {
            "api=custom-sources&type=movie&id=${target.id}"
        } else {
            "api=custom-sources&type=tv&id=${target.id}&s=$s&e=$e"
        }
        val endpoints = listOf(
            "https://apis.wavewatch.bond/playix7.php?$query",
            "https://apis.wavewatch.bond/playix3.php?$query"
        )
        val reqHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "https://wavewatch.bond/",
            "Accept" to "application/json"
        )

        val responses = endpoints.map { apiUrl ->
            async(Dispatchers.IO) {
                httpGet(apiUrl, reqHeaders)
            }
        }.awaitAll().filterNotNull()

        val directStreams = mutableListOf<ExtractedStream>()
        val embedCandidates = mutableListOf<HosterCandidate>()
        val seenUrls = HashSet<String>()

        fun JsonObject.optStr(key: String): String {
            val prim = this[key] as? JsonPrimitive ?: return ""
            return if (prim.isString) prim.content.trim()
            else prim.content.trim().takeUnless { it == "null" }.orEmpty()
        }

        for (raw in responses) {
            val links = runCatching {
                json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject?.get("links")?.jsonArray
            }.getOrNull() ?: continue

            for (el in links) {
                val obj = el as? JsonObject ?: continue
                val url = normalizeCandidateUrl(obj.optStr("url"))
                if (!url.startsWith("http") || !seenUrls.add(url)) continue

                val kind = obj.optStr("kind").lowercase(Locale.US)
                val srv = obj.optStr("srv")
                val detail = obj.optStr("detail")
                val labelHint = obj.optStr("label")
                val quality = obj.optStr("quality").ifBlank { "HD" }
                val lang = normalizeLangLabel(obj.optStr("language").ifBlank { detail }, target.lang)

                val isDirect = kind == "direct" || isUsefulVideoUrl(url)
                if (isDirect) {
                    val host = url.toHttpUrlOrNull()?.host.orEmpty()
                    val pretty = prettyHosterName(
                        srv.ifBlank { labelHint },
                        detail.ifBlank { host },
                        url
                    )
                    val langTag = if (lang.isNotBlank()) " ($lang)" else ""
                    // Use no Referer: CDNs such as finepulfe.xyz return 403 when apis.wavewatch.bond is sent as Referer
                    directStreams.add(
                        ExtractedStream(
                            url = url,
                            isHls = isHlsUrl(url) || url.contains(".m3u8", ignoreCase = true),
                            headers = mapOf("User-Agent" to ua),
                            label = "WaveWatch · $pretty$langTag",
                            hoster = pretty,
                            quality = quality,
                            language = lang
                        )
                    )
                } else {
                    val playerHint = srv.ifBlank { detail }.ifBlank { url.toHttpUrlOrNull()?.host.orEmpty() }
                    val displayHint = detail.ifBlank { srv }.ifBlank { labelHint }
                    embedCandidates.add(
                        HosterCandidate(
                            url = url,
                            player = playerHint,
                            quality = quality,
                            language = lang,
                            label = displayHint
                        )
                    )
                }
            }
        }

        val sortedDirects = directStreams
            .sortedBy { if (langMatchesPref(it.language, target.lang)) 0 else 1 }

        val extractedEmbeds = extractCandidatesParallel(
            candidates = embedCandidates,
            prefix = "WaveWatch",
            preferredLang = target.lang,
            ua = ua,
            maxCandidates = (maxCandidates - sortedDirects.size).coerceAtLeast(24)
        )

        (sortedDirects + extractedEmbeds).distinctBy { it.url }.take(maxCandidates)
    }

    private fun randomAlphaNum(len: Int): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return buildString(len) {
            repeat(len) { append(chars[(Math.random() * chars.length).toInt().coerceIn(0, chars.lastIndex)]) }
        }
    }
}
