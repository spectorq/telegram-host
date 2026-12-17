package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BotRunState
import com.example.core.model.EngineMode
import com.example.core.model.ProjectFileItem
import com.example.data.db.BotProfileEntity
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
fun ProjectsAndFilesScreen(
    bots: List<BotProfileEntity>,
    activeBot: BotProfileEntity?,
    botRunState: BotRunState,
    liveFiles: List<ProjectFileItem>,
    browseSubPath: String,
    filePreview: Pair<String, String>?,
    isZipBusy: Boolean,
    showEditorDialog: Boolean,
    editingBot: BotProfileEntity?,
    pickedDirectoryPath: String?,
    onDismissEditor: () -> Unit,
    onOpenNewBot: () -> Unit,
    onOpenEditBot: (BotProfileEntity) -> Unit,
    onSelectBot: (Long) -> Unit,
    onDeleteBot: (Long) -> Unit,
    onSaveBot: (
        id: Long?,
        name: String,
        dir: String,
        entryFile: String,
        arguments: String,
        engineMode: EngineMode,
        autoRestart: Boolean,
        envText: String
    ) -> Unit,
    onRequestPickFolder: () -> Unit,
    onFindEntryCandidates: suspend (String) -> List<String>,
    onRefreshLiveFiles: (String) -> Unit,
    onOpenFile: (ProjectFileItem) -> Unit,
    onCloseFilePreview: () -> Unit,
    onExportZip: (shareAfter: Boolean) -> Unit,
    onRequestImportZip: () -> Unit,
    formatEnvLines: (String) -> String
) {
    var showRunningZipWarning by remember { mutableStateOf(false) }
    var pendingZipShare by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Проекты и Файлы",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TeleMColors.TextPrimary
                    )
                    Text(
                        text = "Живые папки без копирования • как в Termux",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                }
                Button(
                    onClick = onOpenNewBot,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TeleMColors.AmberPrimary,
                        contentColor = TeleMColors.OnAmberDark
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_bot_button")
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Добавить", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (bots.isEmpty()) {
            item {
                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            AppIcons.Folder,
                            contentDescription = null,
                            tint = TeleMColors.AmberPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Пока нет подключённых папок",
                            style = MaterialTheme.typography.titleMedium,
                            color = TeleMColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Укажите папку с ботом (например /storage/emulated/0/Aa/mybot) и имя главного .py файла — файлы будут читаться и меняться прямо на месте.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(bots, key = { it.id }) { bot ->
                val selected = bot.id == activeBot?.id
                GlassSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (selected) TeleMColors.AmberPrimary else TeleMColors.CardBorder,
                    onClick = { onSelectBot(bot.id) },
                    testTag = "bot_card_${bot.id}"
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = bot.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TeleMColors.TextPrimary
                                    )
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(TeleMColors.AmberPrimary.copy(alpha = 0.2f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Активный",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TeleMColors.AmberPrimary
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Скрипт: ${bot.entryFile}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = TeleMColors.AmberBright
                                )
                                Text(
                                    text = bot.projectDir,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                                    color = TeleMColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { onOpenEditBot(bot) },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Изм.", color = TeleMColors.AmberPrimary)
                            }
                            IconButton(onClick = { onDeleteBot(bot.id) }) {
                                Icon(
                                    AppIcons.Delete,
                                    contentDescription = "Удалить профиль",
                                    tint = TeleMColors.ErrorRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ZIP Export / Import bar for active project
        if (activeBot != null) {
            item {
                GlassSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = TeleMColors.CardBorderWarm
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Архив папки проекта (ZIP)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TeleMColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (isZipBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = TeleMColors.AmberPrimary
                                )
                            }
                        }
                        Text(
                            text = "Упаковывает все .py, .env, .db и .db-wal из живой папки в Download/TeleM-Host/",
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (botRunState == BotRunState.RUNNING) {
                                        pendingZipShare = false
                                        showRunningZipWarning = true
                                    } else {
                                        onExportZip(false)
                                    }
                                },
                                enabled = !isZipBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TeleMColors.AmberPrimary,
                                    contentColor = TeleMColors.OnAmberDark
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("download_zip_button")
                            ) {
                                Icon(AppIcons.DownloadZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Скачать ZIP", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (botRunState == BotRunState.RUNNING) {
                                        pendingZipShare = true
                                        showRunningZipWarning = true
                                    } else {
                                        onExportZip(true)
                                    }
                                },
                                enabled = !isZipBusy,
                                border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Отправить", color = TeleMColors.TextPrimary)
                            }
                        }
                        OutlinedButton(
                            onClick = onRequestImportZip,
                            enabled = !isZipBusy,
                            border = BorderStroke(1.dp, TeleMColors.CardBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("unpack_zip_button")
                        ) {
                            Icon(
                                AppIcons.UploadZip,
                                contentDescription = null,
                                tint = TeleMColors.AmberPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Распаковать ZIP прямо в папку проекта", color = TeleMColors.TextPrimary)
                        }
                    }
                }
            }

            // Live Folder Explorer
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Живые файлы на диске",
                            style = MaterialTheme.typography.titleMedium,
                            color = TeleMColors.TextPrimary
                        )
                        Text(
                            text = if (browseSubPath.isBlank()) activeBot.projectDir else "${activeBot.projectDir}/$browseSubPath",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                            color = TeleMColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (browseSubPath.isNotBlank()) {
                        TextButton(
                            onClick = {
                                val parent = File(browseSubPath).parent ?: ""
                                onRefreshLiveFiles(parent)
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("↑ Вверх", color = TeleMColors.AmberPrimary)
                        }
                    }
                    IconButton(onClick = { onRefreshLiveFiles(browseSubPath) }) {
                        Icon(AppIcons.Refresh, contentDescription = "Обновить", tint = TeleMColors.AmberPrimary)
                    }
                }
            }

            if (liveFiles.isEmpty()) {
                item {
                    GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Файлы не видны (проверьте разрешение «Доступ ко всем файлам» в Настройках или путь к папке).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(liveFiles, key = { it.absolutePath }) { item ->
                    GlassSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        onClick = { onOpenFile(item) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (item.isDirectory) AppIcons.Folder else AppIcons.FileCode,
                                contentDescription = null,
                                tint = if (item.isDirectory) TeleMColors.AmberPrimary else TeleMColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (item.isDirectory) "${item.name}/" else item.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                                color = TeleMColors.TextPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!item.isDirectory) {
                                Text(
                                    text = formatFileSize(item.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TeleMColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRunningZipWarning) {
        AlertDialog(
            onDismissRequest = { showRunningZipWarning = false },
            containerColor = TeleMColors.CardSurfaceElevated,
            title = { Text("Бот сейчас запущен", color = TeleMColors.TextPrimary) },
            text = {
                Text(
                    "Если бот прямо сейчас активно пишет в SQLite (.db / .db-wal), архив лучше делать после остановки. Всё равно упаковать текущее состояние?",
                    color = TeleMColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRunningZipWarning = false
                        onExportZip(pendingZipShare)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TeleMColors.AmberPrimary,
                        contentColor = TeleMColors.OnAmberDark
                    )
                ) {
                    Text("Скачать ZIP")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRunningZipWarning = false }) {
                    Text("Отмена", color = TeleMColors.TextSecondary)
                }
            }
        )
    }

    if (filePreview != null) {
        AlertDialog(
            onDismissRequest = onCloseFilePreview,
            containerColor = TeleMColors.CardSurface,
            title = {
                Text(
                    text = filePreview.first,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                    color = TeleMColors.AmberBright
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TeleMColors.ObsidianBg)
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = filePreview.second,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = MonoFontFamily,
                            fontSize = 11.5.sp
                        ),
                        color = TeleMColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseFilePreview) {
                    Text("Закрыть", color = TeleMColors.AmberPrimary)
                }
            }
        )
    }

    if (showEditorDialog) {
        BotEditorDialog(
            editingBot = editingBot,
            pickedDirectoryPath = pickedDirectoryPath,
            formatEnvLines = formatEnvLines,
            onRequestPickFolder = onRequestPickFolder,
            onFindEntryCandidates = onFindEntryCandidates,
            onDismiss = onDismissEditor,
            onSave = onSaveBot
        )
    }
}

@Composable
private fun BotEditorDialog(
    editingBot: BotProfileEntity?,
    pickedDirectoryPath: String?,
    formatEnvLines: (String) -> String,
    onRequestPickFolder: () -> Unit,
    onFindEntryCandidates: suspend (String) -> List<String>,
    onDismiss: () -> Unit,
    onSave: (
        id: Long?,
        name: String,
        dir: String,
        entryFile: String,
        arguments: String,
        engineMode: EngineMode,
        autoRestart: Boolean,
        envText: String
    ) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember(editingBot) { mutableStateOf(editingBot?.name ?: "") }
    var dirPath by remember(editingBot) { mutableStateOf(editingBot?.projectDir ?: "/storage/emulated/0/Aa/") }
    var entryFile by remember(editingBot) { mutableStateOf(editingBot?.entryFile ?: "") }
    var arguments by remember(editingBot) { mutableStateOf(editingBot?.arguments ?: "") }
    var engineMode by remember(editingBot) { mutableStateOf(editingBot?.engineMode ?: EngineMode.EMBEDDED_PYTHON) }
    var autoRestart by remember(editingBot) { mutableStateOf(editingBot?.autoRestart ?: true) }
    var envText by remember(editingBot) {
        mutableStateOf(editingBot?.let { formatEnvLines(it.envVarsJson) } ?: "")
    }
    var candidates by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(pickedDirectoryPath) {
        if (!pickedDirectoryPath.isNullOrBlank()) {
            dirPath = pickedDirectoryPath
            if (name.isBlank()) name = File(pickedDirectoryPath).name
            candidates = onFindEntryCandidates(pickedDirectoryPath)
        }
    }

    LaunchedEffect(dirPath) {
        if (File(dirPath).isDirectory) {
            candidates = onFindEntryCandidates(dirPath)
        }
    }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TeleMColors.AmberPrimary,
        unfocusedBorderColor = TeleMColors.CardBorder,
        focusedTextColor = TeleMColors.TextPrimary,
        unfocusedTextColor = TeleMColors.TextPrimary,
        focusedLabelColor = TeleMColors.AmberPrimary,
        unfocusedLabelColor = TeleMColors.TextSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TeleMColors.CardSurfaceElevated,
        title = {
            Text(
                text = if (editingBot == null) "Подключить папку бота" else "Редактировать проект",
                color = TeleMColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название проекта") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dirPath,
                    onValueChange = { dirPath = it },
                    label = { Text("Живая папка на устройстве") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestPickFolder,
                        border = BorderStroke(1.dp, TeleMColors.AmberPrimary.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Выбрать папку", color = TeleMColors.AmberPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch { candidates = onFindEntryCandidates(dirPath) }
                        },
                        border = BorderStroke(1.dp, TeleMColors.CardBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Сканировать", color = TeleMColors.TextPrimary)
                    }
                }
                OutlinedTextField(
                    value = entryFile,
                    onValueChange = { entryFile = it },
                    label = { Text("Главный файл (любое имя .py)") },
                    placeholder = { Text("Например: app.py или src/start.py") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_file_input")
                )
                if (candidates.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidates.forEach { file ->
                            FilterChip(
                                selected = entryFile == file,
                                onClick = { entryFile = file },
                                label = { Text(file, fontFamily = MonoFontFamily, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                                    selectedLabelColor = TeleMColors.AmberBright
                                )
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = arguments,
                    onValueChange = { arguments = it },
                    label = { Text("Аргументы запуска (необяз.)") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Автоперезапуск при сбое", color = TeleMColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = autoRestart,
                        onCheckedChange = { autoRestart = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = TeleMColors.OnAmberDark, checkedTrackColor = TeleMColors.AmberPrimary)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EngineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = engineMode == mode,
                            onClick = { engineMode = mode },
                            label = { Text(mode.shortTag, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                                selectedLabelColor = TeleMColors.AmberBright
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = envText,
                    onValueChange = { envText = it },
                    label = { Text("Переменные окружения (KEY=VALUE)") },
                    placeholder = { Text("BOT_TOKEN=123456:ABC...") },
                    minLines = 2,
                    maxLines = 4,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (dirPath.isNotBlank() && entryFile.isNotBlank()) {
                        onSave(editingBot?.id, name, dirPath, entryFile, arguments, engineMode, autoRestart, envText)
                        onDismiss()
                    }
                },
                enabled = dirPath.isNotBlank() && entryFile.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TeleMColors.AmberPrimary,
                    contentColor = TeleMColors.OnAmberDark
                )
            ) {
                Text("Сохранить", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = TeleMColors.TextSecondary)
            }
        }
    )
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}
