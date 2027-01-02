package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.data.TmdbMedia
import fr.grinchtv.app.data.WatchlistItem
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.MediaCarouselRow
import fr.grinchtv.app.ui.components.safeRequestFocus
import fr.grinchtv.app.ui.components.tvSectionBoundary
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import java.util.Locale

private data class HomeSectionSpec(
    val title: String,
    val items: List<TmdbMedia>,
    val onSeeAll: (() -> Unit)?,
    val onSelect: (TmdbMedia) -> Unit
)

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    val home by viewModel.homeData.collectAsState()
    val history by viewModel.history.collectAsState()
    val watchlist by viewModel.watchlist.collectAsState()
    val restoreMediaKey by viewModel.restoreMediaFocusKey.collectAsState()

    val heroItems = remember(home.trending) {
        home.trending.filter { !it.backdrop_path.isNullOrBlank() }.take(6)
    }
    var heroIndex by remember { mutableIntStateOf(0) }

    val heroPlayFocus = remember { FocusRequester() }
    val resumeFirstFocus = remember { FocusRequester() }
    val restoreCardFocus = remember { FocusRequester() }
    val rowRequesters = remember { List(7) { FocusRequester() } }

    LaunchedEffect(restoreMediaKey) {
        if (restoreMediaKey == null) return@LaunchedEffect
        delay(80L)
        if (restoreCardFocus.safeRequestFocus()) {
            delay(80L)
            restoreCardFocus.safeRequestFocus()
            viewModel.consumeRestoreMediaFocus()
        } else {
            viewModel.consumeRestoreMediaFocus()
        }
    }

    val sections = remember(home, viewModel) {
        listOf(
            HomeSectionSpec(
                title = "Tendances de la semaine",
                items = home.trending,
                onSeeAll = null,
                onSelect = { viewModel.openDetail(it.resolvedType(), it.id) }
            ),
            HomeSectionSpec(
                title = "Films populaires",
                items = home.popularMovies,
                onSeeAll = { viewModel.selectTab(AppTab.MOVIES) },
                onSelect = { viewModel.openDetail("movie", it.id) }
            ),
            HomeSectionSpec(
                title = "Au cinéma actuellement",
                items = home.nowPlayingMovies,
                onSeeAll = { viewModel.selectTab(AppTab.MOVIES) },
                onSelect = { viewModel.openDetail("movie", it.id) }
            ),
            HomeSectionSpec(
                title = "Séries populaires",
                items = home.popularSeries,
                onSeeAll = { viewModel.selectTab(AppTab.SERIES) },
                onSelect = { viewModel.openDetail("tv", it.id) }
            ),
            HomeSectionSpec(
                title = "Animés populaires",
                items = home.popularAnimes,
                onSeeAll = { viewModel.selectTab(AppTab.ANIMES) },
                onSelect = { viewModel.openDetail("tv", it.id) }
            ),
            HomeSectionSpec(
                title = "Films les mieux notés",
                items = home.topRatedMovies,
                onSeeAll = { viewModel.selectTab(AppTab.MOVIES) },
                onSelect = { viewModel.openDetail("movie", it.id) }
            ),
            HomeSectionSpec(
                title = "Séries les mieux notés",
                items = home.topRatedSeries,
                onSeeAll = { viewModel.selectTab(AppTab.SERIES) },
                onSelect = { viewModel.openDetail("tv", it.id) }
            )
        )
    }

    val hasHero = heroItems.isNotEmpty()
    val hasResume = history.isNotEmpty()
    val firstNonEmptySectionIdx = sections.indexOfFirst { it.items.isNotEmpty() }

    val primaryEntryFocus = when {
        hasHero -> heroPlayFocus
        hasResume -> resumeFirstFocus
        firstNonEmptySectionIdx >= 0 -> rowRequesters[firstNonEmptySectionIdx]
        else -> null
    }

    fun nextRowFocus(afterIdx: Int): FocusRequester? {
        for (i in (afterIdx + 1) until sections.size) {
            if (sections[i].items.isNotEmpty()) return rowRequesters[i]
        }
        return null
    }

    fun prevRowFocus(beforeIdx: Int): FocusRequester? {
        for (i in (beforeIdx - 1) downTo 0) {
            if (sections[i].items.isNotEmpty()) return rowRequesters[i]
        }
        return when {
            hasResume -> (if (!hasHero && entryFocusRequester != null) entryFocusRequester else resumeFirstFocus)
            hasHero -> (entryFocusRequester ?: heroPlayFocus)
            else -> topNavFocusRequester
        }
    }

    val downFromHero: () -> Boolean = {
        val target = if (hasResume) resumeFirstFocus else nextRowFocus(-1)
        target.safeRequestFocus()
    }

    val upFromResume: () -> Boolean = {
        val target = if (hasHero) (entryFocusRequester ?: heroPlayFocus) else topNavFocusRequester
        target.safeRequestFocus()
    }

    val downFromResume: () -> Boolean = {
        nextRowFocus(-1).safeRequestFocus()
    }

    LaunchedEffect(heroItems.size) {
        if (heroItems.size <= 1) return@LaunchedEffect
        while (true) {
            delay(6500L)
            heroIndex = (heroIndex + 1) % heroItems.size
        }
    }

    if (home.loading && heroItems.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = GrinchColors.AccentBright)
        }
        return
    }

    if (home.error != null && heroItems.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(home.error!!, color = GrinchColors.TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .tvSectionBoundary(onUp = { topNavFocusRequester.safeRequestFocus() })
                    .tvFocusable(
                        shape = RoundedCornerShape(9.dp),
                        focusRequester = entryFocusRequester,
                        onClick = { viewModel.loadHomeData() }
                    )
                    .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("Réessayer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Hero Banner Carousel
        if (heroItems.isNotEmpty()) {
            val safeIdx = heroIndex % heroItems.size
            val hero = heroItems[safeIdx]
            val heroType = hero.resolvedType()
            val inList = watchlist.any { it.type == heroType && it.id == hero.id }
            val effectiveHeroPlayFocus = entryFocusRequester ?: heroPlayFocus

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isWide) 390.dp else 330.dp)
            ) {
                AsyncImage(
                    model = hero.backdropUrl("w1280") ?: hero.posterUrl("w500"),
                    contentDescription = hero.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    GrinchColors.Background.copy(alpha = 0.92f),
                                    GrinchColors.Background.copy(alpha = 0.55f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    GrinchColors.Background.copy(alpha = 0.35f),
                                    GrinchColors.Background
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(if (isWide) 0.65f else 0.96f)
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                hero.isLikelyAnime -> "ANIME"
                                heroType == "tv" -> "SÉRIE"
                                else -> "FILM"
                            },
                            color = GrinchColors.OnAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .background(GrinchColors.AccentBright, RoundedCornerShape(4.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                        if (hero.releaseYear.isNotEmpty()) {
                            Text(hero.releaseYear, color = GrinchColors.TextSecondary, fontSize = 12.sp)
                        }
                        if (hero.vote_average > 0.1) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Rounded.Star, contentDescription = null, tint = GrinchColors.Warning, modifier = Modifier.size(13.dp))
                                Text(
                                    text = String.format(Locale.US, "%.1f", hero.vote_average),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = hero.displayTitle,
                        style = if (isWide) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (hero.overview.isNotBlank()) {
                        Text(
                            text = hero.overview,
                            color = GrinchColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = if (isWide) 3 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.tvSectionBoundary(
                            onUp = { topNavFocusRequester.safeRequestFocus() },
                            onDown = downFromHero
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(9.dp),
                                    focusRequester = effectiveHeroPlayFocus,
                                    onClick = {
                                        viewModel.playMedia(
                                            PlaybackTarget(
                                                id = hero.id,
                                                type = heroType,
                                                title = hero.displayTitle,
                                                posterPath = hero.poster_path,
                                                backdropPath = hero.backdrop_path,
                                                releaseYear = hero.releaseYear,
                                                isAnime = hero.isLikelyAnime
                                            )
                                        )
                                    }
                                )
                                .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(20.dp))
                            Text("Regarder", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(9.dp),
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    onClick = { viewModel.openDetail(heroType, hero.id) }
                                )
                                .background(Color(0xB8151B15), RoundedCornerShape(9.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text("Plus d'infos", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }

                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(9.dp),
                                    unfocusedBorderColor = if (inList) GrinchColors.Accent else GrinchColors.BorderLight,
                                    onClick = {
                                        viewModel.toggleWatchlist(
                                            WatchlistItem(
                                                id = hero.id,
                                                type = heroType,
                                                title = hero.displayTitle,
                                                poster_path = hero.poster_path,
                                                backdrop_path = hero.backdrop_path,
                                                vote_average = hero.vote_average,
                                                release_year = hero.releaseYear
                                            )
                                        )
                                    }
                                )
                                .background(Color(0xB8151B15), RoundedCornerShape(9.dp))
                                .padding(10.dp)
                        ) {
                            Icon(
                                if (inList) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Ma liste",
                                tint = if (inList) GrinchColors.AccentBright else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Carousel dots
                if (heroItems.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .tvSectionBoundary(
                                onUp = { topNavFocusRequester.safeRequestFocus() },
                                onDown = downFromHero
                            )
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        heroItems.indices.forEach { i ->
                            val active = i == safeIdx
                            Box(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.2f,
                                        onClick = { heroIndex = i }
                                    )
                                    .height(6.dp)
                                    .width(if (active) 20.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(if (active) GrinchColors.AccentBright else Color.White.copy(alpha = 0.35f))
                            )
                        }
                    }
                }
            }
        }

        // Reprendre la lecture
        if (history.isNotEmpty()) {
            val effectiveResumeFirstFocus = if (!hasHero && entryFocusRequester != null) entryFocusRequester else resumeFirstFocus
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Reprendre la lecture",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvSectionBoundary(onUp = upFromResume, onDown = downFromResume)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    history.take(12).forEachIndexed { idx, entry ->
                        val imgUrl = entry.backdrop_path?.let { "https://image.tmdb.org/t/p/w500$it" }
                            ?: entry.poster_path?.let { "https://image.tmdb.org/t/p/w342$it" }
                        Column(
                            modifier = Modifier
                                .width(210.dp)
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.04f,
                                    unfocusedBorderColor = GrinchColors.Border,
                                    focusRequester = if (idx == 0) effectiveResumeFirstFocus else null,
                                    onClick = {
                                        viewModel.playMedia(
                                            PlaybackTarget(
                                                id = entry.id,
                                                type = entry.type,
                                                title = entry.title,
                                                posterPath = entry.poster_path,
                                                backdropPath = entry.backdrop_path,
                                                releaseYear = entry.release_year,
                                                season = entry.season ?: 1,
                                                episode = entry.episode ?: 1,
                                                progressMinutes = entry.progressMinutes,
                                                progressSeconds = entry.progressSeconds,
                                                durationSeconds = entry.durationSeconds,
                                                lang = entry.lang,
                                                isAnime = entry.isAnime == true
                                            )
                                        )
                                    }
                                )
                                .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(GrinchColors.SurfaceElevated)
                            ) {
                                AsyncImage(
                                    model = imgUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .border(1.dp, GrinchColors.AccentBright, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GrinchColors.AccentBright)
                                }
                            }
                            Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
                                Text(
                                    text = entry.title,
                                    color = GrinchColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.subtitle(),
                                    color = GrinchColors.AccentBright,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        val cardW = if (isWide) 150.dp else 132.dp
        sections.forEachIndexed { idx, spec ->
            val firstCardFr = if (!hasHero && !hasResume && idx == firstNonEmptySectionIdx && entryFocusRequester != null) {
                entryFocusRequester
            } else {
                rowRequesters[idx]
            }
            val sectionFallbackType = when (idx) {
                1, 2, 5 -> "movie"
                3, 4, 6 -> "tv"
                else -> "movie"
            }
            MediaCarouselRow(
                title = spec.title,
                items = spec.items,
                cardWidth = cardW,
                viewModel = viewModel,
                fallbackType = sectionFallbackType,
                restoreMediaKey = restoreMediaKey,
                restoreFocusRequester = restoreCardFocus,
                firstCardFocusRequester = firstCardFr,
                onUp = { prevRowFocus(idx).safeRequestFocus() },
                onDown = { nextRowFocus(idx).safeRequestFocus() },
                onSeeAll = spec.onSeeAll,
                onSelect = spec.onSelect
            )
        }

        // Prevent unused warning on helper variable if compiler optimizes aggressively
        @Suppress("UNUSED_EXPRESSION")
        primaryEntryFocus
    }
}
