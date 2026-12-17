package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.LogEntry
import com.example.core.model.LogLevel
import com.example.core.model.TelemetrySnapshot
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MonitorLogsScreen(
    logs: List<LogEntry>,
    telemetry: TelemetrySnapshot,
    showTermuxSwitchBanner: Boolean,
    onSwitchToTermux: () -> Unit,
    onClearLogs: () -> Unit,
    onShareLogs: () -> Unit,
    onRestartBot: () -> Unit,
    onExplainErrorsInAi: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var filterLevel by remember { mutableStateOf<LogLevel?>(null) }
    var autoScroll by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filtered = remember(logs, search, filterLevel) {
        logs.filter { entry ->
            (filterLevel == null || entry.level == filterLevel) &&
                (search.isBlank() || entry.message.contains(search, ignoreCase = true))
        }
    }

    LaunchedEffect(filtered.size, autoScroll) {
        if (autoScroll && filtered.isNotEmpty()) {
            listState.scrollToItem(filtered.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Мониторинг и Логи",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TeleMColors.TextPrimary
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "CPU %.0f%% • RAM %.0f MB • Трафик %.1f MB",
                        telemetry.cpuPercent,
                        telemetry.ramMb,
                        telemetry.trafficSessionMb
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TeleMColors.AmberPrimary
                )
            }
            IconButton(onClick = onRestartBot) {
                Icon(AppIcons.Refresh, contentDescription = "Перезапустить бота", tint = TeleMColors.AmberPrimary)
            }
            IconButton(onClick = onShareLogs) {
                Icon(AppIcons.ContentCopy, contentDescription = "Экспорт логов", tint = TeleMColors.TextPrimary)
            }
            IconButton(onClick = onClearLogs) {
                Icon(AppIcons.Delete, contentDescription = "Очистить логи", tint = TeleMColors.ErrorRed)
            }
        }

        // Search + AI Explain button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск по логам…", fontSize = 13.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TeleMColors.AmberPrimary,
                    unfocusedBorderColor = TeleMColors.CardBorder,
                    focusedTextColor = TeleMColors.TextPrimary,
                    unfocusedTextColor = TeleMColors.TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onExplainErrorsInAi,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TeleMColors.AmberPrimary.copy(alpha = 0.2f),
                    contentColor = TeleMColors.AmberBright
                ),
                border = BorderStroke(1.dp, TeleMColors.AmberPrimary.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("explain_error_ai_button")
            ) {
                Icon(AppIcons.SparkGemini, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("В AI", fontWeight = FontWeight.Bold)
            }
        }

        // Level filter chips + Auto-scroll toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = filterLevel == null,
                onClick = { filterLevel = null },
                label = { Text("Все (${logs.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                    selectedLabelColor = TeleMColors.AmberBright
                )
            )
            LogLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = filterLevel == lvl,
                    onClick = { filterLevel = if (filterLevel == lvl) null else lvl },
                    label = { Text(lvl.tag) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = TeleMColors.AmberBright
                    )
                )
            }
            OutlinedButton(
                onClick = { autoScroll = !autoScroll },
                border = BorderStroke(1.dp, if (autoScroll) TeleMColors.OnlineGreen else TeleMColors.CardBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    if (autoScroll) "Автоскролл ВКЛ" else "Пауза",
                    fontSize = 11.sp,
                    color = if (autoScroll) TeleMColors.OnlineGreen else TeleMColors.TextSecondary
                )
            }
        }

        if (showTermuxSwitchBanner) {
            GlassSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                borderColor = TeleMColors.AmberPrimary.copy(alpha = 0.65f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Нужен aiogram 3 / C-модули (BaseMiddleware, msgspec, uvloop)?",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TeleMColors.AmberBright
                    )
                    Text(
                        text = "Встроенный Python поддерживает aiogram 2.x. Для aiogram 3.x и бинарных пакетов переключите проект на движок Termux.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                    Button(
                        onClick = onSwitchToTermux,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TeleMColors.AmberPrimary,
                            contentColor = TeleMColors.OnAmberDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("switch_to_termux_banner_button")
                    ) {
                        Text("Переключить на Termux и запустить", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        GlassSurfaceCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            cornerRadius = 18.dp
        ) {
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Логи пока пусты",
                        style = MaterialTheme.typography.titleMedium,
                        color = TeleMColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Запустите бота на главном экране — вывод stdout и stderr появится здесь в реальном времени.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                }
            } else {
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(TeleMColors.ObsidianBg.copy(alpha = 0.72f)),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered, key = { it.id }) { entry ->
                            val color = when (entry.level) {
                                LogLevel.ERR -> TeleMColors.ErrorRed
                                LogLevel.WARN -> TeleMColors.WarningGold
                                LogLevel.INFO -> TeleMColors.TextPrimary
                            }
                            Text(
                                text = "${timeFmt.format(Date(entry.timestampMillis))} [${entry.level.tag}] ${entry.message}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                ),
                                color = color
                            )
                        }
                    }
                }
            }
        }
    }
}
