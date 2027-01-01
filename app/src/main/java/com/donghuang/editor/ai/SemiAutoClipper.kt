package com.donghuang.editor.ai

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import com.donghuang.editor.editor.core.CropMode
import com.donghuang.editor.editor.core.CommentaryOverlay
import com.donghuang.editor.editor.core.cropBounds
import com.donghuang.editor.editor.modules.TimedTextBitmapOverlay
import com.donghuang.editor.util.GainAudioProcessor
import java.io.File

data class ClipSegment(
    val startMs: Long,
    val endMs: Long,
    val reason: String,
    val tag: String = "通用"
)

@UnstableApi
class SemiAutoClipper(private val context: Context) {

    fun findFunnySegments(
        srtLines: List<Triple<Long, Long, String>>,
        skipBeforeMs: Long = 60 * 60 * 1000L,
        keywords: List<String> = listOf("哈哈", "笑死", "离谱", "好听", "别闹", "救命")
    ): List<ClipSegment> {
        val rawHits = srtLines.filter { (start, _, text) ->
            start >= skipBeforeMs && keywords.any { kw -> text.contains(kw) }
        }
        val paddingMs = 8_000L
        return rawHits.map { (start, end, text) ->
            ClipSegment(
                startMs = (start - paddingMs).coerceAtLeast(0L),
                endMs = end + paddingMs,
                reason = text.take(15)
            )
        }
    }

    fun exportSingleClip(
        sourceVideoUri: Uri,
        segment: ClipSegment,
        outputFile: File,
        gainDb: Float = 0f,
        cropMode: CropMode = CropMode.ORIGINAL,
        cropZoom: Float = 1.25f,
        cropFocusX: Float = 0.5f,
        cropFocusY: Float = 0.5f,
        textOverlays: List<CommentaryOverlay> = emptyList(),
        onSuccess: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        outputFile.parentFile?.mkdirs()

        val clippingConfig = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(segment.startMs)
            .setEndPositionMs(segment.endMs)
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(sourceVideoUri)
            .setClippingConfiguration(clippingConfig)
            .build()

        val videoEffects = mutableListOf<Effect>()
        when (cropMode) {
            CropMode.ORIGINAL -> Unit
            CropMode.CENTER_ZOOM -> {
                val bounds = cropBounds(cropZoom, cropFocusX, cropFocusY)
                videoEffects.add(Crop(bounds.left, bounds.right, bounds.bottom, bounds.top))
            }
        }
        if (textOverlays.isNotEmpty()) {
            videoEffects.add(OverlayEffect(listOf(TimedTextBitmapOverlay(textOverlays))))
        }
        val effects = Effects(
            if (gainDb > 0f) listOf(GainAudioProcessor(gainDb)) else emptyList(),
            videoEffects
        )
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(effects)
            .build()

        val transformer = Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    onSuccess(outputFile)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    onError(exportException.message ?: "裁切失败")
                }
            })
            .build()

        transformer.start(editedMediaItem, outputFile.absolutePath)
    }
}