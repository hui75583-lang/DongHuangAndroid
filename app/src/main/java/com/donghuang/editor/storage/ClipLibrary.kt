package com.donghuang.editor.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
    val isRevision: Boolean = false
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
        isRevision: Boolean = false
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
        }
        File(directory, "${videoFile.nameWithoutExtension}.json").writeText(metadata.toString(2))
    }

    fun removePartial(videoFile: File, subtitleFile: File) {
        videoFile.delete()
        subtitleFile.delete()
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
            isRevision = metadata.optBoolean("isRevision", false)
        )
    } catch (exception: Exception) {
        throw IllegalStateException("读取成品信息失败：${metadataFile.name}", exception)
    }
}
