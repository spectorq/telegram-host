package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppIcons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TeleMColors

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data object Divider : MdBlock
}

@Composable
fun MarkdownMessageContent(
    rawText: String,
    modifier: Modifier = Modifier,
    onCopiedCode: ((String) -> Unit)? = null
) {
    val blocks = remember(rawText) { parseMarkdownBlocks(rawText) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                        else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    }
                    SelectionContainer {
                        Text(
                            text = buildInlineMarkdown(block.text),
                            style = style,
                            color = if (block.level <= 2) TeleMColors.AmberBright else TeleMColors.TextPrimary
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    SelectionContainer {
                        Text(
                            text = buildInlineMarkdown(block.text),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = TeleMColors.TextPrimary
                        )
                    }
                }

                is MdBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = TeleMColors.AmberPrimary,
                            modifier = Modifier.padding(end = 8.dp, top = 1.dp)
                        )
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildInlineMarkdown(block.text),
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                color = TeleMColors.TextPrimary
                            )
                        }
                    }
                }

                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(8.dp))
                            .background(TeleMColors.ObsidianBg.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(TeleMColors.AmberPrimary)
                        )
                        SelectionContainer(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = buildInlineMarkdown(block.text),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = TeleMColors.TextSecondary
                            )
                        }
                    }
                }

                is MdBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = TeleMColors.CardBorder
                    )
                }

                is MdBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TeleMColors.ObsidianBg)
                            .border(1.dp, TeleMColors.CardBorder, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(TeleMColors.CardSurfaceElevated)
                                .padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = block.language.ifBlank { "code" },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = TeleMColors.AmberPrimary
                            )
                            Surface(
                                onClick = {
                                    clipboard.setText(AnnotatedString(block.code))
                                    onCopiedCode?.invoke("Код скопирован")
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = TeleMColors.CardSurface,
                                border = BorderStroke(1.dp, TeleMColors.CardBorder),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.ContentCopy,
                                        contentDescription = "Копировать код",
                                        tint = TeleMColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Копировать",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TeleMColors.TextSecondary
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = block.code,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = TeleMColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val cleaned = raw
        .replace("\r\n", "\n")
        .replace(Regex("<thought>[\\s\\S]*?</thought>", RegexOption.IGNORE_CASE), "")
        .trim()
    if (cleaned.isEmpty()) return emptyList()

    val lines = cleaned.lines()
    val result = mutableListOf<MdBlock>()
    val paragraphBuf = StringBuilder()

    fun flushParagraph() {
        val text = paragraphBuf.toString().trim()
        if (text.isNotEmpty()) {
            result += MdBlock.Paragraph(text)
        }
        paragraphBuf.clear()
    }

    var i = 0
    val headingRegex = Regex("^(#{1,4})\\s+(.+)$")
    val bulletRegex = Regex("^\\s*[-*•]\\s+(.+)$")
    val numberedRegex = Regex("^\\s*(\\d+\\.)\\s+(.+)$")
    val dividerRegex = Regex("^\\s*([-*_])\\1{2,}\\s*$")

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Fenced code block ```lang
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines += lines[i]
                i++
            }
            // Skip closing ``` if present
            if (i < lines.size && lines[i].trim().startsWith("```")) {
                i++
            }
            result += MdBlock.CodeBlock(lang, codeLines.joinToString("\n").trimEnd())
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            i++
            continue
        }

        if (dividerRegex.matches(trimmed)) {
            flushParagraph()
            result += MdBlock.Divider
            i++
            continue
        }

        val hMatch = headingRegex.matchEntire(trimmed)
        if (hMatch != null) {
            flushParagraph()
            result += MdBlock.Heading(hMatch.groupValues[1].length, hMatch.groupValues[2].trim())
            i++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines += lines[i].trim().removePrefix(">").trim()
                i++
            }
            result += MdBlock.Quote(quoteLines.joinToString("\n"))
            continue
        }

        val bMatch = bulletRegex.matchEntire(line)
        if (bMatch != null) {
            flushParagraph()
            result += MdBlock.BulletItem("•", bMatch.groupValues[1].trim())
            i++
            continue
        }

        val nMatch = numberedRegex.matchEntire(line)
        if (nMatch != null) {
            flushParagraph()
            result += MdBlock.BulletItem(nMatch.groupValues[1], nMatch.groupValues[2].trim())
            i++
            continue
        }

        if (paragraphBuf.isNotEmpty()) paragraphBuf.append('\n')
        paragraphBuf.append(line)
        i++
    }
    flushParagraph()
    return result
}

private fun buildInlineMarkdown(text: String): AnnotatedString {
    // Normalize markdown links [label](url) -> label (url) before inline styling
    val normalized = text.replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1 ($2)")
    return buildAnnotatedString {
        var idx = 0
        val n = normalized.length
        while (idx < n) {
            // Inline code `...`
            if (normalized[idx] == '`') {
                val close = normalized.indexOf('`', idx + 1)
                if (close > idx + 1) {
                    val inner = normalized.substring(idx + 1, close)
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            background = TeleMColors.ObsidianBg,
                            color = TeleMColors.AmberBright
                        )
                    ) {
                        append(inner)
                    }
                    idx = close + 1
                    continue
                }
            }

            // Bold **...** or __...__
            if (idx + 1 < n && ((normalized[idx] == '*' && normalized[idx + 1] == '*') ||
                    (normalized[idx] == '_' && normalized[idx + 1] == '_'))
            ) {
                val delim = normalized.substring(idx, idx + 2)
                val close = normalized.indexOf(delim, idx + 2)
                if (close > idx + 2) {
                    val inner = normalized.substring(idx + 2, close)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TeleMColors.TextPrimary)) {
                        append(buildInlineMarkdown(inner))
                    }
                    idx = close + 2
                    continue
                }
            }

            // Italic *...* (only if not list/lone asterisk)
            if (normalized[idx] == '*' && (idx + 1 < n && normalized[idx + 1] != ' ')) {
                val close = normalized.indexOf('*', idx + 1)
                if (close > idx + 1 && normalized[close - 1] != ' ') {
                    val inner = normalized.substring(idx + 1, close)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(inner)
                    }
                    idx = close + 1
                    continue
                }
            }

            append(normalized[idx])
            idx++
        }
    }
}
