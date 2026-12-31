package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.data.STREAMING_PROVIDERS
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.FilterChipItem
import fr.grinchtv.app.ui.components.MediaPosterCard
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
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
    primaryFocus: FocusRequester? = null
) {
    val stateFlow = when (tab) {
        AppTab.MOVIES -> viewModel.moviesCatalog
        AppTab.SERIES -> viewModel.seriesCatalog
        else -> viewModel.animesCatalog
    }
    val state by stateFlow.collectAsState()
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    val providerFocus = remember(primaryFocus) { primaryFocus ?: FocusRequester() }
    val genreFocus = remember { FocusRequester() }
    val firstCardFocus = remember { FocusRequester() }

    LaunchedEffect(tab) {
        if (state.items.isEmpty() && !state.loading) {
            viewModel.loadCatalog(tab, reset = true)
        }
    }

    val moveToFirstCard: () -> Boolean = {
        if (state.items.isNotEmpty()) {
            val focused = runCatching { firstCardFocus.requestFocus(); true }.getOrDefault(false)
            if (!focused) {
                coroutineScope.launch {
                    runCatching { gridState.scrollToItem(0) }
                    delay(40L)
                    runCatching { firstCardFocus.requestFocus() }
                }
            }
            true
        } else {
            focusManager.moveFocus(FocusDirection.Down)
        }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + Sort row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(heading, style = MaterialTheme.typography.headlineMedium)
                if (isWide) {
                    Text(subtitle, color = GrinchColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SORT_OPTIONS.forEach { (sortKey, sortLabel) ->
                    FilterChipItem(
                        label = sortLabel,
                        selected = state.sortBy == sortKey,
                        modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                runCatching { providerFocus.requestFocus(); true }
                                    .getOrElse { moveToFirstCard() }
                            } else {
                                false
                            }
                        },
                        onClick = { viewModel.updateCatalogFilter(tab, sortBy = sortKey) }
                    )
                }
            }
        }

        // Streaming Platforms horizontal row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            item {
                FilterChipItem(
                    label = "Toutes plateformes",
                    selected = state.selectedProviderId == null,
                    modifier = Modifier
                        .focusRequester(providerFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                if (state.genres.isNotEmpty()) {
                                    runCatching { genreFocus.requestFocus(); true }.getOrElse { moveToFirstCard() }
                                } else {
                                    moveToFirstCard()
                                }
                            } else {
                                false
                            }
                        },
                    onClick = { viewModel.updateCatalogFilter(tab, providerId = null, updateProvider = true) }
                )
            }
            lazyRowItemsIndexed(STREAMING_PROVIDERS, key = { _, p -> p.id }) { _, p ->
                FilterChipItem(
                    label = p.name,
                    selected = state.selectedProviderId == p.id,
                    modifier = Modifier.onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                            if (state.genres.isNotEmpty()) {
                                runCatching { genreFocus.requestFocus(); true }.getOrElse { moveToFirstCard() }
                            } else {
                                moveToFirstCard()
                            }
                        } else {
                            false
                        }
                    },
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

        // Genres horizontal row
        if (state.genres.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                item {
                    FilterChipItem(
                        label = "Tous les genres",
                        selected = state.selectedGenreId == null,
                        modifier = Modifier
                            .focusRequester(genreFocus)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionDown -> moveToFirstCard()
                                    Key.DirectionUp -> runCatching { providerFocus.requestFocus(); true }.getOrDefault(false)
                                    else -> false
                                }
                            },
                        onClick = { viewModel.updateCatalogFilter(tab, genreId = null, updateGenre = true) }
                    )
                }
                lazyRowItemsIndexed(state.genres, key = { _, g -> g.id }) { _, g ->
                    FilterChipItem(
                        label = g.name,
                        selected = state.selectedGenreId == g.id,
                        modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionDown -> moveToFirstCard()
                                Key.DirectionUp -> runCatching { providerFocus.requestFocus(); true }.getOrDefault(false)
                                else -> false
                            }
                        },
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

        when {
            state.loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GrinchColors.AccentBright)
                }
            }
            state.error != null && state.items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(state.error!!, color = GrinchColors.TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = { viewModel.loadCatalog(tab, reset = true) })
                            .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text("Réessayer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(if (isWide) 150.dp else 118.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(state.items, key = { _, m -> "${mediaType}-${m.id}" }) { index, m ->
                        MediaPosterCard(
                            media = m,
                            width = null,
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(firstCardFocus) else Modifier)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                        val info = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                                        if (gridState.firstVisibleItemIndex == 0 && info != null && info.row == 0) {
                                            val target = if (state.genres.isNotEmpty()) genreFocus else providerFocus
                                            runCatching { target.requestFocus(); true }.getOrDefault(false)
                                        } else {
                                            false
                                        }
                                    } else {
                                        false
                                    }
                                },
                            onClick = { viewModel.openDetail(mediaType, m.id) }
                        )
                    }

                    if (state.page < state.totalPages) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            enabled = !state.loadingMore,
                                            unfocusedBorderColor = GrinchColors.Accent.copy(alpha = 0.55f),
                                            onClick = { viewModel.loadCatalog(tab, reset = false) }
                                        )
                                        .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 24.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (state.loadingMore) {
                                        CircularProgressIndicator(
                                            color = GrinchColors.AccentBright,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = if (state.loadingMore) "Chargement…" else "Charger plus",
                                        color = GrinchColors.AccentBright,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
