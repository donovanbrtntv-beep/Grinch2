package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import fr.grinchtv.app.ui.components.TvFlowChipGroup
import fr.grinchtv.app.ui.components.formatEpgTime
import fr.grinchtv.app.ui.components.safeRequestFocus
import fr.grinchtv.app.ui.components.tvSectionBoundary
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.isTvDevice
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun LiveTvScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    tonightMode: Boolean = false,
    forceTvInput: Boolean = false,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val isTv = remember(forceTvInput) { isTvDevice(context) || forceTvInput }
    val channels by viewModel.channels.collectAsState()
    val channelsLoading by viewModel.channelsLoading.collectAsState()
    val favorites by viewModel.tvFavorites.collectAsState()
    val delayRev by viewModel.delayRevision.collectAsState()
    val healthRev by viewModel.healthRevision.collectAsState()
    val lastWatchedId by viewModel.lastWatchedChannelId.collectAsState()
    val restoreFocusId by viewModel.restoreChannelFocusId.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Toutes") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val listState = rememberLazyListState()
    val searchFocus = remember { FocusRequester() }
    val effectiveSearchFocus = entryFocusRequester ?: searchFocus
    val categoryFirstFocus = remember { FocusRequester() }

    val cols = if (isWide) 3 else 1
    // Header items count in LazyColumn before the channel rows:
    // header + search + categories
    val headerCount = 3

    // Stable per-channel FocusRequesters so focus restoration on e.g. M6 never breaks
    val cellRequesters = remember(tonightMode) { mutableMapOf<String, FocusRequester>() }
    fun requesterFor(channelId: String): FocusRequester =
        cellRequesters.getOrPut(channelId) { FocusRequester() }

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

    // Only scroll back to top when the user actually changes category or search query
    val filterKey = Triple(selectedCategory, searchQuery, tonightMode)
    var lastFilterKey by remember { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (lastFilterKey != filterKey) {
            lastFilterKey = filterKey
            listState.scrollToItem(0)
        }
    }

    // Single infinite page: ALL channels rendered lazily in one smooth vertical list (no pagination!)
    val rows = remember(filtered, cols) { filtered.chunked(cols) }

    val coroutineScope = rememberCoroutineScope()
    var rapidFocusJob by remember(tonightMode) { mutableStateOf<Job?>(null) }
    var lastFocusedCol by remember(tonightMode) { mutableIntStateOf(0) }

    fun focusHeaderNode(targetLazyIdx: Int, targetRequester: FocusRequester): Boolean {
        if (targetRequester.safeRequestFocus()) {
            rapidFocusJob?.cancel()
            return true
        }
        rapidFocusJob?.cancel()
        rapidFocusJob = coroutineScope.launch {
            listState.scrollToItem(targetLazyIdx.coerceAtLeast(0))
            withFrameNanos { }
            if (!targetRequester.safeRequestFocus()) {
                withFrameNanos { }
                targetRequester.safeRequestFocus()
            }
        }
        return true
    }

    fun focusRowCol(targetRow: Int, targetCol: Int): Boolean {
        if (rows.isEmpty()) return false
        val clampedRow = targetRow.coerceIn(0, rows.lastIndex)
        val rowItems = rows[clampedRow]
        if (rowItems.isEmpty()) return false
        val clampedCol = targetCol.coerceIn(0, rowItems.lastIndex)
        lastFocusedCol = clampedCol
        val targetId = rowItems[clampedCol].id
        val fr = requesterFor(targetId)
        val lazyIdx = headerCount + clampedRow

        val isAttachedVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == lazyIdx }
        if (isAttachedVisible && fr.safeRequestFocus()) {
            rapidFocusJob?.cancel()
            return true
        }

        rapidFocusJob?.cancel()
        rapidFocusJob = coroutineScope.launch {
            listState.scrollToItem((lazyIdx - 1).coerceAtLeast(0))
            withFrameNanos { }
            if (!fr.safeRequestFocus()) {
                withFrameNanos { }
                fr.safeRequestFocus()
            }
        }
        return true
    }

    val downFromCategories: () -> Boolean = {
        if (rows.isNotEmpty()) focusRowCol(0, 0) else true
    }

    DisposableEffect(tonightMode, rows) {
        val handler: () -> Boolean = {
            val firstVisibleGrid = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index >= headerCount }
            when {
                effectiveSearchFocus.safeRequestFocus() -> true
                categoryFirstFocus.safeRequestFocus() -> true
                firstVisibleGrid != null && rows.isNotEmpty() -> {
                    val rIdx = (firstVisibleGrid.index - headerCount).coerceIn(0, rows.lastIndex)
                    focusRowCol(rIdx, lastFocusedCol)
                }
                rows.isNotEmpty() -> focusRowCol(0, lastFocusedCol)
                else -> focusHeaderNode(1, effectiveSearchFocus)
            }
        }
        viewModel.returnFromTopNavHandler = handler
        onDispose {
            if (viewModel.returnFromTopNavHandler === handler) {
                viewModel.returnFromTopNavHandler = null
            }
        }
    }

    // When returning from LiveTvPlayerScreen (e.g. from M6), scroll to M6's row & restore D-pad highlight onto M6
    var pendingRestoreId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(restoreFocusId, channels.size) {
        val targetId = restoreFocusId ?: return@LaunchedEffect
        if (channels.isEmpty()) return@LaunchedEffect
        pendingRestoreId = targetId
        val idxInFiltered = filtered.indexOfFirst { it.id == targetId }
        if (idxInFiltered == -1 && (selectedCategory != "Toutes" || searchQuery.isNotEmpty())) {
            selectedCategory = "Toutes"
            searchQuery = ""
        }
    }

    LaunchedEffect(pendingRestoreId, filtered.size, cols) {
        val targetId = pendingRestoreId ?: return@LaunchedEffect
        val targetIndex = filtered.indexOfFirst { it.id == targetId }
        if (targetIndex < 0) return@LaunchedEffect
        val targetRowIdx = targetIndex / cols
        val lazyIdx = headerCount + targetRowIdx
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == lazyIdx }
        if (!isVisible) {
            listState.scrollToItem((lazyIdx - 1).coerceAtLeast(0))
        }
        delay(80L)
        requesterFor(targetId).safeRequestFocus()
        delay(80L)
        requesterFor(targetId).safeRequestFocus()
        pendingRestoreId = null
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

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (tonightMode) "Programme de ce soir · 21h15" else "TV en direct",
                        style = MaterialTheme.typography.headlineMedium
                    )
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

                Box(
                    modifier = Modifier
                        .tvSectionBoundary(
                            onUp = { topNavFocusRequester.safeRequestFocus() },
                            onDown = { focusHeaderNode(1, effectiveSearchFocus) },
                            ignoreRepeatOnUp = true
                        )
                        .tvFocusable(shape = RoundedCornerShape(8.dp), unfocusedBorderColor = GrinchColors.Border, onClick = {
                            viewModel.loadChannels()
                            viewModel.loadEpgGuide()
                        })
                        .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = GrinchColors.TextSecondary, modifier = Modifier.size(17.dp))
                }
            }
        }

        // Inline search bar (keyboard only opens on explicit OK/click on TV!)
        item(key = "search") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvSectionBoundary(
                        onUp = { topNavFocusRequester.safeRequestFocus() },
                        onDown = { focusHeaderNode(2, categoryFirstFocus) },
                        ignoreRepeatOnUp = true
                    )
            ) {
                NativeInputField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = if (isTv) "Appuyez sur OK pour chercher une chaîne ou un numéro…" else "Rechercher une chaîne TV ou un numéro…",
                    isTv = isTv,
                    containerFocusRequester = effectiveSearchFocus
                )
            }
        }

        // Categories
        item(key = "categories") {
            if (isWide) {
                TvFlowChipGroup(
                    items = categories,
                    firstChipFocusRequester = categoryFirstFocus,
                    onUp = { focusHeaderNode(1, effectiveSearchFocus) },
                    onDown = downFromCategories
                ) { _, cat, fr ->
                    FilterChipItem(
                        label = if (cat == "Favoris") "Favoris (${favorites.size})" else cat,
                        selected = selectedCategory == cat,
                        focusRequester = fr,
                        onClick = { selectedCategory = cat }
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvSectionBoundary(
                            onUp = { focusHeaderNode(1, effectiveSearchFocus) },
                            onDown = downFromCategories
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    categories.forEachIndexed { idx, cat ->
                        FilterChipItem(
                            label = if (cat == "Favoris") "Favoris (${favorites.size})" else cat,
                            selected = selectedCategory == cat,
                            focusRequester = if (idx == 0) categoryFirstFocus else null,
                            onClick = { selectedCategory = cat }
                        )
                    }
                }
            }
        }

        if (channelsLoading && channels.isEmpty()) {
            item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = GrinchColors.AccentBright)
                        Text("Chargement des chaînes françaises…", color = GrinchColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tv, contentDescription = null, tint = GrinchColors.TextMuted, modifier = Modifier.size(40.dp))
                        Text("Aucune chaîne trouvée", color = GrinchColors.TextSecondary)
                    }
                }
            }
        } else {
            itemsIndexed(
                items = rows,
                key = { r, rowItems -> "tvrow_${r}_${rowItems.firstOrNull()?.id ?: ""}" }
            ) { r, rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (r == 0) 4.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEachIndexed { c, ch ->
                        val primaryUrl = remember(ch.id, healthRev) {
                            viewModel.getSortedStreams(ch).firstOrNull()?.url ?: ch.url
                        }
                        val streamDelay = remember(primaryUrl, delayRev) {
                            viewModel.getStreamDelayMs(primaryUrl)
                        }
                        val isLastWatched = ch.id == lastWatchedId
                        val cellFr = requesterFor(ch.id)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tvSectionBoundary(
                                    onUp = {
                                        lastFocusedCol = c
                                        if (r > 0) {
                                            focusRowCol(r - 1, c)
                                        } else {
                                            focusHeaderNode(2, categoryFirstFocus)
                                        }
                                    },
                                    onDown = {
                                        lastFocusedCol = c
                                        if (r < rows.lastIndex) {
                                            focusRowCol(r + 1, c)
                                        } else {
                                            true
                                        }
                                    },
                                    onLeft = {
                                        if (c > 0) {
                                            lastFocusedCol = c - 1
                                            requesterFor(rowItems[c - 1].id).safeRequestFocus()
                                            true
                                        } else {
                                            true
                                        }
                                    },
                                    onRight = {
                                        if (c < rowItems.lastIndex) {
                                            lastFocusedCol = c + 1
                                            requesterFor(rowItems[c + 1].id).safeRequestFocus()
                                            true
                                        } else {
                                            true
                                        }
                                    }
                                )
                        ) {
                            ChannelCard(
                                channel = ch,
                                logoUrl = viewModel.getChannelLogo(ch),
                                fallbackLogoUrl = viewModel.getChannelFallbackLogo(ch),
                                isFavorite = favorites.contains(ch.id),
                                isLastWatched = isLastWatched,
                                isTv = isTv,
                                focusRequester = cellFr,
                                tonightMode = tonightMode,
                                nowNext = viewModel.getNowNext(ch, nowMs - streamDelay),
                                evening = if (tonightMode) viewModel.getEveningPrograms(ch, tonightTargetMs) else null,
                                onOpen = { viewModel.selectChannel(ch, openFullscreen = true) },
                                onToggleFav = { viewModel.toggleTvFavorite(ch.id) }
                            )
                        }
                    }
                    repeat((cols - rowItems.size).coerceAtLeast(0)) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            item(key = "footer") {
                Spacer(Modifier.height(22.dp))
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
    focusRequester: FocusRequester? = null,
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
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(
                    shape = RoundedCornerShape(11.dp),
                    focusedScale = 1f,
                    unfocusedBorderColor = if (isLastWatched) GrinchColors.Accent.copy(alpha = 0.65f) else GrinchColors.Border,
                    focusRequester = focusRequester,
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
