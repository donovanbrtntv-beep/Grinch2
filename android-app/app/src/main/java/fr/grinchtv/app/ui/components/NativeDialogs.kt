package fr.grinchtv.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import fr.grinchtv.app.ReleaseNotes
import fr.grinchtv.app.UpdateStatus
import fr.grinchtv.app.data.IptvChannel
import fr.grinchtv.app.data.MovieCamHdEstimate
import fr.grinchtv.app.data.PlaybackTarget
import fr.grinchtv.app.data.RequestModalTarget
import fr.grinchtv.app.data.StreamConfig
import fr.grinchtv.app.data.TmdbEpisode
import fr.grinchtv.app.data.TmdbMedia
import fr.grinchtv.app.data.TmdbMediaDetails
import fr.grinchtv.app.data.TmdbPersonDetails
import fr.grinchtv.app.data.UpcomingReleaseInfo
import fr.grinchtv.app.data.WatchlistItem
import fr.grinchtv.app.data.formatTimestampSeconds
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.isTvDevice
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun IntroSplash(onSkip: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GrinchColors.Background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSkip
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GrinchLogo()
            Text(
                text = "Films · Séries · Animés · TV en direct",
                color = GrinchColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            GrinchSpinner(
                color = GrinchColors.AccentBright,
                strokeWidth = 2.5.dp,
                size = 26.dp
            )
        }
    }
}

@Composable
fun UpdateBanner(
    status: UpdateStatus,
    modifier: Modifier = Modifier
) {
    val show = status.state == "downloading" || status.state == "applying"
    if (!show) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(GrinchColors.SurfaceElevated)
            .border(1.dp, GrinchColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Download,
            contentDescription = null,
            tint = GrinchColors.AccentBright,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (status.state == "applying") {
                    "Installation de la mise à jour ${status.latestTag.orEmpty()}..."
                } else {
                    "Téléchargement ${status.latestTag.orEmpty()} (${status.progress}%)"
                },
                color = GrinchColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(4.dp))
            LiveEpgProgressBar(
                progress = (status.progress / 100f).coerceIn(0f, 1f),
                height = 5.dp
            )
        }
    }
}

@Composable
fun ReleaseNotesModal(
    notes: ReleaseNotes,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(GrinchColors.Surface)
                .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Nouveautés ${notes.tag}",
                        style = MaterialTheme.typography.titleLarge,
                        color = GrinchColors.AccentBright
                    )
                    notes.title?.takeIf { it.isNotBlank() }?.let {
                        Text(text = it, color = GrinchColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                Box(
                    modifier = Modifier
                        .tvFocusable(shape = CircleShape, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, CircleShape)
                        .padding(6.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = GrinchColors.TextPrimary)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                val displayBody = notes.body
                    .lineSequence()
                    .filterNot { line ->
                        val l = line.trim()
                        l.contains("Full Changelog", ignoreCase = true) ||
                            l.contains("github.com/", ignoreCase = true)
                    }
                    .joinToString("\n")
                    .trim()
                Text(
                    text = displayBody.ifBlank { "Améliorations de stabilité et de performance." },
                    color = GrinchColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusable(shape = RoundedCornerShape(10.dp), onClick = onDismiss)
                    .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Compris", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun NativeInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    isTv: Boolean = false,
    containerFocusRequester: FocusRequester? = null
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var editingEnabled by remember { mutableStateOf(!isTv) }

    LaunchedEffect(editingEnabled) {
        if (isTv && editingEnabled) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.01f,
                unfocusedBorderColor = GrinchColors.BorderLight,
                focusRequester = containerFocusRequester,
                onClick = {
                    editingEnabled = true
                    runCatching { focusRequester.requestFocus() }
                    keyboardController?.show()
                }
            )
            .background(GrinchColors.Background, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (isTv && !editingEnabled) {
            Text(
                text = if (value.isEmpty()) placeholder else if (isPassword) "•".repeat(value.length) else value,
                color = if (value.isEmpty()) GrinchColors.TextMuted else GrinchColors.TextPrimary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = GrinchColors.TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(GrinchColors.AccentBright),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        onImeAction?.invoke()
                    },
                    onSearch = {
                        keyboardController?.hide()
                        onImeAction?.invoke()
                    },
                    onGo = {
                        keyboardController?.hide()
                        onImeAction?.invoke()
                    },
                    onSend = {
                        keyboardController?.hide()
                        onImeAction?.invoke()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(placeholder, color = GrinchColors.TextMuted, fontSize = 14.sp, maxLines = 1)
                    }
                    inner()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchModal(
    viewModel: MainViewModel,
    forceTvInput: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember(forceTvInput) { isTvDevice(context) || forceTvInput }
    val channels by viewModel.channels.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    var query by remember { mutableStateOf("") }
    var mediaResults by remember { mutableStateOf<List<TmdbMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val inputContainerFocus = remember { FocusRequester() }
    val firstHistoryChipFocus = remember { FocusRequester() }
    val clearHistoryFocus = remember { FocusRequester() }

    val channelMatches = remember(query, channels) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else channels.filter {
            it.name.lowercase().contains(q) ||
                it.group.lowercase().contains(q) ||
                (it.channelNumber?.toString() == q)
        }.take(16)
    }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) {
            mediaResults = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(320)
        mediaResults = viewModel.searchTmdb(clean)
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(GrinchColors.Background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(shape = CircleShape, unfocusedBorderColor = GrinchColors.Border, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, CircleShape)
                        .padding(9.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = GrinchColors.TextPrimary)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvSectionBoundary(
                            onDown = {
                                if (query.trim().length < 2 && searchHistory.isNotEmpty()) {
                                    firstHistoryChipFocus.safeRequestFocus()
                                } else false
                            }
                        )
                ) {
                    NativeInputField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = if (isTv) "Appuyez sur OK pour rechercher un film, série, anime ou chaîne…" else "Rechercher un film, série, anime ou chaîne TV…",
                        imeAction = ImeAction.Search,
                        onImeAction = { viewModel.addSearchHistory(query) },
                        isTv = isTv,
                        containerFocusRequester = inputContainerFocus
                    )
                }

                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .tvFocusable(shape = CircleShape, unfocusedBorderColor = GrinchColors.Border, onClick = { query = "" })
                            .background(GrinchColors.SurfaceElevated, CircleShape)
                            .padding(9.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Effacer", tint = GrinchColors.TextSecondary)
                    }
                }
            }

            if (query.trim().length < 2) {
                if (searchHistory.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 2.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = GrinchColors.AccentBright,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Recherches récentes",
                                    color = GrinchColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .tvSectionBoundary(
                                        onUp = { inputContainerFocus.safeRequestFocus() },
                                        onDown = { firstHistoryChipFocus.safeRequestFocus() }
                                    )
                                    .tvFocusable(
                                        shape = RoundedCornerShape(8.dp),
                                        focusRequester = clearHistoryFocus,
                                        unfocusedBorderColor = GrinchColors.Danger.copy(alpha = 0.45f),
                                        onClick = { viewModel.clearSearchHistory() }
                                    )
                                    .background(GrinchColors.Danger.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = GrinchColors.Danger,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Effacer",
                                    color = GrinchColors.Danger,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        TvFlowChipGroup(
                            items = searchHistory,
                            firstChipFocusRequester = firstHistoryChipFocus,
                            horizontalSpacing = 8.dp,
                            verticalSpacing = 8.dp,
                            onUp = { clearHistoryFocus.safeRequestFocus() }
                        ) { _, term, fr ->
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = RoundedCornerShape(8.dp),
                                        focusRequester = fr,
                                        unfocusedBorderColor = GrinchColors.BorderLight,
                                        onLongClick = { viewModel.removeSearchHistoryItem(term) },
                                        onClick = {
                                            query = term
                                            viewModel.addSearchHistory(term)
                                        }
                                    )
                                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                    .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = GrinchColors.TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = term,
                                    color = GrinchColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { viewModel.removeSearchHistoryItem(term) }
                                        .padding(2.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Supprimer $term",
                                        tint = GrinchColors.TextMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        if (isTv) {
                            Text(
                                text = "OK : relancer · Appui long : supprimer une recherche",
                                color = GrinchColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = GrinchColors.TextMuted, modifier = Modifier.size(44.dp))
                            Text(
                                text = if (isTv) "Sélectionnez la barre ci-dessus et appuyez sur OK pour ouvrir le clavier." else "Tapez au moins 2 caractères pour rechercher.",
                                color = GrinchColors.TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (channelMatches.isNotEmpty()) {
                        Column {
                            Text(
                                text = "Chaînes TV en direct (${channelMatches.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = GrinchColors.AccentBright
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                channelMatches.forEach { ch ->
                                    SearchChannelCard(
                                        channel = ch,
                                        logoUrl = viewModel.getChannelLogo(ch),
                                        fallbackLogoUrl = viewModel.getChannelFallbackLogo(ch),
                                        onClick = {
                                            viewModel.addSearchHistory(query)
                                            viewModel.closeSearch()
                                            viewModel.selectChannel(ch, openFullscreen = true)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Films, Séries & Animés (${mediaResults.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = GrinchColors.TextPrimary
                        )
                        if (loading) {
                            CircularProgressIndicator(
                                color = GrinchColors.AccentBright,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    if (!loading && mediaResults.isEmpty() && channelMatches.isEmpty()) {
                        Text(
                            text = "Aucun résultat pour « $query ».",
                            color = GrinchColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }

                    val chunked = mediaResults.chunked(4)
                    chunked.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { m ->
                                MediaPosterCard(
                                    media = m,
                                    width = null,
                                    viewModel = viewModel,
                                    fallbackType = m.resolvedType(),
                                    modifier = Modifier.weight(1f),
                                    badgeText = when {
                                        m.isLikelyAnime -> "ANIME"
                                        m.resolvedType() == "tv" -> "SÉRIE"
                                        else -> "FILM"
                                    },
                                    onClick = {
                                        viewModel.addSearchHistory(query)
                                        viewModel.openDetail(m.resolvedType(), m.id)
                                    }
                                )
                            }
                            repeat((4 - rowItems.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchChannelCard(
    channel: IptvChannel,
    logoUrl: String,
    fallbackLogoUrl: String = "",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .width(210.dp)
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                unfocusedBorderColor = GrinchColors.Border,
                onClick = onClick
            )
            .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChannelLogoBox(
            name = channel.name,
            logoUrl = logoUrl,
            fallbackLogoUrl = fallbackLogoUrl,
            size = 40.dp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${channel.channelNumber?.let { "$it. " } ?: ""}${channel.name}",
                color = GrinchColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = channel.group,
                color = GrinchColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
        Icon(Icons.Rounded.Tv, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailModal(
    type: String,
    id: Int,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watchlist by viewModel.watchlist.collectAsState()
    val history by viewModel.history.collectAsState()
    val watchedMap by viewModel.watchedEpisodes.collectAsState()
    val progressMap by viewModel.episodeProgress.collectAsState()
    val durationMap by viewModel.episodeDurations.collectAsState()
    val progressSecMap by viewModel.episodeProgressSeconds.collectAsState()
    val durationSecMap by viewModel.episodeDurationSeconds.collectAsState()
    val movieProgressSecMap by viewModel.movieProgressSeconds.collectAsState()
    val movieDurationSecMap by viewModel.movieDurationSeconds.collectAsState()

    var details by remember(type, id) { mutableStateOf<TmdbMediaDetails?>(null) }
    var loading by remember(type, id) { mutableStateOf(true) }
    var error by remember(type, id) { mutableStateOf<String?>(null) }
    var trailerKey by remember(type, id) { mutableStateOf<String?>(null) }
    var collectionName by remember(type, id) { mutableStateOf<String?>(null) }
    var collectionParts by remember(type, id) { mutableStateOf<List<TmdbMedia>>(emptyList()) }
    var upcomingRelease by remember(type, id) { mutableStateOf<UpcomingReleaseInfo?>(null) }
    var camHdInfo by remember(type, id) { mutableStateOf<MovieCamHdEstimate?>(null) }

    var selectedSeason by remember(type, id) { mutableIntStateOf(1) }
    var episodePage by remember(type, id, selectedSeason) { mutableIntStateOf(0) }
    var episodes by remember(type, id, selectedSeason) { mutableStateOf<List<TmdbEpisode>>(emptyList()) }
    var episodesLoading by remember(type, id, selectedSeason) { mutableStateOf(false) }
    val detailScrollState = rememberScrollState()
    val backBtnFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }
    val markSeasonFocus = remember { FocusRequester() }
    val seasonFirstFocus = remember { FocusRequester() }
    val castFirstFocus = remember { FocusRequester() }
    val collectionFirstFocus = remember { FocusRequester() }
    val recsFirstFocus = remember { FocusRequester() }
    val epPrevFocus = remember { FocusRequester() }
    val epNextFocus = remember { FocusRequester() }

    val inWatchlist = watchlist.any { it.type == type && it.id == id }

    LaunchedEffect(type, id) {
        loading = true
        error = null
        upcomingRelease = null
        camHdInfo = null
        val res = viewModel.fetchDetails(type, id)
        res.onSuccess { d ->
            details = d
            loading = false
            val firstSeason = d.seasons.firstOrNull { it.season_number >= 1 }?.season_number ?: 1
            selectedSeason = firstSeason
            scope.launch {
                trailerKey = viewModel.fetchTrailer(type, id)?.key
            }
            scope.launch {
                upcomingRelease = viewModel.resolveUpcomingRelease(d, type)
            }
            if (type == "movie") {
                scope.launch {
                    camHdInfo = viewModel.resolveMovieCamHd(d)
                }
            }
            d.belongs_to_collection?.id?.let { colId ->
                scope.launch {
                    viewModel.fetchCollection(colId)?.let { (name, parts) ->
                        collectionName = name
                        collectionParts = parts
                    }
                }
            }
        }.onFailure { err ->
            error = err.message ?: "Impossible de charger la fiche."
            loading = false
        }
    }

    LaunchedEffect(details?.id, selectedSeason) {
        if (type == "tv" && details != null) {
            episodesLoading = true
            episodes = viewModel.fetchEpisodes(id, selectedSeason)
            episodesLoading = false
        }
    }

    LaunchedEffect(details?.id) {
        if (details != null) {
            kotlinx.coroutines.delay(150L)
            playBtnFocus.safeRequestFocus()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(GrinchColors.Background)
        ) {
            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GrinchColors.AccentBright)
                    }
                }
                error != null || details == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error ?: "Introuvable", color = GrinchColors.TextSecondary)
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = onDismiss)
                                .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Retour", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                else -> {
                    val d = details!!
                    val validSeasons = d.seasons.filter { it.season_number >= 1 }
                    val recs = (d.recommendations?.results.orEmpty() + d.similar?.results.orEmpty())
                        .distinctBy { it.id }
                        .filter { it.id != d.id }
                        .take(16)
                    val epWatchedList = watchedMap[id].orEmpty()
                    val epProg = progressMap[id].orEmpty()
                    val epDur = durationMap[id].orEmpty()
                    val epProgSec = progressSecMap[id].orEmpty()
                    val epDurSec = durationSecMap[id].orEmpty()

                    val cast = d.credits?.cast.orEmpty().take(18)
                    val hasSeasons = type == "tv" && validSeasons.isNotEmpty()
                    val epPageSize = 40
                    val totalEpPages = ((episodes.size - 1) / epPageSize + 1).coerceAtLeast(1)
                    val safeEpPage = episodePage.coerceIn(0, totalEpPages - 1)
                    val visibleEpisodes = if (hasSeasons && !episodesLoading) {
                        if (episodes.size > epPageSize) episodes.drop(safeEpPage * epPageSize).take(epPageSize) else episodes
                    } else emptyList()
                    val epPlayRequesters = remember(selectedSeason, safeEpPage, visibleEpisodes.size) {
                        List(visibleEpisodes.size) { FocusRequester() }
                    }
                    val epCheckRequesters = remember(selectedSeason, safeEpPage, visibleEpisodes.size) {
                        List(visibleEpisodes.size) { FocusRequester() }
                    }

                    val downFromActions: () -> Boolean = {
                        when {
                            hasSeasons -> seasonFirstFocus.safeRequestFocus()
                            cast.isNotEmpty() -> castFirstFocus.safeRequestFocus()
                            collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                            recs.isNotEmpty() -> recsFirstFocus.safeRequestFocus()
                            else -> false
                        }
                    }
                    val downFromSeasons: () -> Boolean = {
                        when {
                            visibleEpisodes.isNotEmpty() -> epPlayRequesters[0].safeRequestFocus()
                            cast.isNotEmpty() -> castFirstFocus.safeRequestFocus()
                            collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                            recs.isNotEmpty() -> recsFirstFocus.safeRequestFocus()
                            else -> false
                        }
                    }
                    val downFromEpisodes: () -> Boolean = {
                        when {
                            totalEpPages > 1 && safeEpPage < totalEpPages - 1 -> epNextFocus.safeRequestFocus()
                            totalEpPages > 1 && safeEpPage > 0 -> epPrevFocus.safeRequestFocus()
                            cast.isNotEmpty() -> castFirstFocus.safeRequestFocus()
                            collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                            recs.isNotEmpty() -> recsFirstFocus.safeRequestFocus()
                            else -> false
                        }
                    }
                    val downFromCast: () -> Boolean = {
                        when {
                            collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                            recs.isNotEmpty() -> recsFirstFocus.safeRequestFocus()
                            else -> false
                        }
                    }
                    val upFromCast: () -> Boolean = {
                        when {
                            totalEpPages > 1 && safeEpPage < totalEpPages - 1 -> epNextFocus.safeRequestFocus()
                            totalEpPages > 1 && safeEpPage > 0 -> epPrevFocus.safeRequestFocus()
                            visibleEpisodes.isNotEmpty() -> epPlayRequesters[visibleEpisodes.lastIndex].safeRequestFocus()
                            hasSeasons -> seasonFirstFocus.safeRequestFocus()
                            else -> playBtnFocus.safeRequestFocus()
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(detailScrollState)
                            .padding(bottom = 36.dp)
                    ) {
                        // Backdrop hero
                        Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(370.dp)
                            ) {
                                AsyncImage(
                                    model = d.backdropUrl("w1280") ?: d.posterUrl("w500"),
                                    contentDescription = d.displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    GrinchColors.Background.copy(alpha = 0.45f),
                                                    GrinchColors.Background.copy(alpha = 0.65f),
                                                    GrinchColors.Background
                                                )
                                            )
                                        )
                                )

                                // Title & Metadata at bottom
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    AsyncImage(
                                        model = d.posterUrl("w342"),
                                        contentDescription = d.displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(105.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(10.dp))
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = d.displayTitle,
                                            style = MaterialTheme.typography.headlineMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            if (d.releaseYear.isNotEmpty()) {
                                                Text(d.releaseYear, color = GrinchColors.TextSecondary, fontSize = 13.sp)
                                            }
                                            if (d.vote_average > 0.1) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = GrinchColors.Warning, modifier = Modifier.size(14.dp))
                                                    Text(String.format(Locale.US, "%.1f", d.vote_average), color = GrinchColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            val runtimeText = when {
                                                type == "movie" && (d.runtime ?: 0) > 0 -> "${d.runtime} min"
                                                type == "tv" && (d.number_of_seasons ?: 0) > 0 -> "${d.number_of_seasons} saison${if ((d.number_of_seasons ?: 0) > 1) "s" else ""}"
                                                else -> ""
                                            }
                                            if (runtimeText.isNotEmpty()) {
                                                Text(runtimeText, color = GrinchColors.TextSecondary, fontSize = 13.sp)
                                            }
                                            if (d.isAnime) {
                                                Text(
                                                    text = "ANIME",
                                                    color = GrinchColors.OnAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier
                                                        .background(GrinchColors.AccentBright, RoundedCornerShape(4.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (d.genres.isNotEmpty()) {
                                            Text(
                                                text = d.genres.take(4).joinToString(" · ") { it.name },
                                                color = GrinchColors.AccentBright,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        val rel = upcomingRelease
                                        if (rel != null) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                val bannerBg = if (rel.isUnavailable) Color(0xFFB91C1C) else Color(0xFF52D11B)
                                                val bannerFg = if (rel.isUnavailable) Color.White else Color(0xFFE10600)
                                                val bannerText = when {
                                                    rel.isUnavailable -> "Pas de source"
                                                    rel.isNextEpisode && rel.episodeLabel.isNotBlank() -> "Prochain épisode (${rel.episodeLabel}) : ${rel.fullLabel}"
                                                    rel.isNextEpisode -> "Prochain épisode : ${rel.fullLabel}"
                                                    type == "tv" -> "Sortie France : ${rel.fullLabel}"
                                                    rel.isEstimated -> "Sortie numérique France estimée : ${rel.fullLabel}"
                                                    else -> "Sortie numérique France : ${rel.fullLabel}"
                                                }
                                                val openReq: () -> Unit = {
                                                    viewModel.openRequest(
                                                        RequestModalTarget(
                                                            type = type,
                                                            id = d.id,
                                                            title = d.displayTitle,
                                                            year = d.releaseYear,
                                                            posterPath = d.poster_path,
                                                            seasonNumber = if (type == "tv") selectedSeason else null,
                                                            releaseDateFr = rel.iso
                                                        )
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .then(
                                                            if (rel.isUnavailable) {
                                                                Modifier.tvFocusable(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    unfocusedBorderColor = Color(0xFF7F1D1D),
                                                                    onClick = openReq
                                                                )
                                                            } else {
                                                                Modifier
                                                            }
                                                        )
                                                        .background(bannerBg, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                                ) {
                                                    Text(
                                                        text = bannerText,
                                                        color = bannerFg,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 11.5.sp,
                                                        maxLines = 2
                                                    )
                                                }
                                                if (rel.isUnavailable) {
                                                    Row(
                                                        modifier = Modifier
                                                            .tvFocusable(
                                                                shape = RoundedCornerShape(6.dp),
                                                                unfocusedBorderColor = GrinchColors.Accent.copy(alpha = 0.6f),
                                                                onClick = openReq
                                                            )
                                                            .background(Color(0xFF1A2B16), RoundedCornerShape(6.dp))
                                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Send, contentDescription = null, tint = Color(0xFF8FD95D), modifier = Modifier.size(13.dp))
                                                        Text(
                                                            text = "Faire la demande",
                                                            color = Color(0xFF8FD95D),
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val qInfo = camHdInfo
                                        if (type == "movie" && qInfo != null) {
                                            val isHd = qInfo.phase == "hd"
                                            val qBg = if (isHd) Color(0xE6122010) else Color(0xE61D1A10)
                                            val qBorder = if (isHd) Color(0xFF2F5B26) else Color(0xFF594B21)
                                            val qBadgeColor = if (isHd) Color(0xFF74D338) else Color(0xFFE3B341)
                                            val qSepColor = if (isHd) Color(0xFF4D7544) else Color(0xFF8F8460)
                                            val qDetailColor = if (isHd) Color(0xFFD8F3C6) else Color(0xFFF6E3A8)
                                            Row(
                                                modifier = Modifier
                                                    .background(qBg, RoundedCornerShape(6.dp))
                                                    .border(1.dp, qBorder, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = qInfo.badgeLabel.uppercase(Locale.FRANCE),
                                                    color = qBadgeColor,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    maxLines = 1
                                                )
                                                Text(text = "·", color = qSepColor, fontSize = 11.sp)
                                                Text(
                                                    text = qInfo.detailLabel,
                                                    color = qDetailColor,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 11.sp,
                                                    maxLines = 2
                                                )
                                            }
                                        }
                                    }
                                }
                        }

                        // Action Buttons + Progress + Overview
                        run {
                            val histEntry = history.firstOrNull { it.type == type && it.id == id }
                            val movieProgSec = if (type == "movie") {
                                movieProgressSecMap[id] ?: (histEntry?.let { it.progressSeconds ?: ((it.progressMinutes ?: 0) * 60) } ?: 0)
                            } else 0
                            val movieDurSec = if (type == "movie") {
                                movieDurationSecMap[id]?.takeIf { it > 0 }
                                    ?: histEntry?.durationSeconds?.takeIf { it > 0 }
                                    ?: ((d.runtime ?: 0) * 60)
                            } else 0
                            val movieFinished = movieDurSec > 0 && movieProgSec >= (movieDurSec * 0.96f).toInt()
                            val movieResumeSec = if (type == "movie" && movieProgSec > 5 && !movieFinished) movieProgSec else 0

                            // Pick best episode for TV primary CTA
                            val tvResumeInfo: Triple<Int, Int, Int>? = if (type == "tv") {
                                val hSeason = histEntry?.season
                                val hEp = histEntry?.episode
                                if (hSeason != null && hEp != null) {
                                    val hKey = "${hSeason}x${hEp}"
                                    val hSec = epProgSec[hKey] ?: (histEntry.progressSeconds ?: ((histEntry.progressMinutes ?: 0) * 60))
                                    val hDur = epDurSec[hKey] ?: histEntry.durationSeconds ?: ((epDur[hKey] ?: 0) * 60)
                                    val hWatched = epWatchedList.contains(hKey)
                                    val hDone = hDur > 0 && hSec >= (hDur * 0.96f).toInt()
                                    if (!hWatched && hSec > 5 && !hDone) {
                                        Triple(hSeason, hEp, hSec)
                                    } else {
                                        null
                                    }
                                } else {
                                    null
                                }
                            } else null

                            val fallbackEp = if (type == "tv") {
                                episodes.firstOrNull { !epWatchedList.contains("${selectedSeason}x${it.episode_number}") }?.episode_number
                                    ?: episodes.firstOrNull()?.episode_number
                                    ?: 1
                            } else 1
                            val primarySeason = tvResumeInfo?.first ?: selectedSeason
                            val primaryEpisode = tvResumeInfo?.second ?: fallbackEp
                            val primaryEpKey = "${primarySeason}x${primaryEpisode}"
                            val primaryEpWatched = type == "tv" && epWatchedList.contains(primaryEpKey)
                            val primaryRawSec = if (type == "tv") {
                                tvResumeInfo?.third ?: (epProgSec[primaryEpKey] ?: 0)
                            } else {
                                movieResumeSec
                            }
                            val primaryDurSec = if (type == "tv") {
                                epDurSec[primaryEpKey] ?: ((epDur[primaryEpKey] ?: 0) * 60)
                            } else {
                                movieDurSec
                            }
                            val primaryDone = primaryDurSec > 0 && primaryRawSec >= (primaryDurSec * 0.96f).toInt()
                            val primarySec = if (primaryEpWatched && primaryDone) 0 else primaryRawSec
                            val primaryLabel = when {
                                type == "movie" && movieResumeSec > 0 -> "Reprendre · ${formatTimestampSeconds(movieResumeSec)}"
                                type == "movie" -> "Regarder"
                                tvResumeInfo != null -> "Reprendre S${primarySeason} E${primaryEpisode} · ${formatTimestampSeconds(tvResumeInfo.third)}"
                                !primaryEpWatched && primarySec > 5 -> "Reprendre S${primarySeason} E${primaryEpisode} · ${formatTimestampSeconds(primarySec)}"
                                else -> "Regarder S${primarySeason} E${primaryEpisode}"
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvSectionBoundary(
                                            onUp = { backBtnFocus.safeRequestFocus() },
                                            onDown = downFromActions
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Play button (universal high-contrast focus halo + auto-focused when details open)
                                    Row(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = RoundedCornerShape(9.dp),
                                                focusRequester = playBtnFocus,
                                                onClick = {
                                                    viewModel.playMedia(
                                                        PlaybackTarget(
                                                            id = d.id,
                                                            type = type,
                                                            title = d.displayTitle,
                                                            posterPath = d.poster_path,
                                                            backdropPath = d.backdrop_path,
                                                            releaseYear = d.releaseYear,
                                                            season = primarySeason,
                                                            episode = primaryEpisode,
                                                            progressMinutes = (primarySec / 60).takeIf { it > 0 },
                                                            durationMinutes = (primaryDurSec / 60).takeIf { it > 0 },
                                                            progressSeconds = if (primaryEpWatched && primaryDone) 0 else primarySec.takeIf { it > 0 },
                                                            durationSeconds = primaryDurSec.takeIf { it > 0 },
                                                            isAnime = d.isAnime
                                                        )
                                                    )
                                                }
                                            )
                                            .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                                            .padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(20.dp))
                                        Text(
                                            text = primaryLabel,
                                            color = GrinchColors.OnAccent,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }

                                    // Watchlist button
                                    Row(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = RoundedCornerShape(9.dp),
                                                unfocusedBorderColor = if (inWatchlist) GrinchColors.Accent else GrinchColors.BorderLight,
                                                onClick = {
                                                    viewModel.toggleWatchlist(
                                                        WatchlistItem(
                                                            id = d.id,
                                                            type = type,
                                                            title = d.displayTitle,
                                                            poster_path = d.poster_path,
                                                            backdrop_path = d.backdrop_path,
                                                            vote_average = d.vote_average,
                                                            release_year = d.releaseYear
                                                        )
                                                    )
                                                }
                                            )
                                            .background(
                                                if (inWatchlist) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                RoundedCornerShape(9.dp)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            if (inWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            contentDescription = null,
                                            tint = if (inWatchlist) GrinchColors.AccentBright else GrinchColors.TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            if (inWatchlist) "Dans Ma liste" else "Ma liste",
                                            color = GrinchColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }

                                    // Trailer button
                                    if (!trailerKey.isNullOrBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(9.dp),
                                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                                    onClick = {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$trailerKey"))
                                                            )
                                                        }
                                                    }
                                                )
                                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Rounded.Movie, contentDescription = null, tint = GrinchColors.TextPrimary, modifier = Modifier.size(18.dp))
                                            Text("Bande-annonce", color = GrinchColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                                        }
                                    }
                                }

                                if (type == "movie" && movieResumeSec > 0) {
                                    val movieFrac = if (movieDurSec > 0) (movieResumeSec.toFloat() / movieDurSec.toFloat()).coerceIn(0.02f, 1f) else 0f
                                    Column(
                                        modifier = Modifier.fillMaxWidth(if (movieFrac > 0f) 0.6f else 1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (movieFrac > 0f) {
                                            LiveEpgProgressBar(progress = movieFrac, height = 4.dp)
                                        }
                                        Text(
                                            text = if (movieDurSec > 0) {
                                                "Arrêté à ${formatTimestampSeconds(movieResumeSec)} / ${formatTimestampSeconds(movieDurSec)}"
                                            } else {
                                                "Arrêté à ${formatTimestampSeconds(movieResumeSec)}"
                                            },
                                            color = GrinchColors.AccentBright,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (d.overview.isNotBlank()) {
                                    Text(
                                        text = d.overview,
                                        color = GrinchColors.TextSecondary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        }

                        // Seasons & Episodes (TV / Anime)
                        if (type == "tv" && validSeasons.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Épisodes", style = MaterialTheme.typography.titleLarge)
                                    if (episodes.isNotEmpty()) {
                                        val allWatched = episodes.all { epWatchedList.contains("${selectedSeason}x${it.episode_number}") }
                                        Row(
                                            modifier = Modifier
                                                .tvSectionBoundary(
                                                    onUp = { playBtnFocus.safeRequestFocus() },
                                                    onDown = { seasonFirstFocus.safeRequestFocus() }
                                                )
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(7.dp),
                                                    unfocusedBorderColor = GrinchColors.BorderLight,
                                                    focusRequester = markSeasonFocus,
                                                    onClick = {
                                                        viewModel.markSeasonWatched(
                                                            id,
                                                            selectedSeason,
                                                            episodes.map { it.episode_number },
                                                            !allWatched
                                                        )
                                                    }
                                                )
                                                .background(GrinchColors.SurfaceElevated, RoundedCornerShape(7.dp))
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (allWatched) Icons.Rounded.CheckCircle else Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = GrinchColors.AccentBright,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                if (allWatched) "Saison vue" else "Marquer saison vue",
                                                color = GrinchColors.TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                                    TvFlowChipGroup(
                                        items = validSeasons,
                                        firstChipFocusRequester = seasonFirstFocus,
                                        horizontalSpacing = 8.dp,
                                        verticalSpacing = 8.dp,
                                        onUp = {
                                            if (episodes.isNotEmpty()) markSeasonFocus.safeRequestFocus()
                                            else playBtnFocus.safeRequestFocus()
                                        },
                                        onDown = downFromSeasons
                                    ) { _, s, fr ->
                                        FilterChipItem(
                                            label = "Saison ${s.season_number}",
                                            selected = s.season_number == selectedSeason,
                                            focusRequester = fr,
                                            onClick = { selectedSeason = s.season_number }
                                        )
                                    }
                                }
                            }

                            if (episodesLoading) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = GrinchColors.AccentBright, modifier = Modifier.size(24.dp))
                                }
                            } else {
                                visibleEpisodes.forEachIndexed { epIdx, ep ->
                                    val epKey = "${selectedSeason}x${ep.episode_number}"
                                    val watched = epWatchedList.contains(epKey)
                                    val secProg = epProgSec[epKey] ?: ((epProg[epKey] ?: 0) * 60)
                                    val secDur = epDurSec[epKey]?.takeIf { it > 0 }
                                        ?: ((epDur[epKey] ?: ep.runtime ?: 0) * 60)
                                    val isFinishedByPos = secDur > 0 && secProg >= (secDur * 0.96f).toInt()
                                    val frac = when {
                                        watched -> 1f
                                        secDur > 0 && secProg > 0 -> (secProg.toFloat() / secDur.toFloat()).coerceIn(0.03f, 1f)
                                        else -> 0f
                                    }
                                    val resumeSec = if (watched && isFinishedByPos) 0 else secProg

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 5.dp)
                                            .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
                                            .border(
                                                1.dp,
                                                if (watched) GrinchColors.Accent.copy(alpha = 0.4f) else GrinchColors.Border,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .tvSectionBoundary(
                                                    onUp = {
                                                        if (epIdx > 0) epPlayRequesters[epIdx - 1].safeRequestFocus()
                                                        else seasonFirstFocus.safeRequestFocus()
                                                    },
                                                    onDown = {
                                                        if (epIdx < visibleEpisodes.lastIndex) epPlayRequesters[epIdx + 1].safeRequestFocus()
                                                        else downFromEpisodes()
                                                    },
                                                    onRight = { epCheckRequesters[epIdx].safeRequestFocus() }
                                                )
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(8.dp),
                                                    focusedScale = 1.01f,
                                                    focusRequester = epPlayRequesters[epIdx],
                                                    onClick = {
                                                        viewModel.playMedia(
                                                            PlaybackTarget(
                                                                id = d.id,
                                                                type = "tv",
                                                                title = d.displayTitle,
                                                                posterPath = d.poster_path,
                                                                backdropPath = d.backdrop_path,
                                                                releaseYear = d.releaseYear,
                                                                season = selectedSeason,
                                                                episode = ep.episode_number,
                                                                progressMinutes = (resumeSec / 60).takeIf { it > 0 },
                                                                durationMinutes = (secDur / 60).takeIf { it > 0 },
                                                                progressSeconds = if (watched && isFinishedByPos) 0 else secProg.takeIf { it > 0 },
                                                                durationSeconds = secDur.takeIf { it > 0 },
                                                                isAnime = d.isAnime
                                                            )
                                                        )
                                                    }
                                                )
                                                .padding(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .aspectRatio(16f / 9f)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(GrinchColors.SurfaceElevated)
                                            ) {
                                                AsyncImage(
                                                    model = ep.stillUrl() ?: d.backdropUrl("w780"),
                                                    contentDescription = ep.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                if (frac > 0f) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                                    ) {
                                                        LiveEpgProgressBar(progress = frac, height = 4.dp)
                                                    }
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(
                                                    text = "E${ep.episode_number} · ${ep.name.ifBlank { "Épisode ${ep.episode_number}" }}",
                                                    color = if (watched) GrinchColors.AccentBright else GrinchColors.TextPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (ep.overview.isNotBlank()) {
                                                    Text(
                                                        text = ep.overview,
                                                        color = GrinchColors.TextSecondary,
                                                        fontSize = 11.5.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (!watched && secProg > 0) {
                                                    if (secDur > 0) {
                                                        LiveEpgProgressBar(
                                                            progress = (secProg.toFloat() / secDur.toFloat()).coerceIn(0.03f, 1f),
                                                            height = 3.dp
                                                        )
                                                    }
                                                    Text(
                                                        text = if (secDur > 0) {
                                                            "Reprise à ${formatTimestampSeconds(secProg)} / ${formatTimestampSeconds(secDur)}"
                                                        } else {
                                                            "Arrêté à ${formatTimestampSeconds(secProg)}"
                                                        },
                                                        color = GrinchColors.AccentBright,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                } else if (watched) {
                                                    Text(
                                                        text = if (secDur > 0) "Vu · ${secDur / 60} min" else "Vu",
                                                        color = GrinchColors.AccentBright,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                } else if (ep.runtime != null && ep.runtime > 0) {
                                                    Text("${ep.runtime} min", color = GrinchColors.TextMuted, fontSize = 10.sp)
                                                }
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .padding(end = 4.dp)
                                                .tvSectionBoundary(
                                                    onUp = {
                                                        if (epIdx > 0) epCheckRequesters[epIdx - 1].safeRequestFocus()
                                                        else seasonFirstFocus.safeRequestFocus()
                                                    },
                                                    onDown = {
                                                        if (epIdx < visibleEpisodes.lastIndex) epCheckRequesters[epIdx + 1].safeRequestFocus()
                                                        else downFromEpisodes()
                                                    },
                                                    onLeft = { epPlayRequesters[epIdx].safeRequestFocus() }
                                                )
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    unfocusedBorderColor = if (watched) GrinchColors.AccentBright else GrinchColors.BorderLight,
                                                    focusRequester = epCheckRequesters[epIdx],
                                                    onClick = { viewModel.toggleEpisodeWatched(id, selectedSeason, ep.episode_number) }
                                                )
                                                .background(
                                                    if (watched) GrinchColors.AccentSoft else GrinchColors.SurfaceElevated,
                                                    CircleShape
                                                )
                                                .padding(9.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Vu",
                                                tint = if (watched) GrinchColors.AccentBright else GrinchColors.TextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                if (totalEpPages > 1) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvSectionBoundary(
                                                onUp = { epPlayRequesters.lastOrNull().safeRequestFocus() },
                                                onDown = {
                                                    when {
                                                        cast.isNotEmpty() -> castFirstFocus.safeRequestFocus()
                                                        collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                                                        recs.isNotEmpty() -> recsFirstFocus.safeRequestFocus()
                                                        else -> false
                                                    }
                                                }
                                            )
                                            .padding(horizontal = 20.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (safeEpPage > 0) {
                                            Row(
                                                modifier = Modifier
                                                    .tvFocusable(
                                                        shape = RoundedCornerShape(8.dp),
                                                        unfocusedBorderColor = GrinchColors.BorderLight,
                                                        focusRequester = epPrevFocus,
                                                        onClick = { episodePage = safeEpPage - 1 }
                                                    )
                                                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = GrinchColors.TextPrimary, modifier = Modifier.size(16.dp))
                                                Text("Précédent", color = GrinchColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                        }
                                        Text(
                                            text = "Épisodes ${safeEpPage * epPageSize + 1}–${(safeEpPage * epPageSize + visibleEpisodes.size).coerceAtMost(episodes.size)} / ${episodes.size}",
                                            color = GrinchColors.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (safeEpPage < totalEpPages - 1) {
                                            Spacer(Modifier.width(12.dp))
                                            Row(
                                                modifier = Modifier
                                                    .tvFocusable(
                                                        shape = RoundedCornerShape(8.dp),
                                                        unfocusedBorderColor = GrinchColors.BorderLight,
                                                        focusRequester = epNextFocus,
                                                        onClick = { episodePage = safeEpPage + 1 }
                                                    )
                                                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text("Suivant", color = GrinchColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = GrinchColors.TextPrimary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Cast (clickable -> Person filmography)
                        if (cast.isNotEmpty()) {
                            Column(modifier = Modifier.padding(top = 18.dp)) {
                                Text(
                                    text = "Distribution",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvSectionBoundary(
                                            onUp = upFromCast,
                                            onDown = downFromCast
                                        )
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    cast.forEachIndexed { castIdx, member ->
                                        Column(
                                            modifier = Modifier
                                                .width(96.dp)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    unfocusedBorderColor = GrinchColors.Border,
                                                    focusRequester = if (castIdx == 0) castFirstFocus else null,
                                                    onClick = { viewModel.openPerson(member.id) }
                                                )
                                                .background(GrinchColors.Surface, RoundedCornerShape(10.dp))
                                                .padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(66.dp)
                                                    .clip(CircleShape)
                                                    .background(GrinchColors.SurfaceElevated),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (member.profileUrl() != null) {
                                                    AsyncImage(
                                                        model = member.profileUrl(),
                                                        contentDescription = member.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.Person, contentDescription = null, tint = GrinchColors.TextMuted)
                                                }
                                            }
                                            Text(
                                                text = member.name,
                                                color = GrinchColors.TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (member.character.isNotBlank()) {
                                                Text(
                                                    text = member.character,
                                                    color = GrinchColors.TextMuted,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Collection / Franchise
                        if (collectionParts.size > 1) {
                            Spacer(Modifier.height(14.dp))
                            MediaCarouselRow(
                                title = collectionName ?: "Dans la même saga",
                                items = collectionParts,
                                cardWidth = 128.dp,
                                viewModel = viewModel,
                                fallbackType = "movie",
                                firstCardFocusRequester = collectionFirstFocus,
                                onUp = {
                                    if (cast.isNotEmpty()) castFirstFocus.safeRequestFocus() else upFromCast()
                                },
                                onDown = {
                                    if (recs.isNotEmpty()) recsFirstFocus.safeRequestFocus() else false
                                },
                                onSelect = { viewModel.openDetail("movie", it.id) }
                            )
                        }

                        // Recommendations
                        if (recs.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            MediaCarouselRow(
                                title = "Titres similaires",
                                items = recs,
                                cardWidth = 128.dp,
                                viewModel = viewModel,
                                fallbackType = type,
                                firstCardFocusRequester = recsFirstFocus,
                                onUp = {
                                    when {
                                        collectionParts.size > 1 -> collectionFirstFocus.safeRequestFocus()
                                        cast.isNotEmpty() -> castFirstFocus.safeRequestFocus()
                                        else -> upFromCast()
                                    }
                                },
                                onSelect = { viewModel.openDetail(it.resolvedType(type), it.id) }
                            )
                        }
                    }

                    // Pinned Back button overlay: always reachable via D-pad Up regardless of scroll position
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(16.dp)
                            .tvSectionBoundary(onDown = { playBtnFocus.safeRequestFocus() })
                            .tvFocusable(
                                shape = RoundedCornerShape(8.dp),
                                unfocusedBorderColor = GrinchColors.BorderLight,
                                focusRequester = backBtnFocus,
                                onClick = onDismiss
                            )
                            .background(GrinchColors.Black.copy(alpha = 0.78f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Retour", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun PersonFilmographyModal(
    personId: Int,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var person by remember(personId) { mutableStateOf<TmdbPersonDetails?>(null) }
    var loading by remember(personId) { mutableStateOf(true) }

    LaunchedEffect(personId) {
        loading = true
        person = viewModel.fetchPerson(personId).getOrNull()
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(GrinchColors.Background)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(shape = CircleShape, unfocusedBorderColor = GrinchColors.Border, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, CircleShape)
                        .padding(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = GrinchColors.TextPrimary)
                }
                Text(person?.name ?: "Filmographie", style = MaterialTheme.typography.headlineMedium)
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GrinchColors.AccentBright)
                }
            } else if (person != null) {
                val p = person!!
                val rows = p.credits.take(60).chunked(5)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    viewModel = viewModel,
                                    fallbackType = m.resolvedType(),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDismiss()
                                        viewModel.openDetail(m.resolvedType(), m.id)
                                    }
                                )
                            }
                            repeat((5 - rowItems.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SessionModal(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember { isTvDevice(context) }
    val session by viewModel.session.collectAsState()
    val scope = rememberCoroutineScope()

    var isSignUp by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(14.dp))
                .background(GrinchColors.Surface)
                .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (session != null) "Ma session" else if (isSignUp) "Créer une session" else "Connexion",
                    style = MaterialTheme.typography.titleLarge
                )
                Box(
                    modifier = Modifier
                        .tvFocusable(shape = CircleShape, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, CircleShape)
                        .padding(6.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = GrinchColors.TextPrimary)
                }
            }

            if (session != null) {
                Text(
                    text = "Connecté en tant que ${session!!.username}",
                    color = GrinchColors.AccentBright,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Votre liste, votre historique, vos épisodes vus et vos chaînes favorites sont synchronisés avec la version Web et EXE.",
                    color = GrinchColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(shape = RoundedCornerShape(10.dp), onClick = {
                            viewModel.signOutSession()
                            onDismiss()
                        })
                        .background(GrinchColors.DangerSoft, RoundedCornerShape(10.dp))
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = GrinchColors.Danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Se déconnecter", color = GrinchColors.Danger, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    text = "Connectez-vous pour retrouver vos favoris et votre progression sur tous vos appareils.",
                    color = GrinchColors.TextSecondary,
                    fontSize = 13.sp
                )
                NativeInputField(
                    value = username,
                    onValueChange = { username = it },
                    placeholder = "Nom d'utilisateur",
                    isTv = isTv
                )
                NativeInputField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "Mot de passe (6 car. min.)",
                    isPassword = true,
                    isTv = isTv
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = GrinchColors.Danger, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(shape = RoundedCornerShape(10.dp), enabled = !busy, onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch {
                                val res = if (isSignUp) viewModel.signUpSession(username, password)
                                else viewModel.signInSession(username, password)
                                busy = false
                                res.onSuccess { onDismiss() }
                                    .onFailure { errorMsg = it.message ?: "Erreur" }
                            }
                        })
                        .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = GrinchColors.OnAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Text(
                            if (isSignUp) "Créer la session" else "Se connecter",
                            color = GrinchColors.OnAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = {
                            isSignUp = !isSignUp
                            errorMsg = null
                        })
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isSignUp) "Déjà un compte ? Se connecter" else "Pas encore de compte ? Créer une session",
                        color = GrinchColors.AccentBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsModal(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember { isTvDevice(context) }
    val config by viewModel.streamConfig.collectAsState()
    val updateStatus by viewModel.updateStatus.collectAsState()

    var unlocked by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf(false) }

    var blinkUrl by remember(config) { mutableStateOf(config.blinkFluxBaseUrl) }
    var blinkKey by remember(config) { mutableStateOf(config.blinkFluxApiKey) }
    var moviez by remember(config) { mutableStateOf(config.moviezBaseUrl) }
    var nyxora by remember(config) { mutableStateOf(config.nyxoraBaseUrl) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 600.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(GrinchColors.Surface)
                .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Paramètres", style = MaterialTheme.typography.titleLarge)
                Box(
                    modifier = Modifier
                        .tvFocusable(shape = CircleShape, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, CircleShape)
                        .padding(6.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = GrinchColors.TextPrimary)
                }
            }

            // Version & Auto-updater
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                    .border(1.dp, GrinchColors.Border, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "GrinchTV Natif ${updateStatus?.currentTag ?: ""}",
                        color = GrinchColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = when (updateStatus?.state) {
                            "checking" -> "Vérification en cours..."
                            "up_to_date" -> "Vous avez la dernière version"
                            "downloading" -> "Téléchargement ${updateStatus?.progress ?: 0}%"
                            "error" -> updateStatus?.error ?: "Erreur de vérification"
                            else -> "Mises à jour automatiques GitHub"
                        },
                        color = GrinchColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Row(
                    modifier = Modifier
                        .tvFocusable(shape = RoundedCornerShape(8.dp), onClick = { viewModel.triggerUpdateCheck() })
                        .background(GrinchColors.Accent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = GrinchColors.OnAccent, modifier = Modifier.size(16.dp))
                    Text("Vérifier", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            if (!unlocked) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
                    Text("Sources vidéo protégées par code", color = GrinchColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                NativeInputField(
                    value = code,
                    onValueChange = { code = it; codeError = false },
                    placeholder = "Entrez le code d'accès",
                    isPassword = true,
                    isTv = isTv
                )
                if (codeError) {
                    Text("Code incorrect.", color = GrinchColors.Danger, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(shape = RoundedCornerShape(9.dp), onClick = {
                            if (code.trim().equals("GrinchTV", ignoreCase = true)) {
                                unlocked = true
                            } else {
                                codeError = true
                            }
                        })
                        .background(GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                        .border(1.dp, GrinchColors.Accent, RoundedCornerShape(9.dp))
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Déverrouiller les sources", color = GrinchColors.AccentBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            } else {
                Text("BlinkFlux / SwiftFlow API URL", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                NativeInputField(value = blinkUrl, onValueChange = { blinkUrl = it }, placeholder = "https://blinkflux.lol/api/v1/index.php", isTv = isTv)

                Text("BlinkFlux Clé API", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                NativeInputField(value = blinkKey, onValueChange = { blinkKey = it }, placeholder = "Clé API BlinkFlux", isTv = isTv)

                Text("Moviez URL", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                NativeInputField(value = moviez, onValueChange = { moviez = it }, placeholder = "https://api.moviez.ac", isTv = isTv)

                Text("Nyxora URL", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                NativeInputField(value = nyxora, onValueChange = { nyxora = it }, placeholder = "https://api.nyxora.tv", isTv = isTv)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(shape = RoundedCornerShape(10.dp), onClick = {
                            viewModel.saveStreamConfig(
                                StreamConfig(
                                    blinkFluxBaseUrl = blinkUrl,
                                    blinkFluxApiKey = blinkKey,
                                    moviezBaseUrl = moviez,
                                    nyxoraBaseUrl = nyxora
                                )
                            )
                            onDismiss()
                        })
                        .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Enregistrer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun RequestMediaModal(
    target: RequestModalTarget,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember { isTvDevice(context) }
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(14.dp))
                .background(GrinchColors.Surface)
                .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Faire la demande", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "${target.title}${if (target.year.isNotBlank()) " (${target.year})" else ""}",
                color = GrinchColors.AccentBright,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            NativeInputField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Précision (ex: épisode manquant, problème VF…)",
                isTv = isTv
            )
            if (feedback != null) {
                Text(feedback!!, color = GrinchColors.TextSecondary, fontSize = 12.sp)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(shape = RoundedCornerShape(9.dp), unfocusedBorderColor = GrinchColors.BorderLight, onClick = onDismiss)
                        .background(GrinchColors.SurfaceElevated, RoundedCornerShape(9.dp))
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Annuler", color = GrinchColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(shape = RoundedCornerShape(9.dp), enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                val res = viewModel.sendDiscordRequest(target, note)
                                busy = false
                                res.onSuccess {
                                    viewModel.showToast("Demande envoyée !")
                                    onDismiss()
                                }.onFailure {
                                    feedback = it.message ?: "Impossible d'envoyer"
                                }
                            }
                        })
                        .background(GrinchColors.Accent, RoundedCornerShape(9.dp))
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (busy) "Envoi..." else "Envoyer", color = GrinchColors.OnAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
