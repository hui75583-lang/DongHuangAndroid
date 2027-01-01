package com.donghuang.editor.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.donghuang.editor.editor.core.CropMode
import org.json.JSONObject
import java.io.File

data class ProducedClip(
    val videoFile: File,
    val subtitleFile: File,
    val title: String,
    val tag: String,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val sourceUri: String,
    val gainDb: Float,
    val createdAt: Long,
    val isRevision: Boolean = false,
    val commentaryFile: File? = null,
    val cropMode: CropMode = CropMode.ORIGINAL,
    val cropZoom: Float = 1.25f,
    val cropFocusX: Float = 0.5f,
    val cropFocusY: Float = 0.5f
)

class ClipLibrary(context: Context) {
    private val appContext = context.applicationContext
    val directory: File = File(appContext.getExternalFilesDir(null), "DongHuang_Clips")

    fun list(): List<ProducedClip> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles { file -> file.extension == "json" }
            .orEmpty()
            .mapNotNull(::readRecord)
            .filter { it.videoFile.isFile && it.subtitleFile.isFile }
            .sortedByDescending { it.createdAt }
    }

    fun saveRecord(
        videoFile: File,
        subtitleFile: File,
        segment: com.donghuang.editor.ai.ClipSegment,
        durationMs: Long,
        sourceUri: Uri,
        gainDb: Float,
        isRevision: Boolean = false,
        commentaryFile: File? = null,
        cropMode: CropMode = CropMode.ORIGINAL,
        cropZoom: Float = 1.25f,
        cropFocusX: Float = 0.5f,
        cropFocusY: Float = 0.5f
    ) {
        val metadata = JSONObject().apply {
            put("video", videoFile.name)
            put("subtitle", subtitleFile.name)
            put("title", segment.reason)
            put("tag", segment.tag)
            put("startMs", segment.startMs)
            put("endMs", segment.endMs)
            put("durationMs", durationMs)
            put("sourceUri", sourceUri.toString())
            put("gainDb", gainDb.toDouble())
            put("createdAt", System.currentTimeMillis())
            put("isRevision", isRevision)
            commentaryFile?.takeIf { it.isFile }?.let { put("commentary", it.name) }
            put("cropMode", cropMode.name)
            put("cropZoom", cropZoom.toDouble())
            put("cropFocusX", cropFocusX.toDouble())
            put("cropFocusY", cropFocusY.toDouble())
        }
        File(directory, "${videoFile.nameWithoutExtension}.json").writeText(metadata.toString(2))
    }

    fun removePartial(
        videoFile: File,
        subtitleFile: File,
        commentaryFile: File? = null
    ) {
        videoFile.delete()
        subtitleFile.delete()
        commentaryFile?.delete()
        File(directory, "${videoFile.nameWithoutExtension}.json").delete()
    }

    fun saveToGallery(clip: ProducedClip): Uri {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, clip.videoFile.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/東皇剪輯")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val destination = resolver.insert(collection, values)
            ?: throw IllegalStateException("无法在系统相册创建视频")

        try {
            resolver.openOutputStream(destination)?.use { output ->
                clip.videoFile.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("无法写入系统相册")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val published = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(destination, published, null, null)
            }
            return destination
        } catch (exception: Exception) {
            resolver.delete(destination, null, null)
            throw exception
        }
    }

    private fun readRecord(metadataFile: File): ProducedClip? = try {
        val metadata = JSONObject(metadataFile.readText())
        ProducedClip(
            videoFile = File(directory, metadata.getString("video")),
            subtitleFile = File(directory, metadata.getString("subtitle")),
            title = metadata.getString("title"),
            tag = metadata.optString("tag", "通用"),
            startMs = metadata.getLong("startMs"),
            endMs = metadata.getLong("endMs"),
            durationMs = metadata.getLong("durationMs"),
            sourceUri = metadata.getString("sourceUri"),
            gainDb = metadata.optDouble("gainDb", 0.0).toFloat(),
            createdAt = metadata.getLong("createdAt"),
            isRevision = metadata.optBoolean("isRevision", false),
            commentaryFile = metadata.optString("commentary")
                .takeIf(String::isNotBlank)
                ?.let { File(directory, it) },
            cropMode = CropMode.entries.firstOrNull {
                it.name == metadata.optString("cropMode")
            } ?: CropMode.ORIGINAL,
            cropZoom = metadata.optDouble("cropZoom", 1.25).toFloat().coerceIn(1f, 2f),
            cropFocusX = metadata.optDouble("cropFocusX", 0.5).toFloat().coerceIn(0f, 1f),
            cropFocusY = metadata.optDouble("cropFocusY", 0.5).toFloat().coerceIn(0f, 1f)
        )
    } catch (exception: Exception) {
        throw IllegalStateException("读取成品信息失败：${metadataFile.name}", exception)
    }
}
