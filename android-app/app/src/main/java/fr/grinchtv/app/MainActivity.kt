package fr.grinchtv.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import fr.grinchtv.app.data.AppTab
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.components.BottomNavBar
import fr.grinchtv.app.ui.components.IntroSplash
import fr.grinchtv.app.ui.components.MediaDetailModal
import fr.grinchtv.app.ui.components.PersonFilmographyModal
import fr.grinchtv.app.ui.components.ReleaseNotesModal
import fr.grinchtv.app.ui.components.RequestMediaModal
import fr.grinchtv.app.ui.components.SearchModal
import fr.grinchtv.app.ui.components.SessionModal
import fr.grinchtv.app.ui.components.SettingsModal
import fr.grinchtv.app.ui.components.TopNavBar
import fr.grinchtv.app.ui.components.UpdateBanner
import fr.grinchtv.app.ui.components.safeRequestFocus
import fr.grinchtv.app.ui.players.CinemaPlayerScreen
import fr.grinchtv.app.ui.players.LiveTvPlayerScreen
import fr.grinchtv.app.ui.screens.BetaTvScreen
import fr.grinchtv.app.ui.screens.CatalogScreen
import fr.grinchtv.app.ui.screens.HomeScreen
import fr.grinchtv.app.ui.screens.LiveTvScreen
import fr.grinchtv.app.ui.screens.WatchlistScreen
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.GrinchTvTheme
import fr.grinchtv.app.ui.theme.isTvDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var updater: AppUpdater
    private lateinit var localServer: LocalHttpServer

    private var overlayToggleSignal by mutableIntStateOf(0)
    private var cinemaPlayPauseSignal by mutableIntStateOf(0)
    private var cinemaSeekSignal by mutableIntStateOf(0)
    private var cinemaSeekDeltaMs by mutableLongStateOf(0L)
    private var tvKeyModeSignal by mutableIntStateOf(0)
    private var activeInputModeManager: InputModeManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Prevent software keyboard from ever popping up automatically on TV / launch
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        applyImmersiveFullscreen()

        updater = AppUpdater(this) { apkFile ->
            runOnUiThread { promptInstallApk(apkFile) }
        }
        localServer = LocalHttpServer(this, updater)

        viewModel.localServerBaseUrl = localServer.baseUrl
        viewModel.onCheckUpdateRequested = { updater.startCheck() }
        viewModel.onDismissReleaseNotesRequested = {
            updater.dismissReleaseNotes()
            viewModel.updateAppUpdateStatus(updater.snapshot())
        }

        // Poll updater snapshot smoothly while checking/downloading
        lifecycleScope.launch {
            viewModel.updateAppUpdateStatus(updater.snapshot())
            updater.startCheck()
            while (true) {
                delay(750L)
                viewModel.updateAppUpdateStatus(updater.snapshot())
            }
        }

        setContent {
            GrinchTvTheme {
                GrinchTvNativeApp(
                    viewModel = viewModel,
                    overlayToggleSignal = overlayToggleSignal,
                    cinemaPlayPauseSignal = cinemaPlayPauseSignal,
                    cinemaSeekSignal = cinemaSeekSignal,
                    cinemaSeekDeltaMs = cinemaSeekDeltaMs,
                    tvKeyModeSignal = tvKeyModeSignal,
                    onBindInputModeManager = { activeInputModeManager = it }
                )
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
            if (isTvDevice(this) || tvKeyModeSignal > 0) {
                runCatching { activeInputModeManager?.requestInputMode(InputMode.Keyboard) }
            }
        }
    }

    override fun onDestroy() {
        activeInputModeManager = null
        runCatching { localServer.stop() }
        super.onDestroy()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    // Switch Compose to Keyboard mode SYNCHRONOUSLY before dispatch so the very
                    // first D-pad press moves focus immediately (no "Down + OK" needed!).
                    runCatching { activeInputModeManager?.requestInputMode(InputMode.Keyboard) }
                    if (tvKeyModeSignal == 0) tvKeyModeSignal = 1
                }
            }
            val tvOpen = viewModel.tvPlayerOpen.value
            val cinemaOpen = viewModel.playbackTarget.value != null

            // Remote channel zapping (CH+/CH-, PAGE_UP/DOWN, +/-) when TV player is active
            if (tvOpen) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP,
                    KeyEvent.KEYCODE_PAGE_UP,
                    KeyEvent.KEYCODE_PLUS,
                    KeyEvent.KEYCODE_NUMPAD_ADD -> {
                        viewModel.zapChannel(1)
                        return true
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN,
                    KeyEvent.KEYCODE_PAGE_DOWN,
                    KeyEvent.KEYCODE_MINUS,
                    KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> {
                        viewModel.zapChannel(-1)
                        return true
                    }
                    KeyEvent.KEYCODE_MENU,
                    KeyEvent.KEYCODE_INFO,
                    KeyEvent.KEYCODE_GUIDE -> {
                        overlayToggleSignal++
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (!viewModel.isTvOverlayVisible) {
                            overlayToggleSignal++
                            return true
                        }
                    }
                }
            }

            // Toggle Cinema player HUD via Menu/Info/Guide/Up/Down, Play/Pause via OK/Space, and Seek -10s/+10s via Left/Right in native ExoPlayer mode
            if (cinemaOpen) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_MENU,
                    KeyEvent.KEYCODE_INFO,
                    KeyEvent.KEYCODE_GUIDE -> {
                        overlayToggleSignal++
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (viewModel.isCinemaNativeMode && !viewModel.isCinemaOverlayVisible) {
                            overlayToggleSignal++
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (viewModel.isCinemaNativeMode && !viewModel.isCinemaOverlayVisible) {
                            cinemaSeekDeltaMs = -10_000L
                            cinemaSeekSignal++
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (viewModel.isCinemaNativeMode && !viewModel.isCinemaOverlayVisible) {
                            cinemaSeekDeltaMs = 10_000L
                            cinemaSeekSignal++
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE,
                    KeyEvent.KEYCODE_SPACE -> {
                        cinemaPlayPauseSignal++
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (!viewModel.isCinemaOverlayVisible) {
                            cinemaPlayPauseSignal++
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun applyImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun promptInstallApk(apkFile: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                Toast.makeText(
                    this,
                    "Autorisez l'installation de sources inconnues pour mettre à jour GrinchTV.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                startActivity(intent)
            }
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "Impossible de lancer l'installateur de mise à jour.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GrinchTvNativeApp(
    viewModel: MainViewModel,
    overlayToggleSignal: Int,
    cinemaPlayPauseSignal: Int,
    cinemaSeekSignal: Int,
    cinemaSeekDeltaMs: Long,
    tvKeyModeSignal: Int,
    onBindInputModeManager: (InputModeManager) -> Unit
) {
    val context = LocalContext.current
    val inputModeManager = LocalInputModeManager.current
    val isTv = remember { isTvDevice(context) }

    SideEffect {
        onBindInputModeManager(inputModeManager)
    }

    LaunchedEffect(isTv, tvKeyModeSignal) {
        if (isTv || tvKeyModeSignal > 0) {
            runCatching { inputModeManager.requestInputMode(InputMode.Keyboard) }
        }
    }
    val activeTab by viewModel.activeTab.collectAsState()
    val introVisible by viewModel.introVisible.collectAsState()
    val topNavActiveFocus = remember { FocusRequester() }
    val contentEntryFocus = remember(activeTab) { FocusRequester() }

    LaunchedEffect(introVisible, isTv) {
        if (!introVisible && (isTv || tvKeyModeSignal > 0)) {
            runCatching { inputModeManager.requestInputMode(InputMode.Keyboard) }
            delay(80L)
            topNavActiveFocus.safeRequestFocus()
        }
    }
    val searchOpen by viewModel.searchOpen.collectAsState()
    val detailTarget by viewModel.detailTarget.collectAsState()
    val personTargetId by viewModel.personTargetId.collectAsState()
    val requestTarget by viewModel.requestTarget.collectAsState()
    val playbackTarget by viewModel.playbackTarget.collectAsState()
    val sessionModalOpen by viewModel.sessionModalOpen.collectAsState()
    val settingsModalOpen by viewModel.settingsModalOpen.collectAsState()
    val tvPlayerOpen by viewModel.tvPlayerOpen.collectAsState()
    val session by viewModel.session.collectAsState()
    val updateStatus by viewModel.updateStatus.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val playerActive = playbackTarget != null || tvPlayerOpen

    val hasAnyOverlay = playbackTarget != null ||
        tvPlayerOpen ||
        requestTarget != null ||
        personTargetId != null ||
        settingsModalOpen ||
        sessionModalOpen ||
        detailTarget != null ||
        searchOpen ||
        activeTab != AppTab.HOME

    BackHandler(enabled = hasAnyOverlay) {
        viewModel.handleBack()
    }

    // Track local toggle signal only while a player is open so stale increments don't trigger on open
    LaunchedEffect(playbackTarget, tvPlayerOpen) {
        // nothing to reset; players ignore initial 0 and react to increments
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val isWide = maxWidth >= 680.dp
        val showActionLabels = maxWidth >= 900.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!playerActive) Modifier.background(GrinchColors.Background) else Modifier)
                .drawWithContent {
                    if (!playerActive) drawContent()
                }
                .focusProperties { canFocus = !playerActive }
        ) {
            TopNavBar(
                activeTab = activeTab,
                session = session,
                isWide = isWide,
                showActionLabels = showActionLabels,
                activeTabFocusRequester = topNavActiveFocus,
                onMoveDown = {
                    if (contentEntryFocus.safeRequestFocus()) true
                    else viewModel.returnFromTopNavHandler?.invoke() ?: false
                },
                onSelectTab = { viewModel.selectTab(it) },
                onOpenSearch = { viewModel.openSearch() },
                onOpenSession = { viewModel.openSessionModal() },
                onOpenSettings = { viewModel.openSettingsModal() }
            )

            updateStatus?.let { UpdateBanner(status = it) }

            Box(modifier = Modifier.weight(1f)) {
                when (activeTab) {
                    AppTab.HOME -> HomeScreen(
                        viewModel = viewModel,
                        isWide = isWide,
                        entryFocusRequester = contentEntryFocus,
                        topNavFocusRequester = topNavActiveFocus
                    )
                    AppTab.MOVIES, AppTab.SERIES, AppTab.ANIMES -> key(activeTab) {
                        CatalogScreen(
                            tab = activeTab,
                            viewModel = viewModel,
                            isWide = isWide,
                            entryFocusRequester = contentEntryFocus,
                            topNavFocusRequester = topNavActiveFocus
                        )
                    }
                    AppTab.TV -> key(activeTab) {
                        LiveTvScreen(
                            viewModel = viewModel,
                            isWide = isWide,
                            tonightMode = false,
                            forceTvInput = tvKeyModeSignal > 0,
                            entryFocusRequester = contentEntryFocus,
                            topNavFocusRequester = topNavActiveFocus
                        )
                    }
                    AppTab.TONIGHT -> key(activeTab) {
                        LiveTvScreen(
                            viewModel = viewModel,
                            isWide = isWide,
                            tonightMode = true,
                            forceTvInput = tvKeyModeSignal > 0,
                            entryFocusRequester = contentEntryFocus,
                            topNavFocusRequester = topNavActiveFocus
                        )
                    }
                    AppTab.WATCHLIST -> WatchlistScreen(
                        viewModel = viewModel,
                        isWide = isWide,
                        entryFocusRequester = contentEntryFocus,
                        topNavFocusRequester = topNavActiveFocus
                    )
                    AppTab.BETA_TV -> BetaTvScreen(
                        viewModel = viewModel,
                        isWide = isWide,
                        entryFocusRequester = contentEntryFocus,
                        topNavFocusRequester = topNavActiveFocus
                    )
                }
            }

            if (!isWide) {
                BottomNavBar(
                    activeTab = activeTab,
                    onSelectTab = { viewModel.selectTab(it) }
                )
            }
        }

        // Modals (hidden while a fullscreen player is open so Android Dialog windows NEVER cover the player!)
        if (!playerActive) {
            if (searchOpen) {
                SearchModal(
                    viewModel = viewModel,
                    forceTvInput = tvKeyModeSignal > 0,
                    onDismiss = { viewModel.closeSearch() }
                )
            }

            detailTarget?.let { target ->
                MediaDetailModal(
                    type = target.type,
                    id = target.id,
                    viewModel = viewModel,
                    onDismiss = { viewModel.closeDetail() }
                )
            }

            personTargetId?.let { pid ->
                PersonFilmographyModal(
                    personId = pid,
                    viewModel = viewModel,
                    onDismiss = { viewModel.closePerson() }
                )
            }

            requestTarget?.let { req ->
                RequestMediaModal(
                    target = req,
                    viewModel = viewModel,
                    onDismiss = { viewModel.closeRequest() }
                )
            }

            if (sessionModalOpen) {
                SessionModal(viewModel = viewModel, onDismiss = { viewModel.closeSessionModal() })
            }

            if (settingsModalOpen) {
                SettingsModal(viewModel = viewModel, onDismiss = { viewModel.closeSettingsModal() })
            }

            updateStatus?.releaseNotes?.let { notes ->
                ReleaseNotesModal(
                    notes = notes,
                    onDismiss = { viewModel.dismissReleaseNotes() }
                )
            }
        }

        // Fullscreen Native Players (topmost layer)
        if (tvPlayerOpen) {
            LiveTvPlayerScreen(
                viewModel = viewModel,
                overlayToggleSignal = overlayToggleSignal,
                onClose = { viewModel.closeTvPlayer() }
            )
        }

        playbackTarget?.let { target ->
            CinemaPlayerScreen(
                target = target,
                viewModel = viewModel,
                overlayToggleSignal = overlayToggleSignal,
                playPauseSignal = cinemaPlayPauseSignal,
                seekSignal = cinemaSeekSignal,
                seekDeltaMs = cinemaSeekDeltaMs,
                onClose = { viewModel.closeCinemaPlayer() }
            )
        }

        // Toast pill
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isWide) 28.dp else 72.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(GrinchColors.SurfaceElevated, RoundedCornerShape(10.dp))
                    .border(1.dp, GrinchColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Intro Splash
        AnimatedVisibility(
            visible = introVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            IntroSplash(onSkip = { viewModel.hideIntro() })
        }
    }
}
