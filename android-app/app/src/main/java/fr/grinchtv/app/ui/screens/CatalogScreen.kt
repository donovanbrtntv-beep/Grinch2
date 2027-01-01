package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.launch

private val SORT_OPTIONS = listOf(
    "popularity.desc" to "Populaires",
    "vote_average.desc" to "Mieux notés",
    "recent_popular" to "Plus récents"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogScreen(
    tab: AppTab,
    viewModel: MainViewModel,
    isWide: Boolean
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SORT_OPTIONS.forEach { (sortKey, sortLabel) ->
                    FilterChipItem(
                        label = sortLabel,
                        selected = state.sortBy == sortKey,
                        onClick = { viewModel.updateCatalogFilter(tab, sortBy = sortKey) }
                    )
                }
            }
        }

        // Streaming Platforms (eager FlowRow on TV so EVERY chip is visible & directly selectable!)
        if (isWide) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FilterChipItem(
                    label = "Toutes plateformes",
                    selected = state.selectedProviderId == null,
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
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FilterChipItem(
                    label = "Toutes plateformes",
                    selected = state.selectedProviderId == null,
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

        // Genres (eager FlowRow on TV so EVERY genre chip is visible & directly selectable!)
        if (state.genres.isNotEmpty()) {
            if (isWide) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    FilterChipItem(
                        label = "Tous les genres",
                        selected = state.selectedGenreId == null,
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
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    FilterChipItem(
                        label = "Tous les genres",
                        selected = state.selectedGenreId == null,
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
                            .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = { viewModel.loadCatalog(tab, reset = true) })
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
                // Eager chunked grid (zero LazyVerticalGrid -> 100% native D-pad focus across ALL TV boxes!)
                val rows = pageItems.chunked(cols)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { m ->
                                MediaPosterCard(
                                    media = m,
                                    width = null,
                                    modifier = Modifier.weight(1f),
                                    onClick = { viewModel.openDetail(mediaType, m.id) }
                                )
                            }
                            repeat((cols - rowItems.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Clean pagination bar
                if (safePage > 0 || canGoNext) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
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
