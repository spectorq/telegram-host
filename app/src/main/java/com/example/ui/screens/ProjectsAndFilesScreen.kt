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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.ui.components.BotEditorDialog
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors
import java.io.File
import java.util.Locale

private enum class ProjectWorkspaceTab(val label: String) {
    FILES("Файлы проекта"),
    ARCHIVE("Архив (ZIP)")
}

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
    var botPendingDelete by remember { mutableStateOf<BotProfileEntity?>(null) }
    var workspaceTab by remember(activeBot?.id) { mutableStateOf(ProjectWorkspaceTab.FILES) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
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
                        text = "Раздельные рабочие области • без копирования",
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
                            text = "Пока нет подключённых проектов",
                            style = MaterialTheme.typography.titleMedium,
                            color = TeleMColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Укажите папку с ботом (например /storage/emulated/0/Aa/mybot) и имя главного .py файла — каждый проект будет открываться в своём отдельном разделе.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            // 1. Project Section Tabs: each project has its own isolated section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Разделы проектов (${bots.size})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TeleMColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        bots.forEachIndexed { index, bot ->
                            val isSelected = bot.id == activeBot?.id
                            val isBotRunning = isSelected && (
                                botRunState == BotRunState.RUNNING ||
                                    botRunState == BotRunState.RESTARTING
                                )
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) TeleMColors.AmberPrimary.copy(alpha = 0.2f)
                                        else TeleMColors.CardSurface
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) TeleMColors.AmberPrimary else TeleMColors.CardBorder,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("bot_section_tab_${bot.id}")
                                    .clickable { onSelectBot(bot.id) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isBotRunning -> TeleMColors.OnlineGreen
                                                isSelected -> TeleMColors.AmberPrimary
                                                else -> TeleMColors.TextMuted
                                            }
                                        )
                                )
                                Text(
                                    text = "${index + 1}. ${bot.name}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) TeleMColors.AmberBright else TeleMColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 2. Selected Project Workspace Summary Card
            if (activeBot != null) {
                item {
                    GlassSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = TeleMColors.AmberPrimary.copy(alpha = 0.7f),
                        testTag = "bot_card_${activeBot.id}"
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = activeBot.name,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = TeleMColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(TeleMColors.AmberPrimary.copy(alpha = 0.18f))
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = activeBot.engineMode.shortTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TeleMColors.AmberBright
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Скрипт: ${activeBot.entryFile}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = TeleMColors.AmberBright
                                    )
                                    Text(
                                        text = activeBot.projectDir,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp
                                        ),
                                        color = TeleMColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { onOpenEditBot(activeBot) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("edit_bot_button")
                                ) {
                                    Text("Изм.", color = TeleMColors.AmberPrimary, fontWeight = FontWeight.SemiBold)
                                }
                                IconButton(
                                    onClick = { botPendingDelete = activeBot },
                                    modifier = Modifier.testTag("delete_bot_button")
                                ) {
                                    Icon(
                                        AppIcons.Delete,
                                        contentDescription = "Убрать проект из списка",
                                        tint = TeleMColors.ErrorRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Sub-section switcher inside selected project (Files vs ZIP)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(TeleMColors.CardSurface)
                            .border(1.dp, TeleMColors.CardBorder, RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProjectWorkspaceTab.entries.forEach { tab ->
                            val selected = workspaceTab == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (selected) TeleMColors.AmberPrimary.copy(alpha = 0.2f)
                                        else TeleMColors.CardSurface
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) TeleMColors.AmberPrimary else TeleMColors.CardBorder.copy(alpha = 0.35f),
                                        RoundedCornerShape(11.dp)
                                    )
                                    .testTag("workspace_tab_${tab.name.lowercase()}")
                                    .clickable { workspaceTab = tab },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) TeleMColors.AmberBright else TeleMColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                when (workspaceTab) {
                    ProjectWorkspaceTab.FILES -> {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Файлы раздела «${activeBot.name}»",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TeleMColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (browseSubPath.isBlank()) activeBot.projectDir
                                        else "${activeBot.projectDir}/$browseSubPath",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp
                                        ),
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
                                    Icon(
                                        AppIcons.Refresh,
                                        contentDescription = "Обновить",
                                        tint = TeleMColors.AmberPrimary
                                    )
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

                    ProjectWorkspaceTab.ARCHIVE -> {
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
                                            text = "ZIP для «${activeBot.name}»",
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
                                        text = "Упаковывает или распаковывает файлы только в папку этого проекта:\n${activeBot.projectDir}",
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
                                        Text(
                                            text = "Распаковать ZIP в «${activeBot.name}»",
                                            color = TeleMColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Delete confirmation dialog (removes profile from TeleM - Host only; files stay untouched)
    val toDelete = botPendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { botPendingDelete = null },
            containerColor = TeleMColors.CardSurfaceElevated,
            title = {
                Text(
                    text = "Убрать проект из списка?",
                    color = TeleMColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Проект «${toDelete.name}» будет убран только из TeleM - Host.\n\nФайлы и папка (${toDelete.projectDir}) на устройстве останутся полностью нетронутыми.",
                    color = TeleMColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = toDelete.id
                        botPendingDelete = null
                        onDeleteBot(id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TeleMColors.ErrorRed,
                        contentColor = TeleMColors.TextPrimary
                    ),
                    modifier = Modifier.testTag("confirm_delete_bot_button")
                ) {
                    Text("Убрать", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { botPendingDelete = null }) {
                    Text("Отмена", color = TeleMColors.TextSecondary)
                }
            }
        )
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

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}
