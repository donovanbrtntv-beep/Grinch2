package fr.grinchtv.app.data

import fr.grinchtv.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class TmdbRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private data class CacheEntry(val expiresAt: Long, val body: String)
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val apiKey: String
        get() = BuildConfig.TMDB_API_KEY.trim()

    val isConfigured: Boolean
        get() = apiKey.isNotEmpty()

    private suspend fun get(endpoint: String, params: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            if (apiKey.isEmpty()) {
                throw IllegalStateException("Clé TMDB_API_KEY absente de ce build APK.")
            }
            val builder = "https://api.themoviedb.org/3/$endpoint".toHttpUrlOrNull()?.newBuilder()
                ?: throw IllegalArgumentException("URL TMDB invalide")
            builder.addQueryParameter("api_key", apiKey)
            if (!params.containsKey("language")) {
                builder.addQueryParameter("language", "fr-FR")
            }
            params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
            val url = builder.build().toString()
            val hit = cache[url]
            if (hit != null && hit.expiresAt > System.currentTimeMillis()) {
                return@withContext hit.body
            }
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "GrinchTV-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Erreur TMDB (${resp.code})")
                }
                if (cache.size > 300) cache.clear()
                cache[url] = CacheEntry(System.currentTimeMillis() + 10 * 60_000L, body)
                body
            }
        }

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    suspend fun fetchTrending(page: Int = 1): List<TmdbMedia> {
        val raw = get("trending/all/week", mapOf("page" to page.toString()))
        val parsed = json.decodeFromString<TmdbListResponse>(raw)
        return parsed.results.filter { it.media_type == "movie" || it.media_type == "tv" }
    }

    suspend fun fetchMoviesCategory(category: String, page: Int = 1): TmdbListResponse {
        val raw = get("movie/$category", mapOf("page" to page.toString(), "region" to "FR"))
        val parsed = json.decodeFromString<TmdbListResponse>(raw)
        return parsed.copy(results = parsed.results.map { it.copy(media_type = "movie") })
    }

    suspend fun fetchSeriesCategory(category: String, page: Int = 1): TmdbListResponse {
        val raw = get("tv/$category", mapOf("page" to page.toString()))
        val parsed = json.decodeFromString<TmdbListResponse>(raw)
        return parsed.copy(results = parsed.results.map { it.copy(media_type = "tv") })
    }

    suspend fun fetchGenres(type: String): List<TmdbGenre> {
        val raw = get("genre/$type/list")
        val obj = json.parseToJsonElement(raw).jsonObject
        val arr = obj["genres"]?.jsonArray ?: return emptyList()
        return arr.map {
            json.decodeFromString<TmdbGenre>(it.toString())
        }
    }

    suspend fun discoverMedia(
        type: String,
        page: Int = 1,
        genreId: Int? = null,
        providerId: Int? = null,
        animeOnly: Boolean = false,
        sortBy: String = "popularity.desc"
    ): TmdbListResponse {
        val isRecent = sortBy == "recent_popular" || sortBy == "recent"
        val dateSort = if (type == "tv") "first_air_date.desc" else "primary_release_date.desc"
        val today = todayIso()

        val q = mutableMapOf(
            "page" to page.toString(),
            "sort_by" to if (isRecent) dateSort else sortBy,
            "include_adult" to "false"
        )
        if (isRecent) {
            if (type == "movie") q["primary_release_date.lte"] = today
            else q["first_air_date.lte"] = today
            q["vote_count.gte"] = when {
                type == "movie" -> "50"
                animeOnly -> "20"
                else -> "30"
            }
        } else if (sortBy == "vote_average.desc") {
            q["vote_count.gte"] = when {
                type == "movie" -> "250"
                animeOnly -> "80"
                else -> "120"
            }
        }
        if (animeOnly) {
            val g = linkedSetOf("16")
            if (genreId != null && genreId != 16) g.add(genreId.toString())
            q["with_genres"] = g.joinToString(",")
            q["with_original_language"] = "ja"
        } else if (genreId != null) {
            q["with_genres"] = genreId.toString()
        }
        if (providerId != null) {
            q["watch_region"] = "FR"
            q["with_watch_providers"] = providerId.toString()
        }

        val raw = get("discover/$type", q)
        val parsed = json.decodeFromString<TmdbListResponse>(raw)
        val filtered = parsed.results.filter {
            if (!isRecent) true else {
                val d = if (type == "tv") it.first_air_date else it.release_date
                !d.isNullOrBlank() && d <= today
            }
        }.map { it.copy(media_type = type) }
        return parsed.copy(results = filtered)
    }

    suspend fun searchMulti(query: String, page: Int = 1): List<TmdbMedia> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val raw = get("search/multi", mapOf("query" to clean, "page" to page.toString(), "include_adult" to "false"))
        val parsed = json.decodeFromString<TmdbListResponse>(raw)
        return parsed.results.filter { it.media_type == "movie" || it.media_type == "tv" }
    }

    suspend fun fetchMediaDetails(type: String, id: Int): TmdbMediaDetails {
        val raw = get("$type/$id", mapOf("append_to_response" to "credits,recommendations,similar"))
        val parsed = json.decodeFromString<TmdbMediaDetails>(raw)
        return parsed.copy(
            media_type = type,
            recommendations = parsed.recommendations?.copy(
                results = parsed.recommendations.results.map { it.copy(media_type = type) }
            ),
            similar = parsed.similar?.copy(
                results = parsed.similar.results.map { it.copy(media_type = type) }
            )
        )
    }

    suspend fun fetchSeasonEpisodes(tvId: Int, seasonNumber: Int): List<TmdbEpisode> {
        val raw = get("tv/$tvId/season/$seasonNumber")
        val obj = json.parseToJsonElement(raw).jsonObject
        val arr = obj["episodes"]?.jsonArray ?: return emptyList()
        return arr.map { json.decodeFromString<TmdbEpisode>(it.toString()) }
    }

    suspend fun fetchCollectionParts(collectionId: Int): Pair<String, List<TmdbMedia>> {
        val raw = get("collection/$collectionId")
        val obj = json.parseToJsonElement(raw).jsonObject
        val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
        val today = todayIso()
        val parts = obj["parts"]?.jsonArray?.mapNotNull {
            runCatching { json.decodeFromString<TmdbMedia>(it.toString()) }.getOrNull()
        }?.filter { !it.release_date.isNullOrBlank() && it.release_date <= today }
            ?.sortedBy { it.release_date.orEmpty() }
            ?.map { it.copy(media_type = "movie") }
            ?: emptyList()
        return name to parts
    }

    suspend fun fetchTrailer(type: String, id: Int): TmdbVideo? {
        for (lang in listOf("fr-FR", "en-US")) {
            val best = runCatching {
                val raw = get("$type/$id/videos", mapOf("language" to lang))
                val obj = json.parseToJsonElement(raw).jsonObject
                val vids = obj["results"]?.jsonArray?.mapNotNull {
                    runCatching { json.decodeFromString<TmdbVideo>(it.toString()) }.getOrNull()
                } ?: emptyList()
                vids.filter { it.site.equals("YouTube", true) && it.key.isNotBlank() }
                    .sortedByDescending {
                        (if (it.type == "Trailer") 10 else if (it.type == "Teaser") 5 else 0) +
                            (if (it.official) 2 else 0)
                    }.firstOrNull()
            }.getOrNull()
            if (best != null) return best
        }
        return null
    }

    suspend fun fetchPersonDetails(personId: Int): TmdbPersonDetails {
        val raw = get("person/$personId", mapOf("append_to_response" to "combined_credits"))
        val obj = json.parseToJsonElement(raw).jsonObject
        val combined = obj["combined_credits"]?.jsonObject
        val all = buildList {
            combined?.get("cast")?.jsonArray?.forEach { add(it) }
            combined?.get("crew")?.jsonArray?.forEach { add(it) }
        }
        val byKey = LinkedHashMap<String, TmdbMedia>()
        for (el in all) {
            val item = runCatching { json.decodeFromString<TmdbMedia>(el.toString()) }.getOrNull() ?: continue
            if (item.media_type != "movie" && item.media_type != "tv") continue
            val key = "${item.media_type}-${item.id}"
            if (!byKey.containsKey(key)) byKey[key] = item
        }
        return TmdbPersonDetails(
            id = obj["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: personId,
            name = obj["name"]?.jsonPrimitive?.content.orEmpty(),
            biography = obj["biography"]?.jsonPrimitive?.content.orEmpty(),
            birthday = (obj["birthday"] as? JsonPrimitive)?.content?.takeIf { it != "null" },
            place_of_birth = (obj["place_of_birth"] as? JsonPrimitive)?.content?.takeIf { it != "null" },
            known_for_department = obj["known_for_department"]?.jsonPrimitive?.content.orEmpty(),
            profile_path = (obj["profile_path"] as? JsonPrimitive)?.content?.takeIf { it != "null" },
            credits = byKey.values.sortedByDescending { it.popularity }.take(48)
        )
    }

    suspend fun checkAvailability(
        source: PlayerSource,
        target: PlaybackTarget,
        config: StreamConfig
    ): Boolean = withContext(Dispatchers.IO) {
        when (source) {
            PlayerSource.HEIWA -> runCatching {
                val base = config.heiwaBaseUrl.trimEnd('/')
                val req = Request.Builder()
                    .url("$base/api/v1/media/${target.type}/${target.id}")
                    .header("Accept", "application/json")
                    .header("X-Requested-With", "heiwa-web")
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use false
                    val obj = json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                    obj["hasLinks"]?.jsonPrimitive?.booleanOrNull == true
                }
            }.getOrDefault(false)

            PlayerSource.BLINKFLUX -> runCatching {
                val route = if (target.type == "movie") "movies/${target.id}"
                else "series/${target.id}/${target.season.coerceAtLeast(1)}/${target.episode.coerceAtLeast(1)}"
                val url = "${config.blinkFluxBaseUrl.trimEnd('/')}?route=$route&api_key=${config.blinkFluxApiKey}"
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use false
                    val obj = json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                    obj["success"]?.jsonPrimitive?.booleanOrNull == true
                }
            }.getOrDefault(false)

            PlayerSource.MOVIEZ -> runCatching {
                val base = config.moviezBaseUrl.trimEnd('/')
                val path = if (target.type == "movie") "/${target.id}?lang=vf"
                else "/serie/${target.id}/${target.season.coerceAtLeast(1)}/${target.episode.coerceAtLeast(1)}?lang=vf"
                val req = Request.Builder()
                    .url("$base$path")
                    .header("Referer", "$base/")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()
                client.newCall(req).execute().use { r ->
                    r.isSuccessful && (r.body?.string()?.contains("window.P2") == true)
                }
            }.getOrDefault(false)

            PlayerSource.NYXORA -> true
        }
    }

    private data class RawReleaseDateRow(
        val country: String,
        val type: Int,
        val iso: String
    )

    private val parisTz: TimeZone get() = TimeZone.getTimeZone("Europe/Paris")
    private val utcTz: TimeZone get() = TimeZone.getTimeZone("UTC")

    private fun todayFranceIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = parisTz }.format(Date())

    private fun parseIsoToUtcCal(iso: String): Calendar? {
        val clean = iso.trim().take(10)
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(clean) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        return Calendar.getInstance(utcTz).apply {
            clear()
            set(y, mo - 1, d, 12, 0, 0)
        }
    }

    private fun formatUtcCalIso(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utcTz }.format(cal.time)

    private fun addDaysToIso(iso: String, days: Int): String {
        val cal = parseIsoToUtcCal(iso) ?: return iso.take(10)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatUtcCalIso(cal)
    }

    private fun addMonthsToIso(iso: String, months: Int): String {
        val cal = parseIsoToUtcCal(iso) ?: return iso.take(10)
        cal.add(Calendar.MONTH, months)
        return formatUtcCalIso(cal)
    }

    private fun diffDaysFromTodayFR(iso: String): Int {
        val target = parseIsoToUtcCal(iso) ?: return 0
        val today = parseIsoToUtcCal(todayFranceIso()) ?: return 0
        return Math.round((target.timeInMillis - today.timeInMillis) / 86_400_000.0).toInt()
    }

    private fun formatFranceDateCompact(iso: String): String {
        val clean = iso.trim().take(10)
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(clean) ?: return clean
        return "${m.groupValues[3]}/${m.groupValues[2]}/${m.groupValues[1]}"
    }

    private fun formatFranceDateFull(iso: String): String {
        val cal = parseIsoToUtcCal(iso) ?: return iso.take(10)
        return SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).apply { timeZone = parisTz }.format(cal.time)
    }

    private fun getFranceAirDateIso(
        airDate: String?,
        originCountry: List<String>,
        networks: List<TmdbNetwork>
    ): String? {
        val clean = airDate?.trim()?.take(10).orEmpty()
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(clean)) return null
        val americas = setOf("US", "CA", "MX", "BR", "AR", "CO", "CL", "PE")
        val euOrSimulcast = setOf(
            "FR", "BE", "CH", "LU", "GB", "DE", "ES", "IT", "NL", "SE", "NO", "DK", "FI", "PT", "PL", "IE"
        )
        val globalSameDay = Regex("""\b(netflix|prime video|amazon|apple tv|disney\+|disney plus)\b""", RegexOption.IGNORE_CASE)
        val usEveningNet = Regex(
            """\b(hbo|max|showtime|starz|amc|fx|cbs|nbc|abc|fox|the cw|syfy|usa network|tnt|tbs|hulu|peacock|paramount\+|adult swim|comedy central|cartoon network)\b""",
            RegexOption.IGNORE_CASE
        )
        val upper = originCountry.map { it.uppercase(Locale.US) }
        val isLocalEu = upper.any { it in euOrSimulcast }
        val isAmericas = upper.any { it in americas }
        val netNames = networks.joinToString(" ") { it.name }
        val isGlobalSameDay = globalSameDay.containsMatchIn(netNames)
        val isUsEvening = usEveningNet.containsMatchIn(netNames)
        return if (!isLocalEu && (isUsEvening || (isAmericas && !isGlobalSameDay))) {
            addDaysToIso(clean, 1)
        } else {
            clean
        }
    }

    private suspend fun fetchMovieReleaseDates(tmdbId: Int): List<RawReleaseDateRow>? =
        runCatching {
            val raw = get("movie/$tmdbId/release_dates")
            val obj = json.parseToJsonElement(raw).jsonObject
            val results = obj["results"]?.jsonArray ?: return@runCatching emptyList()
            buildList {
                for (el in results) {
                    val countryObj = el.jsonObject
                    val country = countryObj["iso_3166_1"]?.jsonPrimitive?.content.orEmpty()
                    val rds = countryObj["release_dates"]?.jsonArray ?: continue
                    for (rdEl in rds) {
                        val rd = rdEl.jsonObject
                        val type = rd["type"]?.jsonPrimitive?.content?.toIntOrNull() ?: continue
                        val date = rd["release_date"]?.jsonPrimitive?.content?.take(10).orEmpty()
                        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(date)) {
                            add(RawReleaseDateRow(country, type, date))
                        }
                    }
                }
            }
        }.getOrNull()

    private fun earliestRelease(rows: List<RawReleaseDateRow>, countries: List<String>, types: Set<Int>): String? =
        rows.asSequence()
            .filter { it.country in countries && it.type in types }
            .map { it.iso }
            .minOrNull()

    private fun makeUpcomingRelease(iso: String, isFranceExact: Boolean, isEstimated: Boolean = false) =
        UpcomingReleaseInfo(
            iso = iso,
            ribbonLabel = formatFranceDateCompact(iso),
            fullLabel = formatFranceDateFull(iso),
            isDigital = true,
            isFranceExact = isFranceExact,
            isEstimated = isEstimated,
            isUnavailable = false
        )

    private fun makePassedRelease(iso: String, isFranceExact: Boolean, isEstimated: Boolean = false) =
        UpcomingReleaseInfo(
            iso = iso,
            ribbonLabel = "Pas de source",
            fullLabel = "Aucune source disponible",
            isDigital = true,
            isFranceExact = isFranceExact,
            isEstimated = isEstimated,
            isUnavailable = true
        )

    private fun pickBestMovieReleaseDate(
        rows: List<RawReleaseDateRow>,
        fallbackIso: String?
    ): UpcomingReleaseInfo? {
        val todayFR = todayFranceIso()
        val frDigital = earliestRelease(rows, listOf("FR"), setOf(4))
        val frPhysical = earliestRelease(rows, listOf("FR"), setOf(5))
        val frTheatrical = earliestRelease(rows, listOf("FR"), setOf(3))
            ?: earliestRelease(rows, listOf("FR"), setOf(2))

        if (frDigital != null) {
            return if (frDigital > todayFR) makeUpcomingRelease(frDigital, true, false)
            else makePassedRelease(frDigital, true, false)
        }
        if (frPhysical != null) {
            return if (frPhysical > todayFR) makeUpcomingRelease(frPhysical, true, false)
            else makePassedRelease(frPhysical, true, false)
        }
        if (frTheatrical != null) {
            val est = addMonthsToIso(frTheatrical, 4)
            return if (est > todayFR) makeUpcomingRelease(est, true, true)
            else makePassedRelease(est, true, true)
        }
        val intlDigital = earliestRelease(rows, listOf("BE", "CH", "GB", "US", "CA", "DE", "ES", "IT", "NL"), setOf(4))
        if (intlDigital != null) {
            return if (intlDigital > todayFR) makeUpcomingRelease(intlDigital, false, false)
            else makePassedRelease(intlDigital, false, false)
        }
        val intlTheatrical = earliestRelease(rows, listOf("BE", "CH", "GB", "US"), setOf(3))
        if (intlTheatrical != null) {
            val est = addMonthsToIso(intlTheatrical, 4)
            return if (est > todayFR) makeUpcomingRelease(est, false, true)
            else makePassedRelease(est, false, true)
        }
        val cleanFallback = fallbackIso?.trim()?.take(10).orEmpty()
        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(cleanFallback)) {
            if (cleanFallback > todayFR) return makeUpcomingRelease(cleanFallback, false, false)
            val est = addMonthsToIso(cleanFallback, 4)
            return if (est > todayFR) makeUpcomingRelease(est, false, true)
            else makePassedRelease(est, false, true)
        }
        return null
    }

    private fun computeMovieCamHdEstimate(
        rows: List<RawReleaseDateRow>,
        fallbackIso: String?,
        todayFR: String = todayFranceIso()
    ): MovieCamHdEstimate? {
        val usTheatrical = earliestRelease(rows, listOf("US"), setOf(3, 2))
        val usDigital = earliestRelease(rows, listOf("US"), setOf(4, 5))
        val frTheatrical = earliestRelease(rows, listOf("FR"), setOf(3, 2))
        val frDigital = earliestRelease(rows, listOf("FR"), setOf(4, 5))
        val cleanFallback = fallbackIso?.trim()?.take(10)?.takeIf { Regex("""^\d{4}-\d{2}-\d{2}$""").matches(it) }

        val earliestTheatrical = listOfNotNull(frTheatrical, usTheatrical).minOrNull() ?: cleanFallback
        if (earliestTheatrical == null || earliestTheatrical > todayFR) return null

        val usEstimateIso = usDigital ?: usTheatrical?.let { addDaysToIso(it, 45) }
        val frEstimateIso = frDigital ?: frTheatrical?.let { addMonthsToIso(it, 4) }

        var startIso: String? = null
        var endIso: String? = null
        when {
            usEstimateIso != null && frEstimateIso != null -> {
                startIso = if (usEstimateIso <= frEstimateIso) usEstimateIso else frEstimateIso
                endIso = if (usEstimateIso <= frEstimateIso) frEstimateIso else usEstimateIso
            }
            usEstimateIso != null || frEstimateIso != null -> {
                startIso = usEstimateIso ?: frEstimateIso
                endIso = startIso
            }
            cleanFallback != null -> {
                startIso = addDaysToIso(cleanFallback, 45)
                endIso = addMonthsToIso(cleanFallback, 4)
            }
        }
        if (startIso == null || endIso == null) return null
        if (todayFR >= endIso) return null

        val parts = mutableListOf<String>()
        if (usDigital != null) parts.add("Numérique US : ${formatFranceDateFull(usDigital)}")
        else if (usTheatrical != null) parts.add("Cinéma US : ${formatFranceDateFull(usTheatrical)} (+45 j)")
        if (frDigital != null) parts.add("Numérique FR : ${formatFranceDateFull(frDigital)}")
        else if (frTheatrical != null) parts.add("Cinéma FR : ${formatFranceDateFull(frTheatrical)} (+4 mois)")
        val tooltip = if (parts.isNotEmpty()) parts.joinToString(" · ") else "Estimation basée sur la date de sortie cinéma"

        if (todayFR < startIso) {
            val detailLabel = if (startIso == endIso) {
                "HD estimée vers le ${formatFranceDateFull(startIso)}"
            } else {
                "HD estimée entre le ${formatFranceDateFull(startIso)} et le ${formatFranceDateFull(endIso)}"
            }
            return MovieCamHdEstimate(
                phase = "cam",
                confirmed = false,
                startIso = startIso,
                endIso = endIso,
                badgeLabel = "Version CAM",
                detailLabel = detailLabel,
                tooltip = tooltip
            )
        }
        return MovieCamHdEstimate(
            phase = "transition",
            confirmed = false,
            startIso = startIso,
            endIso = endIso,
            badgeLabel = "HD possible (VO)",
            detailLabel = "VF HD attendue vers le ${formatFranceDateFull(endIso)}",
            tooltip = tooltip
        )
    }

    suspend fun checkHeiwaInfo(
        tmdbId: Int,
        type: String,
        config: StreamConfig,
        localServerBaseUrl: String
    ): HeiwaAvailabilityInfo = withContext(Dispatchers.IO) {
        val local = localServerBaseUrl.trimEnd('/')
        if (local.isNotEmpty()) {
            val baseEnc = java.net.URLEncoder.encode(config.heiwaBaseUrl.trimEnd('/'), "UTF-8")
            val fromLocal = runCatching {
                val req = Request.Builder()
                    .url("$local/api/heiwa/availability?type=$type&id=$tmdbId&base=$baseEnc&refresh=1")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val obj = json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                    val available = obj["available"]?.jsonPrimitive?.booleanOrNull == true
                    val hq = obj["hauteQualite"]?.jsonPrimitive?.booleanOrNull
                    val qStatus = (obj["qualityStatus"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
                    val hdLangs = obj["hdLanguages"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }.orEmpty()
                    val camLangs = obj["camLanguages"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }.orEmpty()
                    HeiwaAvailabilityInfo(
                        available = available,
                        hauteQualite = hq,
                        qualityStatus = qStatus,
                        hdLanguages = hdLangs,
                        camLanguages = camLangs
                    )
                }
            }.getOrNull()
            if (fromLocal != null) return@withContext fromLocal
        }

        runCatching {
            val base = config.heiwaBaseUrl.trimEnd('/')
            val req = Request.Builder()
                .url("$base/api/v1/media/$type/$tmdbId")
                .header("Accept", "application/json")
                .header("X-Requested-With", "heiwa-web")
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use HeiwaAvailabilityInfo(available = false)
                val obj = json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                val hasLinks = obj["hasLinks"]?.jsonPrimitive?.booleanOrNull == true
                val hq = obj["hauteQualite"]?.jsonPrimitive?.booleanOrNull
                    ?: obj["haute_qualite"]?.jsonPrimitive?.booleanOrNull
                HeiwaAvailabilityInfo(
                    available = hasLinks,
                    hauteQualite = hq,
                    qualityStatus = if (hasLinks && hq == true) "hd" else null
                )
            }
        }.getOrDefault(HeiwaAvailabilityInfo(available = false))
    }

    suspend fun resolveUpcomingFranceRelease(
        details: TmdbMediaDetails,
        type: String,
        config: StreamConfig,
        localServerBaseUrl: String
    ): UpcomingReleaseInfo? {
        val todayFR = todayFranceIso()
        val baseDate = (if (type == "tv") details.first_air_date else details.release_date)?.trim()?.take(10).orEmpty()

        val dateInfo: UpcomingReleaseInfo? = if (type == "movie") {
            if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(baseDate) && diffDaysFromTodayFR(baseDate) < -240) {
                makePassedRelease(baseDate, isFranceExact = false, isEstimated = false)
            } else {
                val rows = fetchMovieReleaseDates(details.id)
                if (rows == null) {
                    if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(baseDate)) {
                        val est = addMonthsToIso(baseDate, 4)
                        if (est > todayFR) makeUpcomingRelease(est, false, true)
                        else makePassedRelease(est, false, true)
                    } else null
                } else {
                    pickBestMovieReleaseDate(rows, baseDate)
                }
            }
        } else {
            if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(baseDate)) {
                null
            } else if (diffDaysFromTodayFR(baseDate) < -2) {
                makePassedRelease(baseDate, isFranceExact = true, isEstimated = false)
            } else {
                val frIso = getFranceAirDateIso(details.first_air_date ?: baseDate, details.origin_country, details.networks)
                if (frIso != null) {
                    if (frIso > todayFR) makeUpcomingRelease(frIso, true, false)
                    else makePassedRelease(frIso, true, false)
                } else null
            }
        }

        if (dateInfo == null) return null

        val target = PlaybackTarget(
            id = details.id,
            type = type,
            title = details.displayTitle,
            season = 1,
            episode = 1
        )
        val hasHeiwa = checkHeiwaInfo(details.id, type, config, localServerBaseUrl).available
        if (hasHeiwa) return null
        val hasBlink = checkAvailability(PlayerSource.BLINKFLUX, target, config)
        if (hasBlink) return null
        val hasMoviez = checkAvailability(PlayerSource.MOVIEZ, target, config)
        if (hasMoviez) return null

        return dateInfo
    }

    suspend fun resolveMovieCamHdEstimate(
        details: TmdbMediaDetails,
        config: StreamConfig,
        localServerBaseUrl: String
    ): MovieCamHdEstimate? {
        val todayFR = todayFranceIso()
        val baseDate = details.release_date?.trim()?.take(10).orEmpty()
        val rows = fetchMovieReleaseDates(details.id).orEmpty()
        val heiwaInfo = checkHeiwaInfo(details.id, "movie", config, localServerBaseUrl)
        val dateEstimate = computeMovieCamHdEstimate(rows, baseDate, todayFR)

        return when {
            heiwaInfo.available && heiwaInfo.qualityStatus == "hd" -> {
                val langsText = heiwaInfo.hdLanguages.joinToString(", ")
                val isRecentOrWindow = dateEstimate != null ||
                    !Regex("""^\d{4}-\d{2}-\d{2}$""").matches(baseDate) ||
                    diffDaysFromTodayFR(baseDate) >= -240
                if (!isRecentOrWindow) null else MovieCamHdEstimate(
                    phase = "hd",
                    confirmed = true,
                    badgeLabel = "HD disponible",
                    detailLabel = if (langsText.isNotBlank()) "HeiwaStream · $langsText" else "Version HD confirmée sur HeiwaStream",
                    tooltip = if (dateEstimate != null) "Version HD déjà disponible sur HeiwaStream (${dateEstimate.tooltip})" else "Version HD confirmée en temps réel sur HeiwaStream"
                )
            }
            heiwaInfo.available && heiwaInfo.qualityStatus == "mixed" -> {
                val parts = mutableListOf<String>()
                if (heiwaInfo.hdLanguages.isNotEmpty()) parts.add("HD : ${heiwaInfo.hdLanguages.joinToString(", ")}")
                if (heiwaInfo.camLanguages.isNotEmpty()) parts.add("CAM : ${heiwaInfo.camLanguages.joinToString(", ")}")
                dateEstimate?.endIso?.let { parts.add("HD complète vers le ${formatFranceDateFull(it)}") }
                MovieCamHdEstimate(
                    phase = "mixed",
                    confirmed = true,
                    startIso = dateEstimate?.startIso,
                    endIso = dateEstimate?.endIso,
                    badgeLabel = "HD partielle",
                    detailLabel = parts.joinToString(" · ").ifBlank { "Certaines versions encore en CAM sur HeiwaStream" },
                    tooltip = dateEstimate?.tooltip ?: "Qualité mixte détectée en temps réel sur HeiwaStream"
                )
            }
            heiwaInfo.available && heiwaInfo.qualityStatus == "cam" -> {
                val camText = if (heiwaInfo.camLanguages.isNotEmpty()) " (${heiwaInfo.camLanguages.joinToString(", ")})" else ""
                val isTransition = dateEstimate?.phase == "transition"
                MovieCamHdEstimate(
                    phase = "cam",
                    confirmed = true,
                    startIso = dateEstimate?.startIso,
                    endIso = dateEstimate?.endIso,
                    badgeLabel = "Version CAM",
                    detailLabel = when {
                        dateEstimate != null && isTransition -> "Toujours CAM$camText · ${dateEstimate.detailLabel}"
                        dateEstimate != null -> dateEstimate.detailLabel
                        else -> "Confirmé CAM sur HeiwaStream$camText"
                    },
                    tooltip = dateEstimate?.tooltip ?: "Confirmé CAM en temps réel sur HeiwaStream$camText"
                )
            }
            else -> dateEstimate
        }
    }

    suspend fun sendDiscordRequest(target: RequestModalTarget, note: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val webhook = BuildConfig.DISCORD_WEBHOOK_URL.trim()
            if (webhook.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Webhook Discord non configuré sur cet APK."))
            }
            val tmdbUrl = if (target.type == "movie") "https://www.themoviedb.org/movie/${target.id}"
            else "https://www.themoviedb.org/tv/${target.id}"
            val label = if (target.type == "movie") "Film" else "Série / Animé"
            val desc = buildString {
                appendLine("**$label** : ${target.title}")
                if (target.year.isNotBlank()) appendLine("**Année** : ${target.year}")
                appendLine("**TMDB ID** : ${target.id}")
                if (target.seasonNumber != null && target.episodes.isNotEmpty()) {
                    appendLine("**Saison ${target.seasonNumber}** : Épisodes ${target.episodes.joinToString(", ")}")
                }
                if (target.releaseDateFr.isNotBlank()) appendLine("**Sortie FR** : ${target.releaseDateFr}")
                appendLine("**Lien** : $tmdbUrl")
                if (note.isNotBlank()) appendLine("**Précision** : ${note.take(300)}")
            }
            val embed = JsonObject(
                mapOf(
                    "title" to JsonPrimitive("Nouvelle demande GrinchTV"),
                    "description" to JsonPrimitive(desc),
                    "color" to JsonPrimitive(0x65C429)
                )
            )
            val payload = JsonObject(
                mapOf(
                    "username" to JsonPrimitive("GrinchTV Demandes"),
                    "embeds" to JsonArray(listOf(embed))
                )
            ).toString()
            runCatching {
                val req = Request.Builder()
                    .url(webhook)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Erreur d'envoi (${resp.code})")
                }
            }
        }
}
