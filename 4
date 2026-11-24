package com.donghuang.editor.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

enum class SourceType { RAW_REPLAY, EDITED_CLIP, UNKNOWN }
enum class AnalysisStatus { PENDING, ANALYZING, PAUSED, DONE, FAILED }

data class LinkProgressRecord(
    val url: String,
    val title: String = "",
    val dateLabel: String = "",
    val sourceType: SourceType = SourceType.UNKNOWN,
    val totalDurationSec: Long = 0L,
    val processedUntilSec: Long = 0L,
    val status: AnalysisStatus = AnalysisStatus.PENDING,
    val updatedAt: Long = System.currentTimeMillis()
)

class ReplayProgressManager(context: Context) {
    private val file = File(context.applicationContext.filesDir, "donghuang_replay_progress.json")
    private val mutex = Mutex()

    private fun extractUniqueKey(url: String): String {
        val regex = Regex("(BV[0-9A-Za-z]{10})")
        return regex.find(url)?.value ?: url.trim()
    }

    private fun readMap(): MutableMap<String, LinkProgressRecord> {
        if (!file.exists()) return mutableMapOf()
        return try {
            val root = JSONObject(file.readText())
            val map = mutableMapOf<String, LinkProgressRecord>()
            root.keys().forEach { key ->
                val obj = root.getJSONObject(key)
                map[key] = LinkProgressRecord(
                    url = obj.optString("url", key),
                    title = obj.optString("title", ""),
                    dateLabel = obj.optString("dateLabel", ""),
                    sourceType = try { SourceType.valueOf(obj.optString("sourceType", "UNKNOWN")) } catch (_: Exception) { SourceType.UNKNOWN },
                    totalDurationSec = obj.optLong("totalDurationSec", 0L),
                    processedUntilSec = obj.optLong("processedUntilSec", 0L),
                    status = try { AnalysisStatus.valueOf(obj.optString("status", "PENDING")) } catch (_: Exception) { AnalysisStatus.PENDING },
                    updatedAt = obj.optLong("updatedAt", 0L)
                )
            }
            map
        } catch (_: Exception) {
            if (file.exists()) { file.renameTo(File(file.parent, "${file.name}.bak")) }
            mutableMapOf()
        }
    }

    private fun writeMap(map: Map<String, LinkProgressRecord>) {
        val parent = file.parentFile ?: return
        parent.mkdirs()
        val root = JSONObject()
        map.forEach { (key, rec) ->
            root.put(key, JSONObject().apply {
                put("url", rec.url); put("title", rec.title); put("dateLabel", rec.dateLabel)
                put("sourceType", rec.sourceType.name); put("totalDurationSec", rec.totalDurationSec)
                put("processedUntilSec", rec.processedUntilSec); put("status", rec.status.name)
                put("updatedAt", rec.updatedAt)
            })
        }
        val tmpFile = File(parent, "${file.name}.tmp")
        tmpFile.writeText(root.toString(2))
        if (file.exists()) { file.delete() }
        tmpFile.renameTo(file)
    }

    suspend fun isAlreadyAnalyzed(url: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { readMap()[extractUniqueKey(url)]?.status == AnalysisStatus.DONE }
    }

    suspend fun getProgress(url: String): LinkProgressRecord? = withContext(Dispatchers.IO) {
        mutex.withLock { readMap()[extractUniqueKey(url)] }
    }

    suspend fun saveProgress(record: LinkProgressRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val map = readMap()
            val key = extractUniqueKey(record.url)
            map[key] = record.copy(url = record.url.trim(), updatedAt = System.currentTimeMillis())
            writeMap(map)
        }
    }

    suspend fun removeProgress(url: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val map = readMap()
            map.remove(extractUniqueKey(url))
            writeMap(map)
        }
    }
}
