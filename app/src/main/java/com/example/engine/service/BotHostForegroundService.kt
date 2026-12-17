package com.example.engine.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.model.BotRunState
import com.example.core.model.BotRuntimeSnapshot
import com.example.core.model.EngineMode
import com.example.core.model.EventTone
import com.example.core.model.LogEntry
import com.example.core.model.LogLevel
import com.example.core.model.TelemetrySnapshot
import com.example.data.db.BotProfileEntity
import com.example.data.db.RecentEventEntity
import com.example.data.db.TeleMDatabase
import com.example.engine.python.PythonLogListener
import com.example.engine.python.PythonRuntimeManager
import com.example.engine.telemetry.SystemTelemetrySampler
import com.example.engine.termux.TermuxBridgeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class BotHostForegroundService : Service() {

    companion object {
        const val ACTION_START_BOT = "com.example.telem.ACTION_START_BOT"
        const val ACTION_STOP_BOT = "com.example.telem.ACTION_STOP_BOT"
        const val ACTION_RESTART_BOT = "com.example.telem.ACTION_RESTART_BOT"

        const val EXTRA_BOT_ID = "extra_bot_id"
        const val EXTRA_KEEP_WAKELOCK = "extra_keep_wakelock"
        const val EXTRA_MAX_RETRIES = "extra_max_retries"

        private const val CHANNEL_BOT_STATUS = "telem_bot_status_channel"
        private const val CHANNEL_ALERTS = "telem_bot_alerts_channel"
        private const val NOTIFICATION_ID = 4101
        private const val MAX_LOG_LINES = 2000

        private val logSeq = AtomicLong(1L)

        private val _runtimeState = MutableStateFlow(BotRuntimeSnapshot())
        val runtimeState: StateFlow<BotRuntimeSnapshot> = _runtimeState.asStateFlow()

        private val _logsState = MutableStateFlow<List<LogEntry>>(emptyList())
        val logsState: StateFlow<List<LogEntry>> = _logsState.asStateFlow()

        private val _telemetryState = MutableStateFlow(TelemetrySnapshot())
        val telemetryState: StateFlow<TelemetrySnapshot> = _telemetryState.asStateFlow()

        fun appendExternalLog(level: LogLevel, message: String) {
            val entry = LogEntry(
                id = logSeq.getAndIncrement(),
                timestampMillis = System.currentTimeMillis(),
                level = level,
                message = message
            )
            val current = _logsState.value
            val updated = if (current.size >= MAX_LOG_LINES) {
                current.drop(current.size - MAX_LOG_LINES + 1) + entry
            } else {
                current + entry
            }
            _logsState.value = updated
        }

        fun clearLogs() {
            _logsState.value = emptyList()
        }

        fun startBot(
            context: Context,
            botId: Long,
            keepWakeLock: Boolean,
            maxRetries: Int
        ) {
            val intent = Intent(context, BotHostForegroundService::class.java).apply {
                action = ACTION_START_BOT
                putExtra(EXTRA_BOT_ID, botId)
                putExtra(EXTRA_KEEP_WAKELOCK, keepWakeLock)
                putExtra(EXTRA_MAX_RETRIES, maxRetries)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopBot(context: Context) {
            val intent = Intent(context, BotHostForegroundService::class.java).apply {
                action = ACTION_STOP_BOT
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun restartBot(context: Context) {
            val intent = Intent(context, BotHostForegroundService::class.java).apply {
                action = ACTION_RESTART_BOT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var pythonManager: PythonRuntimeManager
    private lateinit var database: TeleMDatabase
    private val telemetrySampler = SystemTelemetrySampler()

    private val lifecycleMutex = Mutex()
    private var wakeLock: PowerManager.WakeLock? = null
    private var runnerJob: Job? = null
    private var restartJob: Job? = null
    private var telemetryJob: Job? = null

    @Volatile
    private var stopRequestedByUser = false
    private var currentBotId: Long = -1L
    private var currentKeepWakeLock: Boolean = true
    private var currentMaxRetries: Int = 5
    @Volatile
    private var activeTermuxPidFile: String? = null
    @Volatile
    private var activeTermuxWorkDir: String? = null

    override fun onCreate() {
        super.onCreate()
        pythonManager = PythonRuntimeManager(applicationContext)
        database = TeleMDatabase.getInstance(applicationContext)
        createNotificationChannels()
        startTelemetryLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_BOT -> {
                val botId = intent.getLongExtra(EXTRA_BOT_ID, -1L)
                currentKeepWakeLock = intent.getBooleanExtra(EXTRA_KEEP_WAKELOCK, true)
                currentMaxRetries = intent.getIntExtra(EXTRA_MAX_RETRIES, 5).coerceIn(0, 20)
                if (botId > 0L) {
                    currentBotId = botId
                    restartJob?.cancel()
                    promoteToForeground(
                        title = getString(R.string.notification_bot_running_title),
                        subtitle = "Подготовка среды запуска…"
                    )
                    _runtimeState.value = _runtimeState.value.copy(
                        state = BotRunState.STARTING,
                        activeBotId = botId,
                        statusDetail = "Подготовка среды запуска…"
                    )
                    serviceScope.launch {
                        lifecycleMutex.withLock {
                            stopRequestedByUser = true
                            stopRunningProcessGracefully()
                            launchBotLocked(botId)
                        }
                    }
                }
            }

            ACTION_STOP_BOT -> {
                stopRequestedByUser = true
                restartJob?.cancel()
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        stopRunningProcessGracefully()
                        releaseWakeLock()
                        _runtimeState.value = _runtimeState.value.copy(
                            state = BotRunState.STOPPED,
                            startedAtMillis = 0L,
                            statusDetail = "Остановлен пользователем"
                        )
                        recordRecentEvent("Бот остановлен пользователем", EventTone.WARNING)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }

            ACTION_RESTART_BOT -> {
                val targetId = currentBotId.takeIf { it > 0L } ?: _runtimeState.value.activeBotId ?: -1L
                if (targetId > 0L) {
                    promoteToForeground(
                        title = getString(R.string.notification_bot_restarting_title),
                        subtitle = "Перезапуск скрипта…"
                    )
                    restartJob?.cancel()
                    restartJob = serviceScope.launch {
                        lifecycleMutex.withLock {
                            stopRequestedByUser = true
                            stopRunningProcessGracefully()
                            delay(350)
                            launchBotLocked(targetId)
                        }
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun launchBotLocked(botId: Long) {
        stopRequestedByUser = false

        runnerJob = serviceScope.launch {
            val bot = database.botProfileDao().getById(botId)
            if (bot == null) {
                _runtimeState.value = BotRuntimeSnapshot(
                    state = BotRunState.ERROR,
                    statusDetail = "Профиль бота не найден"
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            val dir = File(bot.projectDir)
            val entry = if (File(bot.entryFile).isAbsolute) File(bot.entryFile) else File(dir, bot.entryFile)
            if (!dir.exists() || !dir.isDirectory || !entry.exists() || !entry.isFile) {
                val msg = "Файл не найден: ${entry.absolutePath}"
                appendExternalLog(LogLevel.ERR, msg)
                _runtimeState.value = BotRuntimeSnapshot(
                    state = BotRunState.ERROR,
                    activeBotId = bot.id,
                    activeBotName = bot.name,
                    activeEntryFile = bot.entryFile,
                    activeProjectDir = bot.projectDir,
                    engineMode = bot.engineMode,
                    statusDetail = msg
                )
                recordRecentEvent("Ошибка запуска: файл не найден", EventTone.ERROR)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            if (bot.engineMode == EngineMode.TERMUX_BRIDGE) {
                launchViaTermuxBridge(bot)
                return@launch
            }

            if (currentKeepWakeLock) acquireWakeLock() else releaseWakeLock()
            telemetrySampler.resetSessionTraffic()

            var attempt = 0
            val backoffMs = longArrayOf(2_000L, 5_000L, 10_000L, 15_000L)

            while (isActive && !stopRequestedByUser) {
                val startedAt = System.currentTimeMillis()
                _runtimeState.value = BotRuntimeSnapshot(
                    state = BotRunState.RUNNING,
                    activeBotId = bot.id,
                    activeBotName = bot.name,
                    activeEntryFile = bot.entryFile,
                    activeProjectDir = bot.projectDir,
                    engineMode = bot.engineMode,
                    startedAtMillis = startedAt,
                    sessionRestarts = attempt,
                    statusDetail = "Работает в живой папке"
                )

                database.botProfileDao().updateLastRun(bot.id, startedAt)
                updateNotification(
                    title = getString(R.string.notification_bot_running_title),
                    subtitle = "${bot.name} • ${bot.entryFile}"
                )
                if (attempt == 0) {
                    appendExternalLog(LogLevel.INFO, "▶ Запуск ${bot.name} (${bot.entryFile})")
                    recordRecentEvent("Бот «${bot.name}» успешно запущен", EventTone.SUCCESS)
                } else {
                    appendExternalLog(LogLevel.WARN, "↻ Автоперезапуск #$attempt (${bot.entryFile})")
                    recordRecentEvent("Автоперезапуск #$attempt: ${bot.name}", EventTone.WARNING)
                }

                val exitCode = pythonManager.runBotBlocking(
                    projectDir = bot.projectDir,
                    entryFile = bot.entryFile,
                    arguments = bot.arguments,
                    envJson = bot.envVarsJson,
                    listener = object : PythonLogListener {
                        override fun onLogLine(level: String, line: String) {
                            val mapped = when (level.uppercase()) {
                                "ERR", "ERROR" -> LogLevel.ERR
                                "WARN", "WARNING" -> LogLevel.WARN
                                else -> LogLevel.INFO
                            }
                            appendExternalLog(mapped, line)
                        }
                    }
                )

                if (stopRequestedByUser) break

                appendExternalLog(
                    if (exitCode == 0) LogLevel.INFO else LogLevel.ERR,
                    "■ Скрипт завершился с кодом $exitCode"
                )

                if (exitCode == 0 || !bot.autoRestart || attempt >= currentMaxRetries) {
                    _runtimeState.value = _runtimeState.value.copy(
                        state = if (exitCode == 0) BotRunState.STOPPED else BotRunState.ERROR,
                        startedAtMillis = 0L,
                        lastExitCode = exitCode,
                        statusDetail = if (exitCode == 0) "Завершён корректно (код 0)" else "Остановлен с кодом $exitCode"
                    )
                    if (exitCode != 0) {
                        recordRecentEvent("Сбой ${bot.name} (код $exitCode)", EventTone.ERROR)
                    }
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }

                attempt++
                database.botProfileDao().incrementRestarts(bot.id)
                val waitMs = backoffMs[(attempt - 1).coerceAtMost(backoffMs.lastIndex)]
                _runtimeState.value = _runtimeState.value.copy(
                    state = BotRunState.RESTARTING,
                    sessionRestarts = attempt,
                    lastExitCode = exitCode,
                    statusDetail = "Перезапуск через ${waitMs / 1000} с…"
                )
                updateNotification(
                    title = getString(R.string.notification_bot_restarting_title),
                    subtitle = "${bot.name} • попытка $attempt/$currentMaxRetries"
                )
                delay(waitMs)
            }
        }
    }

    private suspend fun launchViaTermuxBridge(bot: BotProfileEntity) {
        if (!TermuxBridgeManager.isTermuxInstalled(applicationContext)) {
            val msg = "Termux не установлен на устройстве (com.termux не найден)"
            appendExternalLog(LogLevel.ERR, msg)
            _runtimeState.value = BotRuntimeSnapshot(
                state = BotRunState.ERROR,
                activeBotId = bot.id,
                activeBotName = bot.name,
                activeEntryFile = bot.entryFile,
                activeProjectDir = bot.projectDir,
                engineMode = bot.engineMode,
                statusDetail = msg
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        if (!TermuxBridgeManager.hasRunCommandPermission(applicationContext)) {
            val msg = "Нет разрешения Termux RUN_COMMAND — откройте «Настройки» или вкладку «Терминал» и выдайте разрешение"
            appendExternalLog(LogLevel.ERR, msg)
            _runtimeState.value = BotRuntimeSnapshot(
                state = BotRunState.ERROR,
                activeBotId = bot.id,
                activeBotName = bot.name,
                activeEntryFile = bot.entryFile,
                activeProjectDir = bot.projectDir,
                engineMode = bot.engineMode,
                statusDetail = msg
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        if (currentKeepWakeLock) acquireWakeLock() else releaseWakeLock()
        telemetrySampler.resetSessionTraffic()

        val ipcDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "TeleM-Host/.termux_ipc"
        ).apply { mkdirs() }
        val logFile = File(ipcDir, "bot_${bot.id}.log")
        val pidFile = File(ipcDir, "bot_${bot.id}.pid")
        activeTermuxPidFile = pidFile.absolutePath
        activeTermuxWorkDir = bot.projectDir

        var attempt = 0
        val backoffMs = longArrayOf(2_000L, 5_000L, 10_000L, 15_000L)
        val exitMarker = "__TELEM_BOT_EXIT__:"

        while (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true && !stopRequestedByUser) {
            val startedAt = System.currentTimeMillis()
            val script = TermuxBridgeManager.buildBotLaunchScript(
                projectDir = bot.projectDir,
                entryFile = bot.entryFile,
                arguments = bot.arguments,
                envVarsJson = bot.envVarsJson,
                logFilePath = logFile.absolutePath,
                pidFilePath = pidFile.absolutePath,
                exitMarkerPrefix = exitMarker
            )

            val sendRes = TermuxBridgeManager.sendTermuxCommandIntent(
                context = applicationContext,
                bashScript = script,
                workingDir = bot.projectDir,
                background = true
            )
            if (sendRes.isFailure) {
                val msg = "Не удалось запустить в Termux: ${sendRes.exceptionOrNull()?.message}"
                appendExternalLog(LogLevel.ERR, msg)
                _runtimeState.value = _runtimeState.value.copy(
                    state = BotRunState.ERROR,
                    statusDetail = msg
                )
                activeTermuxPidFile = null
                activeTermuxWorkDir = null
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            _runtimeState.value = BotRuntimeSnapshot(
                state = BotRunState.RUNNING,
                activeBotId = bot.id,
                activeBotName = bot.name,
                activeEntryFile = bot.entryFile,
                activeProjectDir = bot.projectDir,
                engineMode = bot.engineMode,
                startedAtMillis = startedAt,
                sessionRestarts = attempt,
                statusDetail = "Работает через Termux"
            )
            database.botProfileDao().updateLastRun(bot.id, startedAt)
            updateNotification(
                title = getString(R.string.notification_bot_running_title),
                subtitle = "${bot.name} (Termux) • ${bot.entryFile}"
            )
            if (attempt == 0) {
                appendExternalLog(LogLevel.INFO, "▶ Запуск в Termux: ${bot.name} (${bot.entryFile})")
                recordRecentEvent("Запуск в Termux: ${bot.name}", EventTone.SUCCESS)
            } else {
                appendExternalLog(LogLevel.WARN, "↻ Автоперезапуск в Termux #$attempt (${bot.entryFile})")
                recordRecentEvent("Перезапуск Termux #$attempt: ${bot.name}", EventTone.WARNING)
            }

            var readBytes = 0L
            var warnedNoLog = false
            var exitCode: Int? = null
            var partialBuf = ""

            while (!stopRequestedByUser) {
                if (logFile.exists()) {
                    val len = logFile.length()
                    if (len < readBytes) {
                        readBytes = 0L
                        partialBuf = ""
                    }
                    if (len > readBytes) {
                        val chunk = runCatching {
                            java.io.RandomAccessFile(logFile, "r").use { raf ->
                                raf.seek(readBytes)
                                val toRead = (len - readBytes).toInt().coerceAtMost(64 * 1024)
                                val bytes = ByteArray(toRead)
                                val actuallyRead = raf.read(bytes)
                                if (actuallyRead > 0) {
                                    readBytes += actuallyRead
                                    String(bytes, 0, actuallyRead, Charsets.UTF_8)
                                } else {
                                    ""
                                }
                            }
                        }.getOrDefault("")

                        if (chunk.isNotEmpty()) {
                            partialBuf += chunk
                            val lines = partialBuf.split('\n')
                            partialBuf = lines.last()
                            for (i in 0 until lines.size - 1) {
                                val line = lines[i].trimEnd('\r')
                                if (line.startsWith(exitMarker)) {
                                    exitCode = line.removePrefix(exitMarker).trim().toIntOrNull() ?: 1
                                } else if (line.isNotBlank()) {
                                    val upper = line.uppercase()
                                    val lvl = when {
                                        "TRACEBACK" in upper || "ERROR" in upper || "EXCEPTION" in upper || "IMPORTERROR" in upper -> LogLevel.ERR
                                        "WARN" in upper -> LogLevel.WARN
                                        else -> LogLevel.INFO
                                    }
                                    appendExternalLog(lvl, line)
                                }
                            }
                        }
                    }
                } else if (!warnedNoLog && System.currentTimeMillis() - startedAt > 5_000L) {
                    warnedNoLog = true
                    appendExternalLog(
                        LogLevel.WARN,
                        "⚠ Termux ещё не записал лог. Убедитесь, что в Termux включён allow-external-apps=true (кнопка «Настроить Termux» в Терминале)."
                    )
                }

                if (exitCode != null) {
                    val trailing = partialBuf.trimEnd('\r')
                    if (trailing.isNotBlank() && !trailing.startsWith(exitMarker)) {
                        appendExternalLog(LogLevel.INFO, trailing)
                    }
                    break
                }
                delay(500)
            }

            if (stopRequestedByUser) break

            val finalCode = exitCode ?: 0
            appendExternalLog(
                if (finalCode == 0) LogLevel.INFO else LogLevel.ERR,
                "■ Termux-скрипт завершился с кодом $finalCode"
            )

            if (finalCode == 0 || !bot.autoRestart || attempt >= currentMaxRetries) {
                _runtimeState.value = _runtimeState.value.copy(
                    state = if (finalCode == 0) BotRunState.STOPPED else BotRunState.ERROR,
                    startedAtMillis = 0L,
                    lastExitCode = finalCode,
                    statusDetail = if (finalCode == 0) "Завершён (код 0)" else "Termux: ошибка (код $finalCode)"
                )
                if (finalCode != 0) {
                    recordRecentEvent("Сбой Termux: ${bot.name} (код $finalCode)", EventTone.ERROR)
                }
                activeTermuxPidFile = null
                activeTermuxWorkDir = null
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                break
            }

            attempt++
            database.botProfileDao().incrementRestarts(bot.id)
            val waitMs = backoffMs[(attempt - 1).coerceAtMost(backoffMs.lastIndex)]
            _runtimeState.value = _runtimeState.value.copy(
                state = BotRunState.RESTARTING,
                sessionRestarts = attempt,
                lastExitCode = finalCode,
                statusDetail = "Перезапуск Termux через ${waitMs / 1000} с…"
            )
            updateNotification(
                title = getString(R.string.notification_bot_restarting_title),
                subtitle = "${bot.name} (Termux) • попытка $attempt"
            )
            delay(waitMs)
        }
    }

    private suspend fun stopRunningProcessGracefully() {
        val previousJob = runnerJob
        val termuxPid = activeTermuxPidFile
        val termuxDir = activeTermuxWorkDir
        if (!termuxPid.isNullOrBlank() && !termuxDir.isNullOrBlank()) {
            appendExternalLog(LogLevel.INFO, "Останавливаю процесс в Termux…")
            TermuxBridgeManager.sendTermuxCommandIntent(
                context = applicationContext,
                bashScript = TermuxBridgeManager.buildBotStopScript(termuxPid),
                workingDir = termuxDir,
                background = true
            )
            activeTermuxPidFile = null
            activeTermuxWorkDir = null
            delay(600)
        }
        if (pythonManager.isBotRunning()) {
            appendExternalLog(LogLevel.INFO, "Отправка сигнала мягкой остановки…")
            pythonManager.requestGracefulStop()
            val deadline = System.currentTimeMillis() + 3_500L
            while (pythonManager.isBotRunning() && System.currentTimeMillis() < deadline) {
                delay(120)
            }
        }
        previousJob?.cancel()
        withTimeoutOrNull(1_500L) {
            previousJob?.join()
        }
        runnerJob = null
    }

    private suspend fun recordRecentEvent(title: String, tone: EventTone) {
        runCatching {
            database.recentEventDao().insert(
                RecentEventEntity(
                    title = title,
                    tone = tone.name,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            database.recentEventDao().trimOld(50)
        }
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            while (isActive) {
                val rt = _runtimeState.value
                val running = rt.state == BotRunState.RUNNING || rt.state == BotRunState.RESTARTING
                val snapshot = telemetrySampler.sample(
                    projectDir = rt.activeProjectDir.takeIf { it.isNotBlank() },
                    isBotRunning = running
                )
                _telemetryState.value = snapshot
                delay(2_000L)
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TeleMHost::BotWakeLock").apply {
            setReferenceCounted(false)
            acquire(24 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun promoteToForeground(title: String, subtitle: String) {
        val notification = buildNotification(title, subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, subtitle: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(title, subtitle))
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            1,
            Intent(this, BotHostForegroundService::class.java).apply { action = ACTION_STOP_BOT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val restartIntent = Intent(this, BotHostForegroundService::class.java).apply { action = ACTION_RESTART_BOT }
        val restartPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                2,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                this,
                2,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_BOT_STATUS)
            .setSmallIcon(R.drawable.ic_stat_mandarin)
            .setColor(0xFFFF8A1F.toInt())
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Перезапуск", restartPending)
            .addAction(0, "Стоп", stopPending)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val botChannel = NotificationChannel(
                CHANNEL_BOT_STATUS,
                getString(R.string.notification_channel_bot_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_bot_desc)
                setShowBadge(false)
            }
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.notification_channel_alerts_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notification_channel_alerts_desc)
            }
            nm.createNotificationChannel(botChannel)
            nm.createNotificationChannel(alertsChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopRequestedByUser = true
        restartJob?.cancel()
        runnerJob?.cancel()
        if (pythonManager.isBotRunning()) {
            pythonManager.requestGracefulStop()
        }
        val termuxPid = activeTermuxPidFile
        val termuxDir = activeTermuxWorkDir
        if (!termuxPid.isNullOrBlank() && !termuxDir.isNullOrBlank()) {
            TermuxBridgeManager.sendTermuxCommandIntent(
                context = applicationContext,
                bashScript = TermuxBridgeManager.buildBotStopScript(termuxPid),
                workingDir = termuxDir,
                background = true
            )
            activeTermuxPidFile = null
            activeTermuxWorkDir = null
        }
        releaseWakeLock()
        telemetryJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
