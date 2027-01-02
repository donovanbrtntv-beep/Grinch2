package fr.grinchtv.app.data

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

@Serializable
private data class DiskEpgProgram(
    val channelId: String,
    val title: String,
    val description: String,
    val category: String,
    val icon: String? = null,
    val start: Long,
    val stop: Long
)

@Serializable
private data class DiskEpgGuide(
    val updatedAt: Long,
    val byChannelId: Map<String, List<DiskEpgProgram>>,
    val channelNameToId: Map<String, String>,
    val iconByChannelId: Map<String, String>
)

class IptvRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val epgCacheFile = File(context.cacheDir, "native_epg_cache_v3.json")
    private val iptvOrgFrCacheFile = File(context.cacheDir, "iptv_org_countries_fr.m3u")
    private val iptvOrgStreamsCacheFile = File(context.cacheDir, "iptv_org_streams_fr.m3u")

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private val epgClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private val foreignRe = Regex(
        "(4\\s*afghanistan|4\\s*kurd|4\\s*music|persiana|africanews\\s*english|africa\\s*24\\s*english|euronews\\s*(english|german|greek|hungarian|italian|portuguese|russian|spanish)|france\\s*24\\s*(arabic|english|spanish|español|espanol)|iran\\s*nama)",
        RegexOption.IGNORE_CASE
    )
    private val diacriticsRe = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val noiseTagsRe = Regex("\\b(fhd|uhd|4k|hd|sd|hevc|h265|vip|fr|france|french)\\b", RegexOption.IGNORE_CASE)

    private val manualEpgAliases: Map<String, List<String>> = mapOf(
        // Généralistes / TNT
        "tf1" to listOf("TF1.fr", "TF1plus1.fr"),
        "tfi" to listOf("TF1.fr", "TF1plus1.fr"),
        "tf1ultra" to listOf("TF1.fr", "TF1plus1.fr"),
        "tf1seriefilm" to listOf("TF1SeriesFilms.fr"),
        "tf1seriesfilm" to listOf("TF1SeriesFilms.fr"),
        "tf1seriesfilms" to listOf("TF1SeriesFilms.fr"),
        "m6" to listOf("M6.fr", "M64K.fr"),
        "m64k" to listOf("M64K.fr", "M6.fr"),
        "tfx" to listOf("NT1.fr"),
        "nt1" to listOf("NT1.fr"),
        "rmcstory" to listOf("Numero23.fr"),
        "numero23" to listOf("Numero23.fr"),
        "rmclife" to listOf("Cherie25.fr"),
        "cherie25" to listOf("Cherie25.fr"),
        "cheri25" to listOf("Cherie25.fr"),
        "rmcdecouverte" to listOf("RMCDecouverte.fr"),
        "t18" to listOf("T18.fr"),
        "novo19" to listOf("NOVO19.fr"),
        "bfm" to listOf("BFMTV.fr"),
        "bfmtv" to listOf("BFMTV.fr"),
        "bfmlyon" to listOf("TeleLyonMetropole.fr"),
        "bfmalsace" to listOf("Alsace20.fr"),
        "bfmcotedazur" to listOf("AzurTV.fr"),
        "bfmnicecotedazur" to listOf("AzurTV.fr"),
        "bfmnormandie" to listOf("LaChaineNormande.fr"),
        "bfmmarseille" to listOf("ProvenceAzur.fr"),
        "bfmmarseilleprovence" to listOf("ProvenceAzur.fr"),
        "bfmtoulonvar" to listOf("VarAzur.fr"),
        "bfmvar" to listOf("VarAzur.fr"),
        "bfmdici" to listOf("DiciTvAlpes.fr", "DiciTvProvence.fr"),
        "bfmdicialpesdusud" to listOf("DiciTvAlpes.fr"),
        "bfmdicihauteprovence" to listOf("DiciTvProvence.fr"),
        "bfmbusiness" to listOf("BFMBusiness.fr"),
        "cnews" to listOf("CNews.fr", "CNewsPrime.fr"),
        "lci" to listOf("LCI.fr"),
        "lcilachaineinfo" to listOf("LCI.fr"),
        "franceinfo" to listOf("FranceInfo.fr"),
        "lcp" to listOf("LaChaineParlementaire.fr"),
        "lcpassembleenationale" to listOf("LaChaineParlementaire.fr"),
        "publicsenat" to listOf("LaChaineParlementaire.fr"),
        "lachaineparlementaire" to listOf("LaChaineParlementaire.fr"),
        "tv5monde" to listOf("TV5Monde.fr", "TV5MondeEurope.fr"),
        "tv5mondeeurope" to listOf("TV5Monde.fr", "TV5MondeEurope.fr"),
        "tv8montblanc" to listOf("8MontBlanc.fr"),
        "cstar" to listOf("CStar.fr"),
        "cstarhit" to listOf("CStarHitsFrance.fr"),
        "cstarhitsfrance" to listOf("CStarHitsFrance.fr"),
        // Sport
        "equipe" to listOf("LEquipe21.fr"),
        "lequipe" to listOf("LEquipe21.fr"),
        "lequipe21" to listOf("LEquipe21.fr"),
        "lachainelequipe" to listOf("LEquipe21.fr"),
        "infosport" to listOf("InfosportPlus.fr"),
        "infosport+" to listOf("InfosportPlus.fr"),
        "automoto" to listOf("ABMoteurs.fr"),
        "dazn" to listOf("DAZN.fr"),
        "dazn1" to listOf("DAZN.fr"),
        "beinsports1" to listOf("beINSPORTS1.fr"),
        "beinsport1" to listOf("beINSPORTS1.fr"),
        "beinsports2" to listOf("beINSPORTS2.fr"),
        "beinsport2" to listOf("beINSPORTS2.fr"),
        "beinsports3" to listOf("beINSPORTS3.fr"),
        "beinsport3" to listOf("beINSPORTS3.fr"),
        "eurosport" to listOf("Eurosport1.fr"),
        "eurosport1" to listOf("Eurosport1.fr"),
        "eurosport2" to listOf("Eurosport2.fr"),
        "rmcsport1" to listOf("RMCSport1.fr"),
        "rmcsport2" to listOf("RMCSport2.fr"),
        "rmcsport3" to listOf("RMCSport3.fr"),
        "rmcsport4" to listOf("RMCSport4.fr"),
        "sportenfrance" to listOf("SportEnFrance.fr"),
        // Canal+
        "canal+" to listOf("CanalPlus.fr"),
        "canal" to listOf("CanalPlus.fr"),
        "canal+cinema" to listOf("CanalPlusCinema.fr"),
        "canal+cinemas" to listOf("CanalPlusCinema.fr"),
        "canal+360" to listOf("CanalPlusSport360.fr"),
        "canal+sport360" to listOf("CanalPlusSport360.fr"),
        "canalsport" to listOf("CanalPlusSport.fr"),
        "canal+sport" to listOf("CanalPlusSport.fr"),
        "canal+foot" to listOf("CanalPlusFoot.fr"),
        "canal+boxoffice" to listOf("CanalPlusBoxOffice.fr"),
        "canal+grandecran" to listOf("CanalPlusGrandEcran.fr"),
        "canal+docs" to listOf("CanalPlusDocs.fr"),
        "canalseries" to listOf("CanalPlusSeries.fr"),
        "canal+series" to listOf("CanalPlusSeries.fr"),
        "canal+kids" to listOf("CanalPlusKIDS.fr"),
        "canal+pl" to listOf("CanalPlusPremierLeague.fr"),
        "canal+premierleague" to listOf("CanalPlusPremierLeague.fr"),
        "canal+ligue1" to listOf("CanalPlusLigue1.fr"),
        // Ciné+ & OCS & Cinéma/Séries (incl. renames Famiz -> Family, Club -> Festival, Premier -> OCS)
        "ocs" to listOf("CinePlusPremier.fr", "OCS.fr"),
        "cine+ocs" to listOf("CinePlusPremier.fr", "OCS.fr"),
        "cine+" to listOf("CinePlusPremier.fr"),
        "cine+premier" to listOf("CinePlusPremier.fr"),
        "cinepremier" to listOf("CinePlusPremier.fr"),
        "cine+frisson" to listOf("CinePlusFrisson.fr"),
        "cinefrisson" to listOf("CinePlusFrisson.fr"),
        "cine+frission" to listOf("CinePlusFrisson.fr"),
        "cine+emotion" to listOf("CinePlusEmotion.fr"),
        "cineemotion" to listOf("CinePlusEmotion.fr"),
        "cine+classic" to listOf("CinePlusClassic.fr"),
        "cineclassic" to listOf("CinePlusClassic.fr"),
        "cine+club" to listOf("CinePlusClub.fr"),
        "cineclub" to listOf("CinePlusClub.fr"),
        "cine+festival" to listOf("CinePlusClub.fr"),
        "cinefestival" to listOf("CinePlusClub.fr"),
        "cine+famiz" to listOf("CinePlusFamiz.fr"),
        "cinefamiz" to listOf("CinePlusFamiz.fr"),
        "cine+family" to listOf("CinePlusFamiz.fr"),
        "cinefamily" to listOf("CinePlusFamiz.fr"),
        "cinewestern" to listOf("CineWestern.fr"),
        "13emerue" to listOf("13eRue.fr"),
        "13erue" to listOf("13eRue.fr"),
        "tcm" to listOf("TCM.fr"),
        "tcmcinema" to listOf("TCM.fr"),
        "syfy" to listOf("Syfy.fr"),
        "scifi" to listOf("Syfy.fr"),
        "polar" to listOf("PolarPlus.fr"),
        "polar+" to listOf("PolarPlus.fr"),
        "comedie" to listOf("ComediePlus.fr"),
        "comedie+" to listOf("ComediePlus.fr"),
        "warnertv" to listOf("WarnerTV.fr"),
        "warner" to listOf("WarnerTV.fr"),
        "warnertvnext" to listOf("Toonami.fr", "WarnerTVNext.fr"),
        "toonami" to listOf("Toonami.fr", "WarnerTVNext.fr"),
        "parispremiere" to listOf("ParisPremiere.fr"),
        "tvbreizh" to listOf("TVBreizh.fr"),
        "rtl9" to listOf("RTL9.fr"),
        "teva" to listOf("Teva.fr"),
        "ab1" to listOf("AB1.fr"),
        // Doc / Jeunesse / Divertissement
        "tlc" to listOf("DiscoveryScience.fr", "TLC.fr"),
        "discoveryscience" to listOf("DiscoveryScience.fr", "TLC.fr"),
        "discovery" to listOf("DiscoveryChannel.fr"),
        "investigationdiscovery" to listOf("DiscoveryInvestigation.fr"),
        "abx" to listOf("ABXploreFR.fr"),
        "abxplore" to listOf("ABXploreFR.fr"),
        "abexplore" to listOf("ABXploreFR.fr"),
        "planete" to listOf("PlanetePlus.fr"),
        "planete+" to listOf("PlanetePlus.fr"),
        "planet" to listOf("PlanetePlus.fr"),
        "planete+aventure" to listOf("PlaneteAction.fr"),
        "planeteaction" to listOf("PlaneteAction.fr"),
        "planete+crime" to listOf("PLANETEJustice.fr"),
        "planete+crimeinvestigation" to listOf("PLANETEJustice.fr"),
        "planetejustice" to listOf("PLANETEJustice.fr"),
        "histoire" to listOf("Histoire.fr"),
        "histoiretv" to listOf("Histoire.fr"),
        "toutelhistoire" to listOf("TouteHistoire.fr"),
        "ushuaia" to listOf("UshuaiaTV.fr"),
        "ushuaiatv" to listOf("UshuaiaTV.fr"),
        "sciencevie" to listOf("ScienceEtVieTV.fr"),
        "scienceetvie" to listOf("ScienceEtVieTV.fr"),
        "scienceetvietv" to listOf("ScienceEtVieTV.fr"),
        "chassepeche" to listOf("ChasseEtPeche.fr"),
        "chasseetpeche" to listOf("ChasseEtPeche.fr"),
        "natgeo" to listOf("NationalGeographic.fr"),
        "nationalgeographic" to listOf("NationalGeographic.fr"),
        "nationalgeowild" to listOf("NatGeoWild.fr"),
        "natgeowild" to listOf("NatGeoWild.fr"),
        "nickelodeonteen" to listOf("Nickelodeon4Teen.fr"),
        "nickelodeon4teen" to listOf("Nickelodeon4Teen.fr"),
        "nickelodeonjr" to listOf("NickelodeonJunior.fr"),
        "nickelodeonjunior" to listOf("NickelodeonJunior.fr"),
        "nickjunior" to listOf("NickelodeonJunior.fr"),
        "nrjhits" to listOf("NRJHits.fr"),
        "m6music" to listOf("M6Music.fr"),
        "mcmtop" to listOf("MCMTop.fr"),
        "mezzo" to listOf("Mezzo.fr"),
        "mezzotv" to listOf("Mezzo.fr"),
        "crimedistrict" to listOf("CrimeDistrict.fr")
    )

    private fun buildMergedChannels(
        iptvOrgFr: String,
        iptvOrgStreamsFr: String,
        chainesFrText: String,
        chainesMondeText: String,
        vavooText: String
    ): List<IptvChannel> {
        val primary = parseM3u(iptvOrgFr + "\n" + iptvOrgStreamsFr, sourcePriority = 0)
            .filter {
                !foreignRe.containsMatchIn(it.name) &&
                    !foreignRe.containsMatchIn(it.tvgId) &&
                    !it.tvgId.contains("france24.fr@english", true) &&
                    !it.tvgId.contains("france24.fr@arabic", true) &&
                    !it.tvgId.contains("france24.fr@spanish", true)
            }
        val france = parseM3u(chainesFrText, sourcePriority = 1)
            .filter { !foreignRe.containsMatchIn(it.name) && !foreignRe.containsMatchIn(it.tvgId) }
        val monde = parseM3u(chainesMondeText, sourcePriority = 2)
            .filter { !foreignRe.containsMatchIn(it.name) && !foreignRe.containsMatchIn(it.tvgId) }
        val vavoo = parseM3u(vavooText, sourcePriority = 3)
            .filter { !foreignRe.containsMatchIn(it.name) && !foreignRe.containsMatchIn(it.tvgId) }

        return BouyguesSorter.sortAndDedupe(primary + france + monde + vavoo)
    }

    /**
     * Phase 1 (instantanée, sans réseau) : charge immédiatement les playlists embarquées
     * + le dernier cache local iptv-org pour ne jamais afficher un écran TV vide.
     */
    suspend fun loadCachedOrBundledChannels(): List<IptvChannel> = withContext(Dispatchers.IO) {
        val vavooText = readAsset("france_c1339bf0.m3u")
        val chainesFrText = readAsset("chaines-tv-france_aa33765c.m3u")
        val chainesMondeText = readAsset("chaines-tv-monde-fr.m3u")
        val cachedFr = runCatching { if (iptvOrgFrCacheFile.exists()) iptvOrgFrCacheFile.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        val cachedStreams = runCatching { if (iptvOrgStreamsCacheFile.exists()) iptvOrgStreamsCacheFile.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        buildMergedChannels(cachedFr, cachedStreams, chainesFrText, chainesMondeText, vavooText)
    }

    /**
     * Phase 2 (réseau en parallèle) : récupère iptv-org FR (flux adaptatifs Auto en tête),
     * met en cache disque, puis fusionne dans l'ordre exact :
     *   0: iptv-org (Auto multi-qualités d'abord)
     *   1: chaines-tv-france (playlist France)
     *   2: chaines-tv-monde-fr (playlist Monde FR)
     *   3: Vavoo (backup -> sans nom -> SD -> HD -> FHD -> 4K)
     */
    suspend fun loadAllChannels(): List<IptvChannel> = withContext(Dispatchers.IO) {
        val vavooText = readAsset("france_c1339bf0.m3u")
        val chainesFrText = readAsset("chaines-tv-france_aa33765c.m3u")
        val chainesMondeText = readAsset("chaines-tv-monde-fr.m3u")

        val (iptvOrgFr, iptvOrgStreamsFr) = coroutineScope {
            val d1 = async { fetchOptionalText("https://iptv-org.github.io/iptv/countries/fr.m3u") }
            val d2 = async { fetchOptionalText("https://raw.githubusercontent.com/iptv-org/iptv/master/streams/fr.m3u") }
            val fresh1 = d1.await()
            val fresh2 = d2.await()
            val resolved1 = if (fresh1.contains("#EXTINF", ignoreCase = true)) {
                runCatching { iptvOrgFrCacheFile.writeText(fresh1, Charsets.UTF_8) }
                fresh1
            } else {
                runCatching { if (iptvOrgFrCacheFile.exists()) iptvOrgFrCacheFile.readText(Charsets.UTF_8) else "" }.getOrDefault("")
            }
            val resolved2 = if (fresh2.contains("#EXTINF", ignoreCase = true)) {
                runCatching { iptvOrgStreamsCacheFile.writeText(fresh2, Charsets.UTF_8) }
                fresh2
            } else {
                runCatching { if (iptvOrgStreamsCacheFile.exists()) iptvOrgStreamsCacheFile.readText(Charsets.UTF_8) else "" }.getOrDefault("")
            }
            resolved1 to resolved2
        }

        buildMergedChannels(iptvOrgFr, iptvOrgStreamsFr, chainesFrText, chainesMondeText, vavooText)
    }

    private fun readAsset(name: String): String =
        runCatching { context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault("")

    private fun fetchOptionalText(url: String): String = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", "GrinchTV/1.0").build()
        client.newCall(req).execute().use { r ->
            if (r.isSuccessful) r.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    private fun extractAttr(line: String, name: String): String {
        val idx = line.indexOf("$name=\"", ignoreCase = true)
        if (idx == -1) return ""
        val start = idx + name.length + 2
        val end = line.indexOf('"', start)
        return if (end == -1) "" else line.substring(start, end).trim()
    }

    private fun parseM3u(content: String, sourcePriority: Int = 2): List<IptvChannel> {
        val out = mutableListOf<IptvChannel>()
        val lines = content.removePrefix("\uFEFF").lineSequence()
        var pendingTvgId = ""
        var pendingName = ""
        var pendingLogo = ""
        var pendingGroup = "Divers"
        var pendingChno: Int? = null

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#EXTM3U")) continue
            if (line.startsWith("#EXTINF:")) {
                val comma = line.lastIndexOf(',')
                val disp = if (comma != -1) line.substring(comma + 1).trim() else ""
                pendingTvgId = extractAttr(line, "tvg-id")
                val tvgName = extractAttr(line, "tvg-name")
                pendingName = (disp.ifEmpty { tvgName }.ifEmpty { "Chaîne ${out.size + 1}" })
                    .replace(Regex("\\s*\\(\\d+\\)\\s*$"), "").trim()
                pendingLogo = extractAttr(line, "tvg-logo")
                pendingGroup = extractAttr(line, "group-title").substringBefore(';').trim().ifEmpty { "Divers" }
                pendingChno = extractAttr(line, "tvg-chno").toIntOrNull()
                continue
            }
            if (line.startsWith("#")) continue
            val cleanUrl = line.substringBefore('|').trim()
            val lowerUrl = cleanUrl.lowercase(java.util.Locale.US)
            if (lowerUrl.contains("edge02.cdn.omxx.net")) {
                continue
            }
            if (cleanUrl.startsWith("https://", true) || cleanUrl.startsWith("http://", true)) {
                val idx = out.size + 1
                val name = pendingName.ifEmpty { "Chaîne $idx" }
                out.add(
                    IptvChannel(
                        id = if (pendingTvgId.isNotEmpty()) "$pendingTvgId-$idx" else "ch-$idx",
                        tvgId = pendingTvgId,
                        name = name,
                        logo = resolveLogoUrl(pendingLogo, cleanUrl),
                        group = inferFrenchCategory(name, pendingGroup),
                        channelNumber = pendingChno ?: idx,
                        url = cleanUrl,
                        sourcePriority = sourcePriority
                    )
                )
                pendingTvgId = ""
                pendingName = ""
                pendingLogo = ""
                pendingGroup = "Divers"
                pendingChno = null
            }
        }
        return out
    }

    private fun resolveLogoUrl(rawLogo: String, streamUrl: String): String {
        val trimmed = rawLogo.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true)) return trimmed
        if (trimmed.startsWith("//")) return "https:$trimmed"
        if (trimmed.startsWith("/")) {
            return runCatching {
                val resolved = java.net.URI(streamUrl).resolve(trimmed).toString()
                if (resolved.startsWith("https://", true) || resolved.startsWith("http://", true)) resolved else ""
            }.getOrDefault("")
        }
        return ""
    }

    private fun inferFrenchCategory(name: String, existingGroup: String): String {
        val lower = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(diacriticsRe, "")
        val rawG = Normalizer.normalize(existingGroup.lowercase(), Normalizer.Form.NFD).replace(diacriticsRe, "")
        return when {
            Regex("\\b(box office|canal\\s*play|ocs|tcm|paramount|13\\s*eme rue|13eme rue|action|polar|frisson|emotion|grand ecran|syfy|serie\\s*club|novelas|comedie|comedy central|starz|tf1 series|canal\\s*(?:\\+|plus)?\\s*(?:series|cinema|box office|grand ecran|action|emotion|family|premiere)|cine\\+|warner\\s*tv\\b)\\b").containsMatchIn(lower) -> "Cinéma & Séries"
            Regex("\\b(bfm\\s+(lille|lyon|paris|grand littoral|dici|cote d azur|marseille)|france 3\\s+(alpes|alsace|aquitaine|auvergne|basse|bourgogne|bretagne|centre|champagne|corse|franche|haute|languedoc|limousin|lorraine|midi|nord|paris|pays|picardie|poitou|provence|rhone|noa)|tv breizh|vosges tv|weo tv|telegrenoble|tl7|tv8 mont blanc)\\b").containsMatchIn(lower) -> "Régionales"
            Regex("\\b(bein|rmc sport|eurosport|dazn|multisports?|golf|tennis|rugby|l\\s*equipe|lequipe|infosport|sport|f1|moto\\s*gp|nba|ufc|foot|automoto|equidia|ligue\\s*1|canal\\s*(?:\\+|plus)?\\s*(?:sport|foot|formula|premier league|rugby|live|360))\\b").containsMatchIn(lower) || rawG.contains("sport") -> "Sport"
            Regex("\\b(gulli|nickelodeon|nick jr|cartoon|disney|piwi|tiji|canal j|canal\\+\\s*kids|teletoon|boomerang|boing|mangas|j-one|game one|toonami|kids|junior|okoo|gong|warner\\s*tv\\s*next|es1)\\b").containsMatchIn(lower) -> "Jeunesse"
            Regex("\\b(fashion tv|elle girl|my cuisine|myzen|luxe tv|kto|e!|e entertainment|bet\\b)\\b").containsMatchIn(lower) -> "Divertissement"
            Regex("\\b(bfm|cnews|c-news|lci|franceinfo|france info|france 24|euronews|bloomberg|cnn|cnbc|i24|lcp|public senat|cgtn|info|meteo)\\b").containsMatchIn(lower) -> "Info"
            Regex("\\b(nat geo|national geo|discovery|planete|rmc decouverte|histoire|ushuaia|animaux|science|trek|chasse|peche|crime district|investigation|museum|voyage|tlc|doc)\\b").containsMatchIn(lower) -> "Documentaire"
            Regex("\\b(mtv|nrj hits|trace|mezzo|mcm|melody|clubbing|rfm tv|m6 music|music|hits|vh1)\\b").containsMatchIn(lower) -> "Musique"
            Regex("\\b(tf\\s*1|tfi|france 2|france 3|france 4|france 5|arte|m6|w9|tmc|tfx|c8|c\\s*star|nrj 12|cherie?\\s*25|rmc life|rmc story|6ter|t18|novo\\s*19|canal\\+?|paris premiere|teva|rtl\\s*9|ab\\s*1|tv5\\s*monde|rts|la une|tipik)\\b").containsMatchIn(lower) -> "Généralistes"
            rawG.isNotBlank() && rawG != "france" && rawG != "general" -> existingGroup
            else -> "Divers"
        }
    }

    suspend fun loadEpgGuide(): EpgGuideData? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        // Check fresh disk cache (2h TTL)
        if (epgCacheFile.exists()) {
            val cached = runCatching {
                val disk = json.decodeFromString<DiskEpgGuide>(epgCacheFile.readText(Charsets.UTF_8))
                if (now - disk.updatedAt < 2 * 60 * 60_000L) disk else null
            }.getOrNull()
            if (cached != null) return@withContext cached.toDomain()
        }

        // Download XMLTV FR guide
        val fetched = runCatching {
            val req = Request.Builder()
                .url("https://xmltvfr.fr/xmltv/xmltv_fr.xml.gz")
                .header("User-Agent", "Mozilla/5.0 GrinchTV/1.0")
                .build()
            val bytes = epgClient.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                r.body?.bytes()
            } ?: return@runCatching null
            parseXmltvGz(bytes, now)
        }.getOrNull()

        if (fetched != null) {
            runCatching {
                epgCacheFile.writeText(json.encodeToString(fetched), Charsets.UTF_8)
            }
            return@withContext fetched.toDomain()
        }

        // Fallback to stale disk cache if offline
        if (epgCacheFile.exists()) {
            runCatching {
                json.decodeFromString<DiskEpgGuide>(epgCacheFile.readText(Charsets.UTF_8)).toDomain()
            }.getOrNull()
        } else null
    }

    private fun parseXmltvGz(gzBytes: ByteArray, nowMs: Long): DiskEpgGuide {
        val windowStart = nowMs - 2 * 60 * 60_000L
        val windowEnd = nowMs + 16 * 60 * 60_000L
        val byChannel = HashMap<String, MutableList<DiskEpgProgram>>()
        val nameToId = HashMap<String, String>()
        val icons = HashMap<String, String>()

        val sdf = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        fun parseTs(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            val normalized = if (raw.contains(' ')) raw.trim() else "${raw.trim()} +0000"
            return runCatching { sdf.parse(normalized)?.time ?: 0L }.getOrDefault(0L)
        }

        GZIPInputStream(ByteArrayInputStream(gzBytes)).use { gis ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(gis, "UTF-8")

            var event = parser.eventType
            var curChannelId = ""
            var curProgChannel = ""
            var curStart = 0L
            var curStop = 0L
            var curTitle = ""
            var curDesc = ""
            var curCat = ""
            var curIcon: String? = null
            var inChannel = false
            var inProg = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "channel" -> {
                                inChannel = true
                                curChannelId = parser.getAttributeValue(null, "id").orEmpty()
                                if (curChannelId.isNotEmpty()) {
                                    val fullNorm = normKey(curChannelId.substringBefore('@'))
                                    val baseNorm = normKey(curChannelId.substringBefore('@').substringBefore('.'))
                                    if (fullNorm.isNotEmpty() && !nameToId.containsKey(fullNorm)) {
                                        nameToId[fullNorm] = curChannelId
                                    }
                                    if (baseNorm.isNotEmpty() && !nameToId.containsKey(baseNorm)) {
                                        nameToId[baseNorm] = curChannelId
                                    }
                                    val basePlus = baseNorm.replace("plus", "+")
                                    if (basePlus.isNotEmpty() && !nameToId.containsKey(basePlus)) {
                                        nameToId[basePlus] = curChannelId
                                    }
                                    val baseNoPlus = baseNorm.replace("+", "plus")
                                    if (baseNoPlus.isNotEmpty() && !nameToId.containsKey(baseNoPlus)) {
                                        nameToId[baseNoPlus] = curChannelId
                                    }
                                }
                            }
                            "display-name" -> if (inChannel && curChannelId.isNotEmpty()) {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty()) {
                                    val k = normKey(text)
                                    if (k.isNotEmpty()) {
                                        nameToId[k] = curChannelId
                                        val kPlus = k.replace("+", "plus")
                                        val kSym = k.replace("plus", "+")
                                        if (!nameToId.containsKey(kPlus)) nameToId[kPlus] = curChannelId
                                        if (!nameToId.containsKey(kSym)) nameToId[kSym] = curChannelId
                                    }
                                }
                            }
                            "icon" -> {
                                val src = parser.getAttributeValue(null, "src")
                                if (!src.isNullOrBlank() && src.startsWith("http")) {
                                    if (inChannel && curChannelId.isNotEmpty()) {
                                        val existing = icons[curChannelId]
                                        val isSvg = src.substringBefore('?').endsWith(".svg", ignoreCase = true)
                                        val existingSvg = existing?.substringBefore('?')?.endsWith(".svg", ignoreCase = true) == true
                                        if (existing == null || (existingSvg && !isSvg)) {
                                            icons[curChannelId] = src
                                        }
                                    } else if (inProg && curIcon == null) {
                                        curIcon = src
                                    }
                                }
                            }
                            "programme" -> {
                                inProg = true
                                curProgChannel = parser.getAttributeValue(null, "channel").orEmpty()
                                curStart = parseTs(parser.getAttributeValue(null, "start"))
                                curStop = parseTs(parser.getAttributeValue(null, "stop"))
                                curTitle = ""
                                curDesc = ""
                                curCat = ""
                                curIcon = null
                            }
                            "title" -> if (inProg && curTitle.isEmpty()) curTitle = safeNextText(parser).trim()
                            "desc" -> if (inProg && curDesc.isEmpty()) curDesc = safeNextText(parser).trim()
                            "category" -> if (inProg && curCat.isEmpty()) curCat = safeNextText(parser).trim()
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name) {
                            "channel" -> {
                                inChannel = false
                                curChannelId = ""
                            }
                            "programme" -> {
                                if (inProg && curProgChannel.isNotEmpty() && curTitle.isNotEmpty() &&
                                    curStart > 0 && curStop > curStart &&
                                    curStop >= windowStart && curStart <= windowEnd
                                ) {
                                    byChannel.getOrPut(curProgChannel) { mutableListOf() }.add(
                                        DiskEpgProgram(
                                            channelId = curProgChannel,
                                            title = curTitle,
                                            description = curDesc,
                                            category = curCat,
                                            icon = curIcon,
                                            start = curStart,
                                            stop = curStop
                                        )
                                    )
                                }
                                inProg = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }

        val sorted = byChannel.mapValues { (_, list) -> list.sortedBy { it.start } }
        return DiskEpgGuide(
            updatedAt = nowMs,
            byChannelId = sorted,
            channelNameToId = nameToId,
            iconByChannelId = icons
        )
    }

    private fun safeNextText(parser: XmlPullParser): String =
        runCatching { parser.nextText() }.getOrDefault("")

    private fun DiskEpgGuide.toDomain(): EpgGuideData = EpgGuideData(
        updatedAt = updatedAt,
        byChannelId = byChannelId.mapValues { (_, list) ->
            list.map { EpgProgramItem(it.channelId, it.title, it.description, it.category, it.icon, it.start, it.stop) }
        },
        channelNameToId = channelNameToId,
        iconByChannelId = iconByChannelId
    )

    private fun normKey(raw: String): String {
        val noDia = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD).replace(diacriticsRe, "")
        return noDia.replace(noiseTagsRe, " ").replace(Regex("[^a-z0-9+]"), "")
    }

    private fun hasPrograms(guide: EpgGuideData, id: String?): Boolean =
        !id.isNullOrBlank() && !guide.byChannelId[id].isNullOrEmpty()

    private fun resolveCandidateList(rawKeys: List<String>, guide: EpgGuideData, requirePrograms: Boolean): String? {
        fun tryRawId(candidate: String?): String? {
            if (candidate.isNullOrBlank()) return null
            if (requirePrograms) {
                if (hasPrograms(guide, candidate)) return candidate
            } else {
                if (guide.iconByChannelId[candidate]?.isNotBlank() == true) return candidate
            }
            // Case-insensitive / normalized lookup against channelNameToId (handles CinePlusFamiz.fr vs cineplusfamizfr)
            val normFull = normKey(candidate.substringBefore('@'))
            val mapped = guide.channelNameToId[normFull]
                ?: guide.channelNameToId[normKey(candidate.substringBefore('@').substringBefore('.'))]
            if (mapped != null) {
                if (requirePrograms && hasPrograms(guide, mapped)) return mapped
                if (!requirePrograms && guide.iconByChannelId[mapped]?.isNotBlank() == true) return mapped
            }
            val directMatch = if (requirePrograms) {
                guide.byChannelId.keys.firstOrNull {
                    it.equals(candidate, ignoreCase = true) && hasPrograms(guide, it)
                }
            } else {
                guide.iconByChannelId.keys.firstOrNull {
                    it.equals(candidate, ignoreCase = true) && guide.iconByChannelId[it]?.isNotBlank() == true
                }
            }
            return directMatch
        }

        for (raw in rawKeys) {
            if (raw.isBlank()) continue
            tryRawId(raw)?.let { return it }
            val strippedAt = raw.substringBefore('@')
            if (strippedAt != raw) tryRawId(strippedAt)?.let { return it }

            val variants = linkedSetOf(
                normKey(raw),
                BouyguesSorter.normalizeChannelKey(raw),
                normKey(raw).replace("+", "plus"),
                normKey(raw).replace("plus", "+"),
                BouyguesSorter.normalizeChannelKey(raw).replace("+", "plus"),
                BouyguesSorter.normalizeChannelKey(raw).replace("plus", "+")
            ).filter { it.isNotEmpty() }

            for (v in variants) {
                manualEpgAliases[v]?.forEach { aliasId ->
                    tryRawId(aliasId)?.let { return it }
                }
                guide.channelNameToId[v]?.let { mapped ->
                    tryRawId(mapped)?.let { return it }
                }
            }
        }
        return null
    }

    fun resolveEpgChannelId(channel: IptvChannel, guide: EpgGuideData?): String? {
        if (guide == null) return null
        val keys = buildList {
            if (channel.tvgId.isNotBlank()) add(channel.tvgId)
            add(channel.name)
            channel.allStreams.forEach { if (it.rawName.isNotBlank() && it.rawName != channel.name) add(it.rawName) }
        }
        return resolveCandidateList(keys, guide, requirePrograms = true)
    }

    fun getNowNext(channel: IptvChannel, guide: EpgGuideData?, effectiveNowMs: Long): EpgNowNext {
        val id = resolveEpgChannelId(channel, guide) ?: return EpgNowNext(null, null, 0f)
        val programs = guide?.byChannelId?.get(id) ?: return EpgNowNext(null, null, 0f)
        val currentIdx = programs.indexOfFirst { effectiveNowMs in it.start until it.stop }
        if (currentIdx == -1) {
            val next = programs.firstOrNull { it.start > effectiveNowMs }
            return EpgNowNext(null, next, 0f)
        }
        val current = programs[currentIdx]
        val next = programs.getOrNull(currentIdx + 1)
        val duration = (current.stop - current.start).coerceAtLeast(1L).toFloat()
        val progress = ((effectiveNowMs - current.start).toFloat() / duration).coerceIn(0f, 1f)
        return EpgNowNext(current, next, progress)
    }

    fun getChannelEpgLogo(channel: IptvChannel, guide: EpgGuideData?): String {
        if (guide == null) return ""
        val byProgId = resolveEpgChannelId(channel, guide)
        if (byProgId != null) {
            guide.iconByChannelId[byProgId]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val keys = buildList {
            if (channel.tvgId.isNotBlank()) add(channel.tvgId)
            add(channel.name)
            channel.allStreams.forEach { if (it.rawName.isNotBlank() && it.rawName != channel.name) add(it.rawName) }
        }
        val iconId = resolveCandidateList(keys, guide, requirePrograms = false)
        return if (iconId != null) guide.iconByChannelId[iconId].orEmpty() else ""
    }

    private val eveningFillerRe = Regex(
        "^(m[eé]t[eé]o|tirage du loto|my million|euromillions|euro millions|loto|keno|journal|le 20\\s?h|le 19\\s?45|jt\\b|flash info|info trafic|petits plats|tout le sport|c['’]est canteloup|nos chers voisins|sc[eè]nes de m[eé]nages|un si grand soleil|demain nous appartient|plus belle la vie|la bo[iî]te [aà] questions|bande[- ]annonce|programmes de la nuit|fin des programmes|d[eé]crochage)\\b",
        RegexOption.IGNORE_CASE
    )

    private fun isEveningFiller(prog: EpgProgramItem): Boolean {
        val durationMin = (prog.stop - prog.start) / 60_000L
        if (durationMin < 20L) return true
        val title = prog.title.trim()
        if (eveningFillerRe.containsMatchIn(title)) return true
        val cat = prog.category.trim().lowercase(Locale.FRANCE)
        if (durationMin < 35L && Regex("\\b(m[eé]t[eé]o|loterie|jeux d'argent|bulletin)\\b").containsMatchIn(cat)) {
            return true
        }
        return false
    }

    fun getChannelEveningPrograms(
        channel: IptvChannel,
        guide: EpgGuideData?,
        nowMs: Long = System.currentTimeMillis()
    ): EpgEveningPrograms {
        val id = resolveEpgChannelId(channel, guide) ?: return EpgEveningPrograms(null, null)
        val programs = guide?.byChannelId?.get(id) ?: return EpgEveningPrograms(null, null)
        if (programs.isEmpty()) return EpgEveningPrograms(null, null)

        val cal = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
        fun atTime(dayOffset: Int, hour: Int, minute: Int): Long {
            val c = cal.clone() as java.util.Calendar
            c.add(java.util.Calendar.DAY_OF_YEAR, dayOffset)
            c.set(java.util.Calendar.HOUR_OF_DAY, hour)
            c.set(java.util.Calendar.MINUTE, minute)
            c.set(java.util.Calendar.SECOND, 0)
            c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }

        val primeStart = atTime(0, 20, 40)
        val primeTarget = atTime(0, 21, 10)
        val primeEnd = atTime(0, 22, 25)
        val probeTs = atTime(0, 21, 20)
        val lateEnd = atTime(1, 2, 0)

        fun scorePrime(p: EpgProgramItem): Long {
            val durMin = (p.stop - p.start) / 60_000L
            val dist = kotlin.math.abs(p.start - primeTarget)
            val lengthBonus = if (durMin >= 45L) 15 * 60_000L else 0L
            return dist - lengthBonus
        }

        val inPrime = programs.filter { it.start in primeStart..primeEnd }
        val idealPrime = inPrime.filter { (it.stop - it.start) / 60_000L >= 25L && !isEveningFiller(it) }
        val longPrime = inPrime.filter { (it.stop - it.start) / 60_000L >= 25L }

        val first: EpgProgramItem? = when {
            idealPrime.isNotEmpty() -> idealPrime.minByOrNull { scorePrime(it) }
            longPrime.isNotEmpty() -> longPrime.minByOrNull { scorePrime(it) }
            else -> programs.firstOrNull { probeTs in it.start until it.stop && (it.stop - it.start) / 60_000L >= 25L && !isEveningFiller(it) }
                ?: programs.firstOrNull { probeTs in it.start until it.stop && (it.stop - it.start) / 60_000L >= 25L }
                ?: programs.firstOrNull { it.start in (primeStart - 25 * 60_000L)..primeEnd && !isEveningFiller(it) }
                ?: programs.firstOrNull { probeTs in it.start until it.stop }
        }

        var second: EpgProgramItem? = null
        if (first != null) {
            val afterFirst = programs.filter {
                it != first && it.start >= first.stop - 5 * 60_000L && it.start <= lateEnd
            }
            second = afterFirst.firstOrNull { (it.stop - it.start) / 60_000L >= 20L && !isEveningFiller(it) }
                ?: afterFirst.firstOrNull { (it.stop - it.start) / 60_000L >= 15L }
                ?: afterFirst.firstOrNull()
        }

        return EpgEveningPrograms(first, second)
    }

    fun getTonightProgram(channel: IptvChannel, guide: EpgGuideData?, targetMs: Long): EpgProgramItem? {
        return getChannelEveningPrograms(channel, guide, targetMs).first
    }
}
