package fr.grinchtv.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import fr.grinchtv.app.R
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.data.SessionState
import fr.grinchtv.app.data.TmdbMedia
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

@Composable
fun GrinchLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.grinch_logo),
            contentDescription = "GrinchTV",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(if (compact) 30.dp else 36.dp)
                .clip(RoundedCornerShape(9.dp))
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Grinch",
                color = GrinchColors.TextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 17.sp else 20.sp,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "TV",
                color = GrinchColors.AccentBright,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 17.sp else 20.sp,
                letterSpacing = (-0.5).sp
            )
        }
    }
}

fun tabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.HOME -> Icons.Rounded.Home
    AppTab.MOVIES -> Icons.Rounded.Movie
    AppTab.SERIES -> Icons.Rounded.Tv
    AppTab.ANIMES -> Icons.Rounded.AutoAwesome
    AppTab.TV -> Icons.Rounded.LiveTv
    AppTab.WATCHLIST -> Icons.Rounded.Bookmark
}

@Composable
fun TopNavBar(
    activeTab: AppTab,
    session: SessionState?,
    isWide: Boolean,
    showActionLabels: Boolean = isWide,
    onMoveDown: (() -> Unit)? = null,
    onSelectTab: (AppTab) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSession: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val tabs = AppTab.entries
    val tabRequesters = remember(tabs.size) { List(tabs.size) { FocusRequester() } }
    val searchRequester = remember { FocusRequester() }
    val sessionRequester = remember { FocusRequester() }
    val settingsRequester = remember { FocusRequester() }

    val moveDownAction: () -> Boolean = {
        if (onMoveDown != null) {
            onMoveDown()
            true
        } else {
            focusManager.moveFocus(FocusDirection.Down)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GrinchColors.Background.copy(alpha = 0.94f))
            .padding(horizontal = if (isWide) 20.dp else 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GrinchLogo(compact = !showActionLabels)

        if (isWide) {
            Spacer(Modifier.width(if (showActionLabels) 20.dp else 12.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (showActionLabels) 6.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val selected = tab == activeTab
                    val req = tabRequesters[idx]
                    Box(
                        modifier = Modifier
                            .focusRequester(req)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionLeft -> {
                                        if (idx > 0) runCatching { tabRequesters[idx - 1].requestFocus() }
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        if (idx < tabs.lastIndex) {
                                            runCatching { tabRequesters[idx + 1].requestFocus() }
                                        } else {
                                            runCatching { searchRequester.requestFocus() }
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> moveDownAction()
                                    else -> false
                                }
                            }
                            .tvFocusable(
                                shape = RoundedCornerShape(8.dp),
                                focusedScale = 1.03f,
                                unfocusedBorderColor = if (selected) GrinchColors.Accent.copy(alpha = 0.45f) else Color.Transparent,
                                onClick = { onSelectTab(tab) }
                            )
                            .background(
                                if (selected) GrinchColors.AccentSoft else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(
                                horizontal = if (showActionLabels) 12.dp else 8.dp,
                                vertical = 8.dp
                            )
                    ) {
                        Text(
                            text = if (!showActionLabels && tab == AppTab.TV) "TV" else tab.label,
                            color = if (selected) GrinchColors.AccentBright else GrinchColors.TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = if (showActionLabels) 13.sp else 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        Spacer(Modifier.width(8.dp))

        // Search trigger button (opens native search modal WITHOUT auto-popup keyboard on TV)
        Row(
            modifier = Modifier
                .focusRequester(searchRequester)
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            if (isWide) {
                                runCatching { tabRequesters.last().requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionRight -> {
                            runCatching { sessionRequester.requestFocus() }
                            true
                        }
                        Key.DirectionDown -> moveDownAction()
                        else -> false
                    }
                }
                .tvFocusable(
                    shape = RoundedCornerShape(8.dp),
                    focusedScale = 1.04f,
                    unfocusedBorderColor = GrinchColors.Accent.copy(alpha = 0.55f),
                    onClick = onOpenSearch
                )
                .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                .padding(horizontal = if (showActionLabels) 14.dp else 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Rechercher",
                tint = GrinchColors.OnAccent,
                modifier = Modifier.size(17.dp)
            )
            if (showActionLabels) {
                Text(
                    text = "Rechercher",
                    color = GrinchColors.OnAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // Session button
        Row(
            modifier = Modifier
                .focusRequester(sessionRequester)
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            runCatching { searchRequester.requestFocus() }
                            true
                        }
                        Key.DirectionRight -> {
                            runCatching { settingsRequester.requestFocus() }
                            true
                        }
                        Key.DirectionDown -> moveDownAction()
                        else -> false
                    }
                }
                .tvFocusable(
                    shape = RoundedCornerShape(8.dp),
                    unfocusedBorderColor = if (session != null) GrinchColors.Accent.copy(alpha = 0.5f) else GrinchColors.BorderLight,
                    onClick = onOpenSession
                )
                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                .padding(horizontal = if (showActionLabels) 11.dp else 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = "Session",
                tint = if (session != null) GrinchColors.AccentBright else GrinchColors.TextSecondary,
                modifier = Modifier.size(17.dp)
            )
            if (showActionLabels) {
                Text(
                    text = session?.username ?: "Session",
                    color = if (session != null) GrinchColors.TextPrimary else GrinchColors.TextSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(6.dp))

        // Settings gear
        Box(
            modifier = Modifier
                .focusRequester(settingsRequester)
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            runCatching { sessionRequester.requestFocus() }
                            true
                        }
                        Key.DirectionRight -> true
                        Key.DirectionDown -> moveDownAction()
                        else -> false
                    }
                }
                .tvFocusable(
                    shape = RoundedCornerShape(8.dp),
                    unfocusedBorderColor = GrinchColors.Border,
                    onClick = onOpenSettings
                )
                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                .padding(7.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Paramètres",
                tint = GrinchColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun BottomNavBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GrinchColors.Surface)
            .border(width = 1.dp, color = GrinchColors.Border)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val shortLabel = when (tab) {
                AppTab.TV -> "TV"
                AppTab.WATCHLIST -> "Liste"
                else -> tab.label
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .tvFocusable(
                        shape = RoundedCornerShape(8.dp),
                        focusedScale = 1.02f,
                        onClick = { onSelectTab(tab) }
                    )
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = tabIcon(tab),
                    contentDescription = tab.label,
                    tint = if (selected) GrinchColors.AccentBright else GrinchColors.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = shortLabel,
                    color = if (selected) GrinchColors.AccentBright else GrinchColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MediaPosterCard(
    media: TmdbMedia,
    modifier: Modifier = Modifier,
    width: Dp? = 136.dp,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val sizeMod = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Column(
        modifier = sizeMod
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.05f,
                unfocusedBorderColor = GrinchColors.Border,
                onClick = onClick
            )
            .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(GrinchColors.SurfaceElevated)
        ) {
            AsyncImage(
                model = media.posterUrl("w342"),
                contentDescription = media.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (media.vote_average > 0.1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(GrinchColors.Black.copy(alpha = 0.78f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = GrinchColors.Warning,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", media.vote_average),
                        color = GrinchColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (!badgeText.isNullOrBlank()) {
                Text(
                    text = badgeText,
                    color = GrinchColors.OnAccent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(GrinchColors.AccentBright, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                text = media.displayTitle,
                color = GrinchColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (media.releaseYear.isNotEmpty()) {
                Text(
                    text = media.releaseYear,
                    color = GrinchColors.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MediaCarouselRow(
    title: String,
    items: List<TmdbMedia>,
    cardWidth: Dp = 138.dp,
    onSeeAll: (() -> Unit)? = null,
    onSelect: (TmdbMedia) -> Unit
) {
    if (items.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = GrinchColors.TextPrimary
            )
            if (onSeeAll != null) {
                Row(
                    modifier = Modifier
                        .tvFocusable(shape = RoundedCornerShape(6.dp), onClick = onSeeAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Voir tout",
                        color = GrinchColors.AccentBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = GrinchColors.AccentBright,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "${it.resolvedType()}-${it.id}" }) { media ->
                MediaPosterCard(
                    media = media,
                    width = cardWidth,
                    onClick = { onSelect(media) }
                )
            }
        }
    }
}

@Composable
fun FilterChipItem(
    label: String,
    selected: Boolean,
    dotColor: Color? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = RoundedCornerShape(8.dp),
                focusedScale = 1.03f,
                unfocusedBorderColor = if (selected) GrinchColors.AccentBright else GrinchColors.Border,
                onClick = onClick
            )
            .background(
                if (selected) GrinchColors.Accent else GrinchColors.SurfaceElevated,
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (selected) GrinchColors.OnAccent else dotColor)
            )
        }
        Text(
            text = label,
            color = if (selected) GrinchColors.OnAccent else GrinchColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun ChannelLogoBox(
    name: String,
    logoUrl: String,
    fallbackLogoUrl: String = "",
    size: Dp = 50.dp,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val candidates = remember(logoUrl, fallbackLogoUrl) {
        buildList {
            for (raw in listOf(logoUrl, fallbackLogoUrl)) {
                val clean = raw.trim()
                if (clean.startsWith("http", ignoreCase = true) &&
                    !clean.substringBefore('?').endsWith(".svg", ignoreCase = true) &&
                    !contains(clean)
                ) {
                    add(clean)
                }
            }
        }
    }
    var stage by remember(candidates) { androidx.compose.runtime.mutableIntStateOf(0) }
    val activeUrl = candidates.getOrNull(stage)
    val hasLogo = activeUrl != null

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(if (hasLogo) Color(0xFFF0F2EE) else Color(0xFF182018))
            .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(8.dp))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (activeUrl != null) {
            val req = remember(activeUrl) {
                coil.request.ImageRequest.Builder(context)
                    .data(activeUrl)
                    .crossfade(false)
                    .setHeader(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                    )
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                onError = { stage += 1 },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.take(3).uppercase(),
                color = GrinchColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LiveEpgProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.18f))
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .clip(RoundedCornerShape(999.dp))
                    .background(GrinchColors.AccentBright)
            )
        }
    }
}

fun formatEpgTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val sdf = SimpleDateFormat("HH:mm", Locale.FRANCE)
    return sdf.format(Date(epochMs))
}

fun formatRemaining(stopMs: Long, nowMs: Long): String {
    val diff = stopMs - nowMs
    if (diff <= 0L) return ""
    val min = ceil(diff.toDouble() / 60_000.0).toInt()
    return if (min >= 60) {
        val h = min / 60
        val m = min % 60
        "${h}h${if (m > 0) m.toString().padStart(2, '0') else ""} restantes"
    } else {
        "$min min restantes"
    }
}
