package com.donghuang.editor.editor.core

import com.donghuang.editor.ai.Cue

fun partitionRange(
    range: ClipRange,
    splitPoints: List<Long>,
    minimumDurationMs: Long = 1_000L
): List<ClipRange> {
    if (range.startMs < 0L || range.endMs - range.startMs < minimumDurationMs) return emptyList()
    val boundaries = (listOf(range.startMs) +
        splitPoints.filter { it > range.startMs && it < range.endMs }.distinct().sorted() +
        range.endMs)
    val parts = boundaries.zipWithNext { start, end -> ClipRange(start, end) }
    return parts.takeIf { it.all { segment -> segment.endMs - segment.startMs >= minimumDurationMs } }
        .orEmpty()
}

fun mapRangeToSource(
    localRange: ClipRange,
    sourceStartMs: Long,
    sourceEndMs: Long,
    clipDurationMs: Long
): ClipRange? {
    if (sourceStartMs < 0L || sourceEndMs < sourceStartMs || clipDurationMs < 0L) return null
    if (localRange.startMs < 0L || localRange.endMs <= localRange.startMs ||
        localRange.endMs > clipDurationMs
    ) return null
    val sourceRange = try {
        ClipRange(
            Math.addExact(sourceStartMs, localRange.startMs),
            Math.addExact(sourceStartMs, localRange.endMs)
        )
    } catch (_: ArithmeticException) {
        return null
    }
    return sourceRange.takeIf { it.endMs <= sourceEndMs }
}

fun suggestCommentary(cues: List<Cue>, durationMs: Long): List<CommentaryOverlay> =
    cues.asSequence()
        .filter { it.startMs < durationMs && it.endMs > 0L && it.text.isNotBlank() }
        .sortedBy { it.startMs }
        .take(3)
        .mapIndexed { index, cue ->
            val excerpt = cue.text.trim().replace(Regex("\\s+"), " ").take(48)
            val prefix = when {
                Regex("结果|没想到|后来|但是|不过|反转").containsMatchIn(excerpt) -> "剧情转折："
                Regex("哈哈|笑死|笑喷|救命|离谱").containsMatchIn(excerpt) -> "笑点提示："
                Regex("为什么|怎么|难道|真的吗|是不是").containsMatchIn(excerpt) -> "对话重点："
                else -> "对话提示："
            }
            CommentaryOverlay(
                id = "suggestion-$index",
                startMs = cue.startMs.coerceAtLeast(0L),
                endMs = cue.endMs.coerceAtMost(durationMs).coerceAtLeast(cue.startMs + 1L),
                text = prefix + excerpt
            )
        }
        .toList()

fun overlaysForRange(overlays: List<CommentaryOverlay>, range: ClipRange): List<CommentaryOverlay> =
    overlays.mapNotNull { overlay ->
        val start = maxOf(overlay.startMs, range.startMs)
        val end = minOf(overlay.endMs, range.endMs)
        if (end <= start) null else overlay.copy(
            id = "${overlay.id}-${range.startMs}",
            startMs = start - range.startMs,
            endMs = end - range.startMs
        )
    }

fun overlaysAtTime(overlays: List<CommentaryOverlay>, positionMs: Long): List<CommentaryOverlay> =
    overlays.filter {
        it.text.isNotBlank() && positionMs >= it.startMs && positionMs < it.endMs
    }

fun commentaryToSrt(overlays: List<CommentaryOverlay>): String {
    fun formatTime(milliseconds: Long): String {
        val hours = (milliseconds / 3_600_000).toString().padStart(2, '0')
        val minutes = ((milliseconds % 3_600_000) / 60_000).toString().padStart(2, '0')
        val seconds = ((milliseconds % 60_000) / 1_000).toString().padStart(2, '0')
        val millis = (milliseconds % 1_000).toString().padStart(3, '0')
        return "$hours:$minutes:$seconds,$millis"
    }

    return overlays.filter { it.text.isNotBlank() && it.endMs > it.startMs }
        .mapIndexed { index, overlay ->
            "${index + 1}\n${formatTime(overlay.startMs)} --> ${formatTime(overlay.endMs)}\n" +
                "${overlay.text.trim()}\n"
        }
        .joinToString("\n")
}
