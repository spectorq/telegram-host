package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.TeleMHostApp
import com.example.core.model.AiChatRole
import com.example.core.model.BotRunState
import com.example.core.model.BotRuntimeSnapshot
import com.example.core.model.EngineMode
import com.example.core.model.EventTone
import com.example.core.model.GeminiModelOption
import com.example.core.model.HostSettings
import com.example.core.model.LogEntry
import com.example.core.model.LogLevel
import com.example.core.model.PatchStatus
import com.example.core.model.ProjectFileItem
import com.example.core.model.ProposedPatchPayload
import com.example.core.model.PythonPackageInfo
import com.example.core.model.TelemetrySnapshot
import com.example.core.model.TerminalBackend
import com.example.core.security.KeystoreCrypto
import com.example.data.db.AiChatMessageEntity
import com.example.data.db.AiChatSessionEntity
import com.example.data.db.BotProfileEntity
import com.example.data.db.RecentEventEntity
import com.example.engine.ai.GeminiAgentOrchestrator
import com.example.engine.service.BotHostForegroundService
import com.example.engine.terminal.TerminalCommandEngine
import com.example.engine.terminal.TerminalResult
import com.example.engine.termux.TermuxBridgeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class TerminalBlock(
    val id: Long,
    val prompt: String,
    val command: String,
    val output: String,
    val isError: Boolean = false
)

sealed class UiEffect {
    data class ShowMessage(val text: String) : UiEffect()
    data class ShareFile(val file: File, val mimeType: String, val chooserTitle: String) : UiEffect()
    data class ShareText(val title: String, val text: String) : UiEffect()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TeleMHostViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TeleMHostApp
    private val settingsRepo = app.settingsRepository
    private val botRepo = app.botRepository
    val storageManager = app.storageManager
    val pythonManager = app.pythonManager

    private val terminalEngine = TerminalCommandEngine(pythonManager, storageManager)
    private val aiOrchestrator = GeminiAgentOrchestrator(storageManager, pythonManager)
    private val json = Json { ignoreUnknownKeys = true }

    private val _effects = MutableSharedFlow<UiEffect>()
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    val settings: StateFlow<HostSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HostSettings())

    val bots: StateFlow<List<BotProfileEntity>> = botRepo.botsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentEvents: StateFlow<List<RecentEventEntity>> = botRepo.recentEventsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val runtimeState: StateFlow<BotRuntimeSnapshot> = BotHostForegroundService.runtimeState
    val logsState: StateFlow<List<LogEntry>> = BotHostForegroundService.logsState
    val telemetryState: StateFlow<TelemetrySnapshot> = BotHostForegroundService.telemetryState

    val activeBot: StateFlow<BotProfileEntity?> = combine(bots, settings) { list, prefs ->
        list.firstOrNull { it.id == prefs.activeBotId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Live project files explorer
    private val _liveFiles = MutableStateFlow<List<ProjectFileItem>>(emptyList())
    val liveFiles: StateFlow<List<ProjectFileItem>> = _liveFiles.asStateFlow()

    private val _browseSubPath = MutableStateFlow("")
    val browseSubPath: StateFlow<String> = _browseSubPath.asStateFlow()

    private val _filePreview = MutableStateFlow<Pair<String, String>?>(null)
    val filePreview: StateFlow<Pair<String, String>?> = _filePreview.asStateFlow()

    private val _isZipBusy = MutableStateFlow(false)
    val isZipBusy: StateFlow<Boolean> = _isZipBusy.asStateFlow()

    // Terminal state
    private var termSeq = 1L
    private val _terminalWorkingDir = MutableStateFlow(
        Environment.getExternalStorageDirectory().absolutePath
    )
    val terminalWorkingDir: StateFlow<String> = _terminalWorkingDir.asStateFlow()

    private val _terminalBlocks = MutableStateFlow(
        listOf(
            TerminalBlock(
                id = 0L,
                prompt = "telem",
                command = "welcome",
                output = "TeleM Terminal • Введите `help` для списка команд.\nПоддерживаются `pip install`, `python -c`, `zip-export` и блоки `python << 'EOF' ... EOF`."
            )
        )
    )
    val terminalBlocks: StateFlow<List<TerminalBlock>> = _terminalBlocks.asStateFlow()

    private val _isTerminalBusy = MutableStateFlow(false)
    val isTerminalBusy: StateFlow<Boolean> = _isTerminalBusy.asStateFlow()

    private val _terminalBackend = MutableStateFlow(TerminalBackend.EMBEDDED)
    val terminalBackend: StateFlow<TerminalBackend> = _terminalBackend.asStateFlow()

    private val _installedPackages = MutableStateFlow<List<PythonPackageInfo>>(emptyList())
    val installedPackages: StateFlow<List<PythonPackageInfo>> = _installedPackages.asStateFlow()

    // AI Agent state
    val chatSessions: StateFlow<List<AiChatSessionEntity>> = botRepo.chatSessionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    val chatMessages: StateFlow<List<AiChatMessageEntity>> = _activeSessionId
        .flatMapLatest { sid ->
            if (sid == null) flowOf(emptyList()) else botRepo.observeMessages(sid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isAgentThinking = MutableStateFlow(false)
    val isAgentThinking: StateFlow<Boolean> = _isAgentThinking.asStateFlow()

    private val _agentLiveTrace = MutableStateFlow("")
    val agentLiveTrace: StateFlow<String> = _agentLiveTrace.asStateFlow()

    private val _showAiAgentSheet = MutableStateFlow(false)
    val showAiAgentSheet: StateFlow<Boolean> = _showAiAgentSheet.asStateFlow()

    private val _availableModels = MutableStateFlow<List<GeminiModelOption>>(emptyList())
    val availableModels: StateFlow<List<GeminiModelOption>> = _availableModels.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _modelFetchError = MutableStateFlow<String?>(null)
    val modelFetchError: StateFlow<String?> = _modelFetchError.asStateFlow()

    private val _pendingPhotoPath = MutableStateFlow<String?>(null)
    val pendingPhotoPath: StateFlow<String?> = _pendingPhotoPath.asStateFlow()

    private var aiRequestJob: Job? = null

    init {
        viewModelScope.launch {
            activeBot.collect { bot ->
                if (bot != null) {
                    _terminalWorkingDir.value = bot.projectDir
                    refreshLiveFiles("")
                }
            }
        }
        viewModelScope.launch {
            chatSessions.collect { sessions ->
                if (_activeSessionId.value == null && sessions.isNotEmpty()) {
                    _activeSessionId.value = sessions.first().id
                }
            }
        }
    }

    fun selectBot(botId: Long) {
        viewModelScope.launch {
            settingsRepo.setActiveBotId(botId)
            _browseSubPath.value = ""
            _filePreview.value = null
        }
    }

    fun saveBotProfile(
        existingId: Long? = null,
        name: String,
        projectDir: String,
        entryFile: String,
        arguments: String,
        engineMode: EngineMode,
        autoRestart: Boolean,
        envText: String
    ) {
        viewModelScope.launch {
            val cleanDir = projectDir.trim().trimEnd('/')
            val cleanEntry = entryFile.trim()
            val cleanName = name.trim().ifBlank { File(cleanDir).name.ifBlank { "Telegram Bot" } }
            val envMap = parseEnvLines(envText)
            val envJson = json.encodeToString(envMap)
            val existing = existingId?.let { botRepo.getBot(it) }
            val entity = BotProfileEntity(
                id = existingId ?: 0L,
                name = cleanName,
                projectDir = cleanDir,
                entryFile = cleanEntry,
                arguments = arguments.trim(),
                engineMode = engineMode,
                autoRestart = autoRestart,
                envVarsJson = envJson,
                lastRunAt = existing?.lastRunAt ?: 0L,
                totalRestarts = existing?.totalRestarts ?: 0,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val savedId = botRepo.saveBot(entity)
            settingsRepo.setActiveBotId(savedId)
            _terminalWorkingDir.value = cleanDir
            refreshLiveFiles("")
            botRepo.logEvent("Сохранён проект «$cleanName» ($cleanEntry)", EventTone.INFO)
            _effects.emit(UiEffect.ShowMessage("Проект «$cleanName» сохранён"))
        }
    }

    fun deleteBot(botId: Long) {
        viewModelScope.launch {
            val st = runtimeState.value.state
            if (runtimeState.value.activeBotId == botId &&
                (st == BotRunState.RUNNING || st == BotRunState.STARTING || st == BotRunState.RESTARTING)
            ) {
                BotHostForegroundService.stopBot(app)
            }
            botRepo.deleteBot(botId)
            _browseSubPath.value = ""
            _filePreview.value = null
            if (settings.value.activeBotId == botId) {
                settingsRepo.setActiveBotId(null)
            }
            _effects.emit(UiEffect.ShowMessage("Проект удалён из списка (файлы на диске не тронуты)"))
        }
    }

    suspend fun findEntryCandidates(dirPath: String): List<String> =
        storageManager.findPythonEntryCandidates(dirPath)

    fun toggleStartStop() {
        viewModelScope.launch {
            val rt = runtimeState.value
            if (rt.state == BotRunState.RUNNING || rt.state == BotRunState.STARTING || rt.state == BotRunState.RESTARTING) {
                BotHostForegroundService.stopBot(app)
                return@launch
            }
            val bot = activeBot.value
            if (bot == null) {
                _effects.emit(UiEffect.ShowMessage("Сначала добавьте папку и главный файл бота"))
                return@launch
            }
            val dirFile = File(bot.projectDir)
            val entryFile = if (File(bot.entryFile).isAbsolute) File(bot.entryFile) else File(dirFile, bot.entryFile)
            if (!dirFile.exists() || !dirFile.isDirectory) {
                _effects.emit(UiEffect.ShowMessage("Папка не найдена: ${bot.projectDir}"))
                return@launch
            }
            if (!entryFile.exists() || !entryFile.isFile) {
                _effects.emit(UiEffect.ShowMessage("Главный файл не найден: ${bot.entryFile}"))
                return@launch
            }
            val prefs = settings.value
            BotHostForegroundService.startBot(
                context = app,
                botId = bot.id,
                keepWakeLock = prefs.keepWakeLock,
                maxRetries = prefs.maxRestartRetries
            )
        }
    }

    fun restartActiveBot() {
        val rt = runtimeState.value
        if (rt.state == BotRunState.RUNNING || rt.state == BotRunState.RESTARTING) {
            BotHostForegroundService.restartBot(app)
        } else {
            toggleStartStop()
        }
    }

    fun refreshLiveFiles(subPath: String = _browseSubPath.value) {
        viewModelScope.launch {
            val dir = activeBot.value?.projectDir ?: return@launch
            _browseSubPath.value = subPath
            _liveFiles.value = storageManager.listDirectory(dir, subPath)
        }
    }

    fun openFilePreview(item: ProjectFileItem) {
        viewModelScope.launch {
            if (item.isDirectory) {
                refreshLiveFiles(item.relativePath)
                return@launch
            }
            val dir = activeBot.value?.projectDir ?: return@launch
            storageManager.readFileText(dir, item.relativePath, maskSecrets = false, maxChars = 40_000)
                .onSuccess { text -> _filePreview.value = item.relativePath to text }
                .onFailure { err -> _effects.emit(UiEffect.ShowMessage(err.message ?: "Ошибка чтения файла")) }
        }
    }

    fun closeFilePreview() {
        _filePreview.value = null
    }

    fun exportActiveBotToZip(excludeCaches: Boolean = true, shareAfter: Boolean = false) {
        viewModelScope.launch {
            val bot = activeBot.value
            if (bot == null) {
                _effects.emit(UiEffect.ShowMessage("Нет выбранного проекта для архивации"))
                return@launch
            }
            _isZipBusy.value = true
            val res = storageManager.exportProjectToZip(bot.projectDir, bot.name, excludeCaches)
            _isZipBusy.value = false
            res.onSuccess { zipFile ->
                botRepo.logEvent("Создан ZIP: ${zipFile.name}", EventTone.INFO)
                _effects.emit(UiEffect.ShowMessage("ZIP сохранён: ${zipFile.absolutePath}"))
                if (shareAfter) {
                    _effects.emit(UiEffect.ShareFile(zipFile, "application/zip", "Отправить архив проекта"))
                }
            }.onFailure { err ->
                _effects.emit(UiEffect.ShowMessage("Ошибка ZIP: ${err.message}"))
            }
        }
    }

    fun importZipIntoActiveBot(zipUri: Uri) {
        viewModelScope.launch {
            val bot = activeBot.value ?: return@launch
            _isZipBusy.value = true
            val res = storageManager.importZipIntoDirectory(zipUri, bot.projectDir)
            _isZipBusy.value = false
            res.onSuccess { count ->
                refreshLiveFiles("")
                botRepo.logEvent("Распакован ZIP ($count файлов)", EventTone.INFO)
                _effects.emit(UiEffect.ShowMessage("Распаковано файлов в папку проекта: $count"))
            }.onFailure { err ->
                _effects.emit(UiEffect.ShowMessage("Ошибка распаковки: ${err.message}"))
            }
        }
    }

    fun setTerminalBackend(backend: TerminalBackend) {
        _terminalBackend.value = backend
    }

    fun isTermuxInstalled(): Boolean = TermuxBridgeManager.isTermuxInstalled(app)

    fun hasTermuxPermission(): Boolean = TermuxBridgeManager.hasRunCommandPermission(app)

    fun openTermuxApp() {
        if (!TermuxBridgeManager.launchTermuxApp(app)) {
            showMessage("Termux не найден на устройстве")
        }
    }

    fun switchActiveBotToTermuxAndStart() {
        viewModelScope.launch {
            val bot = activeBot.value ?: return@launch
            val updated = bot.copy(engineMode = EngineMode.TERMUX_BRIDGE)
            botRepo.saveBot(updated)
            botRepo.logEvent("Движок «${bot.name}» переключён на Termux", EventTone.INFO)
            if (!TermuxBridgeManager.isTermuxInstalled(app)) {
                showMessage("Установите Termux для запуска проектов с aiogram 3 / C-модулями")
                return@launch
            }
            val prefs = settings.value
            BotHostForegroundService.startBot(
                context = app,
                botId = bot.id,
                keepWakeLock = prefs.keepWakeLock,
                maxRetries = prefs.maxRestartRetries
            )
        }
    }

    // Terminal
    fun runTerminalCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty() || _isTerminalBusy.value) return
        viewModelScope.launch {
            _isTerminalBusy.value = true
            try {
                val cwd = _terminalWorkingDir.value
                val dirLabel = File(cwd).name.ifBlank { "root" }
                val backend = _terminalBackend.value

                if (trimmed.equals("clear", ignoreCase = true) || trimmed.equals("cls", ignoreCase = true)) {
                    _terminalBlocks.value = emptyList()
                    return@launch
                }

                if (backend == TerminalBackend.TERMUX) {
                    if (trimmed == "cd" || trimmed.startsWith("cd ")) {
                        val arg = if (trimmed == "cd") {
                            Environment.getExternalStorageDirectory().absolutePath
                        } else {
                            trimmed.removePrefix("cd ").trim().trim('\'', '"')
                        }
                        val target = if (File(arg).isAbsolute) File(arg).canonicalFile else File(cwd, arg).canonicalFile
                        if (target.exists() && target.isDirectory) {
                            _terminalWorkingDir.value = target.canonicalPath
                            _terminalBlocks.value = _terminalBlocks.value + TerminalBlock(
                                id = termSeq++,
                                prompt = "termux • $dirLabel",
                                command = trimmed,
                                output = "cwd -> ${target.canonicalPath}"
                            )
                        } else {
                            _terminalBlocks.value = _terminalBlocks.value + TerminalBlock(
                                id = termSeq++,
                                prompt = "termux • $dirLabel",
                                command = trimmed,
                                output = "cd: каталог не найден: $arg",
                                isError = true
                            )
                        }
                        return@launch
                    }

                    val res = TermuxBridgeManager.runTerminalCommandInTermux(
                        context = app,
                        rawCommand = trimmed,
                        workingDir = cwd,
                        openSession = false
                    )
                    _terminalBlocks.value = _terminalBlocks.value + TerminalBlock(
                        id = termSeq++,
                        prompt = "termux • $dirLabel",
                        command = trimmed,
                        output = res.output,
                        isError = !res.ok
                    )
                    refreshLiveFiles()
                    return@launch
                }

                when (val res = terminalEngine.execute(trimmed, cwd)) {
                    TerminalResult.ClearScreen -> {
                        _terminalBlocks.value = emptyList()
                    }
                    TerminalResult.TriggerZipExport -> {
                        _terminalBlocks.value = _terminalBlocks.value + TerminalBlock(
                            id = termSeq++,
                            prompt = dirLabel,
                            command = trimmed,
                            output = "Запускаю упаковку папки проекта в ZIP…"
                        )
                        exportActiveBotToZip(excludeCaches = true, shareAfter = false)
                    }
                    is TerminalResult.Output -> {
                        if (res.newWorkingDir != null) {
                            _terminalWorkingDir.value = res.newWorkingDir
                        }
                        _terminalBlocks.value = _terminalBlocks.value + TerminalBlock(
                            id = termSeq++,
                            prompt = dirLabel,
                            command = trimmed,
                            output = res.text,
                            isError = res.text.startsWith("✗") || res.text.contains("Traceback")
                        )
                        if (trimmed.startsWith("pip install", ignoreCase = true)) {
                            botRepo.logEvent("Обновлены пакеты Python ($trimmed)", EventTone.INFO)
                            refreshInstalledPackages()
                        }
                        refreshLiveFiles()
                    }
                }
            } finally {
                _isTerminalBusy.value = false
            }
        }
    }

    fun refreshInstalledPackages() {
        viewModelScope.launch(Dispatchers.IO) {
            if (_terminalBackend.value == TerminalBackend.TERMUX) {
                val res = TermuxBridgeManager.runTerminalCommandInTermux(
                    context = app,
                    rawCommand = "pip list --format=json",
                    workingDir = _terminalWorkingDir.value,
                    openSession = false
                )
                if (res.ok) {
                    val parsed = runCatching {
                        json.decodeFromString<List<PythonPackageInfo>>(res.output.trim())
                    }.getOrNull()
                    if (parsed != null) {
                        _installedPackages.value = parsed.sortedBy { it.name.lowercase() }
                        return@launch
                    }
                }
            }
            _installedPackages.value = pythonManager.listInstalledPackages()
        }
    }

    fun clearLogs() {
        BotHostForegroundService.clearLogs()
    }

    fun shareLogs() {
        viewModelScope.launch {
            val text = logsState.value.takeLast(500)
                .joinToString("\n") { "[${it.level.tag}] ${it.message}" }
            if (text.isBlank()) {
                _effects.emit(UiEffect.ShowMessage("Буфер логов пуст"))
            } else {
                _effects.emit(UiEffect.ShareText("Логи TeleM - Host", text))
            }
        }
    }

    // AI Agent controls
    fun setAiAgentVisible(visible: Boolean) {
        _showAiAgentSheet.value = visible
        if (visible && _activeSessionId.value == null) {
            createNewChatSession()
        }
    }

    fun explainErrorsWithAiAgent() {
        val recentErrors = logsState.value
            .takeLast(45)
            .joinToString("\n") { "[${it.level.tag}] ${it.message}" }
        _showAiAgentSheet.value = true
        viewModelScope.launch {
            if (_activeSessionId.value == null) {
                val bot = activeBot.value
                val sid = botRepo.createSession(bot?.id, "Разбор ошибки")
                _activeSessionId.value = sid
            }
            if (recentErrors.isNotBlank()) {
                if (_isAgentThinking.value) {
                    _effects.emit(UiEffect.ShowMessage("AI сейчас занят — дождитесь ответа или нажмите «Стоп»"))
                } else {
                    sendAiMessage("Посмотри последние логи ошибок и файлы проекта, найди причину и предложи точное исправление:\n```\n$recentErrors\n```")
                }
            }
        }
    }

    fun createNewChatSession() {
        viewModelScope.launch {
            val bot = activeBot.value
            val title = if (bot != null) "Чат • ${bot.name}" else "Новый диалог"
            val sid = botRepo.createSession(bot?.id, title)
            _activeSessionId.value = sid
        }
    }

    fun selectChatSession(sessionId: Long) {
        _activeSessionId.value = sessionId
    }

    fun deleteChatSession(sessionId: Long) {
        viewModelScope.launch {
            botRepo.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = chatSessions.value.firstOrNull { it.id != sessionId }?.id
            }
        }
    }

    fun saveGeminiConfig(plainApiKey: String?, model: String) {
        viewModelScope.launch {
            if (plainApiKey != null) {
                settingsRepo.saveGeminiApiKey(plainApiKey)
            }
            settingsRepo.setGeminiModel(model)
            _effects.emit(UiEffect.ShowMessage("Настройки Gemini API сохранены"))
        }
    }

    fun loadAvailableGeminiModels(candidateApiKey: String? = null) {
        if (_isFetchingModels.value) return
        viewModelScope.launch {
            val keyToUse = candidateApiKey?.trim()?.takeIf { it.isNotBlank() }
                ?: settingsRepo.getDecryptedGeminiApiKey()
            if (keyToUse.isBlank()) {
                _modelFetchError.value = "Сначала вставьте Gemini API-ключ"
                return@launch
            }
            _isFetchingModels.value = true
            _modelFetchError.value = null
            val res = aiOrchestrator.fetchAvailableModels(keyToUse)
            _isFetchingModels.value = false
            res.onSuccess { list ->
                _availableModels.value = list
                if (!candidateApiKey.isNullOrBlank()) {
                    settingsRepo.saveGeminiApiKey(candidateApiKey)
                }
                if (list.isEmpty()) {
                    _modelFetchError.value = "API не вернул доступных моделей генерации"
                }
            }.onFailure { err ->
                _modelFetchError.value = err.message ?: "Не удалось загрузить модели"
            }
        }
    }

    fun attachPhotoFromUri(uri: Uri) {
        viewModelScope.launch {
            storageManager.saveChatPhotoFromUri(uri)
                .onSuccess { file -> _pendingPhotoPath.value = file.absolutePath }
                .onFailure { err -> _effects.emit(UiEffect.ShowMessage("Ошибка фото: ${err.message}")) }
        }
    }

    fun clearPendingPhoto() {
        _pendingPhotoPath.value = null
    }

    fun cancelAiMessage() {
        aiRequestJob?.cancel()
        aiRequestJob = null
        _agentLiveTrace.value = ""
        _isAgentThinking.value = false
    }

    fun sendAiMessage(userText: String) {
        val trimmed = userText.trim()
        val photoPath = _pendingPhotoPath.value
        if ((trimmed.isEmpty() && photoPath == null) || _isAgentThinking.value) return
        aiRequestJob?.cancel()
        aiRequestJob = viewModelScope.launch {
            try {
                val bot = activeBot.value
                val effectiveDir = bot?.projectDir ?: Environment.getExternalStorageDirectory().absolutePath
                val effectiveEntry = bot?.entryFile ?: "(не выбран)"
                val apiKey = settingsRepo.getDecryptedGeminiApiKey()
                if (apiKey.isBlank()) {
                    _effects.emit(UiEffect.ShowMessage("Вставьте ваш Gemini API-ключ вверху окна AI Agent"))
                    return@launch
                }

                _pendingPhotoPath.value = null
                val displayText = trimmed.ifBlank { "📷 Фотография" }

                var sid = _activeSessionId.value
                if (sid == null) {
                    sid = botRepo.createSession(bot?.id, displayText.take(36))
                    _activeSessionId.value = sid
                } else {
                    val msgs = botRepo.getMessagesOnce(sid)
                    if (msgs.isEmpty()) {
                        botRepo.updateSessionTitle(sid, displayText.take(36))
                    }
                }

                val existingMsgs = botRepo.getMessagesOnce(sid)
                val historyItems = existingMsgs
                    .filter { it.role == AiChatRole.USER || it.role == AiChatRole.ASSISTANT }
                    .map { Triple(if (it.role == AiChatRole.USER) "user" else "model", it.content, it.attachmentPath) }

                botRepo.addMessage(
                    sessionId = sid,
                    role = AiChatRole.USER,
                    content = displayText,
                    attachmentPath = photoPath.orEmpty()
                )
                val activeModel = settings.value.selectedGeminiModel
                _isAgentThinking.value = true
                _agentLiveTrace.value = "Подключаюсь к Gemini ($activeModel)…"

                val result = aiOrchestrator.runConversationTurn(
                    apiKey = apiKey,
                    model = activeModel,
                    projectDir = effectiveDir,
                    entryFile = effectiveEntry,
                    historyItems = historyItems,
                    userPrompt = trimmed,
                    attachmentPath = photoPath,
                    recentLogs = logsState.value,
                    onTrace = { trace ->
                        _agentLiveTrace.value = trace
                    }
                )

                if (result.toolTraces.isNotEmpty()) {
                    botRepo.addMessage(
                        sessionId = sid,
                        role = AiChatRole.TOOL_TRACE,
                        content = result.toolTraces.joinToString("\n") { "• $it" }
                    )
                }
                if (result.errorMessage != null) {
                    botRepo.addMessage(
                        sessionId = sid,
                        role = AiChatRole.ASSISTANT,
                        content = "⚠️ ${result.errorMessage}"
                    )
                } else if (result.assistantReply.isNotBlank()) {
                    botRepo.addMessage(
                        sessionId = sid,
                        role = AiChatRole.ASSISTANT,
                        content = result.assistantReply
                    )
                }
                for (patch in result.proposedPatches) {
                    val payloadJson = json.encodeToString(patch)
                    val label = when (patch.actionType) {
                        "terminal_command" -> "Команда терминала: ${patch.terminalCommand}"
                        "create_device_file" -> "Создать файл на устройстве: ${patch.relativePath}"
                        "create_file" -> "Создать файл: ${patch.relativePath}"
                        else -> "Изменить ${patch.relativePath}" +
                            if (patch.targetFunction.isNotBlank()) " (${patch.targetFunction})" else ""
                    }
                    botRepo.addMessage(
                        sessionId = sid,
                        role = AiChatRole.PROPOSED_PATCH,
                        content = label,
                        patchPayloadJson = payloadJson,
                        patchStatus = PatchStatus.PENDING
                    )
                }
            } catch (_: CancellationException) {
                val sid = _activeSessionId.value
                if (sid != null) {
                    botRepo.addMessage(sid, AiChatRole.ASSISTANT, "Запрос отменён.")
                }
            } catch (t: Throwable) {
                val sid = _activeSessionId.value
                if (sid != null) {
                    botRepo.addMessage(sid, AiChatRole.ASSISTANT, "⚠️ Ошибка AI Agent: ${t.message ?: t::class.simpleName}")
                }
            } finally {
                _agentLiveTrace.value = ""
                _isAgentThinking.value = false
            }
        }
    }

    private val applyingPatchIds = mutableSetOf<Long>()

    fun approvePatchMessage(message: AiChatMessageEntity, restartAfter: Boolean = false) {
        if (message.patchStatus != PatchStatus.PENDING || !applyingPatchIds.add(message.id)) return
        viewModelScope.launch {
            try {
                val bot = activeBot.value
                val effectiveDir = bot?.projectDir ?: Environment.getExternalStorageDirectory().absolutePath
                val payload = runCatching {
                    json.decodeFromString<ProposedPatchPayload>(message.patchPayloadJson)
                }.getOrNull() ?: return@launch

                if (payload.actionType == "terminal_command") {
                    botRepo.updatePatchStatus(message.id, PatchStatus.APPLIED)
                    runTerminalCommand(payload.terminalCommand)
                    _effects.emit(UiEffect.ShowMessage("Команда запущена в терминале"))
                    return@launch
                }

                val res = aiOrchestrator.applyApprovedPatch(effectiveDir, payload)
                res.onSuccess { msg ->
                    botRepo.updatePatchStatus(message.id, PatchStatus.APPLIED)
                    val eventLabel = if (payload.actionType == "create_device_file") {
                        "Создан файл ${payload.relativePath}"
                    } else {
                        "Изменения в ${payload.relativePath} сохранены"
                    }
                    botRepo.logEvent(eventLabel, EventTone.WARNING)
                    if (bot != null) refreshLiveFiles()
                    _effects.emit(UiEffect.ShowMessage(msg))
                    if (restartAfter && bot != null) {
                        restartActiveBot()
                    }
                }.onFailure { err ->
                    _effects.emit(UiEffect.ShowMessage("Не удалось применить: ${err.message}"))
                }
            } finally {
                applyingPatchIds.remove(message.id)
            }
        }
    }

    fun rejectPatchMessage(message: AiChatMessageEntity) {
        viewModelScope.launch {
            botRepo.updatePatchStatus(message.id, PatchStatus.REJECTED)
        }
    }

    fun decodePatchPayload(raw: String): ProposedPatchPayload? {
        if (raw.isBlank()) return null
        return runCatching { json.decodeFromString<ProposedPatchPayload>(raw) }.getOrNull()
    }

    fun setKeepWakeLock(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setKeepWakeLock(enabled) }
    }

    fun setMaxRestartRetries(retries: Int) {
        viewModelScope.launch { settingsRepo.setMaxRestartRetries(retries) }
    }

    fun setShowManifestoTips(show: Boolean) {
        viewModelScope.launch { settingsRepo.setShowManifestoTips(show) }
    }

    fun createShareIntent(file: File, mimeType: String, title: String): Intent {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            title
        )
    }

    fun showMessage(text: String) {
        viewModelScope.launch {
            _effects.emit(UiEffect.ShowMessage(text))
        }
    }

    fun maskedSavedGeminiKey(): String {
        val enc = settings.value.encryptedGeminiKey
        val plain = KeystoreCrypto.decrypt(enc)
        return KeystoreCrypto.maskApiKey(plain)
    }

    private fun parseEnvLines(raw: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        raw.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                val idx = trimmed.indexOf('=')
                val k = trimmed.substring(0, idx).trim()
                val v = trimmed.substring(idx + 1).trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    fun formatEnvJsonToLines(envJson: String): String {
        return runCatching {
            val map = json.decodeFromString<Map<String, String>>(envJson)
            map.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }.getOrDefault("")
    }
}
