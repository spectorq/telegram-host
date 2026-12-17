package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.core.model.PythonPackageInfo
import com.example.ui.TerminalBlock
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors

@Composable
fun TerminalScreen(
    workingDir: String,
    blocks: List<TerminalBlock>,
    isBusy: Boolean,
    installedPackages: List<PythonPackageInfo>,
    onRunCommand: (String) -> Unit,
    onRefreshPackages: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var showPackagesDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(blocks.size) {
        if (blocks.isNotEmpty()) {
            listState.animateScrollToItem(blocks.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Терминал",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TeleMColors.TextPrimary
                )
                Text(
                    text = workingDir,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                    color = TeleMColors.AmberBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = {
                    onRefreshPackages()
                    showPackagesDialog = true
                },
                border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("terminal_packages_button")
            ) {
                Text("Пакеты (pip)", color = TeleMColors.AmberPrimary, fontSize = 12.sp)
            }
        }

        // Quick command chips
        val quickCommands = listOf(
            "pip list" to "pip list",
            "pip install " to "pip install ",
            "pip -U" to "pip install --upgrade ",
            "ls" to "ls",
            "python --version" to "python --version",
            "heredoc" to "python << 'EOF'\nimport os\nprint('cwd:', os.getcwd())\nEOF",
            "zip-export" to "zip-export",
            "clear" to "clear"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCommands.forEach { (label, cmd) ->
                AssistChip(
                    onClick = {
                        if (cmd.endsWith(" ") || cmd.contains("\n")) {
                            input = cmd
                        } else {
                            onRunCommand(cmd)
                        }
                    },
                    label = { Text(label, fontFamily = MonoFontFamily, fontSize = 11.5.sp) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = TeleMColors.CardSurfaceElevated,
                        labelColor = TeleMColors.TextPrimary
                    ),
                    border = BorderStroke(1.dp, TeleMColors.CardBorder)
                )
            }
        }

        // Terminal output surface
        GlassSurfaceCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            cornerRadius = 18.dp,
            borderColor = TeleMColors.CardBorder
        ) {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TeleMColors.ObsidianBg.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(blocks, key = { it.id }) { block ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "[${block.prompt}]$ ${block.command}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = TeleMColors.AmberPrimary
                            )
                            if (block.output.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = block.output,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = if (block.isError) TeleMColors.ErrorRed else TeleMColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Input box supporting multiline heredoc paste
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        "Введите команду или вставьте python << 'EOF' ... EOF",
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp
                    )
                },
                minLines = 1,
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = MonoFontFamily,
                    color = TeleMColors.TextPrimary
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TeleMColors.AmberPrimary,
                    unfocusedBorderColor = TeleMColors.CardBorder,
                    focusedContainerColor = TeleMColors.CardSurface,
                    unfocusedContainerColor = TeleMColors.CardSurface
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input")
            )

            Surface(
                modifier = Modifier
                    .size(52.dp)
                    .testTag("terminal_run_button"),
                shape = RoundedCornerShape(16.dp),
                color = TeleMColors.AmberPrimary,
                onClick = {
                    if (input.isNotBlank() && !isBusy) {
                        val toRun = input
                        input = ""
                        onRunCommand(toRun)
                    }
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = TeleMColors.OnAmberDark
                        )
                    } else {
                        Icon(
                            AppIcons.Send,
                            contentDescription = "Выполнить",
                            tint = TeleMColors.OnAmberDark,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }

    if (showPackagesDialog) {
        AlertDialog(
            onDismissRequest = { showPackagesDialog = false },
            containerColor = TeleMColors.CardSurfaceElevated,
            title = {
                Text(
                    "Установленные пакеты (${installedPackages.size})",
                    color = TeleMColors.TextPrimary
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TeleMColors.ObsidianBg)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(installedPackages) { pkg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                pkg.name,
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                color = TeleMColors.TextPrimary
                            )
                            Text(
                                pkg.version,
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                color = TeleMColors.AmberPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPackagesDialog = false }) {
                    Text("Закрыть", color = TeleMColors.AmberPrimary)
                }
            }
        )
    }
}
