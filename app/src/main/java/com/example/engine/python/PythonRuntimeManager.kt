package com.example.engine.python

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.example.core.model.PythonPackageInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

interface PythonLogListener {
    fun onLogLine(level: String, line: String)
}

@Serializable
data class AstPreviewResult(
    val ok: Boolean = false,
    val message: String = "",
    val beforeSnippet: String = "",
    val afterSnippet: String = "",
    val fullPatchedText: String = ""
)

@Serializable
data class SyntaxValidationResult(
    val ok: Boolean = false,
    val error: String = ""
)

@Serializable
private data class RawPackageItem(
    val name: String = "",
    val version: String = ""
)

class PythonRuntimeManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    val userSitePackagesDir: File
        get() = File(context.filesDir, "user_site_packages").apply { mkdirs() }

    fun ensureStarted(): Result<Python> {
        return runCatching {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
            Python.getInstance()
        }
    }

    private fun module(): PyObject {
        val py = ensureStarted().getOrThrow()
        return py.getModule("telem_runtime")
    }

    fun runBotBlocking(
        projectDir: String,
        entryFile: String,
        arguments: String,
        envJson: String,
        listener: PythonLogListener
    ): Int {
        return try {
            val callbackBridge = object {
                @Suppress("unused")
                fun onLogLine(level: String, line: String) {
                    listener.onLogLine(level, line)
                }
            }
            module().callAttr(
                "run_bot_blocking",
                projectDir,
                entryFile,
                arguments,
                envJson,
                userSitePackagesDir.absolutePath,
                callbackBridge
            ).toInt()
        } catch (t: Throwable) {
            listener.onLogLine("ERR", "Ошибка инициализации Python runtime: ${t.message ?: t.javaClass.simpleName}")
            -1
        }
    }

    fun requestGracefulStop(): Boolean {
        return runCatching {
            if (!Python.isStarted()) return false
            module().callAttr("request_graceful_stop").toBoolean()
        }.getOrDefault(false)
    }

    fun isBotRunning(): Boolean {
        return runCatching {
            if (!Python.isStarted()) return false
            module().callAttr("is_bot_running").toBoolean()
        }.getOrDefault(false)
    }

    fun executePythonSnippet(codeText: String, cwd: String): String {
        return runCatching {
            module().callAttr(
                "execute_python_snippet",
                codeText,
                cwd,
                userSitePackagesDir.absolutePath
            ).toString()
        }.getOrElse { "Ошибка запуска Python: ${it.message}" }
    }

    fun executePythonModule(moduleName: String, moduleArgs: List<String>, cwd: String): String {
        return runCatching {
            val argsJson = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>()), moduleArgs)
            module().callAttr(
                "execute_python_module",
                moduleName,
                argsJson,
                cwd,
                userSitePackagesDir.absolutePath
            ).toString()
        }.getOrElse { "Ошибка запуска модуля $moduleName: ${it.message}" }
    }

    fun listInstalledPackages(): List<PythonPackageInfo> {
        return runCatching {
            val raw = module().callAttr(
                "list_installed_packages",
                userSitePackagesDir.absolutePath
            ).toString()
            json.decodeFromString<List<RawPackageItem>>(raw)
                .map { PythonPackageInfo(it.name, it.version) }
        }.getOrDefault(emptyList())
    }

    fun installPurePythonPackage(packageSpec: String, upgrade: Boolean): String {
        return runCatching {
            module().callAttr(
                "install_pure_python_package",
                packageSpec,
                userSitePackagesDir.absolutePath,
                upgrade
            ).toString()
        }.getOrElse { "Ошибка pip install: ${it.message}" }
    }

    fun uninstallPackage(packageName: String): String {
        return runCatching {
            module().callAttr(
                "uninstall_package",
                packageName,
                userSitePackagesDir.absolutePath
            ).toString()
        }.getOrElse { "Ошибка удаления пакета: ${it.message}" }
    }

    fun validatePythonSyntax(code: String): SyntaxValidationResult {
        return runCatching {
            val raw = module().callAttr("validate_python_code", code).toString()
            json.decodeFromString<SyntaxValidationResult>(raw)
        }.getOrElse {
            SyntaxValidationResult(ok = false, error = it.message ?: "Ошибка проверки")
        }
    }

    fun previewAstPatch(
        filePath: String,
        operation: String,
        targetFunc: String,
        newCode: String
    ): AstPreviewResult {
        return runCatching {
            val raw = module().callAttr(
                "preview_ast_patch",
                filePath,
                operation,
                targetFunc,
                newCode
            ).toString()
            json.decodeFromString<AstPreviewResult>(raw)
        }.getOrElse {
            AstPreviewResult(ok = false, message = it.message ?: "Ошибка AST")
        }
    }
}
