package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AiChatRole
import com.example.core.model.GeminiModelOption
import com.example.core.model.PatchStatus
import com.example.core.model.ProposedPatchPayload
import com.example.data.db.AiChatMessageEntity
import com.example.data.db.AiChatSessionEntity
import com.example.data.db.BotProfileEntity
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.TeleMAmbientBackground
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AiAgentScreen(
    activeBot: BotProfileEntity?,
    sessions: List<AiChatSessionEntity>,
    activeSessionId: Long?,
    messages: List<AiChatMessageEntity>,
    isThinking: Boolean,
    liveTrace: String,
    selectedModel: String,
    maskedApiKey: String,
    availableModels: List<GeminiModelOption>,
    isFetchingModels: Boolean,
    modelFetchError: String?,
    pendingPhotoPath: String?,
    decodePatch: (String) -> ProposedPatchPayload?,
    onClose: () -> Unit,
    onCreateSession: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onSaveGeminiConfig: (plainApiKey: String?, model: String) -> Unit,
    onFetchModels: (candidateKey: String?) -> Unit,
    onPickPhoto: () -> Unit,
    onClearPendingPhoto: () -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelThinking: () -> Unit,
    onApprovePatch: (AiChatMessageEntity, restartAfter: Boolean) -> Unit,
    onRejectPatch: (AiChatMessageEntity) -> Unit
) {
    BackHandler(onBack = onClose)

    var promptText by remember { mutableStateOf("") }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isThinking) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    TeleMAmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("ai_agent_back_button")) {
                    Icon(AppIcons.Close, contentDescription = "Закрыть AI Agent", tint = TeleMColors.TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "TeleM AI Agent",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TeleMColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(TeleMColors.AmberPrimary)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "Codex",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = TeleMColors.OnAmberDark
                            )
                        }
                    }
                    Text(
                        text = if (activeBot != null) {
                            "${activeBot.name} • $selectedModel"
                        } else {
                            "Модель: $selectedModel"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { showApiKeyDialog = true },
                    border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ai_api_key_button")
                ) {
                    Text(
                        text = if (maskedApiKey == "Не задан") "API ключ" else "Ключ / Модель",
                        color = TeleMColors.AmberPrimary,
                        fontSize = 12.sp
                    )
                }
            }

            // Persistent Chat Session Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = false,
                    onClick = onCreateSession,
                    label = { Text("+ Новый чат", color = TeleMColors.AmberBright) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = TeleMColors.AmberPrimary.copy(alpha = 0.14f)
                    )
                )
                sessions.forEach { session ->
                    FilterChip(
                        selected = session.id == activeSessionId,
                        onClick = { onSelectSession(session.id) },
                        label = {
                            Text(
                                session.title.take(22),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = if (sessions.size > 1) {
                            {
                                Icon(
                                    AppIcons.Close,
                                    contentDescription = "Удалить чат",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .let { mod ->
                                            mod
                                        }
                                )
                            }
                        } else {
                            null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TeleMColors.AmberPrimary.copy(alpha = 0.24f),
                            selectedLabelColor = TeleMColors.AmberBright
                        )
                    )
                }
            }

            // Messages timeline
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "Готов к работе с проектом",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TeleMColors.AmberBright
                                )
                                Text(
                                    "Ассистент анализирует файлы проекта, логи и прикреплённые фото/скриншоты, умеет создавать новые файлы на устройстве и менять код СТРОГО после вашего подтверждения (удаление файлов запрещено).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TeleMColors.TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        when (msg.role) {
                            AiChatRole.USER -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth(0.86f)
                                            .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                                            .background(TeleMColors.AmberPrimary.copy(alpha = 0.22f))
                                            .border(
                                                1.dp,
                                                TeleMColors.AmberPrimary.copy(alpha = 0.45f),
                                                RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
                                            )
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (msg.attachmentPath.isNotBlank()) {
                                            LocalPhotoThumbnail(
                                                path = msg.attachmentPath,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(170.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                            )
                                        }
                                        SelectionContainer {
                                            Text(
                                                text = msg.content,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TeleMColors.TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                            AiChatRole.TOOL_TRACE -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(TeleMColors.CardSurface)
                                        .border(1.dp, TeleMColors.CardBorder, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp
                                        ),
                                        color = TeleMColors.TextSecondary
                                    )
                                }
                            }
                            AiChatRole.ASSISTANT -> {
                                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                    MarkdownMessageContent(
                                        rawText = msg.content,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp)
                                    )
                                }
                            }
                            AiChatRole.PROPOSED_PATCH -> {
                                val payload = decodePatch(msg.patchPayloadJson)
                                ProposedPatchApprovalCard(
                                    title = msg.content,
                                    status = msg.patchStatus,
                                    payload = payload,
                                    onApprove = { restart -> onApprovePatch(msg, restart) },
                                    onReject = { onRejectPatch(msg) }
                                )
                            }
                        }
                    }
                }

                if (isThinking) {
                    item {
                        GlassSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = TeleMColors.AmberPrimary.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = TeleMColors.AmberPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = liveTrace.ifBlank { "Анализирую проект…" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TeleMColors.AmberBright,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancelThinking,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("ai_cancel_button")
                                ) {
                                    Text(
                                        text = "Стоп",
                                        color = TeleMColors.ErrorRed,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Delete session shortcut if multiple exist
            if (activeSessionId != null && sessions.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { onDeleteSession(activeSessionId) },
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Удалить текущий чат", color = TeleMColors.TextMuted, fontSize = 11.sp)
                    }
                }
            }

            // Pending photo attachment preview
            if (!pendingPhotoPath.isNullOrBlank()) {
                GlassSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = TeleMColors.AmberPrimary.copy(alpha = 0.5f),
                    cornerRadius = 14.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LocalPhotoThumbnail(
                            path = pendingPhotoPath,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Фото прикреплено",
                                style = MaterialTheme.typography.labelLarge,
                                color = TeleMColors.AmberBright
                            )
                            Text(
                                text = File(pendingPhotoPath).name,
                                style = MaterialTheme.typography.bodySmall,
                                color = TeleMColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onClearPendingPhoto) {
                            Icon(
                                AppIcons.Close,
                                contentDescription = "Убрать фото",
                                tint = TeleMColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Prompt input row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("ai_attach_photo_button"),
                    shape = RoundedCornerShape(16.dp),
                    color = TeleMColors.CardSurface,
                    border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                    onClick = onPickPhoto
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            AppIcons.PhotoLibrary,
                            contentDescription = "Прикрепить фото",
                            tint = TeleMColors.AmberPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    placeholder = { Text("Напр: разбери скриншот или создай файл...") },
                    minLines = 1,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TeleMColors.AmberPrimary,
                        unfocusedBorderColor = TeleMColors.CardBorder,
                        focusedTextColor = TeleMColors.TextPrimary,
                        unfocusedTextColor = TeleMColors.TextPrimary,
                        focusedContainerColor = TeleMColors.CardSurface,
                        unfocusedContainerColor = TeleMColors.CardSurface
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                val canSend = (promptText.isNotBlank() || !pendingPhotoPath.isNullOrBlank()) && !isThinking
                Surface(
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("ai_send_button"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (canSend) TeleMColors.AmberPrimary else TeleMColors.CardSurface,
                    onClick = {
                        if (canSend) {
                            val msg = promptText
                            promptText = ""
                            onSendMessage(msg)
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            AppIcons.Send,
                            contentDescription = "Отправить",
                            tint = if (canSend) TeleMColors.OnAmberDark else TeleMColors.TextMuted,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }

    if (showApiKeyDialog) {
        GeminiKeySettingsDialog(
            currentModel = selectedModel,
            maskedKey = maskedApiKey,
            availableModels = availableModels,
            isFetchingModels = isFetchingModels,
            modelFetchError = modelFetchError,
            onFetchModels = onFetchModels,
            onDismiss = { showApiKeyDialog = false },
            onSave = { key, model ->
                onSaveGeminiConfig(key, model)
                showApiKeyDialog = false
            }
        )
    }
}

@Composable
private fun LocalPhotoThumbnail(
    path: String,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = "Прикреплённое фото",
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(TeleMColors.CardSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(AppIcons.PhotoLibrary, contentDescription = null, tint = TeleMColors.TextMuted)
        }
    }
}

@Composable
private fun ProposedPatchApprovalCard(
    title: String,
    status: PatchStatus,
    payload: ProposedPatchPayload?,
    onApprove: (restartAfter: Boolean) -> Unit,
    onReject: () -> Unit
) {
    val border = when (status) {
        PatchStatus.PENDING -> TeleMColors.AmberPrimary
        PatchStatus.APPLIED -> TeleMColors.OnlineGreen
        PatchStatus.REJECTED -> TeleMColors.TextMuted
    }
    GlassSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = border.copy(alpha = 0.7f),
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TeleMColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                val statusLabel = when (status) {
                    PatchStatus.PENDING -> "Ждёт подтверждения"
                    PatchStatus.APPLIED -> "Применено ✅"
                    PatchStatus.REJECTED -> "Отклонено"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = border
                )
            }

            if (payload != null) {
                if (payload.syntaxCheckMessage.isNotBlank()) {
                    Text(
                        text = payload.syntaxCheckMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (payload.syntaxValid) TeleMColors.OnlineGreen else TeleMColors.ErrorRed
                    )
                }

                if (payload.actionType == "terminal_command") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TeleMColors.ObsidianBg)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "$ ${payload.terminalCommand}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = TeleMColors.AmberBright
                        )
                    }
                } else {
                    if (payload.beforeSnippet.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TeleMColors.DiffRemoveBg)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = payload.beforeSnippet.take(900),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp
                                ),
                                color = TeleMColors.TextSecondary
                            )
                        }
                    }
                    if (payload.afterSnippet.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TeleMColors.DiffAddBg)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = payload.afterSnippet.take(1400),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp
                                ),
                                color = TeleMColors.TextPrimary
                            )
                        }
                    }
                }

                if (status == PatchStatus.PENDING) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onApprove(false) },
                            enabled = payload.syntaxValid,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TeleMColors.AmberPrimary,
                                contentColor = TeleMColors.OnAmberDark
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("approve_patch_button")
                        ) {
                            Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Подтвердить", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        if (payload.actionType != "terminal_command") {
                            OutlinedButton(
                                onClick = { onApprove(true) },
                                enabled = payload.syntaxValid,
                                border = BorderStroke(1.dp, TeleMColors.OnlineGreen.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("+ Рестарт", color = TeleMColors.OnlineGreen, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = onReject,
                            border = BorderStroke(1.dp, TeleMColors.CardBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Откл.", color = TeleMColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiKeySettingsDialog(
    currentModel: String,
    maskedKey: String,
    availableModels: List<GeminiModelOption>,
    isFetchingModels: Boolean,
    modelFetchError: String?,
    onFetchModels: (candidateKey: String?) -> Unit,
    onDismiss: () -> Unit,
    onSave: (plainKey: String?, model: String) -> Unit
) {
    var apiKeyInput by remember { mutableStateOf("") }
    var selectedModel by remember { mutableStateOf(currentModel) }
    var modelSearch by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (maskedKey != "Не задан" && availableModels.isEmpty() && !isFetchingModels) {
            onFetchModels(null)
        }
    }

    val filteredModels = remember(availableModels, modelSearch) {
        val q = modelSearch.trim()
        if (q.isBlank()) availableModels
        else availableModels.filter {
            it.id.contains(q, ignoreCase = true) || it.displayName.contains(q, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TeleMColors.CardSurfaceElevated,
        title = { Text("Gemini API и Модели", color = TeleMColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Текущий ключ: $maskedKey (шифруется через Android Keystore).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TeleMColors.TextSecondary
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("Gemini API ключ") },
                    placeholder = { Text("AIzaSy...") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TeleMColors.AmberPrimary,
                        unfocusedBorderColor = TeleMColors.CardBorder,
                        focusedTextColor = TeleMColors.TextPrimary,
                        unfocusedTextColor = TeleMColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = { onFetchModels(apiKeyInput.takeIf { it.isNotBlank() }) },
                    enabled = !isFetchingModels,
                    border = BorderStroke(1.dp, TeleMColors.AmberPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("fetch_gemini_models_button")
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = TeleMColors.AmberPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Загружаю модели…", color = TeleMColors.AmberPrimary)
                    } else {
                        Icon(
                            AppIcons.Refresh,
                            contentDescription = null,
                            tint = TeleMColors.AmberPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Загрузить все модели из API", color = TeleMColors.AmberPrimary)
                    }
                }

                if (!modelFetchError.isNullOrBlank()) {
                    Text(
                        text = modelFetchError,
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.ErrorRed
                    )
                }

                if (availableModels.isNotEmpty()) {
                    Text(
                        text = "Доступно по ключу: ${availableModels.size} (выбрана: $selectedModel)",
                        style = MaterialTheme.typography.labelMedium,
                        color = TeleMColors.AmberBright
                    )
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text("Фильтр моделей…") },
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TeleMColors.AmberPrimary,
                            unfocusedBorderColor = TeleMColors.CardBorder,
                            focusedTextColor = TeleMColors.TextPrimary,
                            unfocusedTextColor = TeleMColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredModels, key = { it.id }) { item ->
                            val isSelected = selectedModel == item.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) TeleMColors.AmberPrimary.copy(alpha = 0.2f)
                                        else TeleMColors.ObsidianBg.copy(alpha = 0.7f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) TeleMColors.AmberPrimary else TeleMColors.CardBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { selectedModel = item.id }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isSelected) TeleMColors.AmberBright else TeleMColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.id,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                                        color = TeleMColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        AppIcons.Check,
                                        contentDescription = "Выбрано",
                                        tint = TeleMColors.AmberPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = selectedModel,
                        onValueChange = { selectedModel = it },
                        label = { Text("ID модели") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TeleMColors.AmberPrimary,
                            unfocusedBorderColor = TeleMColors.CardBorder,
                            focusedTextColor = TeleMColors.TextPrimary,
                            unfocusedTextColor = TeleMColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val keyToSave = if (apiKeyInput.isNotBlank()) apiKeyInput else null
                    onSave(keyToSave, selectedModel.trim().ifBlank { currentModel })
                },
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
