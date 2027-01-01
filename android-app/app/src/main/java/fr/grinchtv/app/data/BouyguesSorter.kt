package fr.grinchtv.app.data

import java.text.Normalizer

object BouyguesSorter {
    private val defs: List<Triple<String, Double, String>> = listOf(
        // TNT (1–25)
        Triple("tf1", 1.0, "TF1"),
        Triple("tfi", 1.0, "TF1"),
        Triple("france2", 2.0, "France 2"),
        Triple("france3", 3.0, "France 3"),
        Triple("france4", 4.0, "France 4"),
        Triple("france5", 5.0, "France 5"),
        Triple("m6", 6.0, "M6"),
        Triple("m64k", 6.0, "M6"),
        Triple("arte", 7.0, "Arte"),
        Triple("lcp", 8.0, "LCP"),
        Triple("lachaineparlementaire", 8.0, "LCP"),
        Triple("lcpassembleenationale", 8.0, "LCP"),
        Triple("publicsenat", 8.0, "LCP"),
        Triple("w9", 9.0, "W9"),
        Triple("tmc", 10.0, "TMC"),
        Triple("tfx", 11.0, "TFX"),
        Triple("nt1", 11.0, "TFX"),
        Triple("gulli", 12.0, "Gulli"),
        Triple("bfmtv", 13.0, "BFM TV"),
        Triple("bfm", 13.0, "BFM TV"),
        Triple("cnews", 14.0, "CNEWS"),
        Triple("lci", 15.0, "LCI"),
        Triple("lcilachaineinfo", 15.0, "LCI"),
        Triple("franceinfo", 16.0, "Franceinfo"),
        Triple("cstar", 17.0, "CSTAR"),
        Triple("t18", 18.0, "T18"),
        Triple("novo19", 19.0, "NOVO19"),
        Triple("tf1seriesfilms", 20.0, "TF1 Séries Films"),
        Triple("tf1seriesfilm", 20.0, "TF1 Séries Films"),
        Triple("tf1seriefilm", 20.0, "TF1 Séries Films"),
        Triple("lequipe", 21.0, "L'Équipe"),
        Triple("equipe", 21.0, "L'Équipe"),
        Triple("lequipe21", 21.0, "L'Équipe"),
        Triple("6ter", 22.0, "6ter"),
        Triple("rmcstory", 23.0, "RMC Story"),
        Triple("numero23", 23.0, "RMC Story"),
        Triple("rmcdecouverte", 24.0, "RMC Découverte"),
        Triple("rmclife", 25.0, "RMC Life"),
        Triple("cherie25", 25.0, "RMC Life"),
        Triple("cheri25", 25.0, "RMC Life"),
        // Généralistes & Divertissement
        Triple("parispremiere", 31.0, "Paris Première"),
        Triple("tvbreizh", 32.0, "TV Breizh"),
        Triple("teva", 33.0, "Téva"),
        Triple("rtl9", 34.0, "RTL9"),
        Triple("tv5monde", 35.0, "TV5MONDE"),
        Triple("tv5mondeeurope", 35.0, "TV5MONDE"),
        // Bouquet Canal+
        Triple("canal+", 40.0, "Canal+"),
        Triple("canal", 40.0, "Canal+"),
        Triple("canal+sport360", 42.0, "Canal+ Sport 360"),
        Triple("canal+360", 42.0, "Canal+ Sport 360"),
        Triple("canal+foot", 43.0, "Canal+ Foot"),
        Triple("canal+sport", 44.0, "Canal+ Sport"),
        Triple("canalsport", 44.0, "Canal+ Sport"),
        Triple("canal+boxoffice", 45.0, "Canal+ Box Office"),
        Triple("canal+grandecran", 46.0, "Canal+ Grand Écran"),
        Triple("canal+cinema", 47.0, "Canal+ Cinéma"),
        Triple("canal+cinemas", 47.0, "Canal+ Cinéma"),
        Triple("canal+docs", 48.0, "Canal+ Docs"),
        Triple("canal+series", 48.2, "Canal+ Séries"),
        Triple("canalseries", 48.2, "Canal+ Séries"),
        Triple("canal+kids", 48.4, "Canal+ Kids"),
        Triple("canal+premierleague", 48.6, "Canal+ Premier League"),
        Triple("canal+pl", 48.6, "Canal+ Premier League"),
        Triple("canal+ligue1", 48.8, "Canal+ Ligue 1"),
        // Sports
        Triple("beinsports1", 51.0, "beIN SPORTS 1"),
        Triple("beinsport1", 51.0, "beIN SPORTS 1"),
        Triple("beinsports2", 52.0, "beIN SPORTS 2"),
        Triple("beinsport2", 52.0, "beIN SPORTS 2"),
        Triple("beinsports3", 53.0, "beIN SPORTS 3"),
        Triple("beinsport3", 53.0, "beIN SPORTS 3"),
        Triple("eurosport1", 55.0, "Eurosport 1"),
        Triple("eurosport", 55.0, "Eurosport 1"),
        Triple("eurosport2", 56.0, "Eurosport 2"),
        Triple("dazn", 58.0, "DAZN 1"),
        Triple("dazn1", 58.0, "DAZN 1"),
        Triple("rmcsport1", 59.1, "RMC Sport 1"),
        Triple("rmcsport2", 59.2, "RMC Sport 2"),
        Triple("rmcsport3", 59.3, "RMC Sport 3"),
        Triple("rmcsport4", 59.4, "RMC Sport 4"),
        // Divertissement & Cinéma
        Triple("comedycentral", 66.0, "Comedy Central"),
        Triple("mtv", 67.0, "MTV"),
        Triple("es1", 68.0, "ES1"),
        Triple("tlc", 69.0, "TLC"),
        Triple("discoveryscience", 69.0, "TLC"),
        Triple("ab1", 70.0, "AB1"),
        Triple("crimedistrict", 71.0, "Crime District"),
        Triple("ocs", 75.0, "OCS"),
        Triple("cine+ocs", 75.0, "OCS"),
        Triple("cine+premier", 75.5, "Ciné+ Premier"),
        Triple("cine+frisson", 76.0, "Ciné+ Frisson"),
        Triple("cine+famiz", 77.0, "Ciné+ Family"),
        Triple("cine+family", 77.0, "Ciné+ Family"),
        Triple("cine+classic", 78.0, "Ciné+ Classic"),
        Triple("cine+club", 79.0, "Ciné+ Festival"),
        Triple("cine+festival", 79.0, "Ciné+ Festival"),
        Triple("cine+emotion", 80.0, "Ciné+ Emotion"),
        Triple("action", 81.0, "Action"),
        Triple("tcmcinema", 83.0, "TCM Cinéma"),
        Triple("tcm", 83.0, "TCM Cinéma"),
        Triple("syfy", 95.0, "Syfy"),
        Triple("13emerue", 96.0, "13ème RUE"),
        // Jeunesse
        Triple("tiji", 102.0, "TiJi"),
        Triple("canalj", 106.0, "Canal J"),
        Triple("nickelodeonteen", 107.0, "Nickelodéon Teen"),
        Triple("boomerang", 108.0, "Boomerang"),
        Triple("nickelodeon", 111.0, "Nickelodéon"),
        Triple("nickelodeonjunior", 115.0, "Nickelodéon Junior"),
        Triple("nickelodeonjr", 115.0, "Nickelodéon Junior"),
        // Doc
        Triple("ushuaiatv", 120.0, "Ushuaïa TV"),
        Triple("ushuaia", 120.0, "Ushuaïa TV"),
        Triple("histoiretv", 121.0, "Histoire TV"),
        Triple("histoire", 121.0, "Histoire TV"),
        Triple("trek", 125.0, "Trek"),
        Triple("animaux", 126.0, "Animaux"),
        Triple("scienceetvietv", 127.0, "Science & Vie TV"),
        Triple("science&vietv", 127.0, "Science & Vie TV"),
        Triple("toutelhistoire", 128.0, "Toute l'histoire"),
        Triple("chasseetpeche", 129.0, "Chasse et Pêche"),
        // Anime
        Triple("gong", 135.0, "Gong"),
        Triple("mangas", 145.0, "Mangas"),
        Triple("gongmax", 146.0, "Gong Max"),
        Triple("warnertvnext", 147.0, "Warner TV Next"),
        Triple("toonami", 147.0, "Warner TV Next"),
        Triple("warnertv", 147.2, "Warner TV"),
        // Musique
        Triple("nrjhits", 150.0, "NRJ Hits"),
        Triple("m6music", 152.0, "M6 Music"),
        Triple("traceurban", 154.0, "TRACE Urban"),
        Triple("tracelatina", 155.0, "TRACE Latina"),
        Triple("mezzo", 160.0, "Mezzo"),
        Triple("mcmtop", 170.0, "MCM Top"),
        Triple("melody", 184.0, "Melody"),
        // Sport thématiques
        Triple("equidia", 190.0, "Equidia"),
        Triple("automoto", 191.0, "Automoto"),
        Triple("sportenfrance", 192.0, "Sport en France"),
        // Info
        Triple("euronews", 240.0, "Euronews"),
        Triple("euronewsfrench", 240.0, "Euronews"),
        Triple("france24", 241.0, "France 24"),
        Triple("bfmbusiness", 242.0, "BFM Business"),
        Triple("i24news", 252.0, "i24NEWS"),
        Triple("cnn", 256.0, "CNN"),
        Triple("skynews", 257.0, "Sky News"),
        Triple("bloomberg", 258.0, "Bloomberg"),
        Triple("bbcworldnews", 263.0, "BBC World News")
    )

    private val byKey: Map<String, Pair<Double, String>> = defs.associate { (k, num, label) -> k to (num to label) }

    private val stripTagsRe = Regex("\\b(fhd|uhd|4k|hd|sd|hevc|h265|h264|vip|raw|backup|alt|fr|france|french|multisub|multi|geo|blocked|not\\s*24\\s*7|720p|1080p|576p|480p|2160p)\\b", RegexOption.IGNORE_CASE)
    private val parensRe = Regex("\\s*\\([^)]*\\)\\s*")
    private val bracketsRe = Regex("\\s*\\[[^]]*]\\s*")
    private val nonAlnumPlus = Regex("[^a-z0-9+]")
    private val diacriticsRe = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizeChannelKey(raw: String): String {
        val noDiacritics = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD).replace(diacriticsRe, "")
        // Handle "France 2", "France 3", "France 4", "France 5", "France 24" BEFORE stripping standalone "france"
        val protectedFrance = noDiacritics
            .replace(Regex("\\bfrance\\s*(24|2|3|4|5)\\b"), "france__$1")
            .replace(Regex("\\bfrance\\s*info\\b"), "franceinfo")
        val stripped = protectedFrance
            .replace(parensRe, " ")
            .replace(bracketsRe, " ")
            .replace(Regex("^fr\\s*[:|\\-]\\s*"), "")
            .replace(stripTagsRe, " ")
            .replace("france__", "france")
            .replace("plus", "+")
        return stripped.replace(nonAlnumPlus, "")
    }

    private val backupRe = Regex("\\b(backup|event\\s*only|match\\s*time|live\\s*during\\s*events)\\b", RegexOption.IGNORE_CASE)
    private val fourKRe = Regex("\\b(4k|uhd|ultra|2160p?)\\b", RegexOption.IGNORE_CASE)
    private val fhdRe = Regex("\\b(fhd|1080p?)\\b", RegexOption.IGNORE_CASE)
    private val hdRe = Regex("\\b(hd|720p?)\\b", RegexOption.IGNORE_CASE)
    private val sdRe = Regex("\\b(sd|480p?|576p?)\\b", RegexOption.IGNORE_CASE)

    /**
     * Ordre Vavoo strict (croissant, Flux le plus fiable/léger en premier) :
     * 1: backup / event only / match time
     * 2: sans nom (aucune mention de qualité)
     * 3: SD / 480p / 576p
     * 4: HD / 720p
     * 5: FHD / 1080p
     * 6: 4K / UHD / Ultra / 2160p
     */
    fun getQualityRank(rawName: String, isExternalSource: Boolean = false): Int {
        val lower = rawName.lowercase()
        val isBackup = backupRe.containsMatchIn(lower)
        val is4k = fourKRe.containsMatchIn(lower)
        val isFhd = fhdRe.containsMatchIn(lower)
        val isHd = hdRe.containsMatchIn(lower)
        val isSd = sdRe.containsMatchIn(lower)
        if (isExternalSource) {
            return when {
                isBackup -> 1
                isSd -> 2
                isHd -> 4
                isFhd -> 5
                is4k -> 6
                else -> 3
            }
        }
        return when {
            isBackup -> 1
            is4k -> 6
            isFhd -> 5
            isHd -> 4
            isSd -> 3
            else -> 2
        }
    }

    /**
     * Priorise les flux HLS adaptatifs multi-qualités (Auto / 360p / 540p / 720p / 1080p)
     * en tête de iptv-org (et des playlists externes) pour que le sélecteur Auto soit actif par défaut.
     */
    fun getAdaptiveQualityPriority(url: String): Int {
        val lower = url.lowercase()
        if (!lower.startsWith("https://")) return 0
        if (lower.contains("cdn-redge.media/") && lower.contains(".m3u8")) return 3
        if (lower.contains(".amagi.tv/") || (lower.contains("cloudfront.net/") && lower.contains("/master/"))) return 2
        return 1
    }

    private fun lookupMatch(name: String, tvgId: String = ""): Pair<Double, String>? {
        val key = normalizeChannelKey(name)
        byKey[key]?.let { return it }
        // Try tvg-id prefix before '@' or '.'
        if (tvgId.isNotBlank()) {
            val baseTvg = tvgId.substringBefore('@').substringBefore('.').trim()
            val tvgKey = normalizeChannelKey(baseTvg)
            if (tvgKey.isNotEmpty()) {
                byKey[tvgKey]?.let { return it }
            }
        }
        // Handle common spaced variants like "tf 1" -> "tf1", "m 6" -> "m6"
        val compact = key.replace("+", "")
        byKey[compact]?.let { return it }
        return null
    }

    fun getGroupInfo(name: String, tvgId: String = ""): Triple<String, Double?, String> {
        val match = lookupMatch(name, tvgId)
        if (match != null) {
            val canonicalKey = "bouygues-${match.first}"
            return Triple(canonicalKey, match.first, match.second)
        }
        val key = normalizeChannelKey(name)
        val cleanName = name.replace(parensRe, " ").replace(bracketsRe, " ").trim().ifEmpty { name }
        return Triple(key.ifEmpty { cleanName.lowercase() }, null, cleanName)
    }

    fun sortAndDedupe(rawChannels: List<IptvChannel>): List<IptvChannel> {
        val grouped = LinkedHashMap<String, MutableList<Pair<Int, IptvChannel>>>()
        rawChannels.forEachIndexed { idx, ch ->
            val (groupKey, _, _) = getGroupInfo(ch.name, ch.tvgId)
            grouped.getOrPut(groupKey) { mutableListOf() }.add(idx to ch)
        }

        val out = mutableListOf<IptvChannel>()
        for ((groupKey, group) in grouped) {
            // Priority order:
            //   0 = iptv-org (adaptive Auto multi-quality first, then highest quality)
            //   1 = chaines-tv-france (playlist France)
            //   2 = chaines-tv-monde-fr (playlist Monde FR)
            //   3 = Vavoo (strict ascending: backup -> sans nom -> SD -> HD -> FHD -> 4K)
            val orderedPairs = group.sortedWith { (idxA, a), (idxB, b) ->
                if (a.sourcePriority != b.sourcePriority) {
                    return@sortedWith a.sourcePriority.compareTo(b.sourcePriority)
                }
                if (a.sourcePriority >= 3) {
                    // Vavoo: backup (1) -> sans nom (2) -> SD (3) -> HD (4) -> FHD (5) -> 4K (6)
                    val rankCmp = getQualityRank(a.name, isExternalSource = false)
                        .compareTo(getQualityRank(b.name, isExternalSource = false))
                    if (rankCmp != 0) return@sortedWith rankCmp
                    return@sortedWith idxA.compareTo(idxB)
                }
                // iptv-org / France / Monde FR: adaptive multi-quality Auto stream FIRST
                val adaptCmp = getAdaptiveQualityPriority(b.url)
                    .compareTo(getAdaptiveQualityPriority(a.url))
                if (adaptCmp != 0) return@sortedWith adaptCmp
                val qCmp = getQualityRank(b.name, isExternalSource = true)
                    .compareTo(getQualityRank(a.name, isExternalSource = true))
                if (qCmp != 0) return@sortedWith qCmp
                idxA.compareTo(idxB)
            }
            val firstOrdered = orderedPairs.map { it.second }
            val (_, bouyguesNum, displayName) = getGroupInfo(firstOrdered.first().name, firstOrdered.first().tvgId)
            val seenUrls = LinkedHashSet<String>()
            val streams = mutableListOf<IptvStreamSource>()
            for (item in firstOrdered) {
                val normalizedUrl = item.url.trim().trimEnd('/')
                if (seenUrls.add(normalizedUrl)) {
                    val srcTag = when (item.sourcePriority) {
                        0 -> "iptv-org"
                        1 -> "France"
                        2 -> "Monde FR"
                        else -> "Vavoo"
                    }
                    streams.add(
                        IptvStreamSource(
                            id = "$groupKey-flux-${streams.size + 1}",
                            url = item.url.trim(),
                            label = "Flux ${streams.size + 1} · $srcTag",
                            rawName = item.name,
                            qualityRank = getQualityRank(item.name, isExternalSource = item.sourcePriority < 3),
                            sourcePriority = item.sourcePriority
                        )
                    )
                }
            }
            val bestLogo = firstOrdered.firstOrNull {
                it.logo.isNotBlank() && !it.logo.substringBefore('?').endsWith(".svg", ignoreCase = true)
            }?.logo ?: firstOrdered.firstOrNull { it.logo.isNotBlank() }?.logo.orEmpty()
            val bestTvgId = firstOrdered.firstOrNull { it.tvgId.isNotBlank() }?.tvgId.orEmpty()
            val bestGroup = firstOrdered.first().group
            out.add(
                IptvChannel(
                    id = groupKey,
                    tvgId = bestTvgId,
                    name = displayName,
                    logo = bestLogo,
                    group = bestGroup,
                    channelNumber = bouyguesNum?.toInt() ?: firstOrdered.first().channelNumber,
                    url = streams.first().url,
                    streams = streams,
                    sourcePriority = firstOrdered.first().sourcePriority
                )
            )
        }

        return out.sortedWith(
            compareBy<IptvChannel> {
                val (_, num, _) = getGroupInfo(it.name, it.tvgId)
                num ?: 10000.0
            }.thenBy { it.name.lowercase() }
        ).mapIndexed { idx, ch ->
            val (_, num, _) = getGroupInfo(ch.name, ch.tvgId)
            ch.copy(channelNumber = num?.toInt() ?: (idx + 1))
        }
    }
}
