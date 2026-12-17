package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.HostSettings
import com.example.engine.termux.TermuxBridgeManager
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors

@Composable
fun SettingsScreen(
    settings: HostSettings,
    hasAllFilesAccess: Boolean,
    isBatteryOptimizedIgnored: Boolean,
    termuxInstalled: Boolean,
    hasTermuxPermission: Boolean,
    maskedGeminiKey: String,
    onRequestAllFilesAccess: () -> Unit,
    onRequestIgnoreBatteryOpt: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenTermuxApp: () -> Unit,
    onToggleWakeLock: (Boolean) -> Unit,
    onChangeMaxRetries: (Int) -> Unit,
    onOpenAiAgentSettings: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Настройки и Живучесть",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = TeleMColors.TextPrimary
            )
        }

        // Permissions & Live Storage
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Доступ к живой папке (/storage/emulated/0/...)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TeleMColors.TextPrimary
                    )
                    Text(
                        text = if (hasAllFilesAccess) {
                            "Разрешение «Доступ ко всем файлам» активно ✅ — Python работает прямо в выбранной папке."
                        } else {
                            "Требуется доступ ко всем файлам, чтобы бот и SQLite WAL работали в выбранной папке без копирования."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasAllFilesAccess) TeleMColors.OnlineGreen else TeleMColors.WarningGold
                    )
                    if (!hasAllFilesAccess) {
                        Button(
                            onClick = onRequestAllFilesAccess,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TeleMColors.AmberPrimary,
                                contentColor = TeleMColors.OnAmberDark
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("grant_all_files_button")
                        ) {
                            Text("Выдать доступ к файлам", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Termux Bridge Status & Setup
        item {
            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Termux Bridge (aiogram 3 и C/Rust пакеты)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TeleMColors.TextPrimary
                    )
                    Text(
                        text = when {
                            !termuxInstalled -> "Termux не установлен на устройстве."
                            !hasTermuxPermission -> "Termux установлен ✅ Нужно выдать разрешение RUN_COMMAND."
                            else -> "Termux готов ✅ Доступ RUN_COMMAND выдан."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            !termuxInstalled -> TeleMColors.TextSecondary
                            !hasTermuxPermission -> TeleMColors.WarningGold
                            else -> TeleMColors.OnlineGreen
                        }
                    )
                    if (termuxInstalled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hasTermuxPermission) {
                                Button(
                                    onClick = onRequestTermuxPermission,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TeleMColors.AmberPrimary,
                                        contentColor = TeleMColors.OnAmberDark
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Выдать RUN_COMMAND", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(TermuxBridgeManager.TERMUX_SETUP_ONE_LINER))
                                    onShowMessage("Команда настройки скопирована — вставьте в Termux")
                                    onOpenTermuxApp()
                                },
                                border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Настроить Termux", color = TeleMColors.AmberPrimary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Background survival (Universal Android)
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
                    Text(
                        text = "Защита от выгрузки системой (Android)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TeleMColors.AmberPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Удерживать CPU (Partial WakeLock)", color = TeleMColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Не даёт процессору засыпать во время polling-цикла", color = TeleMColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = settings.keepWakeLock,
                            onCheckedChange = onToggleWakeLock,
                            colors = SwitchDefaults.colors(checkedThumbColor = TeleMColors.OnAmberDark, checkedTrackColor = TeleMColors.AmberPrimary)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Попыток автоперезапуска при сбое", color = TeleMColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Текущее значение: ${settings.maxRestartRetries}", color = TeleMColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onChangeMaxRetries((settings.maxRestartRetries - 1).coerceAtLeast(0)) },
                                border = BorderStroke(1.dp, TeleMColors.CardBorder),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("-", color = TeleMColors.TextPrimary)
                            }
                            OutlinedButton(
                                onClick = { onChangeMaxRetries((settings.maxRestartRetries + 1).coerceAtMost(20)) },
                                border = BorderStroke(1.dp, TeleMColors.CardBorder),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("+", color = TeleMColors.AmberPrimary)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRequestIgnoreBatteryOpt,
                        border = BorderStroke(
                            1.dp,
                            if (isBatteryOptimizedIgnored) TeleMColors.OnlineGreen else TeleMColors.AmberPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("battery_opt_button")
                    ) {
                        Text(
                            text = if (isBatteryOptimizedIgnored) {
                                "Оптимизация батареи отключена ✅"
                            } else {
                                "Отключить экономию батареи для TeleM - Host"
                            },
                            color = if (isBatteryOptimizedIgnored) TeleMColors.OnlineGreen else TeleMColors.AmberPrimary
                        )
                    }

                    Text(
                        text = "Совет для любых Android-устройств (Samsung, Xiaomi, Pixel, OPPO/Realme и др.):\n1) Откройте список недавних приложений и закрепите TeleM - Host («Замок» / «Блокировка»).\n2) В настройках системы → Приложения → TeleM - Host → Батарея выберите «Без ограничений» и разрешите фоновую работу / автозапуск.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                }
            }
        }

        // Gemini AI Agent API Key shortcut
        item {
            GlassSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenAiAgentSettings
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.SparkGemini,
                        contentDescription = null,
                        tint = TeleMColors.AmberPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TeleM AI Agent • Gemini API", style = MaterialTheme.typography.titleSmall, color = TeleMColors.TextPrimary)
                        Text(
                            text = "Ключ: $maskedGeminiKey • Модель: ${settings.selectedGeminiModel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary
                        )
                    }
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = TeleMColors.TextSecondary)
                }
            }
        }

        // Optional Optimization Snippets (non-blocking)
        item {
            val walSnippet = """
                PRAGMA journal_mode=WAL;
                PRAGMA synchronous=NORMAL;
                PRAGMA busy_timeout=5000;
                PRAGMA cache_size=-4000;
                PRAGMA temp_store=MEMORY;
                PRAGMA foreign_keys=ON;
            """.trimIndent()
            val gcSnippet = "import gc\ngc.set_threshold(250, 5, 5)"

            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Шаблоны оптимизации (по желанию)",
                        style = MaterialTheme.typography.titleSmall,
                        color = TeleMColors.TextPrimary
                    )
                    Text(
                        text = "Необязательные сниппеты для снижения нагрузки SQLite и RAM на смартфоне:",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                    Text(
                        text = walSnippet,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                        color = TeleMColors.AmberBright
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(walSnippet))
                                onShowMessage("SQLite PRAGMA скопированы")
                            },
                            border = BorderStroke(1.dp, TeleMColors.CardBorder),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Копировать WAL", color = TeleMColors.TextPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(gcSnippet))
                                onShowMessage("gc.set_threshold скопирован")
                            },
                            border = BorderStroke(1.dp, TeleMColors.CardBorder),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Копировать GC", color = TeleMColors.TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
