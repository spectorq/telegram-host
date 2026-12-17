package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AppTab
import com.example.ui.theme.AppIcons
import com.example.ui.theme.TeleMColors

@Composable
fun TeleMAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TeleMColors.ObsidianBg)
            .drawBehind {
                // Top-left warm amber arc & radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.08f, size.height * 0.06f),
                        radius = size.width * 0.58f
                    ),
                    radius = size.width * 0.58f,
                    center = Offset(size.width * 0.08f, size.height * 0.06f)
                )
                // Right-center planetary aura behind current project card
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            TeleMColors.AmberDeep.copy(alpha = 0.19f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.92f, size.height * 0.34f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.92f, size.height * 0.34f)
                )
                // Subtle diagonal light streaks matching reference
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            TeleMColors.AmberPrimary.copy(alpha = 0.30f),
                            Color.Transparent
                        ),
                        start = Offset(0f, size.height * 0.18f),
                        end = Offset(size.width * 0.32f, 0f)
                    ),
                    start = Offset(0f, size.height * 0.18f),
                    end = Offset(size.width * 0.32f, 0f),
                    strokeWidth = 2.5f
                )
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            TeleMColors.AmberPrimary.copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        start = Offset(size.width * 0.68f, size.height),
                        end = Offset(size.width, size.height * 0.85f)
                    ),
                    start = Offset(size.width * 0.68f, size.height),
                    end = Offset(size.width, size.height * 0.85f),
                    strokeWidth = 2f
                )
            }
    ) {
        content()
    }
}

@Composable
fun TeleMMonogramLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(38.dp)) {
        val w = size.width
        val h = size.height
        val grad = Brush.linearGradient(
            colors = listOf(TeleMColors.AmberBright, TeleMColors.AmberDeep),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )
        // Stylized angular 'T' top bar
        val topBar = Path().apply {
            moveTo(w * 0.06f, h * 0.12f)
            lineTo(w * 0.92f, h * 0.12f)
            lineTo(w * 0.78f, h * 0.33f)
            lineTo(w * 0.06f, h * 0.33f)
            close()
        }
        // Left vertical stem
        val leftStem = Path().apply {
            moveTo(w * 0.22f, h * 0.35f)
            lineTo(w * 0.44f, h * 0.35f)
            lineTo(w * 0.44f, h * 0.82f)
            lineTo(w * 0.22f, h * 0.94f)
            close()
        }
        // Right angled 'H' / 'F' wing
        val rightWing = Path().apply {
            moveTo(w * 0.49f, h * 0.46f)
            lineTo(w * 0.82f, h * 0.46f)
            lineTo(w * 0.68f, h * 0.64f)
            lineTo(w * 0.49f, h * 0.64f)
            close()
        }
        val rightPillar = Path().apply {
            moveTo(w * 0.49f, h * 0.35f)
            lineTo(w * 0.66f, h * 0.35f)
            lineTo(w * 0.66f, h * 0.80f)
            lineTo(w * 0.49f, h * 0.92f)
            close()
        }
        drawPath(topBar, brush = grad)
        drawPath(leftStem, brush = grad)
        drawPath(rightWing, brush = grad)
        drawPath(rightPillar, brush = grad)
    }
}

@Composable
fun GlassSurfaceCard(
    modifier: Modifier = Modifier,
    borderColor: Color = TeleMColors.CardBorder,
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    TeleMColors.CardSurfaceElevated.copy(alpha = 0.88f),
                    TeleMColors.CardSurface.copy(alpha = 0.94f)
                )
            )
        )
        .border(1.dp, borderColor, shape)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = TeleMColors.AmberPrimary),
                    onClick = onClick
                )
            } else {
                Modifier
            }
        )

    Box(modifier = baseModifier) {
        content()
    }
}

@Composable
fun MiniSparklineChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val safeValues = if (values.size >= 2) values else listOf(0.2f, 0.25f, 0.22f, 0.3f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padTop = h * 0.14f
        val padBottom = h * 0.12f
        val usableH = (h - padTop - padBottom).coerceAtLeast(1f)
        val stepX = w / (safeValues.size - 1).coerceAtLeast(1)

        val points = safeValues.mapIndexed { index, raw ->
            val v = raw.coerceIn(0.03f, 1f)
            Offset(
                x = index * stepX,
                y = padTop + usableH * (1f - v)
            )
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) / 2f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.34f),
                    lineColor.copy(alpha = 0.02f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = h
            )
        )

        // Soft outer glow
        drawPath(
            path = strokePath,
            color = lineColor.copy(alpha = 0.25f),
            style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun GlowingHeroActionButton(
    text: String,
    icon: ImageVector,
    isRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val startColor = if (isRunning) Color(0xFFEF4444) else TeleMColors.AmberBright
    val endColor = if (isRunning) Color(0xFFB91C1C) else TeleMColors.AmberDeep
    val glowColor = if (isRunning) TeleMColors.ErrorRed else TeleMColors.AmberPrimary
    val contentColor = if (isRunning) TeleMColors.TextPrimary else TeleMColors.OnAmberDark
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = 0.38f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.55f),
                        radius = size.width * 0.55f
                    ),
                    cornerRadius = CornerRadius(999f, 999f)
                )
            }
            .height(58.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(startColor, TeleMColors.AmberPrimary.takeIf { !isRunning } ?: startColor, endColor)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.38f),
                        Color.Transparent
                    )
                ),
                shape = shape
            )
            .testTag("hero_start_stop_button")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                ),
                color = contentColor
            )
        }
    }
}

@Composable
fun HeaderIconSquareButton(
    icon: ImageVector,
    contentDescription: String,
    showBadgeDot: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = TeleMColors.CardSurfaceElevated.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, TeleMColors.CardBorder),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = TeleMColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 9.dp, end = 10.dp)
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(TeleMColors.AmberPrimary)
                )
            }
        }
    }
}

@Composable
fun TeleMFloatingNavBar(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF171418).copy(alpha = 0.97f),
                        Color(0xFF0E0D10)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        TeleMColors.CardBorder,
                        TeleMColors.CardBorderWarm,
                        TeleMColors.CardBorder
                    )
                ),
                shape = shape
            )
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val tint = if (selected) TeleMColors.AmberPrimary else TeleMColors.TextSecondary
                val icon = when (tab) {
                    AppTab.HOME -> AppIcons.Home
                    AppTab.PROJECTS -> if (selected) AppIcons.Folder else AppIcons.FolderOutlined
                    AppTab.TERMINAL -> AppIcons.Terminal
                    AppTab.MONITOR -> AppIcons.BarChart
                    AppTab.SETTINGS -> AppIcons.Settings
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .testTag("nav_tab_${tab.route}")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = TeleMColors.AmberPrimary),
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.sp
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
