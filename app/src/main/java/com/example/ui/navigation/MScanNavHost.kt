package com.example.ui.navigation

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.MScanAppViewModel
import com.example.ui.assistant.AiAssistantScreen
import com.example.ui.components.BottomNavTab
import com.example.ui.components.MScanBottomIsland
import com.example.ui.components.MScanGlassBackdrop
import com.example.ui.components.MScanRouteBackdrop
import com.example.ui.components.MScanStatusToast
import com.example.ui.components.MScanSuccessDialog
import com.example.ui.components.UpdateVerificationDialog
import com.example.ui.files.FilesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.ocr.OcrScreen
import com.example.ui.onboarding.SplashScreen
import com.example.ui.pdf.PdfReaderScreen
import com.example.ui.pdf.PdfStudioScreen
import com.example.ui.profile.ProfileSettingsScreen
import com.example.ui.scanner.ScannerScreen
import com.example.ui.search.SearchScreen
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import kotlinx.coroutines.launch

object MScanRoutes {
    const val MAIN_TABS = "main_tabs"
    const val HOME = "home"
    const val SEARCH = "search"
    const val SCANNER = "scanner?photoImport={photoImport}&idCard={idCard}"
    const val FILES = "files"
    const val PROFILE = "profile"
    const val READER = "reader/{documentId}"
    const val OCR = "ocr?documentId={documentId}"
    const val ASSISTANT = "assistant?documentId={documentId}&tab={tab}"
    const val PDF_STUDIO = "pdf_studio?mode={mode}&documentId={documentId}"

    fun scanner(photoImport: Boolean = false, idCard: Boolean = false) =
        "scanner?photoImport=$photoImport&idCard=$idCard"
    fun reader(docId: Long) = "reader/$docId"
    fun ocr(docId: Long? = null) = if (docId != null) "ocr?documentId=$docId" else "ocr"
    fun assistant(docId: Long? = null, tab: String = "docs"): String =
        if (docId != null) "assistant?documentId=$docId&tab=$tab" else "assistant?tab=$tab"
    fun pdfStudio(mode: String = "create", docId: Long? = null) =
        if (docId != null) "pdf_studio?mode=$mode&documentId=$docId" else "pdf_studio?mode=$mode"
}

private val TabTabsOrder = listOf(
    BottomNavTab.HOME,
    BottomNavTab.SEARCH,
    BottomNavTab.FILES,
    BottomNavTab.PROFILE
)

private fun tabOrdinal(tab: BottomNavTab): Int = TabTabsOrder.indexOf(tab).coerceAtLeast(0)

@Composable
fun MScanRootApp(viewModel: MScanAppViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val successEvent by viewModel.successEvent.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val topIsland by viewModel.topIsland.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val reducedMotion = LocalReducedMotion.current
    val coroutineScope = rememberCoroutineScope()

    val tabSlidePx = remember(density) { with(density) { 28.dp.toPx() } }
    val tabEaseOut = remember { CubicBezierEasing(0.18f, 0.85f, 0.2f, 1.0f) }
    val pageEaseOut = remember { CubicBezierEasing(0.16f, 0.90f, 0.18f, 1.0f) }

    // Kept-alive 4-tab deck state with deferred GPU graphicsLayer reads (0 recompositions during animation)
    var activeTabName by rememberSaveable { mutableStateOf(BottomNavTab.HOME.name) }
    val activeTab = remember(activeTabName) {
        runCatching { BottomNavTab.valueOf(activeTabName) }.getOrDefault(BottomNavTab.HOME)
    }
    var previousTab by remember { mutableStateOf(activeTab) }
    var tabDirection by remember { mutableIntStateOf(1) }
    val transitionProgress = remember { Animatable(1f) }
    val isTabTransitionRunning by remember {
        derivedStateOf { transitionProgress.value < 0.995f }
    }

    // Pre-selected folder when jumping from Home -> Folder row
    var filesFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var filesFolderNonce by rememberSaveable { mutableIntStateOf(0) }

    fun selectTab(target: BottomNavTab, folderId: Long? = null, applyFolder: Boolean = false) {
        if (applyFolder) {
            filesFolderId = folderId
            filesFolderNonce += 1
        }
        // Always ensure we are on MAIN_TABS if invoked from a detail route
        if (navController.currentDestination?.route != MScanRoutes.MAIN_TABS) {
            navController.popBackStack(MScanRoutes.MAIN_TABS, inclusive = false)
        }
        if (target == activeTab) return
        val fromIdx = tabOrdinal(activeTab)
        val toIdx = tabOrdinal(target)
        previousTab = activeTab
        tabDirection = if (toIdx >= fromIdx) 1 else -1
        activeTabName = target.name
        coroutineScope.launch {
            if (reducedMotion) {
                transitionProgress.snapTo(1f)
            } else {
                transitionProgress.snapTo(0f)
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MScanMotion.TabDurationMs,
                        easing = tabEaseOut
                    )
                )
            }
        }
    }

    // Global bottom-island PDF import launcher
    val pdfImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importDocuments(uris)
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val isLibraryLoaded by viewModel.isLibraryLoaded.collectAsStateWithLifecycle()
    var splashCompleted by rememberSaveable { mutableStateOf(false) }

    if (!splashCompleted) {
        SplashScreen(
            isAppReady = isLibraryLoaded,
            onSplashFinished = { splashCompleted = true }
        )
        return
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isTopLevelTab = currentRoute == MScanRoutes.MAIN_TABS || currentRoute == null
    val isScanner = currentRoute?.startsWith("scanner") == true
    var librarySelectionActive by remember { mutableStateOf(false) }
    val bottomIslandVisible = isTopLevelTab && !(activeTab == BottomNavTab.FILES && librarySelectionActive)

    // Pressing system Back on Search / Library / Profile smoothly returns to Home
    BackHandler(enabled = isTopLevelTab && activeTab != BottomNavTab.HOME) {
        selectTab(BottomNavTab.HOME)
    }

    // Restrained 200-240ms fade + slide screen transitions (no decorative motion)
    fun detailEnter(): EnterTransition {
        if (reducedMotion) return fadeIn(tween(80))
        return slideInHorizontally(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = pageEaseOut),
            initialOffsetX = { (it * 0.18f).toInt() }
        ) + fadeIn(tween(MScanMotion.DetailDurationMs))
    }

    fun detailCoveredExit(): ExitTransition {
        if (reducedMotion) return fadeOut(tween(80))
        return slideOutHorizontally(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = pageEaseOut),
            targetOffsetX = { -(it * 0.10f).toInt() }
        ) + fadeOut(tween(MScanMotion.TabExitDurationMs))
    }

    fun detailUncoveredPopEnter(): EnterTransition {
        if (reducedMotion) return fadeIn(tween(80))
        return slideInHorizontally(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = pageEaseOut),
            initialOffsetX = { -(it * 0.10f).toInt() }
        ) + fadeIn(tween(MScanMotion.DetailPopDurationMs))
    }

    fun detailPopExit(): ExitTransition {
        if (reducedMotion) return fadeOut(tween(80))
        return slideOutHorizontally(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = pageEaseOut),
            targetOffsetX = { (it * 0.18f).toInt() }
        ) + fadeOut(tween(MScanMotion.TabExitDurationMs))
    }

    MScanGlassBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = MScanRoutes.MAIN_TABS
                ) {
                    composable(
                        route = MScanRoutes.MAIN_TABS,
                        enterTransition = { detailUncoveredPopEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailCoveredExit() }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            TabDeckLayer(
                                tab = BottomNavTab.HOME,
                                activeTab = activeTab,
                                previousTab = previousTab,
                                isTransitionRunning = isTabTransitionRunning,
                                progressProvider = { transitionProgress.value },
                                direction = tabDirection,
                                slidePx = tabSlidePx
                            ) {
                                HomeScreen(
                                    viewModel = viewModel,
                                    onOpenScanner = { navController.navigate(MScanRoutes.scanner(false, false)) },
                                    onOpenIdCardScanner = { navController.navigate(MScanRoutes.scanner(false, true)) },
                                    onOpenSearch = { selectTab(BottomNavTab.SEARCH) },
                                    onOpenFiles = { folderId ->
                                        selectTab(BottomNavTab.FILES, folderId = folderId, applyFolder = true)
                                    },
                                    onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                                    onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                                    onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id, "docs")) },
                                    onOpenAiTool = { tab -> navController.navigate(MScanRoutes.assistant(null, tab)) },
                                    onOpenPdfStudio = { mode -> navController.navigate(MScanRoutes.pdfStudio(mode)) }
                                )
                            }

                            TabDeckLayer(
                                tab = BottomNavTab.SEARCH,
                                activeTab = activeTab,
                                previousTab = previousTab,
                                isTransitionRunning = isTabTransitionRunning,
                                progressProvider = { transitionProgress.value },
                                direction = tabDirection,
                                slidePx = tabSlidePx
                            ) {
                                SearchScreen(
                                    viewModel = viewModel,
                                    onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                                    onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                                    onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                                )
                            }

                            TabDeckLayer(
                                tab = BottomNavTab.FILES,
                                activeTab = activeTab,
                                previousTab = previousTab,
                                isTransitionRunning = isTabTransitionRunning,
                                progressProvider = { transitionProgress.value },
                                direction = tabDirection,
                                slidePx = tabSlidePx
                            ) {
                                FilesScreen(
                                    viewModel = viewModel,
                                    initialFolderId = filesFolderId,
                                    folderSelectionNonce = filesFolderNonce,
                                    isTabActive = isTopLevelTab && activeTab == BottomNavTab.FILES,
                                    onSelectionModeChange = { librarySelectionActive = it },
                                    onOpenScanner = { navController.navigate(MScanRoutes.scanner(false)) },
                                    onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                                    onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                                    onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                                )
                            }

                            TabDeckLayer(
                                tab = BottomNavTab.PROFILE,
                                activeTab = activeTab,
                                previousTab = previousTab,
                                isTransitionRunning = isTabTransitionRunning,
                                progressProvider = { transitionProgress.value },
                                direction = tabDirection,
                                slidePx = tabSlidePx
                            ) {
                                ProfileSettingsScreen(viewModel = viewModel)
                            }
                        }
                    }

                    composable(
                        route = MScanRoutes.SCANNER,
                        arguments = listOf(
                            navArgument("photoImport") {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                            navArgument("idCard") {
                                type = NavType.BoolType
                                defaultValue = false
                            }
                        ),
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val startPhoto = entry.arguments?.getBoolean("photoImport") ?: false
                        val startIdCard = entry.arguments?.getBoolean("idCard") ?: false
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black)
                        ) {
                            ScannerScreen(
                                viewModel = viewModel,
                                startPhotoImport = startPhoto,
                                startIdCardMode = startIdCard,
                                onBack = { navController.popBackStack() },
                                onDocumentSaved = { docId ->
                                    navController.popBackStack()
                                    navController.navigate(MScanRoutes.reader(docId))
                                }
                            )
                        }
                    }

                    composable(
                        route = MScanRoutes.READER,
                        arguments = listOf(navArgument("documentId") { type = NavType.LongType }),
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId") ?: return@composable
                        MScanRouteBackdrop {
                            PdfReaderScreen(
                                documentId = docId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                                onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) },
                                onOpenEditor = { id -> navController.navigate(MScanRoutes.pdfStudio("edit", id)) }
                            )
                        }
                    }

                    composable(
                        route = MScanRoutes.OCR,
                        arguments = listOf(
                            navArgument("documentId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        ),
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        MScanRouteBackdrop {
                            OcrScreen(
                                viewModel = viewModel,
                                initialDocumentId = docId,
                                onBack = { navController.popBackStack() },
                                onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                            )
                        }
                    }

                    composable(
                        route = MScanRoutes.ASSISTANT,
                        arguments = listOf(
                            navArgument("documentId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            },
                            navArgument("tab") {
                                type = NavType.StringType
                                defaultValue = "docs"
                            }
                        ),
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        val initialTab = entry.arguments?.getString("tab") ?: "docs"
                        MScanRouteBackdrop {
                            AiAssistantScreen(
                                viewModel = viewModel,
                                initialDocumentId = docId,
                                initialTabKey = initialTab,
                                onBack = { navController.popBackStack() },
                                onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                                onOpenSettings = {
                                    selectTab(BottomNavTab.PROFILE)
                                }
                            )
                        }
                    }

                    composable(
                        route = MScanRoutes.PDF_STUDIO,
                        arguments = listOf(
                            navArgument("mode") {
                                type = NavType.StringType
                                defaultValue = "create"
                            },
                            navArgument("documentId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        ),
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val mode = entry.arguments?.getString("mode") ?: "create"
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        MScanRouteBackdrop {
                            PdfStudioScreen(
                                viewModel = viewModel,
                                initialMode = mode,
                                initialDocumentId = docId,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) }
                            )
                        }
                    }
                }

                // Zero-footprint transient status toast (NO permanent top dynamic island)
                if (!isScanner) {
                    MScanStatusToast(
                        state = topIsland,
                        onResetIdle = { viewModel.resetIslandToIdle() },
                        bottomBarVisible = bottomIslandVisible || librarySelectionActive,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                // Unified floating glass bottom island navigation
                MScanBottomIsland(
                    visible = bottomIslandVisible,
                    currentRoute = activeTab.route,
                    onTabSelected = { tab ->
                        if (tab == BottomNavTab.FILES) {
                            selectTab(BottomNavTab.FILES, folderId = null, applyFolder = false)
                        } else {
                            selectTab(tab)
                        }
                    },
                    onActionScan = { navController.navigate(MScanRoutes.scanner(false)) },
                    onActionImportPdf = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                    onActionImportImage = { navController.navigate(MScanRoutes.scanner(true)) },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    successEvent?.let { evt ->
        MScanSuccessDialog(
            event = evt,
            onDismiss = { viewModel.dismissSuccessEvent() },
            onOpenDocument = evt.documentId?.let { id ->
                { navController.navigate(MScanRoutes.reader(id)) }
            },
            onAskAi = evt.documentId?.let { id ->
                { navController.navigate(MScanRoutes.assistant(id)) }
            }
        )
    }

    if (showUpdateDialog) {
        UpdateVerificationDialog(
            state = updateState,
            installedVersion = viewModel.installedVersionName,
            githubRepoDisplay = "${prefs.githubOwner}/${prefs.githubRepo}",
            onCheckAgain = { viewModel.openUpdateCheckerAndCheck() },
            onDownload = { release -> viewModel.downloadAndVerifyRelease(release) },
            onInstallApk = { apkFile ->
                if (!viewModel.updateManager.canRequestPackageInstalls()) {
                    viewModel.postStatusMessage("Allow 'Install unknown apps' for M-Scan, then tap Install update again.")
                    context.startActivity(viewModel.updateManager.createUnknownSourcesSettingsIntent())
                } else {
                    runCatching {
                        context.startActivity(viewModel.updateManager.createInstallApkIntent(apkFile))
                    }.onFailure {
                        viewModel.postStatusMessage("Unable to open installer: ${it.localizedMessage}")
                    }
                }
            },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }
}

/**
 * GPU-composited kept-alive tab layer with deferred graphicsLayer state reads.
 * Because progressProvider() is read ONLY inside graphicsLayer {}, switching tabs causes
 * ZERO recompositions across the 4 kept-alive tab trees — sustaining smooth 60-120fps.
 */
@Composable
private fun TabDeckLayer(
    tab: BottomNavTab,
    activeTab: BottomNavTab,
    previousTab: BottomNavTab,
    isTransitionRunning: Boolean,
    progressProvider: () -> Float,
    direction: Int,
    slidePx: Float,
    content: @Composable () -> Unit
) {
    val isActive = tab == activeTab
    val isLeaving = !isActive && tab == previousTab && isTransitionRunning
    val visible = isActive || isLeaving

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isActive) 1f else 0f)
            .layout { measurable, constraints ->
                if (!visible) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                val p = progressProvider()
                if (isActive) {
                    val remaining = 1f - p
                    translationX = direction * slidePx * remaining
                    val s = 0.98f + 0.02f * p
                    scaleX = s
                    scaleY = s
                    alpha = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
                } else if (isLeaving) {
                    translationX = -direction * slidePx * p
                    val s = 1f - 0.02f * p
                    scaleX = s
                    scaleY = s
                    alpha = (1f - p * 3.0f).coerceIn(0f, 1f)
                }
            }
    ) {
        content()
    }
}
