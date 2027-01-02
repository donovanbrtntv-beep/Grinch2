package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.MediaPosterCard
import fr.grinchtv.app.ui.components.safeRequestFocus
import fr.grinchtv.app.ui.components.tvSectionBoundary
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable

@Composable
fun WatchlistScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    val watchlist by viewModel.watchlist.collectAsState()
    val history by viewModel.history.collectAsState()
    val restoreMediaKey by viewModel.restoreMediaFocusKey.collectAsState()
    val visibleHistory = remember(history) { history.take(50) }
    val cols = if (isWide) 6 else 3
    val rows = remember(watchlist, cols) { watchlist.chunked(cols) }

    val watchlistCellMap = remember { mutableMapOf<String, FocusRequester>() }
    fun requesterFor(type: String, id: Int, r: Int, c: Int): FocusRequester {
        if (r == 0 && c == 0 && entryFocusRequester != null) return entryFocusRequester
        return watchlistCellMap.getOrPut("$type:$id") { FocusRequester() }
    }

    LaunchedEffect(restoreMediaKey, watchlist.size) {
        val targetKey = restoreMediaKey ?: return@LaunchedEffect
        val idx = watchlist.indexOfFirst { "${it.type}:${it.id}" == targetKey }
        if (idx < 0) return@LaunchedEffect
        val item = watchlist[idx]
        delay(80L)
        requesterFor(item.type, item.id, idx / cols, idx % cols).safeRequestFocus()
        delay(80L)
        requesterFor(item.type, item.id, idx / cols, idx % cols).safeRequestFocus()
        viewModel.consumeRestoreMediaFocus()
    }

    val watchlistRequesters = remember(rows.size, cols, entryFocusRequester) {
        List(rows.size) { r ->
            List(rows[r].size) { c ->
                val it = rows[r][c]
                requesterFor(it.type, it.id, r, c)
            }
        }
    }
    val clearHistoryFocus = remember { FocusRequester() }
    val historyPlayRequesters = remember(visibleHistory.size) {
        List(visibleHistory.size) { FocusRequester() }
    }
    val historyDeleteRequesters = remember(visibleHistory.size) {
        List(visibleHistory.size) { FocusRequester() }
    }

    val effectiveClearHistoryFocus = if (rows.isEmpty() && visibleHistory.isNotEmpty() && entryFocusRequester != null) {
        entryFocusRequester
    } else {
        clearHistoryFocus
    }

    val upFromClearHistory: () -> Boolean = {
        if (rows.isNotEmpty()) {
            watchlistRequesters[rows.lastIndex][0].safeRequestFocus()
        } else {
            topNavFocusRequester.safeRequestFocus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Watchlist Section
        Text(
            text = "Ma liste (${watchlist.size})",
            style = MaterialTheme.typography.headlineMedium
        )

        if (watchlist.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrinchColors.Surface, RoundedCornerShape(12.dp))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = GrinchColors.TextMuted, modifier = Modifier.size(38.dp))
                Text("Votre liste est vide pour le moment.", color = GrinchColors.TextSecondary, fontSize = 14.sp)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEachIndexed { r, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEachIndexed { c, item ->
                            val cellFr = if (r == 0 && c == 0 && entryFocusRequester != null) {
                                entryFocusRequester
                            } else {
                                watchlistRequesters.getOrNull(r)?.getOrNull(c)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .tvSectionBoundary(
                                        onUp = {
                                            if (r > 0) {
                                                val prevRow = watchlistRequesters[r - 1]
                                                prevRow[c.coerceAtMost(prevRow.lastIndex)].safeRequestFocus()
                                            } else {
                                                topNavFocusRequester.safeRequestFocus()
                                            }
                                        },
                                        onDown = {
                                            if (r < rows.lastIndex) {
                                                val nextRow = watchlistRequesters[r + 1]
                                                nextRow[c.coerceAtMost(nextRow.lastIndex)].safeRequestFocus()
                                            } else if (visibleHistory.isNotEmpty()) {
                                                effectiveClearHistoryFocus.safeRequestFocus()
                                            } else {
                                                false
                                            }
                                        },
                                        onLeft = {
                                            if (c > 0) {
                                                val target = if (r == 0 && c == 1 && entryFocusRequester != null) entryFocusRequester else watchlistRequesters[r][c - 1]
                                                target.safeRequestFocus()
                                            } else {
                                                true
                                            }
                                        },
                                        onRight = {
                                            if (c < rowItems.lastIndex) watchlistRequesters[r][c + 1].safeRequestFocus() else true
                                        }
                                    )
                            ) {
                                MediaPosterCard(
                                    media = item.toTmdbMedia(),
                                    width = null,
                                    viewModel = viewModel,
                                    fallbackType = item.type,
                                    modifier = Modifier.fillMaxWidth(),
                                    focusRequester = cellFr,
                                    onClick = { viewModel.openDetail(item.type, item.id) }
                                )
                            }
                        }
                        repeat((cols - rowItems.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // History Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Historique récent (${history.size})",
                style = MaterialTheme.typography.titleLarge
            )
            if (visibleHistory.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .tvSectionBoundary(
                            onUp = upFromClearHistory,
                            onDown = { historyPlayRequesters.firstOrNull().safeRequestFocus() }
                        )
                        .tvFocusable(
                            shape = RoundedCornerShape(8.dp),
                            unfocusedBorderColor = GrinchColors.BorderLight,
                            focusRequester = effectiveClearHistoryFocus,
                            onClick = { viewModel.clearHistory() }
                        )
                        .background(GrinchColors.DangerSoft, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = GrinchColors.Danger, modifier = Modifier.size(16.dp))
                    Text("Tout effacer", color = GrinchColors.Danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (visibleHistory.isEmpty()) {
            Text(
                text = "Aucun titre regardé récemment.",
                color = GrinchColors.TextSecondary,
                fontSize = 13.sp
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleHistory.forEachIndexed { idx, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .tvSectionBoundary(
                                    onUp = {
                                        if (idx > 0) historyPlayRequesters[idx - 1].safeRequestFocus()
                                        else effectiveClearHistoryFocus.safeRequestFocus()
                                    },
                                    onDown = {
                                        if (idx < visibleHistory.lastIndex) historyPlayRequesters[idx + 1].safeRequestFocus()
                                        else false
                                    },
                                    onRight = { historyDeleteRequesters[idx].safeRequestFocus() }
                                )
                                .tvFocusable(
                                    shape = RoundedCornerShape(8.dp),
                                    focusedScale = 1.01f,
                                    unfocusedBorderColor = GrinchColors.Border,
                                    focusRequester = historyPlayRequesters[idx],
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
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = entry.poster_path?.let { "https://image.tmdb.org/t/p/w185$it" },
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(48.dp)
                                    .height(70.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(GrinchColors.SurfaceElevated)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = entry.title,
                                    color = GrinchColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.subtitle(),
                                    color = GrinchColors.AccentBright,
                                    fontSize = 12.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .background(GrinchColors.Accent, CircleShape)
                                    .padding(7.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Reprendre", tint = GrinchColors.OnAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .tvSectionBoundary(
                                    onUp = {
                                        if (idx > 0) historyDeleteRequesters[idx - 1].safeRequestFocus()
                                        else effectiveClearHistoryFocus.safeRequestFocus()
                                    },
                                    onDown = {
                                        if (idx < visibleHistory.lastIndex) historyDeleteRequesters[idx + 1].safeRequestFocus()
                                        else false
                                    },
                                    onLeft = { historyPlayRequesters[idx].safeRequestFocus() }
                                )
                                .tvFocusable(
                                    shape = CircleShape,
                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                    focusRequester = historyDeleteRequesters[idx],
                                    onClick = { viewModel.removeFromHistory(entry.type, entry.id) }
                                )
                                .background(GrinchColors.SurfaceElevated, CircleShape)
                                .padding(9.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Retirer", tint = GrinchColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
