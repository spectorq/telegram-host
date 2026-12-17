package com.example.core.model

import kotlinx.serialization.Serializable

enum class EngineMode(val label: String, val shortTag: String) {
    EMBEDDED_PYTHON("Встроенный Python 3.11", "Python 3.11"),
    TERMUX_BRIDGE("Termux (все C/Rust пакеты)", "Termux")
}

enum class TerminalBackend(val label: String) {
    EMBEDDED("Встроенный Python"),
    TERMUX("Termux")
}

enum class BotRunState {
    STOPPED,
    STARTING,
    RUNNING,
    RESTARTING,
    ERROR
}

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERR("ERR")
}

enum class EventTone {
    SUCCESS,
    INFO,
    WARNING,
    ERROR
}

enum class AiChatRole {
    USER,
    ASSISTANT,
    TOOL_TRACE,
    PROPOSED_PATCH
}

enum class PatchStatus {
    PENDING,
    APPLIED,
    REJECTED
}

enum class AppTab(val route: String, val label: String) {
    HOME("home", "Главная"),
    PROJECTS("projects", "Проекты"),
    TERMINAL("terminal", "Терминал"),
    MONITOR("monitor", "Мониторинг"),
    SETTINGS("settings", "Настройки")
}

data class LogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: LogLevel,
    val message: String
)

data class TelemetrySnapshot(
    val cpuPercent: Float = 0f,
    val ramMb: Float = 0f,
    val trafficSessionMb: Float = 0f,
    val folderSizeMb: Float = 0f,
    val diskFreeGb: Float = 0f,
    val cpuHistory: List<Float> = listOf(0.05f, 0.08f, 0.04f, 0.07f, 0.06f),
    val ramHistory: List<Float> = listOf(0.2f, 0.2f, 0.21f, 0.2f, 0.21f),
    val trafficHistory: List<Float> = listOf(0.02f, 0.03f, 0.03f, 0.04f, 0.04f),
    val diskHistory: List<Float> = listOf(0.35f, 0.35f, 0.35f, 0.36f, 0.36f),
    val healthHistory: List<Float> = listOf(0.35f, 0.42f, 0.39f, 0.56f, 0.62f, 0.58f, 0.72f)
)

data class BotRuntimeSnapshot(
    val state: BotRunState = BotRunState.STOPPED,
    val activeBotId: Long? = null,
    val activeBotName: String = "",
    val activeEntryFile: String = "",
    val activeProjectDir: String = "",
    val engineMode: EngineMode = EngineMode.EMBEDDED_PYTHON,
    val startedAtMillis: Long = 0L,
    val sessionRestarts: Int = 0,
    val lastExitCode: Int? = null,
    val statusDetail: String = "Ожидает запуска"
)

data class ProjectFileItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

@Serializable
data class PythonPackageInfo(
    val name: String,
    val version: String
)

@Serializable
data class ProposedPatchPayload(
    val actionType: String, // "ast_patch" | "write_file" | "create_file" | "terminal_command"
    val relativePath: String = "",
    val operation: String = "", // replace_function | insert_function_after | append_function | overwrite
    val targetFunction: String = "",
    val beforeSnippet: String = "",
    val afterSnippet: String = "",
    val fullPatchedContent: String = "",
    val terminalCommand: String = "",
    val syntaxCheckMessage: String = "",
    val syntaxValid: Boolean = true
)

data class HostSettings(
    val activeBotId: Long? = null,
    val keepWakeLock: Boolean = true,
    val maxRestartRetries: Int = 5,
    val showManifestoTips: Boolean = true,
    val selectedGeminiModel: String = "gemini-2.5-flash",
    val encryptedGeminiKey: String = ""
)

data class GeminiModelOption(
    val id: String,
    val displayName: String,
    val description: String = ""
)

