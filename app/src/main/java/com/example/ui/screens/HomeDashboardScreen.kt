package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BotRunState
import com.example.core.model.BotRuntimeSnapshot
import com.example.core.model.EngineMode
import com.example.core.model.EventTone
import com.example.core.model.TelemetrySnapshot
import com.example.data.db.BotProfileEntity
import com.example.data.db.RecentEventEntity
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.GlowingHeroActionButton
import com.example.ui.components.HeaderIconSquareButton
import com.example.ui.components.MiniSparklineChart
import com.example.ui.components.TeleMMonogramLogo
import com.example.ui.theme.AppIcons
import com.example.ui.theme.TeleMColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    activeBot: BotProfileEntity?,
    runtime: BotRuntimeSnapshot,
    telemetry: TelemetrySnapshot,
    recentEvents: List<RecentEventEntity>,
    onToggleStartStop: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenMonitorLogs: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAiAgent: () -> Unit,
    onOpenAddBot: () -> Unit
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(runtime.state, runtime.startedAtMillis) {
        while (runtime.state == BotRunState.RUNNING || runtime.state == BotRunState.RESTARTING) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val isRunning = runtime.state == BotRunState.RUNNING ||
        runtime.state == BotRunState.STARTING ||
        runtime.state == BotRunState.RESTARTING

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top App Header matching mockup
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TeleMMonogramLogo()
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TeleM - Host",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TeleMColors.TextPrimary
                    )
                    Text(
                        text = "Developer Hosting",
                        style = MaterialTheme.typography.bodySmall,
                        color = TeleMColors.TextSecondary
                    )
                }
                HeaderIconSquareButton(
                    icon = AppIcons.Notifications,
                    contentDescription = "Логи и события",
                    showBadgeDot = isRunning || recentEvents.isNotEmpty(),
                    testTag = "header_notifications_btn",
                    onClick = onOpenMonitorLogs
                )
                Spacer(modifier = Modifier.width(10.dp))
                HeaderIconSquareButton(
                    icon = AppIcons.Settings,
                    contentDescription = "Настройки",
                    testTag = "header_settings_btn",
                    onClick = onOpenSettings
                )
            }
        }

        // 2. Server Status Banner Card with glowing dot and green sparkline
        item {
            val statusColor = when (runtime.state) {
                BotRunState.RUNNING -> TeleMColors.OnlineGreen
                BotRunState.STARTING, BotRunState.RESTARTING -> TeleMColors.WarningGold
                BotRunState.ERROR -> TeleMColors.ErrorRed
                BotRunState.STOPPED -> TeleMColors.TextSecondary
            }
            val bannerTitle = when (runtime.state) {
                BotRunState.RUNNING -> "Бот включен ✅"
                BotRunState.STARTING -> "Запуск бота…"
                BotRunState.RESTARTING -> "Перезапуск…"
                BotRunState.ERROR -> "Ошибка запуска"
                BotRunState.STOPPED -> "Сервер готов"
            }
            val bannerSubtitle = when (runtime.state) {
                BotRunState.RUNNING -> "Ваши боты работают стабильно"
                BotRunState.RESTARTING -> runtime.statusDetail
                BotRunState.ERROR -> runtime.statusDetail
                BotRunState.STARTING -> if (activeBot?.engineMode == EngineMode.TERMUX_BRIDGE) {
                    "Запуск через Termux…"
                } else {
                    "Инициализация Python 3.11"
                }
                BotRunState.STOPPED -> if (activeBot != null) "Готов к запуску в живой папке" else "Добавьте папку бота"
            }
            GlassSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    statusColor.copy(alpha = if (isRunning) 0.14f else 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.8f, size.height * 0.5f),
                                radius = size.width * 0.45f
                            ),
                            radius = size.width * 0.45f,
                            center = Offset(size.width * 0.8f, size.height * 0.5f)
                        )
                    },
                borderColor = if (isRunning) statusColor.copy(alpha = 0.28f) else TeleMColors.CardBorder,
                onClick = onOpenMonitorLogs,
                testTag = "status_banner_card"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bannerTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor
                        )
                        Text(
                            text = bannerSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    MiniSparklineChart(
                        values = telemetry.healthHistory,
                        lineColor = statusColor,
                        modifier = Modifier
                            .width(96.dp)
                            .height(34.dp)
                    )
                }
            }
        }

        // 3. Current Project Card ("ТЕКУЩИЙ ПРОЕКТ") with orbital glow arc
        item {
            CurrentProjectHeroCard(
                activeBot = activeBot,
                runtime = runtime,
                nowMillis = nowMillis,
                onClick = { if (activeBot == null) onOpenAddBot() else onOpenProjects() }
            )
        }

        // 4. 2x2 Real Telemetry Grid (CPU, RAM, Traffic, Disk)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricSparklineCard(
                        title = "CPU",
                        valueText = String.format(Locale.US, "%.0f", telemetry.cpuPercent),
                        unitText = "%",
                        icon = AppIcons.CpuChip,
                        series = telemetry.cpuHistory,
                        modifier = Modifier.weight(1f)
                    )
                    MetricSparklineCard(
                        title = "RAM",
                        valueText = String.format(Locale.US, "%.0f", telemetry.ramMb),
                        unitText = "MB",
                        icon = AppIcons.MemoryRam,
                        series = telemetry.ramHistory,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricSparklineCard(
                        title = "Трафик (сессия)",
                        valueText = String.format(Locale.US, "%.1f", telemetry.trafficSessionMb),
                        unitText = "MB",
                        icon = AppIcons.TrafficCloud,
                        series = telemetry.trafficHistory,
                        modifier = Modifier.weight(1f)
                    )
                    val diskVal = if (telemetry.diskFreeGb >= 1f) {
                        String.format(Locale.US, "%.1f", telemetry.diskFreeGb) to "GB"
                    } else {
                        String.format(Locale.US, "%.0f", telemetry.folderSizeMb) to "MB"
                    }
                    MetricSparklineCard(
                        title = "Диск",
                        valueText = diskVal.first,
                        unitText = diskVal.second,
                        icon = AppIcons.StorageStack,
                        series = telemetry.diskHistory,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Glowing Orange Pill Start / Stop CTA
        item {
            GlowingHeroActionButton(
                text = if (isRunning) "Остановить проект" else "Запустить проект",
                icon = if (isRunning) AppIcons.Stop else AppIcons.PlayArrow,
                isRunning = isRunning,
                onClick = {
                    if (activeBot == null) onOpenAddBot() else onToggleStartStop()
                }
            )
        }

        // 6. TeleM AI Agent (Beta) Card
        item {
            AiAgentPromoCard(onOpen = onOpenAiAgent)
        }

        // 7. Recent Events ("Последние события" + "Все логи >")
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Последние события",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TeleMColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("all_logs_link")
                            .clickable(onClick = onOpenMonitorLogs)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Все логи",
                            style = MaterialTheme.typography.labelLarge,
                            color = TeleMColors.AmberPrimary
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = TeleMColors.AmberPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    val displayed = recentEvents.take(3)
                    if (displayed.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(TeleMColors.AmberPrimary)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "События появятся после добавления или запуска бота",
                                style = MaterialTheme.typography.bodySmall,
                                color = TeleMColors.TextSecondary
                            )
                        }
                    } else {
                        val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            displayed.forEach { ev ->
                                val dotColor = when (runCatching { EventTone.valueOf(ev.tone) }.getOrNull()) {
                                    EventTone.SUCCESS -> TeleMColors.OnlineGreen
                                    EventTone.INFO -> TeleMColors.EventBlue
                                    EventTone.WARNING -> TeleMColors.AmberPrimary
                                    EventTone.ERROR -> TeleMColors.ErrorRed
                                    null -> TeleMColors.AmberPrimary
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = ev.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TeleMColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = timeFmt.format(Date(ev.createdAtMillis)),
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
    }
}

@Composable
private fun CurrentProjectHeroCard(
    activeBot: BotProfileEntity?,
    runtime: BotRuntimeSnapshot,
    nowMillis: Long,
    onClick: () -> Unit
) {
    val isRunning = runtime.state == BotRunState.RUNNING || runtime.state == BotRunState.RESTARTING
    val uptimeText = if (isRunning && runtime.startedAtMillis > 0L) {
        formatUptime((nowMillis - runtime.startedAtMillis).coerceAtLeast(0L))
    } else {
        "0h 00m"
    }

    GlassSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                // Planetary amber rim arc on right half of the card matching mockup
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            TeleMColors.AmberDeep.copy(alpha = 0.25f),
                            TeleMColors.AmberPrimary.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.94f, size.height * 0.62f),
                        radius = size.width * 0.48f
                    ),
                    radius = size.width * 0.48f,
                    center = Offset(size.width * 0.94f, size.height * 0.62f)
                )
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            TeleMColors.AmberBright.copy(alpha = 0.42f),
                            TeleMColors.AmberDeep.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    ),
                    radius = size.width * 0.34f,
                    center = Offset(size.width * 0.98f, size.height * 0.68f),
                    style = Stroke(width = 2.2f)
                )
            },
        borderColor = TeleMColors.CardBorderWarm,
        cornerRadius = 22.dp,
        onClick = onClick,
        testTag = "current_project_card"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "ТЕКУЩИЙ ПРОЕКТ",
                style = MaterialTheme.typography.labelMedium.copy(
                    letterSpacing = 0.8.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = TeleMColors.AmberPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF37B7F6), Color(0xFF1E96D8))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.TelegramPlane,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeBot?.name ?: "Нет выбранного бота",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TeleMColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (activeBot != null) {
                            "${activeBot.engineMode.shortTag} · ${activeBot.entryFile}"
                        } else {
                            "Нажмите, чтобы выбрать папку и скрипт"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TeleMColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val badgeColor = if (isRunning) TeleMColors.OnlineGreen else TeleMColors.TextSecondary
                        val badgeBg = if (isRunning) TeleMColors.OnlineGreenBg else TeleMColors.CardSurfaceElevated
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(badgeBg)
                                .border(1.dp, badgeColor.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isRunning) "Онлайн" else "Офлайн",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = badgeColor
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(TeleMColors.CardBorder)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Icon(
                            imageVector = AppIcons.Schedule,
                            contentDescription = null,
                            tint = TeleMColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = uptimeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TeleMColors.TextSecondary
                        )
                    }
                }
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = "Открыть проекты",
                    tint = TeleMColors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun MetricSparklineCard(
    title: String,
    valueText: String,
    unitText: String,
    icon: ImageVector,
    series: List<Float>,
    modifier: Modifier = Modifier
) {
    GlassSurfaceCard(
        modifier = modifier.height(104.dp),
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TeleMColors.AmberPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = TeleMColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TeleMColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = unitText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = TeleMColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                MiniSparklineChart(
                    values = series,
                    lineColor = TeleMColors.AmberPrimary,
                    modifier = Modifier
                        .width(66.dp)
                        .height(32.dp)
                )
            }
        }
    }
}

@Composable
private fun AiAgentPromoCard(onOpen: () -> Unit) {
    GlassSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = TeleMColors.CardBorderWarm.copy(alpha = 0.7f),
        cornerRadius = 20.dp,
        onClick = onOpen,
        testTag = "ai_agent_promo_card"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Glowing swirling Gemini spark badge matching mockup
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                TeleMColors.AmberPrimary.copy(alpha = 0.36f),
                                TeleMColors.CardSurfaceElevated
                            )
                        )
                    )
                    .border(1.dp, TeleMColors.AmberPrimary.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(46.dp)) {
                    drawCircle(
                        color = TeleMColors.AmberPrimary.copy(alpha = 0.28f),
                        radius = size.minDimension * 0.44f,
                        style = Stroke(width = 1.6f)
                    )
                }
                Icon(
                    imageVector = AppIcons.SparkGemini,
                    contentDescription = "TeleM AI Agent",
                    tint = TeleMColors.AmberBright,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "TeleM AI Agent",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TeleMColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(TeleMColors.AmberPrimary)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Beta",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = TeleMColors.OnAmberDark
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Редактируй файлы, пиши код, управляй проектом с помощью ИИ",
                    style = MaterialTheme.typography.bodySmall,
                    color = TeleMColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = TeleMColors.CardSurfaceElevated,
                border = BorderStroke(1.dp, TeleMColors.CardBorderWarm),
                onClick = onOpen,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("ai_agent_open_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Открыть",
                        style = MaterialTheme.typography.labelLarge,
                        color = TeleMColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = TeleMColors.AmberPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun formatUptime(ms: Long): String {
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%dh %02dm", hours, mins)
    } else {
        String.format(Locale.US, "%dm %02ds", mins, secs)
    }
}
