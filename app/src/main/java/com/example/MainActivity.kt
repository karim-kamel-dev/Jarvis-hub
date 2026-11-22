package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.JarvisHubViewModel
import com.example.ui.components.GenerationSettingsSheet
import com.example.ui.components.ToolConfirmationDialog
import com.example.ui.components.UnifiedTtsGlobalBar
import com.example.ui.navigation.JarvisRoutes
import com.example.ui.navigation.jarvisDestinations
import com.example.ui.screens.CommandHubScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ModelsToolsScreen
import com.example.ui.screens.SystemDoctorScreen
import com.example.ui.theme.JarvisOsHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: JarvisHubViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            JarvisOsHubTheme(darkTheme = settings.darkThemeOverride) {
                JarvisOsHubApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun JarvisOsHubApp(viewModel: JarvisHubViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: JarvisRoutes.ROUTE_COMMAND_HUB

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val health by viewModel.serverHealth.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val toolReadiness by viewModel.toolReadiness.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isInferencing by viewModel.isInferencing.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val lastOutputLog by viewModel.lastOutputLog.collectAsStateWithLifecycle()
    val llamaLogTail by viewModel.llamaLogTail.collectAsStateWithLifecycle()
    val doctorReport by viewModel.doctorReport.collectAsStateWithLifecycle()
    val commandHistory by viewModel.commandHistory.collectAsStateWithLifecycle()
    val libraryDocs by viewModel.libraryDocuments.collectAsStateWithLifecycle()
    val indexedChunksCount by viewModel.indexedChunkCount.collectAsStateWithLifecycle()
    val libraryQueryPreview by viewModel.libraryQueryPreview.collectAsStateWithLifecycle()
    val voiceState by viewModel.voicePipelineState.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.uiBannerMessage.collectAsStateWithLifecycle()

    var showGenerationSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        jarvisDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail {
                        jarvisDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 820.dp)
                    ) {
                        UnifiedTtsGlobalBar(
                            ttsState = ttsState,
                            voiceConciseMode = settings.voiceConciseMode,
                            onToggleMute = viewModel::toggleTtsMute,
                            onStopSpeaking = viewModel::stopSpeakingNow
                        )
                        NavHost(
                            navController = navController,
                            startDestination = JarvisRoutes.ROUTE_COMMAND_HUB,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        ) {
                        composable(JarvisRoutes.ROUTE_COMMAND_HUB) {
                            CommandHubScreen(
                                health = health,
                                settings = settings,
                                ttsState = ttsState,
                                plugins = plugins,
                                messages = chatMessages,
                                isInferencing = isInferencing,
                                voiceState = voiceState,
                                indexedChunksCount = indexedChunksCount,
                                onRefreshHealth = viewModel::refreshHealth,
                                onStartServer = viewModel::startLlamaServer,
                                onStopServer = viewModel::stopLlamaServer,
                                onToggleMute = viewModel::toggleTtsMute,
                                onToggleVoiceConcise = viewModel::toggleVoiceConciseMode,
                                onToggleStrictGrounding = viewModel::toggleStrictLibraryGrounding,
                                onOpenTuneSheet = { showGenerationSheet = true },
                                onSyncWorkspace = viewModel::probeTermuxWorkspace,
                                onInvokePlugin = viewModel::invokePluginTool,
                                onSendPrompt = { prompt -> viewModel.sendUserPrompt(prompt) },
                                onStartRecording = viewModel::startArabicVoiceRecording,
                                onStopAndTranscribe = { cb -> viewModel.stopAndProcessArabicVoice(true, cb) },
                                onCancelVoice = viewModel::resetVoicePipeline,
                                onToggleTermuxMic = viewModel::setUseTermuxMic,
                                onSpeakText = viewModel::speakTextNow,
                                onExecuteDirectCmd = { cmd -> viewModel.executeTermuxCommand(cmd, "Direct CLI") },
                                onAnalyzeToolOutput = viewModel::sendToolOutputToQwen
                            )
                        }

                        composable(JarvisRoutes.ROUTE_MODELS_TOOLS) {
                            ModelsToolsScreen(
                                activeModelPath = settings.activeModelPath,
                                models = models,
                                downloadTasks = downloadTasks,
                                toolReadiness = toolReadiness,
                                commandHistory = commandHistory,
                                onScanWorkspace = viewModel::probeTermuxWorkspace,
                                onSelectModel = viewModel::selectActiveModel,
                                onStartOrResumeDownload = viewModel::startOrResumeDownload,
                                onPauseDownload = viewModel::pauseDownload,
                                onLaunchTermuxDownload = viewModel::launchTermuxDownload,
                                onProbeTermuxDownload = viewModel::probeTermuxDownloadProgress,
                                onAddCustomDownload = viewModel::addCustomDownload,
                                onInstallTool = { cmd -> viewModel.executeTermuxCommand(cmd, "Tool Installer") },
                                onRerunCommand = { cmd -> viewModel.executeTermuxCommand(cmd, "History Re-run") },
                                onClearHistory = viewModel::clearCommandHistory
                            )
                        }

                        composable(JarvisRoutes.ROUTE_LIBRARY) {
                            LibraryScreen(
                                documents = libraryDocs,
                                indexedChunksCount = indexedChunksCount,
                                strictGrounding = settings.strictLibraryGrounding,
                                queryPreviewResults = libraryQueryPreview,
                                onToggleStrictGrounding = viewModel::toggleStrictLibraryGrounding,
                                onCreateNote = viewModel::createLibraryNote,
                                onImportUri = viewModel::importLibraryDocument,
                                onSyncTermuxLibrary = viewModel::probeTermuxWorkspace,
                                onToggleDocEnabled = viewModel::toggleLibraryDocumentEnabled,
                                onDeleteDoc = viewModel::deleteLibraryDocument,
                                onSearchPreview = viewModel::previewLibrarySearch
                            )
                        }

                        composable(JarvisRoutes.ROUTE_SYSTEM_DOCTOR) {
                            SystemDoctorScreen(
                                report = doctorReport,
                                settings = settings,
                                lastOutputLog = lastOutputLog,
                                llamaLogTail = llamaLogTail,
                                onRunDoctor = viewModel::runFullSystemDoctor,
                                onRunFixCommand = { cmd -> viewModel.executeTermuxCommand(cmd, "System Doctor Fix") },
                                onPermissionsUpdated = viewModel::refreshLocalDoctorPermissions,
                                onLaunchTermux = { viewModel.termuxBridge.launchTermuxActivity() },
                                onSpeakText = viewModel::speakTextNow
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    pendingConfirmation?.let { pending ->
        ToolConfirmationDialog(
            pending = pending,
            onConfirm = viewModel::confirmPendingCommand,
            onDismiss = viewModel::dismissPendingCommand
        )
    }

    if (showGenerationSheet) {
        GenerationSettingsSheet(
            settings = settings,
            useTermuxMic = voiceState.useTermuxMic,
            onDismiss = { showGenerationSheet = false },
            onToggleVoiceConcise = viewModel::toggleVoiceConciseMode,
            onToggleStrictGrounding = viewModel::toggleStrictLibraryGrounding,
            onTogglePreferTermuxTts = viewModel::togglePreferTermuxTts,
            onToggleAutoSpeak = viewModel::toggleAutoSpeak,
            onToggleTermuxMic = viewModel::setUseTermuxMic,
            onUpdateGenParams = viewModel::updateGenerationParams,
            onSavePaths = viewModel::updateEndpointAndPaths
        )
    }
}
