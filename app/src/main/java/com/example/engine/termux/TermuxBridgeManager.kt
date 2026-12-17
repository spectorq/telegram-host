package com.example.engine.termux

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

data class TermuxExecResult(
    val ok: Boolean,
    val output: String,
    val needsSetup: Boolean = false
)

object TermuxBridgeManager {
    const val TERMUX_PACKAGE = "com.termux"
    const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
    private const val DONE_MARKER = "__TELEM_TERMUX_DONE__:"

    const val TERMUX_SETUP_ONE_LINER =
        "mkdir -p ~/.termux && (grep -q 'allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties) && termux-reload-settings && termux-setup-storage"

    const val TERMUX_INSTALL_AIOGRAM3_CMD =
        "pkg update -y && pkg install -y python rust clang libffi openssl && pip install -U pip setuptools wheel && pip install aiogram aiohttp aiosqlite"

    private val json = Json { ignoreUnknownKeys = true }

    fun isTermuxInstalled(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    TERMUX_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun hasRunCommandPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun launchTermuxApp(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun sendTermuxCommandIntent(
        context: Context,
        bashScript: String,
        workingDir: String,
        background: Boolean = true
    ): Result<Unit> = runCatching {
        require(isTermuxInstalled(context)) {
            "Termux не установлен на устройстве (пакет com.termux не найден)."
        }
        require(hasRunCommandPermission(context)) {
            "Не выдано разрешение RUN_COMMAND для запуска команд в Termux."
        }
        val intent = Intent().apply {
            setClassName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
            action = ACTION_RUN_COMMAND
            putExtra("com.termux.RUN_COMMAND_PATH", BASH_PATH)
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", bashScript))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", workingDir)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", background)
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    suspend fun runTerminalCommandInTermux(
        context: Context,
        rawCommand: String,
        workingDir: String,
        openSession: Boolean = false
    ): TermuxExecResult = withContext(Dispatchers.IO) {
        if (!isTermuxInstalled(context)) {
            return@withContext TermuxExecResult(
                ok = false,
                output = "✗ Приложение Termux не найдено на телефоне.\nУстановите Termux (рекомендуется версия с GitHub / F-Droid), чтобы запускать C/Rust пакеты и aiogram 3.",
                needsSetup = true
            )
        }
        if (!hasRunCommandPermission(context)) {
            return@withContext TermuxExecResult(
                ok = false,
                output = "✗ Не выдано разрешение на запуск команд в Termux (com.termux.permission.RUN_COMMAND).\nНажмите кнопку «Настроить Termux» выше.",
                needsSetup = true
            )
        }

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "TeleM-Host/.termux_ipc"
        ).apply { mkdirs() }
        val tmpLog = File(sharedDir, "cmd_${System.currentTimeMillis()}.log")
        runCatching { if (tmpLog.exists()) tmpLog.delete() }

        val escapedCwd = shellQuote(workingDir)
        val escapedLog = shellQuote(tmpLog.absolutePath)
        val wrapped = buildString {
            append("cd ").append(escapedCwd).append(" 2>/dev/null || true\n")
            append("{\n").append(rawCommand).append("\n} > ").append(escapedLog).append(" 2>&1\n")
            append("__rc=$?\n")
            append("echo \"").append(DONE_MARKER).append("\$__rc\" >> ").append(escapedLog).append("\n")
        }

        val sendRes = sendTermuxCommandIntent(
            context = context,
            bashScript = wrapped,
            workingDir = workingDir,
            background = !openSession
        )
        if (sendRes.isFailure) {
            val err = sendRes.exceptionOrNull()
            return@withContext TermuxExecResult(
                ok = false,
                output = "✗ Ошибка вызова Termux: ${err?.message}\nПроверьте allow-external-apps=true в ~/.termux/termux.properties.",
                needsSetup = true
            )
        }

        val startedAt = System.currentTimeMillis()
        val maxWaitMs = 30_000L
        var fileAppeared = false
        while (System.currentTimeMillis() - startedAt < maxWaitMs) {
            if (tmpLog.exists()) {
                fileAppeared = true
                val content = runCatching { tmpLog.readText(Charsets.UTF_8) }.getOrDefault("")
                val markerIdx = content.lastIndexOf(DONE_MARKER)
                if (markerIdx >= 0) {
                    val afterMarker = content.substring(markerIdx + DONE_MARKER.length).trim()
                    val exitCode = afterMarker.lines().firstOrNull()?.trim()?.toIntOrNull() ?: 0
                    val cleanOut = content.substring(0, markerIdx).trimEnd()
                    runCatching { tmpLog.delete() }
                    return@withContext TermuxExecResult(
                        ok = exitCode == 0,
                        output = cleanOut.ifBlank { "✓ Выполнено в Termux (код $exitCode)" }
                    )
                }
            } else if (System.currentTimeMillis() - startedAt > 4_500L && !fileAppeared) {
                return@withContext TermuxExecResult(
                    ok = false,
                    output = "⚠ Termux не вернул ответ за 4.5 с.\nОбычно нужно один раз разрешить внешние команды в Termux:\n1) Откройте Termux и выполните:\n$TERMUX_SETUP_ONE_LINER\n(Кнопка «Настроить Termux» вверху скопирует команду и откроет Termux.)",
                    needsSetup = true
                )
            }
            delay(250)
        }

        val partial = runCatching { tmpLog.readText(Charsets.UTF_8) }.getOrDefault("")
        runCatching { tmpLog.delete() }
        TermuxExecResult(
            ok = true,
            output = (partial.ifBlank { "Команда продолжает выполняться в Termux (таймаут ожидания вывода 30 с)." })
        )
    }

    fun buildBotLaunchScript(
        projectDir: String,
        entryFile: String,
        arguments: String,
        envVarsJson: String,
        logFilePath: String,
        pidFilePath: String,
        exitMarkerPrefix: String = "__TELEM_BOT_EXIT__:"
    ): String {
        val envMap = runCatching {
            if (envVarsJson.isBlank()) emptyMap()
            else json.decodeFromString<Map<String, String>>(envVarsJson)
        }.getOrDefault(emptyMap())

        return buildString {
            append("cd ").append(shellQuote(projectDir)).append(" || exit 1\n")
            append("rm -f ").append(shellQuote(logFilePath)).append(" ").append(shellQuote(pidFilePath)).append("\n")
            append("export PYTHONUNBUFFERED=1\n")
            append("if [ -f .env ]; then set -a; . ./.env 2>/dev/null || true; set +a; fi\n")
            envMap.forEach { (k, v) ->
                if (Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(k)) {
                    append("export ").append(k).append("=").append(shellQuote(v)).append("\n")
                }
            }
            append("(\n")
            append("  echo \$\$ > ").append(shellQuote(pidFilePath)).append("\n")
            append("  exec python3 -u ").append(shellQuote(entryFile))
            if (arguments.isNotBlank()) {
                append(" ").append(arguments)
            }
            append("\n")
            append(") > ").append(shellQuote(logFilePath)).append(" 2>&1\n")
            append("__ec=\$?\n")
            append("rm -f ").append(shellQuote(pidFilePath)).append("\n")
            append("echo \"").append(exitMarkerPrefix).append("\$__ec\" >> ").append(shellQuote(logFilePath)).append("\n")
        }
    }

    fun buildBotStopScript(pidFilePath: String): String {
        val qPid = shellQuote(pidFilePath)
        return """
            if [ -f $qPid ]; then
              PID=${'$'}(cat $qPid 2>/dev/null)
              if [ -n "${'$'}PID" ]; then
                kill -INT "${'$'}PID" 2>/dev/null || true
                sleep 1
                kill -TERM "${'$'}PID" 2>/dev/null || true
              fi
              rm -f $qPid
            fi
        """.trimIndent()
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
