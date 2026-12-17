package com.example.engine.ai

import android.util.Base64
import com.example.core.model.GeminiModelOption
import com.example.core.model.LogEntry
import com.example.core.model.ProposedPatchPayload
import com.example.engine.python.PythonRuntimeManager
import com.example.engine.storage.ProjectStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AgentRunResult(
    val assistantReply: String,
    val toolTraces: List<String>,
    val proposedPatches: List<ProposedPatchPayload>,
    val errorMessage: String? = null
)

class GeminiAgentOrchestrator(
    private val storageManager: ProjectStorageManager,
    private val pythonManager: PythonRuntimeManager
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(55, TimeUnit.SECONDS)
        .build()

    private suspend fun executeCancellable(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        if (cont.isActive) cont.resume(resp.code to body)
                    }
                }
            })
        }

    suspend fun fetchAvailableModels(apiKey: String): Result<List<GeminiModelOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanKey = apiKey.trim()
                require(cleanKey.isNotEmpty()) { "Укажите Gemini API ключ" }
                val collected = linkedMapOf<String, GeminiModelOption>()
                var pageToken: String? = null
                var page = 0

                while (page < 6) {
                    val tokenPart = if (!pageToken.isNullOrBlank()) {
                        "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}"
                    } else {
                        ""
                    }
                    val url =
                        "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100$tokenPart&key=${URLEncoder.encode(cleanKey, "UTF-8")}"
                    val request = Request.Builder().url(url).get().build()
                    val (httpCode, bodyStr) = executeCancellable(request)
                    if (httpCode !in 200..299) {
                        error(extractApiError(bodyStr, httpCode))
                    }
                    val root = runCatching { json.parseToJsonElement(bodyStr).jsonObject }.getOrNull()
                        ?: error("Некорректный JSON-ответ Gemini API ($httpCode)")
                    val modelsArr = root["models"]?.jsonArray.orEmpty()
                    for (elem in modelsArr) {
                        val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
                        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (rawName.isBlank()) continue
                        val id = rawName.removePrefix("models/")
                        val methods = obj["supportedGenerationMethods"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                            .orEmpty()
                        if (methods.isNotEmpty() && "generateContent" !in methods) continue

                        val displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() } ?: id
                        val description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        collected[id] = GeminiModelOption(
                            id = id,
                            displayName = displayName,
                            description = description
                        )
                    }
                    pageToken = root["nextPageToken"]?.jsonPrimitive?.contentOrNull
                    if (pageToken.isNullOrBlank()) break
                    page++
                }

                collected.values.toList()
            }
        }

    suspend fun runConversationTurn(
        apiKey: String,
        model: String,
        projectDir: String,
        entryFile: String,
        historyItems: List<Triple<String, String, String>>, // ("user"|"model", text, attachmentPath)
        userPrompt: String,
        attachmentPath: String? = null,
        recentLogs: List<LogEntry>,
        onTrace: suspend (String) -> Unit
    ): AgentRunResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext AgentRunResult(
                assistantReply = "",
                toolTraces = emptyList(),
                proposedPatches = emptyList(),
                errorMessage = "Укажите ваш Gemini API-ключ в настройках AI Agent."
            )
        }

        val traces = mutableListOf<String>()
        val proposedPatches = mutableListOf<ProposedPatchPayload>()

        val contents = mutableListOf<JsonObject>()
        val rawTail = historyItems.takeLast(14).toMutableList()
        // Gemini API requires the first turn in contents to be 'user'
        while (rawTail.isNotEmpty() && rawTail.first().first != "user") {
            rawTail.removeAt(0)
        }
        val photoIndices = rawTail.mapIndexedNotNull { idx, item ->
            if (item.third.isNotBlank() && File(item.third).exists()) idx else null
        }.takeLast(2).toSet()

        // Normalize consecutive turns of the same role so user/model always alternate cleanly
        val normalizedPartsByTurn = mutableListOf<Pair<String, MutableList<JsonObject>>>()
        rawTail.forEachIndexed { idx, (rawRole, text, histPhotoPath) ->
            val role = if (rawRole == "user") "user" else "model"
            val includePhoto = idx in photoIndices
            val parts = mutableListOf<JsonObject>()
            if (includePhoto) {
                encodeFileBase64(histPhotoPath)?.let { (mime, b64) ->
                    parts.add(buildJsonObject {
                        put("inline_data", buildJsonObject {
                            put("mime_type", mime)
                            put("data", b64)
                        })
                    })
                }
            }
            if (text.isNotBlank()) {
                parts.add(buildJsonObject { put("text", text) })
            }
            if (parts.isNotEmpty()) {
                val last = normalizedPartsByTurn.lastOrNull()
                if (last != null && last.first == role) {
                    last.second.addAll(parts)
                } else {
                    normalizedPartsByTurn.add(role to parts)
                }
            }
        }

        val effectivePrompt = userPrompt.ifBlank {
            if (!attachmentPath.isNullOrBlank()) "Посмотри это изображение и помоги по проекту." else ""
        }
        val currentParts = mutableListOf<JsonObject>()
        if (!attachmentPath.isNullOrBlank()) {
            encodeFileBase64(attachmentPath)?.let { (mime, b64) ->
                currentParts.add(buildJsonObject {
                    put("inline_data", buildJsonObject {
                        put("mime_type", mime)
                        put("data", b64)
                    })
                })
            }
        }
        if (effectivePrompt.isNotBlank()) {
            currentParts.add(buildJsonObject { put("text", effectivePrompt) })
        }
        if (currentParts.isNotEmpty()) {
            val last = normalizedPartsByTurn.lastOrNull()
            if (last != null && last.first == "user") {
                last.second.addAll(currentParts)
            } else {
                normalizedPartsByTurn.add("user" to currentParts)
            }
        }

        normalizedPartsByTurn.forEach { (role, turnParts) ->
            contents.add(
                buildJsonObject {
                    put("role", role)
                    put("parts", JsonArray(turnParts))
                }
            )
        }

        val systemInstruction = buildSystemPrompt(projectDir, entryFile)
        val toolsArray = buildToolsDeclaration()

        val cleanModel = model.trim().removePrefix("models/").ifBlank { "gemini-2.5-flash" }
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=${URLEncoder.encode(apiKey.trim(), "UTF-8")}"

        var finalReply = ""
        var useToolsAndSystem = !cleanModel.startsWith("gemma", ignoreCase = true)
        var retriedPlainMode = false

        try {
            var step = 0
            while (step < 8) {
                onTrace(
                    if (step == 0) "Отправляю запрос в $cleanModel…"
                    else "Анализирую результаты ($cleanModel, шаг ${step + 1}/8)…"
                )

                val requestContents = if (useToolsAndSystem) {
                    JsonArray(contents)
                } else {
                    val patched = contents.toMutableList()
                    val firstUserIdx = patched.indexOfFirst {
                        it["role"]?.jsonPrimitive?.contentOrNull == "user"
                    }
                    if (firstUserIdx >= 0) {
                        val orig = patched[firstUserIdx]
                        val origParts = orig["parts"]?.jsonArray?.toList().orEmpty()
                        patched[firstUserIdx] = buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", "$systemInstruction\n\n---\n") })
                                origParts.forEach { add(it) }
                            })
                        }
                    }
                    JsonArray(patched)
                }

                val payload = buildJsonObject {
                    if (useToolsAndSystem) {
                        put("systemInstruction", buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", systemInstruction) })
                            })
                        })
                        put("tools", toolsArray)
                    }
                    put("contents", requestContents)
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.2)
                    })
                }.toString()

                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                val (httpCode, responseBody) = try {
                    executeCancellable(request)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (exc: Throwable) {
                    return@withContext AgentRunResult(
                        assistantReply = finalReply,
                        toolTraces = traces,
                        proposedPatches = proposedPatches,
                        errorMessage = "Ошибка сети или таймаут Gemini API ($cleanModel): ${exc.message ?: exc::class.simpleName}"
                    )
                }

                if (httpCode !in 200..299) {
                    val lowerErr = responseBody.lowercase()
                    val unsupportedTools = useToolsAndSystem && !retriedPlainMode && httpCode == 400 && (
                        lowerErr.contains("function calling") ||
                            lowerErr.contains("developer instruction") ||
                            lowerErr.contains("systeminstruction") ||
                            lowerErr.contains("tools")
                        )
                    if (unsupportedTools) {
                        useToolsAndSystem = false
                        retriedPlainMode = true
                        onTrace("Модель $cleanModel без tool-calling — повторяю в обычном режиме…")
                        continue
                    }
                    return@withContext AgentRunResult(
                        assistantReply = finalReply,
                        toolTraces = traces,
                        proposedPatches = proposedPatches,
                        errorMessage = extractApiError(responseBody, httpCode)
                    )
                }

                val root = runCatching { json.parseToJsonElement(responseBody).jsonObject }.getOrNull()
                    ?: return@withContext AgentRunResult(
                        assistantReply = finalReply,
                        toolTraces = traces,
                        proposedPatches = proposedPatches,
                        errorMessage = "Некорректный JSON-ответ Gemini API"
                    )

                val candidate = runCatching {
                    root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                }.getOrNull()
                    ?: return@withContext AgentRunResult(
                        assistantReply = finalReply,
                        toolTraces = traces,
                        proposedPatches = proposedPatches,
                        errorMessage = "Модель $cleanModel вернула пустой ответ (возможно, сработал фильтр безопасности)"
                    )

                val contentObj = runCatching { candidate["content"]?.jsonObject }.getOrNull() ?: break
                val parts = runCatching { contentObj["parts"]?.jsonArray }.getOrNull() ?: break
                contents.add(contentObj)

                val textParts = mutableListOf<String>()
                val functionCalls = mutableListOf<JsonObject>()
                for (part in parts) {
                    val obj = runCatching { part.jsonObject }.getOrNull() ?: continue
                    val isThought = obj["thought"]?.jsonPrimitive?.contentOrNull == "true"
                    if (!isThought) {
                        obj["text"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) textParts.add(it) }
                    }
                    runCatching { obj["functionCall"]?.jsonObject }.getOrNull()?.let { functionCalls.add(it) }
                }
                if (textParts.isNotEmpty()) {
                    finalReply = if (finalReply.isBlank()) {
                        textParts.joinToString("\n")
                    } else {
                        "$finalReply\n\n${textParts.joinToString("\n")}"
                    }
                }

                if (functionCalls.isEmpty()) {
                    return@withContext AgentRunResult(
                        assistantReply = finalReply.ifBlank { "Готово. Проверьте предложенные действия ниже." },
                        toolTraces = traces,
                        proposedPatches = proposedPatches
                    )
                }

                val functionResponses = mutableListOf<JsonObject>()
                for (call in functionCalls) {
                    val fnName = call["name"]?.jsonPrimitive?.contentOrNull ?: continue
                    onTrace("Выполняю инструмент: $fnName…")
                    val args = runCatching { call["args"]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())
                    val (resultObj, traceMsg, patchProposal) = executeToolCall(
                        fnName = fnName,
                        args = args,
                        projectDir = projectDir,
                        recentLogs = recentLogs
                    )
                    if (traceMsg != null) {
                        traces.add(traceMsg)
                        onTrace(traceMsg)
                    }
                    if (patchProposal != null) {
                        proposedPatches.add(patchProposal)
                    }
                    functionResponses.add(
                        buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                put("name", fnName)
                                put("response", resultObj)
                            })
                        }
                    )
                }

                contents.add(
                    buildJsonObject {
                        put("role", "user")
                        put("parts", JsonArray(functionResponses))
                    }
                )
                step++
            }

            AgentRunResult(
                assistantReply = finalReply.ifBlank { "Достигнут лимит шагов анализа (8). Уточните задачу или проверьте карточки правок." },
                toolTraces = traces,
                proposedPatches = proposedPatches
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AgentRunResult(
                assistantReply = finalReply,
                toolTraces = traces,
                proposedPatches = proposedPatches,
                errorMessage = "Ошибка обработки ответа Gemini ($cleanModel): ${t.message ?: t::class.simpleName}"
            )
        }
    }

    suspend fun applyApprovedPatch(
        projectDir: String,
        patch: ProposedPatchPayload
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (patch.actionType) {
                "ast_patch", "write_file", "create_file" -> {
                    require(patch.syntaxValid) {
                        "Невозможно применить: код не прошёл проверку синтаксиса (${patch.syntaxCheckMessage})"
                    }
                    val contentToWrite = patch.fullPatchedContent
                    if (patch.relativePath.endsWith(".py", ignoreCase = true)) {
                        val check = pythonManager.validatePythonSyntax(contentToWrite)
                        require(check.ok) { "Ошибка синтаксиса Python: ${check.error}" }
                    }
                    val written = storageManager.writeFileText(
                        projectDir = projectDir,
                        relativePath = patch.relativePath,
                        content = contentToWrite
                    ).getOrThrow()
                    "Изменения сохранены в ${written.name}"
                }
                "create_device_file" -> {
                    require(patch.syntaxValid) {
                        "Невозможно создать файл: ${patch.syntaxCheckMessage}"
                    }
                    val contentToWrite = patch.fullPatchedContent
                    if (patch.relativePath.endsWith(".py", ignoreCase = true)) {
                        val check = pythonManager.validatePythonSyntax(contentToWrite)
                        require(check.ok) { "Ошибка синтаксиса Python: ${check.error}" }
                    }
                    val created = storageManager.createNewFileOnly(
                        projectDir = projectDir,
                        pathOrRel = patch.relativePath,
                        content = contentToWrite
                    ).getOrThrow()
                    "Создан новый файл: ${created.absolutePath}"
                }
                "terminal_command" -> "Команда подготовлена к выполнению"
                else -> error("Неизвестный тип действия: ${patch.actionType}")
            }
        }
    }

    private suspend fun executeToolCall(
        fnName: String,
        args: JsonObject,
        projectDir: String,
        recentLogs: List<LogEntry>
    ): Triple<JsonObject, String?, ProposedPatchPayload?> {
        return when (fnName) {
            "list_files" -> {
                val files = storageManager.listAllRelativeFiles(projectDir, maxFiles = 200)
                val formatted = files.joinToString("\n") { item ->
                    if (item.isDirectory) "${item.relativePath}/" else "${item.relativePath} (${item.sizeBytes} B)"
                }
                Triple(
                    buildJsonObject { put("files", formatted.ifBlank { "(папка пуста)" }) },
                    "Просмотрел дерево файлов (${files.size})",
                    null
                )
            }
            "read_file" -> {
                val rel = args.str("relative_path")
                val res = storageManager.readFileText(projectDir, rel, maskSecrets = true)
                Triple(
                    buildJsonObject {
                        if (res.isSuccess) {
                            put("content", res.getOrThrow())
                        } else {
                            put("error", res.exceptionOrNull()?.message ?: "Не удалось прочитать файл")
                        }
                    },
                    "Прочитал $rel",
                    null
                )
            }
            "grep_project" -> {
                val q = args.str("query")
                val matches = storageManager.grepProject(projectDir, q)
                Triple(
                    buildJsonObject {
                        put("matches", if (matches.isEmpty()) "Совпадений не найдено" else matches.joinToString("\n"))
                    },
                    "Поиск по проекту: «$q» (${matches.size})",
                    null
                )
            }
            "read_recent_logs" -> {
                val limit = args["max_lines"]?.jsonPrimitive?.content?.toIntOrNull()?.coerceIn(10, 200) ?: 60
                val tail = recentLogs.takeLast(limit).joinToString("\n") { "[${it.level.tag}] ${it.message}" }
                Triple(
                    buildJsonObject { put("logs", tail.ifBlank { "Логи пока пусты." }) },
                    "Проверил последние логи (${recentLogs.takeLast(limit).size} строк)",
                    null
                )
            }
            "propose_ast_patch" -> {
                val rel = args.str("relative_path")
                val op = args.str("operation")
                val targetFunc = args.str("target_function")
                val newCode = args.str("new_code")
                val targetFile = runCatching { storageManager.resolveSafeFile(projectDir, rel) }.getOrNull()
                if (targetFile == null) {
                    return Triple(
                        buildJsonObject { put("error", "Недопустимый путь: $rel") },
                        "Ошибка пути в AST-патче: $rel",
                        null
                    )
                }
                val preview = pythonManager.previewAstPatch(
                    filePath = targetFile.absolutePath,
                    operation = op,
                    targetFunc = targetFunc,
                    newCode = newCode
                )
                val patch = ProposedPatchPayload(
                    actionType = "ast_patch",
                    relativePath = rel,
                    operation = op,
                    targetFunction = targetFunc,
                    beforeSnippet = preview.beforeSnippet,
                    afterSnippet = preview.afterSnippet,
                    fullPatchedContent = preview.fullPatchedText,
                    syntaxCheckMessage = preview.message,
                    syntaxValid = preview.ok
                )
                Triple(
                    buildJsonObject {
                        put("status", if (preview.ok) "queued_for_user_confirmation" else "syntax_error")
                        put("message", preview.message)
                    },
                    "Подготовил AST-патч для $rel ($op $targetFunc)",
                    patch
                )
            }
            "propose_create_file" -> {
                val pathArg = args.str("path").ifBlank { args.str("relative_path") }
                val content = args.str("content")
                val targetFile = runCatching {
                    storageManager.resolveSafeCreatableFile(projectDir, pathArg)
                }.getOrNull()
                if (targetFile == null) {
                    return Triple(
                        buildJsonObject { put("error", "Недопустимый путь для создания файла: $pathArg") },
                        "Ошибка пути при создании файла: $pathArg",
                        null
                    )
                }
                if (targetFile.exists()) {
                    return Triple(
                        buildJsonObject {
                            put(
                                "error",
                                "Файл уже существует: ${targetFile.absolutePath}. Для создания новых файлов запрещена перезапись или удаление; используйте propose_file_write или propose_ast_patch для редактирования внутри проекта."
                            )
                        },
                        "Файл уже существует: $pathArg",
                        null
                    )
                }
                val syntaxCheck = if (pathArg.endsWith(".py", ignoreCase = true)) {
                    pythonManager.validatePythonSyntax(content)
                } else {
                    null
                }
                val valid = syntaxCheck?.ok ?: true
                val checkMsg = when {
                    syntaxCheck == null -> "Новый файл готов к созданию на устройстве ✅"
                    syntaxCheck.ok -> "Новый Python-файл: синтаксис проверен ✅"
                    else -> "Ошибка синтаксиса Python: ${syntaxCheck.error}"
                }
                val patch = ProposedPatchPayload(
                    actionType = "create_device_file",
                    relativePath = pathArg,
                    operation = "create_only",
                    beforeSnippet = "",
                    afterSnippet = content.take(2500),
                    fullPatchedContent = content,
                    syntaxCheckMessage = checkMsg,
                    syntaxValid = valid
                )
                Triple(
                    buildJsonObject {
                        put("status", if (valid) "queued_for_user_confirmation" else "syntax_error")
                        put("target_path", targetFile.absolutePath)
                        put("message", checkMsg)
                    },
                    "Предложил создать новый файл: $pathArg",
                    patch
                )
            }
            "propose_file_write" -> {
                val rel = args.str("relative_path")
                val content = args.str("content")
                val targetFile = runCatching { storageManager.resolveSafeFile(projectDir, rel) }.getOrNull()
                if (targetFile == null) {
                    return Triple(
                        buildJsonObject { put("error", "Недопустимый путь: $rel") },
                        "Ошибка пути: $rel",
                        null
                    )
                }
                val existed = targetFile.exists()
                val before = if (existed) {
                    runCatching { targetFile.readText(Charsets.UTF_8).take(1500) }.getOrDefault("")
                } else {
                    ""
                }
                val syntaxCheck = if (rel.endsWith(".py", ignoreCase = true)) {
                    pythonManager.validatePythonSyntax(content)
                } else {
                    null
                }
                val valid = syntaxCheck?.ok ?: true
                val checkMsg = when {
                    syntaxCheck == null -> "Файл готов к записи ✅"
                    syntaxCheck.ok -> "Синтаксис Python проверен ✅"
                    else -> "Ошибка синтаксиса: ${syntaxCheck.error}"
                }
                val patch = ProposedPatchPayload(
                    actionType = if (existed) "write_file" else "create_file",
                    relativePath = rel,
                    operation = if (existed) "overwrite" else "create",
                    beforeSnippet = before,
                    afterSnippet = content.take(2500),
                    fullPatchedContent = content,
                    syntaxCheckMessage = checkMsg,
                    syntaxValid = valid
                )
                Triple(
                    buildJsonObject {
                        put("status", if (valid) "queued_for_user_confirmation" else "syntax_error")
                        put("message", checkMsg)
                    },
                    "Подготовил ${if (existed) "изменение" else "создание"} файла $rel",
                    patch
                )
            }
            "propose_terminal_command" -> {
                val command = args.str("command")
                if (isDestructiveCommand(command)) {
                    return Triple(
                        buildJsonObject {
                            put("error", "Удаление файлов через AI-агент отключено для защиты ваших данных.")
                        },
                        "Заблокирована команда удаления: $command",
                        null
                    )
                }
                val patch = ProposedPatchPayload(
                    actionType = "terminal_command",
                    terminalCommand = command,
                    syntaxCheckMessage = "Ожидает вашего подтверждения на запуск в терминале",
                    syntaxValid = command.isNotBlank()
                )
                Triple(
                    buildJsonObject { put("status", "queued_for_user_confirmation") },
                    "Предложил команду в терминал: $command",
                    patch
                )
            }
            else -> Triple(
                buildJsonObject { put("error", "Неизвестный инструмент: $fnName") },
                null,
                null
            )
        }
    }

    private fun isDestructiveCommand(command: String): Boolean {
        val lower = command.lowercase()
        return Regex("""(^|\s|;|&|\|)(rm|rmdir|unlink|shred)(\s|$)""").containsMatchIn(lower) ||
            lower.contains("os.remove") ||
            lower.contains("os.unlink") ||
            lower.contains("shutil.rmtree") ||
            lower.contains(".unlink(")
    }

    private fun encodeFileBase64(path: String): Pair<String, String>? {
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() > 8_000_000L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        return mime to Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content ?: ""

    private fun extractApiError(body: String, code: Int): String {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val msg = obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            "Gemini API ($code): ${msg ?: body.take(200)}"
        }.getOrElse { "Gemini API HTTP $code" }
    }

    private fun buildSystemPrompt(projectDir: String, entryFile: String): String = """
        Ты — TeleM AI Agent, встроенный инженер-ассистент внутри Android-приложения TeleM - Host.
        Ты работаешь с живой папкой Telegram-бота:
        - Папка проекта: $projectDir
        - Главный запускаемый файл: $entryFile

        Твои строгие правила:
        1. Сначала ВСЕГДА изучи нужные файлы и структуру проекта с помощью инструментов чтения (`list_files`, `read_file`, `grep_project`, `read_recent_logs`). Если пользователь прикрепил фото или скриншот — внимательно проанализируй его.
        2. НИКОГДА не утверждай, что файл уже создан или изменён — ты только предлагаешь действия через `propose_create_file`, `propose_ast_patch`, `propose_file_write` или `propose_terminal_command`. Пользователь сам нажмёт «Подтвердить» на карточке.
        3. Для создания НОВЫХ файлов на устройстве (как внутри папки проекта, так и по пути на хранилище вроде /storage/emulated/0/...) используй `propose_create_file` — он безопасен и никогда не перезаписывает и не удаляет существующие файлы.
        4. Для точечного изменения существующих Python-функций (особенно в крупных файлах) предпочитай `propose_ast_patch` (`replace_function`, `insert_function_after`, `append_function`) — он сохраняет остальной файл нетронутым и проверяет AST/синтаксис.
        5. УДАЛЕНИЕ файлов и папок СТРОГО ЗАПРЕЩЕНО (инструментов удаления нет, и команды удаления блокируются).
        6. Пиши чистый, лаконичный код без заглушек. Отвечай кратко и по делу на русском языке.
    """.trimIndent()

    private fun buildToolsDeclaration(): JsonArray = buildJsonArray {
        add(buildJsonObject {
            put("functionDeclarations", buildJsonArray {
                add(funcDecl("list_files", "Показать дерево всех файлов в рабочей папке бота", emptyMap()))
                add(funcDecl(
                    "read_file",
                    "Прочитать содержимое файла проекта по относительному пути",
                    mapOf("relative_path" to ("STRING" to "Относительный путь к файлу, например handlers/start.py"))
                ))
                add(funcDecl(
                    "grep_project",
                    "Найти строку или имя функции по всему проекту",
                    mapOf("query" to ("STRING" to "Искомая подстрока"))
                ))
                add(funcDecl(
                    "read_recent_logs",
                    "Прочитать последние строки живых логов stdout/stderr бота",
                    mapOf("max_lines" to ("INTEGER" to "Количество последних строк (10..200)"))
                ))
                add(funcDecl(
                    "propose_create_file",
                    "Предложить пользователю создать НОВЫЙ файл на устройстве (в папке проекта или на хранилище, без перезаписи и удаления)",
                    mapOf(
                        "path" to ("STRING" to "Относительный путь в проекте (напр. handlers/info.py) или путь в /storage/emulated/0/..."),
                        "content" to ("STRING" to "Полное содержимое создаваемого файла")
                    )
                ))
                add(funcDecl(
                    "propose_ast_patch",
                    "Предложить пользователю AST-изменение функции в .py файле на подтверждение",
                    mapOf(
                        "relative_path" to ("STRING" to "Путь к .py файлу"),
                        "operation" to ("STRING" to "replace_function | insert_function_after | append_function"),
                        "target_function" to ("STRING" to "Имя целевой функции (пусто для append_function)"),
                        "new_code" to ("STRING" to "Полный чистый код новой или заменяющей функции с декораторами")
                    )
                ))
                add(funcDecl(
                    "propose_file_write",
                    "Предложить пользователю обновить существующий файл проекта (требует подтверждения)",
                    mapOf(
                        "relative_path" to ("STRING" to "Относительный путь к файлу проекта"),
                        "content" to ("STRING" to "Полное содержимое файла")
                    )
                ))
                add(funcDecl(
                    "propose_terminal_command",
                    "Предложить пользователю выполнить безопасную команду в терминале (например pip install; удаление запрещено)",
                    mapOf("command" to ("STRING" to "Команда для терминала"))
                ))
            })
        })
    }

    private fun funcDecl(
        name: String,
        description: String,
        params: Map<String, Pair<String, String>>
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        if (params.isNotEmpty()) {
            put("parameters", buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    params.forEach { (pName, typeAndDesc) ->
                        put(pName, buildJsonObject {
                            put("type", typeAndDesc.first)
                            put("description", typeAndDesc.second)
                        })
                    }
                })
                put("required", buildJsonArray {
                    params.keys.forEach { add(JsonPrimitive(it)) }
                })
            })
        }
    }
}
