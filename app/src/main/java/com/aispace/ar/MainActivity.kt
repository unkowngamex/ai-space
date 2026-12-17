package com.aispace.ar

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aispace.ar.ar.ArCoreSessionManager
import com.aispace.ar.assistant.configureAppCheck
import com.aispace.ar.camera.CameraController
import com.aispace.ar.camera.HandLandmarkerManager
import com.aispace.ar.capture.ScreenCaptureService
import com.aispace.ar.localization.RoomLocalizationState
import com.aispace.ar.model.ArEnvironmentTheme
import com.aispace.ar.notifications.SpatialNotificationListenerService
import com.aispace.ar.performance.PerformanceMonitor
import com.aispace.ar.rendering.ArSurfaceRenderer
import com.aispace.ar.spatialmemory.CloudSyncRepository
import com.aispace.ar.storage.SpatialFileCategory
import com.aispace.ar.ui.WorkspaceEvent
import com.aispace.ar.ui.WorkspaceViewModel
import com.aispace.ar.ui.auth.AuthScreen
import com.aispace.ar.ui.auth.signOutGoogleAndFirebase
import com.aispace.ar.ui.components.FloatingPanelCard
import com.aispace.ar.ui.components.FocusModeOverlay
import com.aispace.ar.ui.components.HintBanner
import com.aispace.ar.ui.components.HudOverlay
import com.aispace.ar.ui.components.LocalizationUncertainBanner
import com.aispace.ar.ui.components.PanelContextMenuDialog
import com.aispace.ar.ui.components.PanelPickerPopup
import com.aispace.ar.ui.components.TopStatusBar
import com.aispace.ar.ui.components.WelcomeOverlay
import com.aispace.ar.ui.components.WorkspaceDock
import com.aispace.ar.ui.theme.AISpaceColors
import com.aispace.ar.ui.theme.AISpaceTheme
import com.aispace.ar.voice.VoiceCommandManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var activePerformanceMonitor: PerformanceMonitor? = null
    private var activeHintHandler: ((String) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        preferHighRefreshRate()

        setContent {
            AISpaceTheme {
                AppNavigation(
                    onRegisterActivityHooks = { monitor, hintFn ->
                        activePerformanceMonitor = monitor
                        activeHintHandler = hintFn
                    },
                    onOpenExternalUrl = ::openExternalUrl,
                    onVibrate = ::vibratePattern,
                    onHapticPulse = ::vibrateOneShot,
                    onApplyImmersive = ::setImmersiveBars
                )
            }
        }
    }

    private fun preferHighRefreshRate() {
        runCatching {
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null
            val currentMode = disp?.mode ?: return
            val bestMode = disp.supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.modeId != currentMode.modeId) {
                val lp = window.attributes
                lp.preferredDisplayModeId = bestMode.modeId
                window.attributes = lp
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        activePerformanceMonitor?.onTrimMemory(level)
    }

    private fun openExternalUrl(rawUrl: String) {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            activeHintHandler?.invoke("No browser app found to open this link.")
        }
    }

    private fun vibrateOneShot(durationMs: Long) {
        val vibrator = getAppVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun vibratePattern(timings: LongArray) {
        val vibrator = getAppVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
    }

    private fun getAppVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun setImmersiveBars(hidden: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun AppNavigation(
    onRegisterActivityHooks: (PerformanceMonitor?, ((String) -> Unit)?) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onVibrate: (LongArray) -> Unit,
    onHapticPulse: (Long) -> Unit,
    onApplyImmersive: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentUser by remember { mutableStateOf<FirebaseUser?>(FirebaseAuth.getInstance().currentUser) }
    val guestPrefs = remember { context.getSharedPreferences("aispace_prefs", Context.MODE_PRIVATE) }
    var guestMode by remember { mutableStateOf(guestPrefs.getBoolean("guest_mode", false)) }

    DisposableEffect(Unit) {
        val auth = FirebaseAuth.getInstance()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null && !guestMode) {
        DisposableEffect(Unit) {
            onRegisterActivityHooks(null, null)
            onDispose {}
        }
        AuthScreen(onContinueLocal = {
            guestPrefs.edit().putBoolean("guest_mode", true).apply()
            guestMode = true
        })
    } else {
        val uid = user?.uid ?: "local_user"
        key(uid) {
            val viewModel: WorkspaceViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val cloud = if (user != null) {
                            CloudSyncRepository(FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id)))
                        } else null
                        WorkspaceViewModel(
                            application = app,
                            currentUserId = uid,
                            userDisplayName = user?.displayName ?: "Spatial User",
                            userEmail = user?.email ?: "",
                            cloudRepo = cloud
                        )
                    }
                }
            )
            DisposableEffect(viewModel) {
                onRegisterActivityHooks(viewModel.performanceMonitor) { msg -> viewModel.showHint(msg) }
                onDispose { onRegisterActivityHooks(null, null) }
            }
            AISpaceScreen(
                viewModel = viewModel,
                onOpenExternalUrl = onOpenExternalUrl,
                onVibrate = onVibrate,
                onHapticPulse = onHapticPulse,
                onApplyImmersive = onApplyImmersive,
                onSignOut = {
                    scope.launch { signOutGoogleAndFirebase(context) }
                    guestPrefs.edit().putBoolean("guest_mode", false).apply()
                    guestMode = false
                }
            )
        }
    }
}

@Composable
private fun AISpaceScreen(
    viewModel: WorkspaceViewModel,
    onOpenExternalUrl: (String) -> Unit,
    onVibrate: (LongArray) -> Unit,
    onHapticPulse: (Long) -> Unit,
    onApplyImmersive: (Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val arManager = remember { ArCoreSessionManager(context) }
    val cameraController = remember { CameraController(context) }
    val voiceManager = remember { VoiceCommandManager(context).apply { initTts() } }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var glSurfaceRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var wantArOnResume by remember { mutableStateOf(false) }

    val handManager = remember {
        HandLandmarkerManager(
            context = context,
            onResult = { hands, w, h, _, _ -> viewModel.onHandLandmarkerResult(hands, w, h) },
            onError = { err -> viewModel.onHandTrackingError(err) }
        )
    }

    val arRenderer = remember {
        ArSurfaceRenderer(
            context = context,
            sessionManager = arManager,
            onFrameUpdate = { frame, snapshot ->
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                val dispRotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                val rotDeg = when (dispRotation) {
                    Surface.ROTATION_0 -> 90
                    Surface.ROTATION_90 -> 0
                    Surface.ROTATION_180 -> 270
                    Surface.ROTATION_270 -> 180
                    else -> 90
                }
                viewModel.processArCoreFrame(frame, snapshot, arManager, handManager, rotDeg)
            },
            onSnapshotBitmap = { bmp ->
                saveBitmapSnapshot(context, bmp) { ok, msg ->
                    viewModel.showHint(if (ok) msg else "Could not save AR snapshot.")
                }
            }
        )
    }

    val fallbackAnalyzer = remember(handManager) {
        ImageAnalysis.Analyzer { proxy -> handManager.processImageProxy(proxy) }
    }

    fun startSpatialPipeline() {
        wantArOnResume = true
        scope.launch {
            val current = viewModel.uiState.value
            val gesturesReady = withContext(Dispatchers.Default) { handManager.initialize() }
            val useArCore = !current.frontCamera && arManager.resumeSession(current.settings.arDepthOcclusionEnabled)
            if (useArCore) {
                cameraController.stopCamera()
                glSurfaceRef?.onResume()
                viewModel.onArSessionStarted(
                    usingArCore = true,
                    gesturesReady = gesturesReady,
                    depthSupported = arManager.depthSupported
                )
            } else {
                glSurfaceRef?.onPause()
                arManager.pauseSession()
                val pv = previewViewRef
                if (pv == null) {
                    wantArOnResume = false
                    viewModel.onArError("Camera preview is not ready.")
                    return@launch
                }
                cameraController.startCamera(
                    lifecycleOwner = lifecycleOwner,
                    previewView = pv,
                    frontCamera = current.frontCamera,
                    analyzer = if (gesturesReady) fallbackAnalyzer else null,
                    onReady = {
                        viewModel.onArSessionStarted(
                            usingArCore = false,
                            gesturesReady = gesturesReady,
                            depthSupported = false
                        )
                    },
                    onError = { err ->
                        wantArOnResume = false
                        viewModel.onArError("Camera error: $err")
                    }
                )
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startSpatialPipeline()
        else {
            wantArOnResume = false
            viewModel.onArError("Camera permission denied. Enable Camera in Android settings to start AR.")
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.showHint("Listening… speak a spatial command or question.")
            voiceManager.startListening(
                onResult = { transcript -> viewModel.sendAssistantPrompt(transcript) },
                onError = { msg -> viewModel.showHint(msg) }
            )
        } else {
            viewModel.showHint("Microphone permission denied.")
        }
    }

    val screenRecordLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val metrics = context.resources.displayMetrics
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, res.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, res.data)
                putExtra(ScreenCaptureService.EXTRA_WIDTH, metrics.widthPixels)
                putExtra(ScreenCaptureService.EXTRA_HEIGHT, metrics.heightPixels)
                putExtra(ScreenCaptureService.EXTRA_DPI, metrics.densityDpi)
            }
            ContextCompat.startForegroundService(context, intent)
        } else {
            viewModel.showHint("Screen recording permission cancelled.")
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.addPickedFile(it, SpatialFileCategory.IMAGES) }
    }
    val pickDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.addPickedFile(it, SpatialFileCategory.DOCUMENTS) }
    }
    val pickFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.importDirectoryTree(it) }
    }

    fun startArWithPermission() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) startSpatialPipeline() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun startVoiceWithPermission() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.showHint("Listening… speak a spatial command or question.")
            voiceManager.startListening(
                onResult = { transcript -> viewModel.sendAssistantPrompt(transcript) },
                onError = { msg -> viewModel.showHint(msg) }
            )
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(uiState.telemetry.qualityProfile.enablePlaneMesh) {
        arRenderer.renderPlanes = uiState.telemetry.qualityProfile.enablePlaneMesh
    }

    LaunchedEffect(uiState.settings.arDepthOcclusionEnabled) {
        arManager.updateDepthSetting(uiState.settings.arDepthOcclusionEnabled)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is WorkspaceEvent.OpenUrl -> onOpenExternalUrl(event.url)
                is WorkspaceEvent.HapticPulse -> onHapticPulse(event.durationMs)
                WorkspaceEvent.VibrateTimerDone -> onVibrate(longArrayOf(0L, 300L, 150L, 300L))
                WorkspaceEvent.RequestArStart -> startArWithPermission()
                WorkspaceEvent.RequestArStop -> {
                    wantArOnResume = false
                    glSurfaceRef?.onPause()
                    arManager.pauseSession()
                    cameraController.stopCamera()
                    handManager.close()
                }
                WorkspaceEvent.RequestSnap -> {
                    if (viewModel.uiState.value.usingArCore) arRenderer.requestViewportSnapshot()
                    else cameraController.takeSnapshot { _, msg -> viewModel.showHint(msg) }
                }
                WorkspaceEvent.RequestScreenRecordStart -> {
                    try {
                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        screenRecordLauncher.launch(mpm.createScreenCaptureIntent())
                    } catch (_: Throwable) {
                        viewModel.showHint("Screen recording is unavailable on this device.")
                    }
                }
                WorkspaceEvent.RequestScreenRecordStop -> {
                    context.startService(Intent(context, ScreenCaptureService::class.java).apply { action = ScreenCaptureService.ACTION_STOP })
                }
                is WorkspaceEvent.SpeakText -> voiceManager.speak(event.text)
                is WorkspaceEvent.ApplyImmersive -> onApplyImmersive(event.enabled)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshInstalledApps()
                    viewModel.refreshNotificationAccessState()
                    viewModel.refreshExternalDevices()
                    if (wantArOnResume && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        startSpatialPipeline()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (wantArOnResume) {
                        glSurfaceRef?.onPause()
                        arManager.pauseSession()
                        cameraController.stopCamera()
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    voiceManager.destroy()
                    handManager.close()
                    arManager.closeSession()
                    cameraController.shutdown()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            voiceManager.destroy()
            handManager.close()
            arManager.closeSession()
            cameraController.shutdown()
        }
    }

    BackHandler(enabled = uiState.pickerVisible || uiState.showWelcomeOverlay || uiState.contextMenuPanelId != null) {
        when {
            uiState.contextMenuPanelId != null -> viewModel.openContextMenu(null)
            uiState.pickerVisible -> viewModel.closePicker()
            uiState.showWelcomeOverlay -> viewModel.onTrySandboxMode()
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(AISpaceColors.GraphiteBg)
    ) {
        val density = LocalDensity.current
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value

        LaunchedEffect(widthDp, heightDp, density.density) {
            viewModel.updateViewport(widthDp, heightDp, density.density)
        }

        // Theme-reactive spatial backdrop when in Sandbox mode
        val bgColors = when (uiState.activeTheme) {
            ArEnvironmentTheme.MINIMAL_STUDIO -> listOf(Color(0xFF1F273B), Color(0xFF0B0E16))
            ArEnvironmentTheme.FUTURISTIC_LAB -> listOf(Color(0xFF15253E), Color(0xFF090B11))
            ArEnvironmentTheme.DARK_WORKSPACE -> listOf(Color(0xFF12141E), Color(0xFF050609))
            ArEnvironmentTheme.SPACE_ENV -> listOf(Color(0xFF1B1438), Color(0xFF06070D))
        }
        Box(modifier = Modifier.fillMaxSize().background(Brush.radialGradient(bgColors)))

        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (uiState.arActive && !uiState.usingArCore) 1f else 0f)
        )

        if (uiState.arActive && uiState.usingArCore) {
            AndroidView(
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        preserveEGLContextOnPause = true
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                        setRenderer(arRenderer)
                        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        glSurfaceRef = this
                    }
                },
                onRelease = { glView ->
                    glView.onPause()
                    if (glSurfaceRef === glView) glSurfaceRef = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle atmospheric scrim
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to Color(0x90040811),
                    0.35f to Color(0x0A040811),
                    0.70f to Color(0x14040811),
                    1.0f to Color(0xA6040811)
                )
            )
        )

        // Spatial Windows Stage — hidden automatically if room localization is uncertain
        if (!uiState.windowsHiddenByUncertainty) {
            val pw = viewModel.panelWidthDp(widthDp)
            Box(modifier = Modifier.fillMaxSize()) {
                uiState.panels.sortedBy { it.zIndex }.forEach { panel ->
                    FloatingPanelCard(
                        panel = panel,
                        projection = uiState.panelProjections[panel.id],
                        panelWidthDp = pw,
                        viewportWidthDp = widthDp,
                        uiState = uiState,
                        viewModel = viewModel,
                        hitRegistry = viewModel.hitRegistry,
                        onVoiceTap = ::startVoiceWithPermission,
                        onPickMedia = { pickMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        onPickDoc = { pickDocLauncher.launch(arrayOf("*/*")) },
                        onPickFolder = { pickFolderLauncher.launch(null) },
                        onOpenNotificationSettings = { SpatialNotificationListenerService.openNotificationAccessSettings(context) },
                        onSignOut = onSignOut
                    )
                }
            }
        }

        HudOverlay(
            hudState = uiState.hudState,
            showBrackets = uiState.gesturesEnabled,
            virtualCursor = uiState.virtualCursorPx,
            modifier = Modifier.fillMaxSize()
        )

        TopStatusBar(
            roomName = uiState.activeRoomName,
            workspaceName = uiState.activeWorkspaceName,
            statusText = uiState.statusText,
            fps = uiState.telemetry.fps,
            statusActive = uiState.statusActive,
            hitRegistry = viewModel.hitRegistry,
            onRoomClick = { viewModel.addPanel(com.aispace.ar.model.PanelKind.SPATIAL_MEMORY) },
            onWorkspaceClick = { viewModel.addPanel(com.aispace.ar.model.PanelKind.WORKSPACES) },
            onHelpClick = { viewModel.toggleHelp() },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        if (uiState.focusModeEnabled) {
            FocusModeOverlay(
                remainingSeconds = uiState.focusRemainingSeconds,
                onExitFocus = { viewModel.toggleFocusMode() },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        val locState = uiState.localizationState
        if (locState is RoomLocalizationState.Uncertain) {
            LocalizationUncertainBanner(
                state = locState,
                rooms = uiState.rooms,
                onSelectRoom = { viewModel.switchToRoom(it, 0.90f, "Manual Override") },
                onOpenSpatialMemory = { viewModel.addPanel(com.aispace.ar.model.PanelKind.SPATIAL_MEMORY) },
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PanelPickerPopup(
                visible = uiState.pickerVisible,
                hitRegistry = viewModel.hitRegistry,
                onAddPanel = { viewModel.addPanel(it) },
                onClose = { viewModel.closePicker() },
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            if (uiState.pickerVisible) Spacer(Modifier.height(6.dp))
            HintBanner(hintText = uiState.hintText, visible = uiState.hintVisible, modifier = Modifier.padding(horizontal = 12.dp))
            Spacer(Modifier.height(6.dp))
            WorkspaceDock(
                visible = uiState.dockVisible,
                arActive = uiState.arActive,
                gesturesEnabled = uiState.gesturesEnabled,
                focusEnabled = uiState.focusModeEnabled,
                pinnedApps = uiState.installedApps.filter { it.isPinnedToDock },
                hitRegistry = viewModel.hitRegistry,
                onLaunchApp = viewModel::launchInstalledApp,
                onOpenPanel = viewModel::addPanel,
                onTogglePicker = viewModel::togglePicker,
                onArClick = viewModel::toggleArButton,
                onFlipClick = viewModel::onFlipCameraClick,
                onSnapClick = viewModel::onSnapClick,
                onGesturesClick = { viewModel.toggleGestures { startSpatialPipeline() } },
                onVoiceClick = ::startVoiceWithPermission,
                onFocusClick = viewModel::toggleFocusMode
            )
        }

        uiState.contextMenuPanelId?.let { menuId ->
            uiState.panels.find { it.id == menuId }?.let { panel ->
                PanelContextMenuDialog(
                    panel = panel,
                    rooms = uiState.rooms,
                    onDismiss = { viewModel.openContextMenu(null) },
                    onTogglePin = { viewModel.togglePin(panel.id) },
                    onToggleMaximize = { viewModel.toggleMaximize(panel.id) },
                    onToggleMinimize = { viewModel.toggleMinimize(panel.id) },
                    onMoveToRoom = { targetRoomId -> viewModel.moveWindowToRoom(panel.id, targetRoomId) },
                    onResetPose = { viewModel.resetPanelSpatialPose(panel.id) },
                    onClosePanel = { viewModel.closePanel(panel.id) }
                )
            }
        }

        WelcomeOverlay(
            visible = uiState.showWelcomeOverlay,
            errorMessage = uiState.welcomeError,
            onStartAr = viewModel::onStartArClick,
            onTrySandbox = viewModel::onTrySandboxMode
        )
    }
}

private fun saveBitmapSnapshot(context: Context, bitmap: Bitmap, onDone: (Boolean, String) -> Unit) {
    try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AI_SPACE_AR_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AI SPACE")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            onDone(true, "Saved AR snapshot to Pictures › AI SPACE.")
        } else {
            onDone(false, "MediaStore rejected image creation.")
        }
    } catch (_: Throwable) {
        onDone(false, "Failed saving AR snapshot.")
    } finally {
        bitmap.recycle()
    }
}
