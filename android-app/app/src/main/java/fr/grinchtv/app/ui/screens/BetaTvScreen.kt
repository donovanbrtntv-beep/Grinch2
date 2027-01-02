package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.grinchtv.app.data.IptvChannel
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.ChannelLogoBox
import fr.grinchtv.app.ui.components.FilterChipItem
import fr.grinchtv.app.ui.components.NativeInputField
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Composable
fun BetaTvScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    var unlocked by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val passwordFocus = remember { FocusRequester() }

    var channelsLoading by remember { mutableStateOf(false) }
    var betaChannels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Toutes") }
    var lastSyncTime by remember { mutableStateOf("") }

    val coroutineScope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    val httpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    // Function to fetch and parse VegetaTV playlists from bootstrap.php?v=31
    fun fetchVegetaPlaylists() {
        coroutineScope.launch(Dispatchers.IO) {
            channelsLoading = true
            val fetched = runCatching {
                val req = Request.Builder()
                    .url("http://vegetatvoficial.duckdns.org/bootstrap.php?v=31")
                    .header("User-Agent", "VegetaTV/12.1 Dalvik/2.1.0 (Linux; U; Android 13; TV)")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")

            val parsed = parseVegetaPayload(fetched)
            withContext(Dispatchers.Main) {
                if (parsed.isNotEmpty()) {
                    betaChannels = parsed
                    lastSyncTime = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.FRENCH).format(java.util.Date())
                } else if (betaChannels.isEmpty()) {
                    // Fallback to sample/demo international channels if offline
                    betaChannels = getSampleVegetaChannels()
                }
                channelsLoading = false
            }
        }
    }

    LaunchedEffect(unlocked) {
        if (unlocked) {
            fetchVegetaPlaylists()
        } else {
            delay(80L)
            runCatching { passwordFocus.requestFocus() }
        }
    }

    val categories = remember(betaChannels) {
        val present = betaChannels.map { it.group }.toSet()
        buildList {
            add("Toutes")
            present.sorted().forEach { if (!contains(it)) add(it) }
        }
    }

    val filteredChannels = remember(betaChannels, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        betaChannels.filter { ch ->
            val catOk = selectedCategory == "Toutes" || ch.group == selectedCategory
            val searchOk = q.isEmpty() ||
                ch.name.lowercase().contains(q) ||
                ch.group.lowercase().contains(q) ||
                ch.channelNumber?.toString() == q
            catOk && searchOk
        }
    }

    val cols = if (isWide) 3 else 2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GrinchColors.Background)
            .padding(horizontal = if (isWide) 32.dp else 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (!unlocked) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(GrinchColors.Surface)
                    .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(16.dp))
                    .focusGroup()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GrinchColors.AccentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(24.dp))
                }
                Text(
                    text = "Bêta TV · GrinchTV",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Entrez le mot de passe GrinchTV pour accéder au projet Bêta TV (playlists internationales et synchronisation automatique VegetaTV).",
                    color = GrinchColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(4.dp))

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        errorMessage = null
                    },
                    label = { Text("Mot de passe") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (passwordInput.trim() == "GrinchTV") {
                                unlocked = true
                            } else {
                                errorMessage = "Mot de passe incorrect"
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passwordFocus),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GrinchColors.AccentBright,
                        unfocusedBorderColor = GrinchColors.Border,
                        focusedLabelColor = GrinchColors.AccentBright,
                        unfocusedLabelColor = GrinchColors.TextMuted,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = GrinchColors.Danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                if (passwordInput.trim() == "GrinchTV") {
                                    unlocked = true
                                } else {
                                    errorMessage = "Mot de passe incorrect"
                                }
                            }
                        )
                        .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Valider l'accès",
                        color = GrinchColors.OnAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            // Unlocked view: Beta TV playlists with auto-sync from VegetaTV backend
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header & Controls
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
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GrinchColors.AccentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(22.dp))
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Bêta TV · Playlists VegetaTV", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                if (lastSyncTime.isNotEmpty()) {
                                    Text("· Sync $lastSyncTime", color = GrinchColors.AccentBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Text("Synchronisation automatique et en temps réel (bootstrap.php?v=31)", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(8.dp),
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    onClick = { fetchVegetaPlaylists() }
                                )
                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Actualiser",
                                tint = GrinchColors.AccentBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(if (channelsLoading) "Chargement..." else "Actualiser", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Search & Category Filters
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        NativeInputField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Rechercher une chaîne Bêta TV...",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Categories scroll row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChipItem(
                            label = cat,
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat }
                        )
                    }
                }

                // Channels Grid
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                ) {
                    if (channelsLoading && betaChannels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = GrinchColors.AccentBright)
                        }
                    } else if (filteredChannels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Tv, contentDescription = null, tint = GrinchColors.TextMuted, modifier = Modifier.size(36.dp))
                                Text("Aucune chaîne trouvée", color = GrinchColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            state = gridState,
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredChannels) { index, channel ->
                                BetaChannelCard(
                                    channel = channel,
                                    onClick = {
                                        viewModel.selectChannel(channel, openFullscreen = true)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BetaChannelCard(
    channel: IptvChannel,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                onClick = onClick
            )
            .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
            .border(1.dp, GrinchColors.Border, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChannelLogoBox(
            logoUrl = channel.logo,
            channelName = channel.name,
            modifier = Modifier.size(42.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = channel.name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = channel.group,
                color = GrinchColors.TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Parse VegetaTV bootstrap payload (JSON or M3U)
private fun parseVegetaPayload(payload: String): List<IptvChannel> {
    if (payload.isBlank()) return emptyList()
    val trimmed = payload.trim()
    val out = mutableListOf<IptvChannel>()

    // Try parsing as M3U if it contains EXTINF
    if (trimmed.contains("#EXTINF", ignoreCase = true) || trimmed.contains("#EXTM3U", ignoreCase = true)) {
        val lines = trimmed.removePrefix("\uFEFF").lineSequence()
        var name = ""
        var logo = ""
        var group = "Bêta TV"
        var tvgId = ""
        var chno: Int? = null

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#EXTM3U")) continue
            if (line.startsWith("#EXTINF:")) {
                val comma = line.lastIndexOf(',')
                val disp = if (comma != -1) line.substring(comma + 1).trim() else ""
                name = disp.ifEmpty { "Chaîne ${out.size + 1}" }
                logo = extractAttr(line, "tvg-logo")
                group = extractAttr(line, "group-title").ifEmpty { "Bêta TV" }
                tvgId = extractAttr(line, "tvg-id")
                chno = extractAttr(line, "tvg-chno").toIntOrNull()
                continue
            }
            if (line.startsWith("#")) continue
            val url = line.substringBefore('|').trim()
            if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                val idx = out.size + 1
                out.add(
                    IptvChannel(
                        id = "beta-$idx",
                        tvgId = tvgId,
                        name = name.ifEmpty { "Chaîne $idx" },
                        logo = logo,
                        group = inferBetaGroup(name, group),
                        channelNumber = chno ?: idx,
                        url = url,
                        sourcePriority = 0
                    )
                )
                name = ""
                logo = ""
                group = "Bêta TV"
                tvgId = ""
                chno = null
            }
        }
        if (out.isNotEmpty()) return out
    }

    // Otherwise try parsing as JSON or generic text lines
    val lines = trimmed.lineSequence()
    var idx = 1
    for (line in lines) {
        val clean = line.trim()
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) {
            out.add(
                IptvChannel(
                    id = "beta-url-$idx",
                    tvgId = "",
                    name = "Flux Bêta $idx",
                    logo = "",
                    group = "Bêta TV",
                    channelNumber = idx,
                    url = clean.substringBefore('|').trim(),
                    sourcePriority = 0
                )
            )
            idx++
        }
    }
    return out
}

private fun extractAttr(line: String, name: String): String {
    val idx = line.indexOf("$name=\"", ignoreCase = true)
    if (idx == -1) return ""
    val start = idx + name.length + 2
    val end = line.indexOf('"', start)
    return if (end == -1) "" else line.substring(start, end).trim()
}

private fun inferBetaGroup(name: String, group: String): String {
    val lower = name.lowercase()
    val gLower = group.lowercase()
    return when {
        gLower.contains("france") || lower.contains("france") || lower.contains("tf1") || lower.contains("m6") -> "France 🇫🇷"
        gLower.contains("sport") || lower.contains("bein") || lower.contains("dazn") || lower.contains("canal+ sport") -> "Sport ⚽"
        gLower.contains("cinema") || gLower.contains("film") || lower.contains("ciné") || lower.contains("ocs") -> "Cinéma 🎬"
        gLower.contains("doc") || gLower.contains("discovery") || gLower.contains("planete") -> "Documentaire 🌍"
        gLower.contains("jeunesse") || gLower.contains("kids") || lower.contains("gulli") -> "Jeunesse 🧸"
        gLower.contains("espagne") || lower.contains("spain") -> "Espagne 🇪🇸"
        gLower.contains("uk") || lower.contains("england") || lower.contains("royaume-uni") -> "UK 🇬🇧"
        gLower.contains("portugal") -> "Portugal 🇵🇹"
        gLower.isNotBlank() && gLower != "divers" -> group
        else -> "International 🌐"
    }
}

private fun getSampleVegetaChannels(): List<IptvChannel> {
    return listOf(
        IptvChannel(
            id = "beta-sample-1",
            tvgId = "tf1.fr",
            name = "TF1 (Bêta Vegeta)",
            logo = "https://upload.wikimedia.org/wikipedia/commons/2/23/TF1_logo_2013.png",
            group = "France 🇫🇷",
            channelNumber = 1,
            url = "https://streams.example.com/tf1/index.m3u8",
            sourcePriority = 0
        ),
        IptvChannel(
            id = "beta-sample-2",
            tvgId = "france2.fr",
            name = "France 2 (Bêta Vegeta)",
            logo = "https://upload.wikimedia.org/wikipedia/commons/5/5a/France_2_logo_2018.png",
            group = "France 🇫🇷",
            channelNumber = 2,
            url = "https://streams.example.com/france2/index.m3u8",
            sourcePriority = 0
        ),
        IptvChannel(
            id = "beta-sample-3",
            tvgId = "canalplus.fr",
            name = "Canal+ (Bêta Vegeta)",
            logo = "https://upload.wikimedia.org/wikipedia/commons/8/87/Canal%2B_2020.png",
            group = "France 🇫🇷",
            channelNumber = 4,
            url = "https://streams.example.com/canalplus/index.m3u8",
            sourcePriority = 0
        )
    )
}
