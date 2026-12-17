package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.AppTab
import com.example.data.db.BotProfileEntity
import com.example.ui.TeleMHostViewModel
import com.example.ui.UiEffect
import com.example.ui.components.TeleMAmbientBackground
import com.example.ui.components.TeleMFloatingNavBar
import com.example.ui.screens.AiAgentScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.MonitorLogsScreen
import com.example.ui.screens.ProjectsAndFilesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.TeleMColors
import com.example.ui.theme.TeleMHostTheme

class MainActivity : ComponentActivity() {

    private val viewModel: TeleMHostViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            TeleMHostTheme {
                val snackbarHostState = remember { SnackbarHostState() }
                var currentTab by remember { mutableStateOf(AppTab.HOME) }
                var showBotEditor by remember { mutableStateOf(false) }
                var editingBot by remember { mutableStateOf<BotProfileEntity?>(null) }
                var pickedDirectoryPath by remember { mutableStateOf<String?>(null) }

                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val bots by viewModel.bots.collectAsStateWithLifecycle()
                val activeBot by viewModel.activeBot.collectAsStateWithLifecycle()
                val runtime by viewModel.runtimeState.collectAsStateWithLifecycle()
                val telemetry by viewModel.telemetryState.collectAsStateWithLifecycle()
                val recentEvents by viewModel.recentEvents.collectAsStateWithLifecycle()
                val logs by viewModel.logsState.collectAsStateWithLifecycle()
                val liveFiles by viewModel.liveFiles.collectAsStateWithLifecycle()
                val browseSubPath by viewModel.browseSubPath.collectAsStateWithLifecycle()
                val filePreview by viewModel.filePreview.collectAsStateWithLifecycle()
                val isZipBusy by viewModel.isZipBusy.collectAsStateWithLifecycle()

                val termDir by viewModel.terminalWorkingDir.collectAsStateWithLifecycle()
                val termBlocks by viewModel.terminalBlocks.collectAsStateWithLifecycle()
                val isTermBusy by viewModel.isTerminalBusy.collectAsStateWithLifecycle()
                val installedPackages by viewModel.installedPackages.collectAsStateWithLifecycle()

                val showAiAgent by viewModel.showAiAgentSheet.collectAsStateWithLifecycle()
                val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
                val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
                val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
                val isAgentThinking by viewModel.isAgentThinking.collectAsStateWithLifecycle()
                val agentTrace by viewModel.agentLiveTrace.collectAsStateWithLifecycle()

                val availableModels by viewModel.availableModels.collectAsStateWithLifecycle()
                val isFetchingModels by viewModel.isFetchingModels.collectAsStateWithLifecycle()
                val modelFetchError by viewModel.modelFetchError.collectAsStateWithLifecycle()
                val pendingPhotoPath by viewModel.pendingPhotoPath.collectAsStateWithLifecycle()

                val notificationPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { _ -> }

                val folderPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        val resolved = viewModel.storageManager.resolveTreeUriToPath(uri)
                        if (resolved != null) {
                            pickedDirectoryPath = resolved
                        }
                    }
                }

                val zipPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importZipIntoActiveBot(uri)
                    }
                }

                val photoPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        viewModel.attachPhotoFromUri(uri)
                    }
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is UiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
                            is UiEffect.ShareFile -> {
                                startActivity(viewModel.createShareIntent(effect.file, effect.mimeType, effect.chooserTitle))
                            }
                            is UiEffect.ShareText -> {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, effect.title)
                                    putExtra(Intent.EXTRA_TEXT, effect.text)
                                }
                                startActivity(Intent.createChooser(sendIntent, effect.title))
                            }
                        }
                    }
                }

                TeleMAmbientBackground {
                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!showAiAgent) {
                                TeleMFloatingNavBar(
                                    currentTab = currentTab,
                                    onSelectTab = { currentTab = it }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                        ) {
                            when (currentTab) {
                                AppTab.HOME -> HomeDashboardScreen(
                                    activeBot = activeBot,
                                    runtime = runtime,
                                    telemetry = telemetry,
                                    recentEvents = recentEvents,
                                    onToggleStartStop = { viewModel.toggleStartStop() },
                                    onOpenProjects = { currentTab = AppTab.PROJECTS },
                                    onOpenMonitorLogs = { currentTab = AppTab.MONITOR },
                                    onOpenSettings = { currentTab = AppTab.SETTINGS },
                                    onOpenAiAgent = { viewModel.setAiAgentVisible(true) },
                                    onOpenAddBot = {
                                        editingBot = null
                                        pickedDirectoryPath = null
                                        showBotEditor = true
                                        currentTab = AppTab.PROJECTS
                                    }
                                )

                                AppTab.PROJECTS -> ProjectsAndFilesScreen(
                                    bots = bots,
                                    activeBot = activeBot,
                                    botRunState = runtime.state,
                                    liveFiles = liveFiles,
                                    browseSubPath = browseSubPath,
                                    filePreview = filePreview,
                                    isZipBusy = isZipBusy,
                                    showEditorDialog = showBotEditor,
                                    editingBot = editingBot,
                                    pickedDirectoryPath = pickedDirectoryPath,
                                    onDismissEditor = { showBotEditor = false },
                                    onOpenNewBot = {
                                        editingBot = null
                                        pickedDirectoryPath = null
                                        showBotEditor = true
                                    },
                                    onOpenEditBot = { bot ->
                                        editingBot = bot
                                        pickedDirectoryPath = null
                                        showBotEditor = true
                                    },
                                    onSelectBot = { viewModel.selectBot(it) },
                                    onDeleteBot = { viewModel.deleteBot(it) },
                                    onSaveBot = { id, name, dir, entry, args, mode, autoRestart, env ->
                                        viewModel.saveBotProfile(id, name, dir, entry, args, mode, autoRestart, env)
                                    },
                                    onRequestPickFolder = { folderPickerLauncher.launch(null) },
                                    onFindEntryCandidates = { dir -> viewModel.findEntryCandidates(dir) },
                                    onRefreshLiveFiles = { sub -> viewModel.refreshLiveFiles(sub) },
                                    onOpenFile = { item -> viewModel.openFilePreview(item) },
                                    onCloseFilePreview = { viewModel.closeFilePreview() },
                                    onExportZip = { shareAfter -> viewModel.exportActiveBotToZip(true, shareAfter) },
                                    onRequestImportZip = { zipPickerLauncher.launch(arrayOf("application/zip", "*/*")) },
                                    formatEnvLines = { viewModel.formatEnvJsonToLines(it) }
                                )

                                AppTab.TERMINAL -> TerminalScreen(
                                    workingDir = termDir,
                                    blocks = termBlocks,
                                    isBusy = isTermBusy,
                                    installedPackages = installedPackages,
                                    onRunCommand = { cmd -> viewModel.runTerminalCommand(cmd) },
                                    onRefreshPackages = { viewModel.refreshInstalledPackages() }
                                )

                                AppTab.MONITOR -> MonitorLogsScreen(
                                    logs = logs,
                                    telemetry = telemetry,
                                    onClearLogs = { viewModel.clearLogs() },
                                    onShareLogs = { viewModel.shareLogs() },
                                    onRestartBot = { viewModel.restartActiveBot() },
                                    onExplainErrorsInAi = { viewModel.explainErrorsWithAiAgent() }
                                )

                                AppTab.SETTINGS -> {
                                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                                    val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true
                                    SettingsScreen(
                                        settings = settings,
                                        hasAllFilesAccess = viewModel.storageManager.hasAllFilesPermission(),
                                        isBatteryOptimizedIgnored = ignoringBattery,
                                        maskedGeminiKey = viewModel.maskedSavedGeminiKey(),
                                        onRequestAllFilesAccess = { openAllFilesPermissionSettings() },
                                        onRequestIgnoreBatteryOpt = { openBatteryOptimizationSettings() },
                                        onToggleWakeLock = { viewModel.setKeepWakeLock(it) },
                                        onChangeMaxRetries = { viewModel.setMaxRestartRetries(it) },
                                        onOpenAiAgentSettings = { viewModel.setAiAgentVisible(true) },
                                        onShowMessage = { msg -> viewModel.showMessage(msg) }
                                    )
                                }
                            }
                        }
                    }

                    if (showAiAgent) {
                        AiAgentScreen(
                            activeBot = activeBot,
                            sessions = chatSessions,
                            activeSessionId = activeSessionId,
                            messages = chatMessages,
                            isThinking = isAgentThinking,
                            liveTrace = agentTrace,
                            selectedModel = settings.selectedGeminiModel,
                            maskedApiKey = viewModel.maskedSavedGeminiKey(),
                            availableModels = availableModels,
                            isFetchingModels = isFetchingModels,
                            modelFetchError = modelFetchError,
                            pendingPhotoPath = pendingPhotoPath,
                            decodePatch = { viewModel.decodePatchPayload(it) },
                            onClose = { viewModel.setAiAgentVisible(false) },
                            onCreateSession = { viewModel.createNewChatSession() },
                            onSelectSession = { viewModel.selectChatSession(it) },
                            onDeleteSession = { viewModel.deleteChatSession(it) },
                            onSaveGeminiConfig = { key, model -> viewModel.saveGeminiConfig(key, model) },
                            onFetchModels = { key -> viewModel.loadAvailableGeminiModels(key) },
                            onPickPhoto = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onClearPendingPhoto = { viewModel.clearPendingPhoto() },
                            onSendMessage = { viewModel.sendAiMessage(it) },
                            onApprovePatch = { msg, restart -> viewModel.approvePatchMessage(msg, restart) },
                            onRejectPatch = { msg -> viewModel.rejectPatchMessage(msg) }
                        )
                    }
                }
            }
        }
    }

    private fun openAllFilesPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    private fun openBatteryOptimizationSettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
