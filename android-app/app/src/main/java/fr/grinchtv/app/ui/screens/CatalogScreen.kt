package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.launch

private val SORT_OPTIONS = listOf(
    "popularity.desc" to "Populaires",
    "vote_average.desc" to "Mieux notés",
    "recent_popular" to "Plus récents"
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
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var localPage by remember(tab) { mutableIntStateOf(0) }

    val cols = if (isWide) 6 else 3
    val pageSize = if (isWide) 30 else 18

    LaunchedEffect(tab) {
        if (state.items.isEmpty() && !state.loading) {
            viewModel.loadCatalog(tab, reset = true)
        }
    }

    LaunchedEffect(tab, state.sortBy, state.selectedProviderId, state.selectedGenreId) {
        localPage = 0
        scrollState.scrollTo(0)
    }

    val mediaType = if (tab == AppTab.MOVIES) "movie" else "tv"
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

    val totalLoadedPages = if (state.items.isEmpty()) 1 else ((state.items.size - 1) / pageSize) + 1
    val safePage = localPage.coerceIn(0, (totalLoadedPages - 1).coerceAtLeast(0))
    val pageItems = state.items.drop(safePage * pageSize).take(pageSize)
    val canGoNext = (safePage + 1) < totalLoadedPages || state.page < state.totalPages
    val rows = remember(pageItems, cols) { pageItems.chunked(cols) }
    val showPagination = safePage > 0 || canGoNext

    val sortFirstFocus = remember { FocusRequester() }
    val effectiveSortFirstFocus = entryFocusRequester ?: sortFirstFocus
    val platformFirstFocus = remember { FocusRequester() }
    val genreFirstFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val prevPageFocus = remember { FocusRequester() }
    val nextPageFocus = remember { FocusRequester() }

    val gridRequesters = remember(tab, safePage, rows.size, cols) {
        List(rows.size) { r ->
            List(rows[r].size) { FocusRequester() }
        }
    }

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

    val downFromPlatforms: () -> Boolean = {
        when {
            state.genres.isNotEmpty() -> genreFirstFocus.safeRequestFocus()
            rows.isNotEmpty() -> gridRequesters[0][0].safeRequestFocus()
            state.error != null && state.items.isEmpty() -> retryFocus.safeRequestFocus()
            else -> false
        }
    }

    val downFromGenres: () -> Boolean = {
        when {
            rows.isNotEmpty() -> gridRequesters[0][0].safeRequestFocus()
            state.error != null && state.items.isEmpty() -> retryFocus.safeRequestFocus()
            else -> false
        }
    }

    val upFromGridRow0: () -> Boolean = {
        if (state.genres.isNotEmpty()) {
            genreFirstFocus.safeRequestFocus()
        } else {
            platformFirstFocus.safeRequestFocus()
        }
    }

    val downFromLastRow: () -> Boolean = {
        when {
            showPagination && canGoNext -> nextPageFocus.safeRequestFocus()
            showPagination && safePage > 0 -> prevPageFocus.safeRequestFocus()
            else -> false
        }
    }

    val upFromPagination: () -> Boolean = {
        if (rows.isNotEmpty()) {
            gridRequesters[rows.lastIndex][0].safeRequestFocus()
        } else {
            upFromGridRow0()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Sort row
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
                    onDown = { platformFirstFocus.safeRequestFocus() }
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

        // Streaming Platforms (deterministic multi-line D-pad navigation on TV!)
        if (isWide) {
            TvFlowChipGroup(
                items = providerChips,
                firstChipFocusRequester = platformFirstFocus,
                onUp = { effectiveSortFirstFocus.safeRequestFocus() },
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
                        onUp = { effectiveSortFirstFocus.safeRequestFocus() },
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

        // Genres (deterministic multi-line D-pad navigation on TV!)
        if (state.genres.isNotEmpty()) {
            if (isWide) {
                TvFlowChipGroup(
                    items = genreChips,
                    firstChipFocusRequester = genreFirstFocus,
                    onUp = { platformFirstFocus.safeRequestFocus() },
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
                            onUp = { platformFirstFocus.safeRequestFocus() },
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

        when {
            state.loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = GrinchColors.AccentBright)
                }
            }
            state.error != null && state.items.isEmpty() -> {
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
            pageItems.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Aucun résultat pour ces filtres.", color = GrinchColors.TextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                // Eager chunked grid with exact per-cell D-pad column preservation!
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    rows.forEachIndexed { r, rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEachIndexed { c, m ->
                                val cellFr = gridRequesters.getOrNull(r)?.getOrNull(c)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .tvSectionBoundary(
                                            onUp = {
                                                if (r > 0) {
                                                    val prevRow = gridRequesters[r - 1]
                                                    prevRow[c.coerceAtMost(prevRow.lastIndex)].safeRequestFocus()
                                                } else {
                                                    upFromGridRow0()
                                                }
                                            },
                                            onDown = {
                                                if (r < rows.lastIndex) {
                                                    val nextRow = gridRequesters[r + 1]
                                                    nextRow[c.coerceAtMost(nextRow.lastIndex)].safeRequestFocus()
                                                } else {
                                                    downFromLastRow()
                                                }
                                            },
                                            onLeft = {
                                                if (c > 0) {
                                                    gridRequesters[r][c - 1].safeRequestFocus()
                                                } else {
                                                    true
                                                }
                                            },
                                            onRight = {
                                                if (c < rowItems.lastIndex) {
                                                    gridRequesters[r][c + 1].safeRequestFocus()
                                                } else {
                                                    true
                                                }
                                            }
                                        )
                                ) {
                                    MediaPosterCard(
                                        media = m,
                                        width = null,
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
                }

                // Clean pagination bar
                if (showPagination) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSectionBoundary(onUp = upFromPagination)
                            .padding(top = 10.dp, bottom = 22.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (safePage > 0) {
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        unfocusedBorderColor = GrinchColors.BorderLight,
                                        focusRequester = prevPageFocus,
                                        onClick = {
                                            localPage = (safePage - 1).coerceAtLeast(0)
                                            scope.launch { scrollState.animateScrollTo(0) }
                                        }
                                    )
                                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = GrinchColors.TextPrimary, modifier = Modifier.size(16.dp))
                                Text("Précédent", color = GrinchColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Spacer(Modifier.size(12.dp))
                        }

                        Text(
                            text = "Page ${safePage + 1}",
                            color = GrinchColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )

                        if (canGoNext) {
                            Spacer(Modifier.size(12.dp))
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        enabled = !state.loadingMore,
                                        unfocusedBorderColor = GrinchColors.Accent.copy(alpha = 0.6f),
                                        focusRequester = nextPageFocus,
                                        onClick = {
                                            if ((safePage + 1) < totalLoadedPages) {
                                                localPage = safePage + 1
                                                scope.launch { scrollState.animateScrollTo(0) }
                                            } else if (state.page < state.totalPages) {
                                                viewModel.loadCatalog(tab, reset = false)
                                            }
                                        }
                                    )
                                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (state.loadingMore) {
                                    CircularProgressIndicator(
                                        color = GrinchColors.AccentBright,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("Chargement…", color = GrinchColors.AccentBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                } else {
                                    Text(
                                        text = if ((safePage + 1) < totalLoadedPages) "Suivant" else "Charger plus",
                                        color = GrinchColors.AccentBright,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}
