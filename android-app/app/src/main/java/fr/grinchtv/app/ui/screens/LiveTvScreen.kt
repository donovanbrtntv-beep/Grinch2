package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import fr.grinchtv.app.data.IptvChannel
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.ChannelLogoBox
import fr.grinchtv.app.ui.components.FilterChipItem
import fr.grinchtv.app.ui.components.LiveEpgProgressBar
import fr.grinchtv.app.ui.components.NativeInputField
import fr.grinchtv.app.ui.components.formatEpgTime
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.isTvDevice
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun LiveTvScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    primaryFocus: FocusRequester? = null
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val isTv = remember { isTvDevice(context) }
    val channels by viewModel.channels.collectAsState()
    val channelsLoading by viewModel.channelsLoading.collectAsState()
    val activeChannel by viewModel.activeChannel.collectAsState()
    val favorites by viewModel.tvFavorites.collectAsState()
    val epgGuide by viewModel.epgGuide.collectAsState()
    val delayRev by viewModel.delayRevision.collectAsState()
    val healthRev by viewModel.healthRevision.collectAsState()
    val lastWatchedId by viewModel.lastWatchedChannelId.collectAsState()
    val restoreFocusId by viewModel.restoreChannelFocusId.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Toutes") }
    var tonightMode by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val gridState = rememberLazyGridState()
    val restoreFocusRequester = remember { FocusRequester() }
    val searchFocus = remember(primaryFocus) { primaryFocus ?: FocusRequester() }
    val firstCategoryFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    var pendingFocusTargetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val categories = remember(channels) {
        val preferred = listOf("Généralistes", "Info", "Sport", "Cinéma & Séries", "Documentaire", "Jeunesse", "Divertissement", "Musique", "Régionales")
        val present = channels.map { it.group }.toSet()
        buildList {
            add("Toutes")
            add("Favoris")
            preferred.forEach { if (present.contains(it)) add(it) }
            present.sorted().forEach { if (!contains(it)) add(it) }
        }
    }

    val filtered = remember(channels, selectedCategory, searchQuery, favorites) {
        val q = searchQuery.trim().lowercase()
        channels.filter { ch ->
            val catOk = when (selectedCategory) {
                "Toutes" -> true
                "Favoris" -> favorites.contains(ch.id)
                else -> ch.group == selectedCategory
            }
            val searchOk = q.isEmpty() ||
                ch.name.lowercase().contains(q) ||
                ch.group.lowercase().contains(q) ||
                ch.channelNumber?.toString() == q
            catOk && searchOk
        }
    }

    // When returning from LiveTvPlayerScreen, scroll & restore D-pad focus right onto the channel card watched
    LaunchedEffect(restoreFocusId, channels.size) {
        val targetId = restoreFocusId ?: return@LaunchedEffect
        if (channels.isEmpty()) return@LaunchedEffect
        pendingFocusTargetId = targetId
        val idxInFiltered = filtered.indexOfFirst { it.id == targetId }
        if (idxInFiltered == -1 && (selectedCategory != "Toutes" || searchQuery.isNotEmpty())) {
            selectedCategory = "Toutes"
            searchQuery = ""
        }
    }

    LaunchedEffect(pendingFocusTargetId, filtered.size) {
        val targetId = pendingFocusTargetId ?: return@LaunchedEffect
        val targetIndex = filtered.indexOfFirst { it.id == targetId }
        if (targetIndex < 0) return@LaunchedEffect
        runCatching { gridState.scrollToItem(targetIndex) }
        delay(120L)
        runCatching { restoreFocusRequester.requestFocus() }
        delay(80L)
        runCatching { restoreFocusRequester.requestFocus() }
        pendingFocusTargetId = null
        viewModel.consumeRestoreChannelFocus()
    }

    val tonightTargetMs = remember(nowMs) {
        Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 21)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val moveToFirstChannel: () -> Boolean = {
        if (filtered.isNotEmpty()) {
            val focused = runCatching { firstChannelFocus.requestFocus(); true }.getOrDefault(false)
            if (!focused) {
                coroutineScope.launch {
                    runCatching { gridState.scrollToItem(0) }
                    delay(40L)
                    runCatching { firstChannelFocus.requestFocus() }
                }
            }
            true
        } else {
            focusManager.moveFocus(FocusDirection.Down)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TV en direct", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "${filtered.size}",
                    color = GrinchColors.OnAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(GrinchColors.AccentBright, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                if (isTv) {
                    Text(
                        text = "OK : lancer · Appui long : favori",
                        color = GrinchColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                runCatching { searchFocus.requestFocus(); true }.getOrDefault(false)
                            } else {
                                false
                            }
                        }
                        .tvFocusable(
                            shape = RoundedCornerShape(8.dp),
                            unfocusedBorderColor = if (tonightMode) GrinchColors.AccentBright else GrinchColors.BorderLight,
                            onClick = { tonightMode = !tonightMode }
                        )
                        .background(if (tonightMode) GrinchColors.Accent else GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.NightlightRound,
                        contentDescription = null,
                        tint = if (tonightMode) GrinchColors.OnAccent else GrinchColors.AccentBright,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Ce soir",
                        color = if (tonightMode) GrinchColors.OnAccent else GrinchColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }

                if (activeChannel != null) {
                    Row(
                        modifier = Modifier
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                    runCatching { searchFocus.requestFocus(); true }.getOrDefault(false)
                                } else {
                                    false
                                }
                            }
                            .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = { viewModel.openTvPlayer(activeChannel) })
                            .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Fullscreen, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(17.dp))
                        if (isWide) {
                            Text("Plein écran", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                runCatching { searchFocus.requestFocus(); true }.getOrDefault(false)
                            } else {
                                false
                            }
                        }
                        .tvFocusable(shape = RoundedCornerShape(8.dp), unfocusedBorderColor = GrinchColors.Border, onClick = {
                            viewModel.loadChannels()
                            viewModel.loadEpgGuide()
                        })
                        .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                        .padding(7.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = GrinchColors.TextSecondary, modifier = Modifier.size(17.dp))
                }
            }
        }

        // Inline search bar (keyboard only opens on explicit OK/click on TV!)
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            NativeInputField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = if (isTv) "Appuyez sur OK pour chercher une chaîne ou un numéro…" else "Rechercher une chaîne TV ou un numéro…",
                modifier = Modifier.focusRequester(searchFocus),
                onMoveDown = {
                    val moved = runCatching { firstCategoryFocus.requestFocus(); true }.getOrDefault(false)
                    if (!moved) moveToFirstChannel()
                },
                isTv = isTv
            )
        }

        // Categories strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            lazyRowItemsIndexed(categories, key = { _, cat -> cat }) { catIndex, cat ->
                FilterChipItem(
                    label = if (cat == "Favoris") "Favoris (${favorites.size})" else cat,
                    selected = selectedCategory == cat,
                    modifier = Modifier
                        .then(if (catIndex == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionDown -> moveToFirstChannel()
                                Key.DirectionUp -> runCatching { searchFocus.requestFocus(); true }.getOrDefault(false)
                                else -> false
                            }
                        },
                    onClick = { selectedCategory = cat }
                )
            }
        }

        if (channelsLoading && channels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = GrinchColors.AccentBright)
                    Text("Chargement des chaînes françaises…", color = GrinchColors.TextSecondary, fontSize = 13.sp)
                }
            }
        } else if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = GrinchColors.TextMuted, modifier = Modifier.size(40.dp))
                    Text("Aucune chaîne trouvée", color = GrinchColors.TextSecondary)
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(if (isWide) 270.dp else 230.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(filtered, key = { _, ch -> ch.id }) { index, ch ->
                    val primaryUrl = remember(ch.id, healthRev) {
                        viewModel.getSortedStreams(ch).firstOrNull()?.url ?: ch.url
                    }
                    val streamDelay = remember(primaryUrl, delayRev) {
                        viewModel.getStreamDelayMs(primaryUrl)
                    }
                    val isLastWatched = ch.id == lastWatchedId
                    val isRestoreTarget = ch.id == pendingFocusTargetId
                    ChannelCard(
                        channel = ch,
                        logoUrl = viewModel.getChannelLogo(ch),
                        fallbackLogoUrl = viewModel.getChannelFallbackLogo(ch),
                        isFavorite = favorites.contains(ch.id),
                        isLastWatched = isLastWatched,
                        isTv = isTv,
                        cardModifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(firstChannelFocus) else Modifier)
                            .then(if (isRestoreTarget) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                    val info = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                                    if (gridState.firstVisibleItemIndex == 0 && info != null && info.row == 0) {
                                        runCatching { firstCategoryFocus.requestFocus(); true }.getOrDefault(false)
                                    } else {
                                        false
                                    }
                                } else {
                                    false
                                }
                            },
                        tonightMode = tonightMode,
                        nowNext = viewModel.getNowNext(ch, nowMs - streamDelay),
                        evening = if (tonightMode) viewModel.getEveningPrograms(ch, tonightTargetMs) else null,
                        onOpen = { viewModel.selectChannel(ch, openFullscreen = true) },
                        onToggleFav = { viewModel.toggleTvFavorite(ch.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(
    channel: IptvChannel,
    logoUrl: String,
    fallbackLogoUrl: String,
    isFavorite: Boolean,
    isLastWatched: Boolean = false,
    isTv: Boolean = false,
    cardModifier: Modifier = Modifier,
    tonightMode: Boolean,
    nowNext: fr.grinchtv.app.data.EpgNowNext,
    evening: fr.grinchtv.app.data.EpgEveningPrograms?,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit
) {
    var cardFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (cardFocused) 8f else 0f)
            .graphicsLayer {
                val s = if (cardFocused) 1.03f else 1f
                scaleX = s
                scaleY = s
            }
    ) {
        Column(
            modifier = cardModifier
                .fillMaxWidth()
                .tvFocusable(
                    shape = RoundedCornerShape(11.dp),
                    focusedScale = 1f,
                    unfocusedBorderColor = if (isLastWatched) GrinchColors.Accent.copy(alpha = 0.65f) else GrinchColors.Border,
                    onFocusChange = { cardFocused = it },
                    onLongClick = onToggleFav,
                    onClick = onOpen
                )
                .background(GrinchColors.Surface, RoundedCornerShape(11.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                ChannelLogoBox(
                    name = channel.name,
                    logoUrl = logoUrl,
                    fallbackLogoUrl = fallbackLogoUrl,
                    size = 46.dp
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        channel.channelNumber?.let {
                            Text("#$it", color = GrinchColors.AccentBright, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                        }
                        Text(
                            text = channel.name,
                            color = GrinchColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${channel.group} · ${channel.allStreams.size} flux",
                        color = GrinchColors.TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }

        if (tonightMode) {
            val first = evening?.first
            val second = evening?.second
            if (first != null || second != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    first?.let { prog ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "1re partie",
                                    color = GrinchColors.AccentBright,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatEpgTime(prog.start),
                                    color = GrinchColors.AccentBright,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = prog.title,
                                color = GrinchColors.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    second?.let { prog ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "2e partie",
                                    color = GrinchColors.TextSecondary,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = formatEpgTime(prog.start),
                                    color = GrinchColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = prog.title,
                                color = GrinchColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Text("Programme du soir non renseigné", color = GrinchColors.TextMuted, fontSize = 11.sp)
            }
        } else {
            val cur = nowNext.current
            if (cur != null) {
                Text(
                    text = "${formatEpgTime(cur.start)} · ${cur.title}",
                    color = GrinchColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LiveEpgProgressBar(progress = nowNext.progress, height = 4.dp)
            } else {
                Text("En direct", color = GrinchColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
            }
        }
        }

        // Sibling favorite heart: NEVER nested inside the focusable card so OK/tap on the card always opens the channel.
        // On TV it stays non-D-pad-focusable (use long-press OK on the card, the player HUD button, or pointer/touch tap on the heart).
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 8.dp)
                .zIndex(12f)
                .clip(CircleShape)
                .then(
                    if (isTv) {
                        Modifier.pointerInput(onToggleFav) {
                            detectTapGestures(onTap = { onToggleFav() })
                        }
                    } else {
                        Modifier.clickable(onClick = onToggleFav)
                    }
                )
                .padding(6.dp)
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                tint = if (isFavorite) GrinchColors.Danger else GrinchColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
