package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.ui.components.MScanFloatingBottomBar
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

@Composable
fun MScanRootApp(viewModel: MScanAppViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val successEvent by viewModel.successEvent.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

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
    val showBottomBar = normalizedTabRoute != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            NavHost(
                navController = navController,
                startDestination = MScanRoutes.HOME
            ) {
                composable(MScanRoutes.HOME) {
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

                composable(MScanRoutes.SEARCH) {
                    SearchScreen(
                        viewModel = viewModel,
                        onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                        onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                        onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                    )
                }

                composable(MScanRoutes.SCANNER) {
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
                    )
                ) { entry ->
                    val fid = entry.arguments?.getLong("folderId")?.takeIf { it > 0L }
                    FilesScreen(
                        viewModel = viewModel,
                        initialFolderId = fid,
                        onOpenDocument = { id -> navController.navigate(MScanRoutes.reader(id)) },
                        onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) },
                        onOpenAi = { id -> navController.navigate(MScanRoutes.assistant(id)) }
                    )
                }

                composable(MScanRoutes.PROFILE) {
                    ProfileSettingsScreen(viewModel = viewModel)
                }

                composable(
                    route = MScanRoutes.READER,
                    arguments = listOf(navArgument("documentId") { type = NavType.LongType })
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
                    )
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
                    )
                ) { entry ->
                    val docId = entry.arguments?.getLong("documentId")?.takeIf { it > 0L }
                    AiAssistantScreen(
                        viewModel = viewModel,
                        initialDocumentId = docId,
                        onBack = { navController.popBackStack() },
                        onOpenOcr = { id -> navController.navigate(MScanRoutes.ocr(id)) }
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
                    )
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

            if (showBottomBar) {
                MScanFloatingBottomBar(
                    currentRoute = normalizedTabRoute,
                    onTabSelected = { tab ->
                        if (tab == BottomNavTab.SCAN) {
                            navController.navigate(MScanRoutes.SCANNER)
                        } else {
                            val targetRoute = if (tab == BottomNavTab.FILES) MScanRoutes.files() else tab.route
                            navController.navigate(targetRoute) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    // Global polished Success Modal (Reference Image 4!)
    successEvent?.let { evt ->
        MScanSuccessDialog(
            event = evt,
            onDismiss = { viewModel.dismissSuccessEvent() },
            onOpenDocument = evt.documentId?.let { id ->
                { navController.navigate(MScanRoutes.reader(id)) }
            }
        )
    }

    // Verified In-App GitHub Release Update Dialog (Reference Image 3!)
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
                        viewModel.postStatusMessage("Unable to open Android Package Installer: ${it.localizedMessage}")
                    }
                }
            },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }
}
