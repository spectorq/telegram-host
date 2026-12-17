package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.EngineMode
import com.example.data.db.BotProfileEntity
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BotEditorDialog(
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
