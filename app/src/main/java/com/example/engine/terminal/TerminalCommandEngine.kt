package com.example.engine.terminal

import com.example.engine.python.PythonRuntimeManager
import com.example.engine.storage.ProjectStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class TerminalResult {
    data class Output(val text: String, val newWorkingDir: String? = null) : TerminalResult()
    data object ClearScreen : TerminalResult()
    data object TriggerZipExport : TerminalResult()
}

class TerminalCommandEngine(
    private val pythonManager: PythonRuntimeManager,
    private val storageManager: ProjectStorageManager
) {

    suspend fun execute(
        rawInput: String,
        workingDir: String
    ): TerminalResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return@withContext TerminalResult.Output("")

        val cwdFile = File(workingDir).takeIf { it.exists() && it.isDirectory }
            ?: android.os.Environment.getExternalStorageDirectory()
        val effectiveDir = cwdFile.absolutePath

        // 1. Multiline Heredoc: python/python3 << 'EOF' ... EOF or cat << 'EOF' [> file] ... EOF
        parseHeredoc(trimmed)?.let { heredoc ->
            return@withContext handleHeredoc(heredoc, effectiveDir)
        }

        val firstLine = trimmed.lines().first().trim()
        val tokens = tokenizeShellArgs(firstLine)
        if (tokens.isEmpty()) return@withContext TerminalResult.Output("")
        val cmd = tokens[0].lowercase()

        when (cmd) {
            "clear", "cls" -> TerminalResult.ClearScreen
            "zip-export", "zip" -> TerminalResult.TriggerZipExport
            "help", "?" -> TerminalResult.Output(helpText())
            "pwd" -> TerminalResult.Output(effectiveDir)
            "cd" -> {
                val targetArg = tokens.getOrNull(1) ?: android.os.Environment.getExternalStorageDirectory().absolutePath
                val target = resolveDir(effectiveDir, targetArg)
                if (target.exists() && target.isDirectory) {
                    TerminalResult.Output("cwd -> ${target.canonicalPath}", newWorkingDir = target.canonicalPath)
                } else {
                    TerminalResult.Output("cd: каталог не найден: $targetArg")
                }
            }
            "ls", "dir" -> {
                val showAll = tokens.any { it.startsWith("-") && it.contains("a") }
                val targetArg = tokens.drop(1).firstOrNull { !it.startsWith("-") }
                val targetDir = if (targetArg == null) File(effectiveDir) else resolveDir(effectiveDir, targetArg)
                if (!targetDir.exists() || !targetDir.isDirectory) {
                    TerminalResult.Output("ls: нет такого каталога: ${targetDir.path}")
                } else {
                    val entries = targetDir.listFiles()
                        ?.filter { showAll || !it.name.startsWith(".") }
                        ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                        .orEmpty()
                    if (entries.isEmpty()) {
                        TerminalResult.Output("(пустая папка)")
                    } else {
                        val listing = entries.joinToString("\n") { f ->
                            if (f.isDirectory) "📁 ${f.name}/" else "📄 ${f.name.padEnd(28)} ${formatBytes(f.length())}"
                        }
                        TerminalResult.Output(listing)
                    }
                }
            }
            "cat" -> {
                val targetArg = tokens.getOrNull(1)
                    ?: return@withContext TerminalResult.Output("Использование: cat <файл>")
                val file = resolveDir(effectiveDir, targetArg)
                if (!file.exists() || !file.isFile) {
                    TerminalResult.Output("cat: файл не найден: $targetArg")
                } else if (file.length() > 256_000L) {
                    TerminalResult.Output("cat: файл слишком большой (${formatBytes(file.length())})")
                } else {
                    TerminalResult.Output(file.readText(Charsets.UTF_8))
                }
            }
            "mkdir" -> {
                val arg = tokens.getOrNull(1)
                    ?: return@withContext TerminalResult.Output("Использование: mkdir <папка>")
                val dir = resolveDir(effectiveDir, arg)
                if (dir.mkdirs() || dir.isDirectory) {
                    TerminalResult.Output("✓ Каталог готов: ${dir.name}")
                } else {
                    TerminalResult.Output("✗ Не удалось создать каталог: $arg")
                }
            }
            "touch" -> {
                val arg = tokens.getOrNull(1)
                    ?: return@withContext TerminalResult.Output("Использование: touch <файл>")
                val file = resolveDir(effectiveDir, arg)
                file.parentFile?.mkdirs()
                if (file.createNewFile() || file.exists()) {
                    TerminalResult.Output("✓ Файл готов: ${file.name}")
                } else {
                    TerminalResult.Output("✗ Не удалось создать файл: $arg")
                }
            }
            "rm" -> {
                val arg = tokens.drop(1).firstOrNull { !it.startsWith("-") }
                    ?: return@withContext TerminalResult.Output("Использование: rm <файл>")
                val file = resolveDir(effectiveDir, arg)
                if (!file.exists()) {
                    TerminalResult.Output("rm: файл не найден: $arg")
                } else if (file.isDirectory) {
                    TerminalResult.Output("rm: используйте удаление папок аккуратно (каталог не удалён: $arg)")
                } else if (file.delete()) {
                    TerminalResult.Output("✓ Удалено: ${file.name}")
                } else {
                    TerminalResult.Output("✗ Не удалось удалить: $arg")
                }
            }
            "pip", "pip3" -> handlePip(tokens.drop(1), effectiveDir)
            "python", "python3" -> handlePython(tokens.drop(1), effectiveDir)
            else -> TerminalResult.Output(
                "Неизвестная команда: $cmd\nВведите `help` для списка доступных команд (pip, python << 'EOF', ls, cd, cat, zip-export)."
            )
        }
    }

    private fun handlePip(args: List<String>, effectiveDir: String): TerminalResult {
        if (args.isEmpty()) {
            return TerminalResult.Output("Использование:\n  pip list | pip freeze\n  pip install <пакет> | pip install -r requirements.txt\n  pip install /path/to/file.whl\n  pip install --upgrade <пакет>\n  pip uninstall <пакет>")
        }
        return when (args[0].lowercase()) {
            "list" -> {
                val pkgs = pythonManager.listInstalledPackages()
                if (pkgs.isEmpty()) {
                    TerminalResult.Output("Не удалось получить список пакетов Python.")
                } else {
                    val out = pkgs.joinToString("\n") { "${it.name.padEnd(26)} ${it.version}" }
                    TerminalResult.Output("Установленные пакеты (${pkgs.size}):\n$out")
                }
            }
            "freeze" -> {
                val pkgs = pythonManager.listInstalledPackages()
                if (pkgs.isEmpty()) {
                    TerminalResult.Output("Не удалось получить список пакетов Python.")
                } else {
                    TerminalResult.Output(pkgs.joinToString("\n") { "${it.name}==${it.version}" })
                }
            }
            "install" -> {
                val upgrade = args.any { it == "--upgrade" || it == "-U" }
                val specs = mutableListOf<String>()
                var i = 1
                while (i < args.size) {
                    val token = args[i]
                    when {
                        token == "-r" || token == "--requirement" -> {
                            val reqPath = args.getOrNull(i + 1)
                                ?: return TerminalResult.Output("Укажите файл после -r, например: pip install -r requirements.txt")
                            val reqFile = resolveDir(effectiveDir, reqPath)
                            if (!reqFile.exists() || !reqFile.isFile) {
                                return TerminalResult.Output("Файл зависимостей не найден: $reqPath")
                            }
                            reqFile.readLines(Charsets.UTF_8).forEach { rawLine ->
                                val clean = rawLine.substringBefore('#').trim()
                                if (clean.isNotEmpty() && !clean.startsWith("-")) {
                                    specs.add(clean)
                                }
                            }
                            i += 2
                            continue
                        }
                        token.startsWith("-") -> { /* skip flag */ }
                        token.endsWith(".whl", ignoreCase = true) -> {
                            val localWhl = resolveDir(effectiveDir, token)
                            specs.add(if (localWhl.exists()) localWhl.absolutePath else token)
                        }
                        else -> specs.add(token)
                    }
                    i++
                }
                if (specs.isEmpty()) {
                    TerminalResult.Output("Укажите пакет или -r requirements.txt")
                } else {
                    val results = specs.map { spec ->
                        pythonManager.installPurePythonPackage(spec, upgrade)
                    }
                    TerminalResult.Output(results.joinToString("\n\n"))
                }
            }
            "uninstall", "remove" -> {
                val targets = args.drop(1).filter { !it.startsWith("-") }
                if (targets.isEmpty()) {
                    TerminalResult.Output("Укажите имя пакета для удаления.")
                } else {
                    val results = targets.map { pythonManager.uninstallPackage(it) }
                    TerminalResult.Output(results.joinToString("\n"))
                }
            }
            else -> TerminalResult.Output("Неподдерживаемая подкоманда pip: ${args[0]}")
        }
    }

    private fun handlePython(args: List<String>, effectiveDir: String): TerminalResult {
        if (args.isEmpty() || args[0] == "--version" || args[0] == "-V") {
            return TerminalResult.Output("Python 3.11 (Chaquopy Embedded • TeleM - Host)")
        }
        if (args[0] == "-c") {
            val code = args.drop(1).joinToString(" ")
            val out = pythonManager.executePythonSnippet(code, effectiveDir)
            return TerminalResult.Output(out.ifBlank { "(выполнено без вывода)" })
        }
        if (args[0] == "-m") {
            val modName = args.getOrNull(1)
                ?: return TerminalResult.Output("Использование: python -m <модуль> [аргументы]")
            if (modName == "pip") {
                return handlePip(args.drop(2), effectiveDir)
            }
            val out = pythonManager.executePythonModule(modName, args.drop(2), effectiveDir)
            return TerminalResult.Output(out.ifBlank { "(модуль завершён без вывода)" })
        }
        val scriptPath = args[0]
        val file = resolveDir(effectiveDir, scriptPath)
        if (!file.exists() || !file.isFile) {
            return TerminalResult.Output("python: файл не найден: $scriptPath")
        }
        val code = file.readText(Charsets.UTF_8)
        val out = pythonManager.executePythonSnippet(code, effectiveDir)
        return TerminalResult.Output(out.ifBlank { "(скрипт завершён без вывода)" })
    }

    private data class HeredocCommand(
        val header: String,
        val body: String
    )

    private fun parseHeredoc(fullText: String): HeredocCommand? {
        val lines = fullText.lines()
        if (lines.size < 2) return null
        val first = lines[0]
        val match = Regex("""<<\s*['"]?([A-Za-z0-9_]+)['"]?""").find(first) ?: return null
        val delimiter = match.groupValues[1]
        val endIdx = lines.indexOfLast { it.trim() == delimiter }
        if (endIdx <= 0) return null
        val body = lines.subList(1, endIdx).joinToString("\n")
        return HeredocCommand(header = first, body = body)
    }

    private fun handleHeredoc(heredoc: HeredocCommand, effectiveDir: String): TerminalResult {
        val headerLower = heredoc.header.trim().lowercase()
        return when {
            headerLower.startsWith("python") -> {
                val out = pythonManager.executePythonSnippet(heredoc.body, effectiveDir)
                TerminalResult.Output(out.ifBlank { "✓ Python heredoc выполнен (без вывода)." })
            }
            headerLower.startsWith("cat") -> {
                val appendMatch = Regex(""">>\s*([^\s]+)$""").find(heredoc.header.trim())
                val writeMatch = Regex(""">\s*([^\s]+)$""").find(heredoc.header.trim())
                when {
                    appendMatch != null -> {
                        val rel = appendMatch.groupValues[1].trim('\'', '"')
                        val target = resolveDir(effectiveDir, rel)
                        target.parentFile?.mkdirs()
                        target.appendText(heredoc.body + "\n", Charsets.UTF_8)
                        TerminalResult.Output("✓ Дописано в $rel (${heredoc.body.length} симв.)")
                    }
                    writeMatch != null -> {
                        val rel = writeMatch.groupValues[1].trim('\'', '"')
                        val target = resolveDir(effectiveDir, rel)
                        target.parentFile?.mkdirs()
                        target.writeText(heredoc.body + "\n", Charsets.UTF_8)
                        TerminalResult.Output("✓ Записано в $rel (${heredoc.body.length} симв.)")
                    }
                    else -> TerminalResult.Output(heredoc.body)
                }
            }
            else -> TerminalResult.Output("Неизвестный обработчик heredoc: ${heredoc.header}")
        }
    }

    private fun resolveDir(baseDir: String, arg: String): File {
        val f = File(arg)
        return if (f.isAbsolute) f.canonicalFile else File(baseDir, arg).canonicalFile
    }

    private fun tokenizeShellArgs(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '"' && !inSingle -> inDouble = !inDouble
                c.isWhitespace() && !inSingle && !inDouble -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(c)
            }
            i++
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }

    private fun helpText(): String = """
        Команды TeleM Terminal:
        • pip list | pip freeze | pip install <пакет> | pip install -r requirements.txt | pip install ./file.whl | pip uninstall <пакет>
        • python --version | python -c "код" | python -m <модуль> | python <script.py>
        • Многострочный heredoc:
          python << 'EOF'
            ...ваш код или AST-патчер...
          EOF
        • cat << 'EOF' > file.py ... EOF
        • ls [-a] | cd <папка> | pwd | cat <файл> | mkdir <папка> | touch <файл> | rm <файл>
        • zip-export — упаковать всю текущую папку проекта в ZIP
        • clear — очистить экран
    """.trimIndent()
}
