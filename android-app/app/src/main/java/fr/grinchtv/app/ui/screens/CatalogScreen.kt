package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.data.STREAMING_PROVIDERS
import fr.grinchtv.app.data.StreamingProvider
import fr.grinchtv.app.data.TmdbGenre
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.FilterChipItem
import fr.grinchtv.app.ui.components.MediaPosterCard
import fr.grinchtv.app.ui.components.TvFlowChipGroup
import fr.grinchtv.app.ui.components.safeRequestFocus
import fr.grinchtv.app.ui.components.tvSectionBoundary
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SORT_OPTIONS = listOf(
    "recent_popular" to "Populaires récents",
    "popularity.desc" to "Populaires",
    "vote_average.desc" to "Mieux notés"
)

@Composable
fun CatalogScreen(
    tab: AppTab,
    viewModel: MainViewModel,
    isWide: Boolean,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    val stateFlow = when (tab) {
        AppTab.MOVIES -> viewModel.moviesCatalog
        AppTab.SERIES -> viewModel.seriesCatalog
        else -> viewModel.animesCatalog
    }
    val state by stateFlow.collectAsState()
    val restoreMediaKey by viewModel.restoreMediaFocusKey.collectAsState()
    val listState = rememberLazyListState()

    val cols = if (isWide) 6 else 3
    val mediaType = if (tab == AppTab.MOVIES) "movie" else "tv"

    LaunchedEffect(tab) {
        if (state.items.isEmpty() && !state.loading) {
            viewModel.loadCatalog(tab, reset = true)
        }
    }

    // Only scroll back to top when the user actually changes a filter/sort (never on modal dismiss!)
    val filterKey = Triple(state.sortBy, state.selectedProviderId, state.selectedGenreId)
    var lastFilterKey by remember(tab) { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (lastFilterKey != filterKey) {
            lastFilterKey = filterKey
            listState.scrollToItem(0)
        }
    }

    val heading = when (tab) {
        AppTab.MOVIES -> "Films"
        AppTab.SERIES -> "Séries"
        else -> "Animés"
    }
    val subtitle = when (tab) {
        AppTab.MOVIES -> "Catalogue complet TMDB classé par plateforme, genre et popularité."
        AppTab.SERIES -> "Séries internationales et françaises avec suivi d'épisodes."
        else -> "Séries d'animation japonaises en VF & VOSTFR."
    }

    val rows = remember(state.items, cols) { state.items.chunked(cols) }
    val hasGenres = state.genres.isNotEmpty()
    // Header items count before the first poster row in LazyColumn:
    // header + platforms + (genres if present)
    val headerCount = if (hasGenres) 3 else 2

    val sortFirstFocus = remember { FocusRequester() }
    val effectiveSortFirstFocus = entryFocusRequester ?: sortFirstFocus
    val platformFirstFocus = remember { FocusRequester() }
    val genreFirstFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    // Stable per-item FocusRequesters so infinite scroll appends NEVER destroy existing focus targets
    val cellRequesters = remember(tab, cols) { mutableMapOf<String, FocusRequester>() }
    fun requesterFor(id: Int): FocusRequester =
        cellRequesters.getOrPut("$mediaType:$id") { FocusRequester() }

    val providerChips: List<StreamingProvider?> = remember {
        buildList {
            add(null)
            addAll(STREAMING_PROVIDERS)
        }
    }
    val genreChips: List<TmdbGenre?> = remember(state.genres) {
        buildList {
            add(null)
            addAll(state.genres)
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var rapidFocusJob by remember(tab) { mutableStateOf<Job?>(null) }
    var lastFocusedCol by remember(tab) { mutableIntStateOf(0) }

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

        if (clampedRow >= rows.lastIndex - 3 && !state.loadingMore && state.page < state.totalPages) {
            viewModel.loadCatalog(tab, reset = false)
        }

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

    val downFromPlatforms: () -> Boolean = {
        when {
            hasGenres -> focusHeaderNode(2, genreFirstFocus)
            rows.isNotEmpty() -> focusRowCol(0, 0)
            state.error != null && state.items.isEmpty() -> retryFocus.safeRequestFocus()
            else -> true
        }
    }

    val downFromGenres: () -> Boolean = {
        when {
            rows.isNotEmpty() -> focusRowCol(0, 0)
            state.error != null && state.items.isEmpty() -> retryFocus.safeRequestFocus()
            else -> true
        }
    }

    val upFromGridRow0: () -> Boolean = {
        if (hasGenres) focusHeaderNode(2, genreFirstFocus) else focusHeaderNode(1, platformFirstFocus)
    }

    DisposableEffect(tab, rows, hasGenres, state.error, state.items.size) {
        val handler: () -> Boolean = {
            val firstVisibleGrid = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index >= headerCount }
            when {
                effectiveSortFirstFocus.safeRequestFocus() -> true
                platformFirstFocus.safeRequestFocus() -> true
                hasGenres && genreFirstFocus.safeRequestFocus() -> true
                firstVisibleGrid != null && rows.isNotEmpty() -> {
                    val rIdx = (firstVisibleGrid.index - headerCount).coerceIn(0, rows.lastIndex)
                    focusRowCol(rIdx, lastFocusedCol)
                }
                rows.isNotEmpty() -> focusRowCol(0, lastFocusedCol)
                state.error != null && state.items.isEmpty() -> retryFocus.safeRequestFocus()
                else -> focusHeaderNode(0, effectiveSortFirstFocus)
            }
        }
        viewModel.returnFromTopNavHandler = handler
        onDispose {
            if (viewModel.returnFromTopNavHandler === handler) {
                viewModel.returnFromTopNavHandler = null
            }
        }
    }

    // Automatic infinite scroll: load next TMDB page when reaching the last ~3 visible items/rows
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = info.totalItemsCount
            totalItems > headerCount && lastVisible >= totalItems - 3
        }
    }
    LaunchedEffect(shouldLoadMore, state.items.size, state.loading, state.loadingMore, state.page, state.totalPages) {
        if (shouldLoadMore && !state.loading && !state.loadingMore && state.items.isNotEmpty() && state.page < state.totalPages) {
            viewModel.loadCatalog(tab, reset = false)
        }
    }

    // Restore D-pad focus & scroll directly onto the exact film/series/anime card after closing its detail sheet
    LaunchedEffect(restoreMediaKey, state.items.size) {
        val targetKey = restoreMediaKey ?: return@LaunchedEffect
        if (!targetKey.startsWith("$mediaType:")) return@LaunchedEffect
        val targetId = targetKey.substringAfter(':').toIntOrNull() ?: return@LaunchedEffect
        val itemIdx = state.items.indexOfFirst { it.id == targetId }
        if (itemIdx < 0) return@LaunchedEffect
        val targetRowIdx = itemIdx / cols
        val lazyIdx = headerCount + targetRowIdx
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == lazyIdx }
        if (!isVisible) {
            listState.scrollToItem((lazyIdx - 1).coerceAtLeast(0))
        }
        delay(80L)
        requesterFor(targetId).safeRequestFocus()
        delay(80L)
        requesterFor(targetId).safeRequestFocus()
        viewModel.consumeRestoreMediaFocus()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Sort row
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(heading, style = MaterialTheme.typography.headlineMedium)
                    if (isWide) {
                        Text(subtitle, color = GrinchColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.tvSectionBoundary(
                        onUp = { topNavFocusRequester.safeRequestFocus() },
                        onDown = { focusHeaderNode(1, platformFirstFocus) },
                        ignoreRepeatOnUp = true
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SORT_OPTIONS.forEachIndexed { idx, (sortKey, sortLabel) ->
                        FilterChipItem(
                            label = sortLabel,
                            selected = state.sortBy == sortKey,
                            focusRequester = if (idx == 0) effectiveSortFirstFocus else null,
                            onClick = { viewModel.updateCatalogFilter(tab, sortBy = sortKey) }
                        )
                    }
                }
            }
        }

        // Streaming Platforms
        item(key = "platforms") {
            if (isWide) {
                TvFlowChipGroup(
                    items = providerChips,
                    firstChipFocusRequester = platformFirstFocus,
                    onUp = { focusHeaderNode(0, effectiveSortFirstFocus) },
                    onDown = downFromPlatforms
                ) { _, p, fr ->
                    if (p == null) {
                        FilterChipItem(
                            label = "Toutes plateformes",
                            selected = state.selectedProviderId == null,
                            focusRequester = fr,
                            onClick = { viewModel.updateCatalogFilter(tab, providerId = null, updateProvider = true) }
                        )
                    } else {
                        FilterChipItem(
                            label = p.name,
                            selected = state.selectedProviderId == p.id,
                            dotColor = Color(p.colorHex),
                            focusRequester = fr,
                            onClick = {
                                viewModel.updateCatalogFilter(
                                    tab,
                                    providerId = if (state.selectedProviderId == p.id) null else p.id,
                                    updateProvider = true
                                )
                            }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvSectionBoundary(
                            onUp = { focusHeaderNode(0, effectiveSortFirstFocus) },
                            onDown = downFromPlatforms
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    FilterChipItem(
                        label = "Toutes plateformes",
                        selected = state.selectedProviderId == null,
                        focusRequester = platformFirstFocus,
                        onClick = { viewModel.updateCatalogFilter(tab, providerId = null, updateProvider = true) }
                    )
                    STREAMING_PROVIDERS.forEach { p ->
                        FilterChipItem(
                            label = p.name,
                            selected = state.selectedProviderId == p.id,
                            dotColor = Color(p.colorHex),
                            onClick = {
                                viewModel.updateCatalogFilter(
                                    tab,
                                    providerId = if (state.selectedProviderId == p.id) null else p.id,
                                    updateProvider = true
                                )
                            }
                        )
                    }
                }
            }
        }

        // Genres
        if (hasGenres) {
            item(key = "genres") {
                if (isWide) {
                    TvFlowChipGroup(
                        items = genreChips,
                        firstChipFocusRequester = genreFirstFocus,
                        onUp = { focusHeaderNode(1, platformFirstFocus) },
                        onDown = downFromGenres
                    ) { _, g, fr ->
                        if (g == null) {
                            FilterChipItem(
                                label = "Tous les genres",
                                selected = state.selectedGenreId == null,
                                focusRequester = fr,
                                onClick = { viewModel.updateCatalogFilter(tab, genreId = null, updateGenre = true) }
                            )
                        } else {
                            FilterChipItem(
                                label = g.name,
                                selected = state.selectedGenreId == g.id,
                                focusRequester = fr,
                                onClick = {
                                    viewModel.updateCatalogFilter(
                                        tab,
                                        genreId = if (state.selectedGenreId == g.id) null else g.id,
                                        updateGenre = true
                                    )
                                }
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSectionBoundary(
                                onUp = { focusHeaderNode(1, platformFirstFocus) },
                                onDown = downFromGenres
                            )
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        FilterChipItem(
                            label = "Tous les genres",
                            selected = state.selectedGenreId == null,
                            focusRequester = genreFirstFocus,
                            onClick = { viewModel.updateCatalogFilter(tab, genreId = null, updateGenre = true) }
                        )
                        state.genres.forEach { g ->
                            FilterChipItem(
                                label = g.name,
                                selected = state.selectedGenreId == g.id,
                                onClick = {
                                    viewModel.updateCatalogFilter(
                                        tab,
                                        genreId = if (state.selectedGenreId == g.id) null else g.id,
                                        updateGenre = true
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        when {
            state.loading -> {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = GrinchColors.AccentBright)
                    }
                }
            }
            state.error != null && state.items.isEmpty() -> {
                item(key = "error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(state.error!!, color = GrinchColors.TextSecondary)
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .tvSectionBoundary(onUp = upFromGridRow0)
                                .tvFocusable(
                                    shape = RoundedCornerShape(8.dp),
                                    focusRequester = retryFocus,
                                    onClick = { viewModel.loadCatalog(tab, reset = true) }
                                )
                                .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text("Réessayer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            state.items.isEmpty() -> {
                item(key = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Aucun résultat pour ces filtres.", color = GrinchColors.TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            else -> {
                itemsIndexed(
                    items = rows,
                    key = { r, rowItems -> "row_${r}_${rowItems.firstOrNull()?.id ?: 0}" }
                ) { r, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEachIndexed { c, m ->
                            val cellFr = requesterFor(m.id)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .tvSectionBoundary(
                                        onUp = {
                                            lastFocusedCol = c
                                            if (r > 0) {
                                                focusRowCol(r - 1, c)
                                            } else {
                                                upFromGridRow0()
                                            }
                                        },
                                        onDown = {
                                            lastFocusedCol = c
                                            if (r >= rows.lastIndex - 3 && !state.loadingMore && state.page < state.totalPages) {
                                                viewModel.loadCatalog(tab, reset = false)
                                            }
                                            if (r < rows.lastIndex) {
                                                focusRowCol(r + 1, c)
                                            } else {
                                                // Keep focus pinned on the last row while infinite scroll appends more items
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
                                MediaPosterCard(
                                    media = m,
                                    width = null,
                                    viewModel = viewModel,
                                    fallbackType = mediaType,
                                    modifier = Modifier.fillMaxWidth(),
                                    focusRequester = cellFr,
                                    onClick = { viewModel.openDetail(mediaType, m.id) }
                                )
                            }
                        }
                        repeat((cols - rowItems.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // Infinite scroll footer loader (no pagination buttons!)
                item(key = "footer") {
                    if (state.loadingMore) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = GrinchColors.AccentBright,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                text = "Chargement de la suite…",
                                color = GrinchColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}
