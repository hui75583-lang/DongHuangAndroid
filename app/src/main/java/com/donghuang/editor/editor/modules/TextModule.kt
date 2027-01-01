package com.donghuang.editor.editor.modules

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import com.donghuang.editor.editor.core.CommentaryOverlay
import com.donghuang.editor.editor.core.overlaysAtTime
import kotlin.math.max
import kotlin.math.roundToInt

@UnstableApi
class TimedTextBitmapOverlay(
    private val overlays: List<CommentaryOverlay>
) : BitmapOverlay() {
    private var bitmap: Bitmap? = null
    private var lastText: String? = null

    override fun configure(videoSize: Size) {
        val scale = minOf(1f, 1_920f / max(videoSize.width, videoSize.height))
        val width = (videoSize.width * scale).roundToInt().coerceAtLeast(1)
        val height = (videoSize.height * scale).roundToInt().coerceAtLeast(1)
        if (bitmap?.width != width || bitmap?.height != height) {
            bitmap?.recycle()
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            lastText = null
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val target = bitmap ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also { bitmap = it }
        val positionMs = presentationTimeUs / 1_000L
        val activeText = overlaysAtTime(overlays, positionMs).asSequence()
            .joinToString("\n") { it.text.trim() }
            .takeIf(String::isNotBlank)
        if (activeText == lastText) return target

        target.eraseColor(android.graphics.Color.TRANSPARENT)
        if (!activeText.isNullOrBlank() && target.width > 1 && target.height > 1) {
            drawCaption(target, activeText)
        }
        lastText = activeText
        return target
    }

    override fun release() {
        bitmap?.recycle()
        bitmap = null
        super.release()
    }

    private fun drawCaption(target: Bitmap, text: String) {
        val canvas = Canvas(target)
        val fontSize = (target.height * 0.045f).coerceIn(22f, 68f)
        val paddingX = fontSize * 0.45f
        val paddingY = fontSize * 0.28f
        val sideMargin = target.width * 0.07f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = fontSize
            setShadowLayer(fontSize * 0.06f, 0f, 1f, android.graphics.Color.BLACK)
        }
        val layout = StaticLayout.Builder.obtain(
            text,
            0,
            text.length,
            paint,
            (target.width - sideMargin * 2f - paddingX * 2f).roundToInt().coerceAtLeast(1)
        )
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()
        val boxWidth = target.width - sideMargin * 2f
        val boxHeight = layout.height + paddingY * 2f
        val top = target.height - target.height * 0.07f - boxHeight
        val box = RectF(sideMargin, top, target.width - sideMargin, top + boxHeight)
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(205, 0, 0, 0)
        }
        canvas.drawRoundRect(box, fontSize * 0.3f, fontSize * 0.3f, background)
        canvas.save()
        canvas.translate(box.left + paddingX, box.top + paddingY)
        layout.draw(canvas)
        canvas.restore()
    }
}
