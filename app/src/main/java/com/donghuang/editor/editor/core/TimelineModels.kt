package com.donghuang.editor.editor.core

data class ClipRange(val startMs: Long, val endMs: Long)

data class CommentaryOverlay(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

enum class CropMode { ORIGINAL, CENTER_ZOOM }

data class CropBounds(
    val left: Float,
    val right: Float,
    val bottom: Float,
    val top: Float
)

fun cropBounds(zoom: Float, focusX: Float, focusY: Float): CropBounds {
    val safeZoom = zoom.coerceIn(1f, 2f)
    val halfSpan = 1f / safeZoom
    val maxCenter = 1f - halfSpan
    val centerX = (focusX.coerceIn(0f, 1f) * 2f - 1f) * maxCenter
    val centerY = (1f - focusY.coerceIn(0f, 1f) * 2f) * maxCenter
    return CropBounds(
        left = centerX - halfSpan,
        right = centerX + halfSpan,
        bottom = centerY - halfSpan,
        top = centerY + halfSpan
    )
}

data class TimelineState(
    val selection: ClipRange,
    val splitPoints: List<Long> = emptyList(),
    val cropMode: CropMode = CropMode.ORIGINAL,
    val cropZoom: Float = 1.25f,
    val cropFocusX: Float = 0.5f,
    val cropFocusY: Float = 0.5f,
    val overlays: List<CommentaryOverlay> = emptyList()
) {
    fun segments(): List<ClipRange> = partitionRange(selection, splitPoints)

    fun splitAt(timeMs: Long): TimelineState {
        val canSplit = segments().any {
            timeMs - it.startMs >= 1_000L && it.endMs - timeMs >= 1_000L
        }
        return if (canSplit) copy(splitPoints = (splitPoints + timeMs).distinct().sorted()) else this
    }
}
