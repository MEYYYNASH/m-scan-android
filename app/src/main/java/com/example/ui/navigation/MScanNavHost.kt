package com.example.ui.navigation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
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
import com.example.ui.components.MScanStatusToast
import com.example.ui.components.MScanSuccessDialog
import com.example.ui.components.UpdateVerificationDialog
import com.example.ui.files.FilesScreen
import com.example.ui.home.HomeScreen
import com.example.ui.ocr.OcrScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.pdf.PdfReaderScreen
import com.example.ui.pdf.PdfStudioScreen
import com.example.ui.profile.ProfileSettingsScreen
import com.example.ui.scanner.ScannerScreen
import com.example.ui.search.SearchScreen
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion

object MScanRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SEARCH = "search"
    const val SCANNER = "scanner"
    const val FILES = "files"
    const val FILES_WITH_FOLDER = "files?folderId={folderId}"
    const val PROFILE = "profile"
    const val READER = "reader/{documentId}"
    const val OCR = "ocr?documentId={documentId}"
    const val ASSISTANT = "assistant?documentId={documentId}"
    const val PDF_STUDIO = "pdf_studio?mode={mode}&documentId={documentId}"

    fun reader(docId: Long) = "reader/$docId"
    fun files(folderId: Long? = null) = if (folderId != null) "files?folderId=$folderId" else FILES
    fun ocr(docId: Long? = null) = if (docId != null) "ocr?documentId=$docId" else "ocr"
    fun assistant(docId: Long? = null) = if (docId != null) "assistant?documentId=$docId" else "assistant"
    fun pdfStudio(mode: String = "create", docId: Long? = null) =
        if (docId != null) "pdf_studio?mode=$mode&documentId=$docId" else "pdf_studio?mode=$mode"
}

private fun tabIndexForRoute(route: String?): Int? = when {
    route == MScanRoutes.HOME -> 0
    route == MScanRoutes.SEARCH -> 1
    route?.startsWith(MScanRoutes.FILES) == true -> 2
    route == MScanRoutes.PROFILE -> 3
    else -> null
}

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
    val tabSlidePx = remember(density) { with(density) { 22.dp.roundToPx() } }
    val emphasizedDecelerate = remember { CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f) }

    // Global bottom-island import launchers
    val pdfImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importDocuments(uris)
    }
    val imageImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importDocuments(uris)
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (!prefs.hasCompletedOnboarding) {
        OnboardingScreen(onFinished = { viewModel.completeOnboarding() })
        return
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val normalizedTabRoute = when {
        currentRoute == MScanRoutes.HOME -> BottomNavTab.HOME.route
        currentRoute == MScanRoutes.SEARCH -> BottomNavTab.SEARCH.route
        currentRoute?.startsWith(MScanRoutes.FILES) == true -> BottomNavTab.FILES.route
        currentRoute == MScanRoutes.PROFILE -> BottomNavTab.PROFILE.route
        else -> null
    }
    val isTopLevelTab = normalizedTabRoute != null
    val isScanner = currentRoute == MScanRoutes.SCANNER

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition {
        if (reducedMotion) return fadeIn(tween(80))
        val fromIdx = tabIndexForRoute(initialState.destination.route)
        val toIdx = tabIndexForRoute(targetState.destination.route)
        if (fromIdx != null && toIdx != null) {
            val dir = if (toIdx >= fromIdx) 1 else -1
            return slideInHorizontally(
                animationSpec = tween(
                    durationMillis = MScanMotion.TabEnterDurationMs,
                    delayMillis = MScanMotion.TabEnterDelayMs,
                    easing = emphasizedDecelerate
                ),
                initialOffsetX = { dir * tabSlidePx }
            ) + scaleIn(
                animationSpec = tween(
                    durationMillis = MScanMotion.TabEnterDurationMs,
                    delayMillis = MScanMotion.TabEnterDelayMs,
                    easing = emphasizedDecelerate
                ),
                initialScale = 0.975f
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = MScanMotion.TabEnterDurationMs,
                    delayMillis = MScanMotion.TabEnterDelayMs,
                    easing = emphasizedDecelerate
                )
            )
        }
        // Returning from a detail screen: smooth parallax glide back from slight depth
        return slideInHorizontally(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = emphasizedDecelerate),
            initialOffsetX = { -it / 5 }
        ) + scaleIn(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = emphasizedDecelerate),
            initialScale = 0.95f
        ) + fadeIn(
            animationSpec = tween(200, easing = emphasizedDecelerate),
            initialAlpha = 0.72f
        )
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition {
        if (reducedMotion) return fadeOut(tween(80))
        val fromIdx = tabIndexForRoute(initialState.destination.route)
        val toIdx = tabIndexForRoute(targetState.destination.route)
        if (fromIdx != null && toIdx != null) {
            return scaleOut(
                animationSpec = tween(MScanMotion.TabExitDurationMs),
                targetScale = 0.985f
            ) + fadeOut(tween(MScanMotion.TabExitDurationMs))
        }
        // Covered by a detail screen: smooth parallax recede
        return slideOutHorizontally(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = emphasizedDecelerate),
            targetOffsetX = { -it / 5 }
        ) + scaleOut(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = emphasizedDecelerate),
            targetScale = 0.95f
        ) + fadeOut(
            animationSpec = tween(220),
            targetAlpha = 0.72f
        )
    }

    fun detailEnter(): EnterTransition {
        if (reducedMotion) return fadeIn(tween(80))
        return slideInHorizontally(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = emphasizedDecelerate),
            initialOffsetX = { it }
        ) + fadeIn(tween(160, easing = emphasizedDecelerate))
    }

    fun detailCoveredExit(): ExitTransition {
        if (reducedMotion) return fadeOut(tween(80))
        return slideOutHorizontally(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = emphasizedDecelerate),
            targetOffsetX = { -it / 5 }
        ) + scaleOut(
            animationSpec = tween(MScanMotion.DetailDurationMs, easing = emphasizedDecelerate),
            targetScale = 0.95f
        ) + fadeOut(tween(220), targetAlpha = 0.72f)
    }

    fun detailUncoveredPopEnter(): EnterTransition {
        if (reducedMotion) return fadeIn(tween(80))
        return slideInHorizontally(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = emphasizedDecelerate),
            initialOffsetX = { -it / 5 }
        ) + scaleIn(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = emphasizedDecelerate),
            initialScale = 0.95f
        ) + fadeIn(tween(200, easing = emphasizedDecelerate), initialAlpha = 0.72f)
    }

    fun detailPopExit(): ExitTransition {
        if (reducedMotion) return fadeOut(tween(80))
        return slideOutHorizontally(
            animationSpec = tween(MScanMotion.DetailPopDurationMs, easing = emphasizedDecelerate),
            targetOffsetX = { it }
        ) + fadeOut(tween(220))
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
                    startDestination = MScanRoutes.HOME
                ) {
                    composable(
                        route = MScanRoutes.HOME,
                        enterTransition = { tabEnter() },
                        exitTransition = { tabExit() },
                        popEnterTransition = { tabEnter() },
                        popExitTransition = { tabExit() }
                    ) {
                        HomeScreen(
                            viewModel = viewModel,
                            onOpenScanner = { navController.navigate(MScanRoutes.SCANNER) },
                            onOpenSearch = {
                                navController.navigate(MScanRoutes.SEARCH) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenFiles = { folderId ->
                                navController.navigate(MScanRoutes.files(folderId)) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                            onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                            onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) },
                            onOpenPdfStudio = { mode -> navController.navigate(MScanRoutes.pdfStudio(mode)) }
                        )
                    }

                    composable(
                        route = MScanRoutes.SEARCH,
                        enterTransition = { tabEnter() },
                        exitTransition = { tabExit() },
                        popEnterTransition = { tabEnter() },
                        popExitTransition = { tabExit() }
                    ) {
                        SearchScreen(
                            viewModel = viewModel,
                            onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                            onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                            onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                        )
                    }

                    composable(
                        route = MScanRoutes.SCANNER,
                        enterTransition = { detailEnter() },
                        exitTransition = { detailCoveredExit() },
                        popEnterTransition = { detailUncoveredPopEnter() },
                        popExitTransition = { detailPopExit() }
                    ) {
                        ScannerScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onDocumentSaved = { docId ->
                                navController.popBackStack()
                                navController.navigate(MScanRoutes.reader(docId))
                            }
                        )
                    }

                    composable(
                        route = MScanRoutes.FILES_WITH_FOLDER,
                        arguments = listOf(
                            navArgument("folderId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        ),
                        enterTransition = { tabEnter() },
                        exitTransition = { tabExit() },
                        popEnterTransition = { tabEnter() },
                        popExitTransition = { tabExit() }
                    ) { entry ->
                        val fid = entry.arguments?.getLong("folderId")?.takeIf { it > 0L }
                        FilesScreen(
                            viewModel = viewModel,
                            initialFolderId = fid,
                            onOpenScanner = { navController.navigate(MScanRoutes.SCANNER) },
                            onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                            onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                            onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                        )
                    }

                    composable(
                        route = MScanRoutes.PROFILE,
                        enterTransition = { tabEnter() },
                        exitTransition = { tabExit() },
                        popEnterTransition = { tabEnter() },
                        popExitTransition = { tabExit() }
                    ) {
                        ProfileSettingsScreen(viewModel = viewModel)
                    }

                    composable(
                        route = MScanRoutes.READER,
                        arguments = listOf(navArgument("documentId") { type = NavType.LongType }),
                        enterTransition = { detailEnter() },
                        exitTransition = { fadeOut(tween(200)) },
                        popEnterTransition = { fadeIn(tween(200)) },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId") ?: return@composable
                        PdfReaderScreen(
                            documentId = docId,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                            onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) },
                            onOpenEditor = { id -> navController.navigate(MScanRoutes.pdfStudio("edit", id)) }
                        )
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
                        exitTransition = { fadeOut(tween(200)) },
                        popEnterTransition = { fadeIn(tween(200)) },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        OcrScreen(
                            viewModel = viewModel,
                            initialDocumentId = docId,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = MScanRoutes.ASSISTANT,
                        arguments = listOf(
                            navArgument("documentId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        ),
                        enterTransition = { detailEnter() },
                        exitTransition = { fadeOut(tween(200)) },
                        popEnterTransition = { fadeIn(tween(200)) },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        AiAssistantScreen(
                            viewModel = viewModel,
                            initialDocumentId = docId,
                            onBack = { navController.popBackStack() },
                            onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                            onOpenSettings = {
                                navController.navigate(MScanRoutes.PROFILE) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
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
                        exitTransition = { fadeOut(tween(200)) },
                        popEnterTransition = { fadeIn(tween(200)) },
                        popExitTransition = { detailPopExit() }
                    ) { entry ->
                        val mode = entry.arguments?.getString("mode") ?: "create"
                        val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                        PdfStudioScreen(
                            viewModel = viewModel,
                            initialMode = mode,
                            initialDocumentId = docId,
                            onBack = { navController.popBackStack() },
                            onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) }
                        )
                    }
                }

                // Transient status toast (zero permanent footprint; appears only during active status events)
                if (!isScanner) {
                    MScanStatusToast(
                        state = topIsland,
                        onResetIdle = { viewModel.resetIslandToIdle() },
                        bottomBarVisible = isTopLevelTab,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                // Floating bottom pill dock navigation
                MScanBottomIsland(
                    visible = isTopLevelTab,
                    currentRoute = normalizedTabRoute,
                    onTabSelected = { tab ->
                        val targetRoute = if (tab == BottomNavTab.FILES) MScanRoutes.files() else tab.route
                        navController.navigate(targetRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onActionScan = { navController.navigate(MScanRoutes.SCANNER) },
                    onActionImportPdf = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                    onActionImportImage = {
                        imageImportLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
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
