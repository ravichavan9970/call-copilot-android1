package com.callcopilot.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.callcopilot.app.ui.theme.TealAccent
import com.callcopilot.app.ui.theme.TextMuted

/**
 * Formats lightweight Markdown (**bold** and "- " / "* " bullet markers) into an AnnotatedString
 * so streamed answers read cleanly during a live call.
 */
fun formatAnswerText(raw: String, highlightColor: Color = TealAccent): AnnotatedString {
    val lines = raw.replace("\r\n", "\n").lines()
    return buildAnnotatedString {
        lines.forEachIndexed { index, rawLine ->
            val trimmedStart = rawLine.trimStart()
            val isBullet = trimmedStart.startsWith("- ") ||
                trimmedStart.startsWith("* ") ||
                trimmedStart.startsWith("• ")
            val lineText = when {
                trimmedStart.startsWith("- ") -> "•  " + trimmedStart.drop(2)
                trimmedStart.startsWith("* ") -> "•  " + trimmedStart.drop(2)
                trimmedStart.startsWith("• ") -> "•  " + trimmedStart.drop(2)
                trimmedStart.startsWith("### ") -> trimmedStart.drop(4)
                trimmedStart.startsWith("## ") -> trimmedStart.drop(3)
                else -> rawLine
            }

            if (isBullet && lineText.startsWith("•")) {
                val bulletStart = length
                append("•")
                addStyle(
                    SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold),
                    bulletStart,
                    bulletStart + 1
                )
                appendBoldSegments(lineText.drop(1))
            } else if (trimmedStart.startsWith("##")) {
                val start = length
                appendBoldSegments(lineText)
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlightColor), start, length)
            } else {
                appendBoldSegments(lineText)
            }

            if (index < lines.lastIndex) append('\n')
        }
    }
}

private fun AnnotatedString.Builder.appendBoldSegments(text: String) {
    var cursor = 0
    while (cursor < text.length) {
        val open = text.indexOf("**", cursor)
        if (open == -1) {
            append(text.substring(cursor))
            break
        }
        val close = text.indexOf("**", open + 2)
        if (close == -1) {
            append(text.substring(cursor))
            break
        }
        if (open > cursor) {
            append(text.substring(cursor, open))
        }
        val boldStart = length
        append(text.substring(open + 2, close))
        addStyle(SpanStyle(fontWeight = FontWeight.Bold), boldStart, length)
        cursor = close + 2
    }
}

@Composable
fun VoiceLevelBars(
    level: Float,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val multipliers = listOf(0.45f, 0.8f, 1.0f, 0.72f, 0.5f)
    Row(
        modifier = modifier.height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        multipliers.forEach { mult ->
            val targetFraction = if (isActive) {
                (0.2f + (level.coerceIn(0f, 1f) * 0.8f * mult)).coerceIn(0.2f, 1f)
            } else {
                0.2f
            }
            val heightFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = tween(durationMillis = 110),
                label = "voiceBar"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((22f * heightFraction).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isActive) TealAccent else TextMuted.copy(alpha = 0.5f))
            )
        }
    }
}

fun formatLatency(firstTokenMs: Long?, totalMs: Long?): String {
    if (firstTokenMs == null && totalMs == null) return ""
    val parts = mutableListOf<String>()
    if (firstTokenMs != null) {
        parts += "${String.format("%.1f", firstTokenMs / 1000.0)}s first"
    }
    if (totalMs != null && totalMs > (firstTokenMs ?: 0L)) {
        parts += "${String.format("%.1f", totalMs / 1000.0)}s done"
    }
    return parts.joinToString(" · ")
}
