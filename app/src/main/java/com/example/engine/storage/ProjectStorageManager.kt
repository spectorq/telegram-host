package com.example.engine.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.example.core.model.ProjectFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectStorageManager(private val context: Context) {

    fun resolveTreeUriToPath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            when {
                docId.startsWith("raw:") -> docId.removePrefix("raw:")
                docId.contains(":") -> {
                    val parts = docId.split(":", limit = 2)
                    val volume = parts[0]
                    val rel = parts.getOrElse(1) { "" }
                    val base = if (volume.equals("primary", ignoreCase = true)) {
                        Environment.getExternalStorageDirectory().absolutePath
                    } else {
                        "/storage/$volume"
                    }
                    if (rel.isEmpty()) base else "$base/$rel"
                }
                else -> null
            }
        }.getOrNull()
    }

    fun hasAllFilesPermission(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    suspend fun listDirectory(dirPath: String, subPath: String = ""): List<ProjectFileItem> =
        withContext(Dispatchers.IO) {
            val root = File(dirPath)
            val target = if (subPath.isBlank()) root else File(root, subPath)
            if (!target.exists() || !target.isDirectory) return@withContext emptyList()
            val rootCanonical = root.canonicalPath
            val children = target.listFiles()?.toList().orEmpty()
            children
                .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                .map { file ->
                    val rel = file.canonicalPath.removePrefix(rootCanonical).trimStart(File.separatorChar)
                    ProjectFileItem(
                        name = file.name,
                        relativePath = rel.ifBlank { file.name },
                        absolutePath = file.absolutePath,
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isDirectory) 0L else file.length(),
                        lastModifiedMillis = file.lastModified()
                    )
                }
        }

    suspend fun listAllRelativeFiles(
        dirPath: String,
        maxFiles: Int = 400,
        includeHidden: Boolean = false
    ): List<ProjectFileItem> = withContext(Dispatchers.IO) {
        val root = File(dirPath)
        if (!root.exists() || !root.isDirectory) return@withContext emptyList()
        val rootCanonical = root.canonicalPath
        val result = mutableListOf<ProjectFileItem>()
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty() && result.size < maxFiles) {
            val current = stack.removeFirst()
            val children = current.listFiles()?.sortedBy { it.name.lowercase() } ?: continue
            for (child in children) {
                if (child.name == "__pycache__" || child.name == ".git" || child.name == ".venv") continue
                if (!includeHidden && child.name.startsWith(".") && child.name != ".env") continue
                val rel = child.canonicalPath.removePrefix(rootCanonical).trimStart(File.separatorChar)
                result.add(
                    ProjectFileItem(
                        name = child.name,
                        relativePath = rel,
                        absolutePath = child.absolutePath,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isDirectory) 0L else child.length(),
                        lastModifiedMillis = child.lastModified()
                    )
                )
                if (child.isDirectory) {
                    stack.addLast(child)
                }
                if (result.size >= maxFiles) break
            }
        }
        result
    }

    suspend fun findPythonEntryCandidates(dirPath: String): List<String> = withContext(Dispatchers.IO) {
        val files = listAllRelativeFiles(dirPath, maxFiles = 250)
        files.filter { !it.isDirectory && it.name.endsWith(".py", ignoreCase = true) }
            .sortedWith(compareBy<ProjectFileItem>({ it.relativePath.count { ch -> ch == '/' } }, { it.relativePath }))
            .take(18)
            .map { it.relativePath }
    }

    suspend fun readFileText(
        projectDir: String,
        relativePath: String,
        maskSecrets: Boolean = false,
        maxChars: Int = 60_000
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val target = resolveSafeFile(projectDir, relativePath)
            require(target.exists() && target.isFile) { "Файл не найден: $relativePath" }
            val text = target.readText(Charsets.UTF_8)
            val truncated = if (text.length > maxChars) {
                text.take(maxChars) + "\n\n[... обрезано, всего ${text.length} символов ...]"
            } else {
                text
            }
            if (maskSecrets && target.name.startsWith(".env")) {
                maskDotEnvContent(truncated)
            } else {
                truncated
            }
        }
    }

    suspend fun writeFileText(
        projectDir: String,
        relativePath: String,
        content: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = resolveSafeFile(projectDir, relativePath)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
            target
        }
    }

    suspend fun createNewFileOnly(
        projectDir: String,
        pathOrRel: String,
        content: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = resolveSafeCreatableFile(projectDir, pathOrRel)
            require(!target.exists()) {
                "Файл уже существует: ${target.absolutePath}. Создание новых файлов не перезаписывает и не удаляет существующие данные."
            }
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
            target
        }
    }

    fun resolveSafeCreatableFile(projectDir: String, pathOrRel: String): File {
        val clean = pathOrRel.trim()
        require(clean.isNotEmpty()) { "Путь к файлу не может быть пустым" }
        val projectRoot = File(projectDir).canonicalFile
        val candidate = if (File(clean).isAbsolute) {
            File(clean).canonicalFile
        } else {
            File(projectRoot, clean).canonicalFile
        }
        val extRoot = Environment.getExternalStorageDirectory().canonicalFile
        val appRoot = context.filesDir.canonicalFile
        val inProject = candidate.path == projectRoot.path || candidate.path.startsWith(projectRoot.path + File.separator)
        val inExternal = candidate.path == extRoot.path || candidate.path.startsWith(extRoot.path + File.separator)
        val inAppFiles = candidate.path == appRoot.path || candidate.path.startsWith(appRoot.path + File.separator)
        require(inProject || inExternal || inAppFiles) {
            "Создание файлов разрешено только в папке проекта или на пользовательском хранилище устройства"
        }
        return candidate
    }

    suspend fun saveChatPhotoFromUri(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "ai_attachments").apply { mkdirs() }
            val outFile = File(dir, "img_${System.currentTimeMillis()}.jpg")

            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / sample > 1600) {
                sample *= 2
            }
            val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: error("Не удалось прочитать изображение")

            val finalBitmap = if (maxOf(bitmap.width, bitmap.height) > 1600) {
                val scale = 1600f / maxOf(bitmap.width, bitmap.height)
                val scaled = android.graphics.Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== bitmap) bitmap.recycle()
                scaled
            } else {
                bitmap
            }

            FileOutputStream(outFile).use { fos ->
                finalBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, fos)
            }
            finalBitmap.recycle()
            outFile
        }
    }

    suspend fun grepProject(
        projectDir: String,
        query: String,
        maxMatches: Int = 40
    ): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val files = listAllRelativeFiles(projectDir, maxFiles = 300)
        val hits = mutableListOf<String>()
        val allowedExt = setOf("py", "txt", "json", "yaml", "yml", "toml", "ini", "md", "sh")
        for (item in files) {
            if (item.isDirectory || item.sizeBytes > 512_000L) continue
            val ext = item.name.substringAfterLast('.', "").lowercase()
            if (ext !in allowedExt && item.name != ".env") continue
            val lines = runCatching { File(item.absolutePath).readLines(Charsets.UTF_8) }.getOrNull() ?: continue
            lines.forEachIndexed { idx, raw ->
                if (raw.contains(query, ignoreCase = true)) {
                    val safeLine = if (item.name.startsWith(".env")) maskEnvLine(raw) else raw
                    hits.add("${item.relativePath}:${idx + 1}: ${safeLine.trim().take(160)}")
                    if (hits.size >= maxMatches) return@withContext hits
                }
            }
        }
        hits
    }

    suspend fun exportProjectToZip(
        projectDir: String,
        botName: String,
        excludeCaches: Boolean = true
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceDir = File(projectDir)
            require(sourceDir.exists() && sourceDir.isDirectory) {
                "Папка проекта не найдена: $projectDir"
            }

            val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val exportDir = File(downloadsRoot, "TeleM-Host").apply {
                if (!exists()) mkdirs()
            }
            val fallbackDir = if (exportDir.canWrite()) {
                exportDir
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "TeleM-Host").apply { mkdirs() }
            }

            val safeName = botName.trim()
                .replace(Regex("[^A-Za-zА-Яа-я0-9._-]"), "_")
                .ifBlank { sourceDir.name }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outZip = File(fallbackDir, "${safeName}_$stamp.zip")

            val sourceRootCanonical = sourceDir.canonicalPath
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                val stack = ArrayDeque<File>()
                stack.addLast(sourceDir)
                val buffer = ByteArray(16 * 1024)
                while (stack.isNotEmpty()) {
                    val current = stack.removeFirst()
                    val children = current.listFiles() ?: continue
                    for (child in children) {
                        if (excludeCaches && (child.name == "__pycache__" || child.name == ".git" || child.name == ".venv")) {
                            continue
                        }
                        if (child.canonicalPath == outZip.canonicalPath) continue
                        val rel = child.canonicalPath
                            .removePrefix(sourceRootCanonical)
                            .trimStart(File.separatorChar)
                            .replace(File.separatorChar, '/')
                        if (rel.isEmpty()) continue
                        if (child.isDirectory) {
                            zos.putNextEntry(ZipEntry("$rel/"))
                            zos.closeEntry()
                            stack.addLast(child)
                        } else {
                            zos.putNextEntry(ZipEntry(rel))
                            BufferedInputStream(FileInputStream(child)).use { bis ->
                                var read: Int
                                while (bis.read(buffer).also { read = it } != -1) {
                                    zos.write(buffer, 0, read)
                                }
                            }
                            zos.closeEntry()
                        }
                    }
                }
            }
            outZip
        }
    }

    suspend fun importZipIntoDirectory(
        zipUri: Uri,
        targetProjectDir: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val destRoot = File(targetProjectDir).apply { mkdirs() }
            val destCanonical = destRoot.canonicalPath
            var extractedCount = 0
            context.contentResolver.openInputStream(zipUri)?.use { rawStream ->
                ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(destRoot, entry.name)
                        val outCanonical = outFile.canonicalPath
                        if (!outCanonical.startsWith(destCanonical + File.separator) && outCanonical != destCanonical) {
                            throw SecurityException("Небезопасный путь в архиве: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                var read: Int
                                while (zis.read(buffer).also { read = it } != -1) {
                                    bos.write(buffer, 0, read)
                                }
                            }
                            extractedCount++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Не удалось открыть выбранный ZIP-файл")
            extractedCount
        }
    }

    fun resolveSafeFile(projectDir: String, relativeOrAbsPath: String): File {
        val root = File(projectDir).canonicalFile
        val candidate = if (File(relativeOrAbsPath).isAbsolute) {
            File(relativeOrAbsPath).canonicalFile
        } else {
            File(root, relativeOrAbsPath).canonicalFile
        }
        require(
            candidate.path == root.path ||
                candidate.path.startsWith(root.path + File.separator)
        ) {
            "Доступ за пределы папки проекта запрещён"
        }
        return candidate
    }

    private fun maskDotEnvContent(raw: String): String {
        return raw.lines().joinToString("\n") { maskEnvLine(it) }
    }

    private fun maskEnvLine(line: String): String {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) return line
        val idx = line.indexOf('=')
        val key = line.substring(0, idx)
        val value = line.substring(idx + 1).trim()
        val masked = if (value.length <= 6) "••••" else "${value.take(3)}••••${value.takeLast(2)}"
        return "$key=$masked"
    }
}
