package com.donghuang.editor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.donghuang.editor.ai.ClipSegment
import com.donghuang.editor.ai.SemiAutoClipper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { DongHuangEditorScreen() }
        }
    }
}

@UnstableApi
@Composable
fun DongHuangEditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipper = remember { SemiAutoClipper(context) }

    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var srtLines by remember { mutableStateOf<List<Triple<Long, Long, String>>>(emptyList()) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf("") }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            selectedVideoUri = it
            try {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {}
            exoPlayer.setMediaItem(MediaItem.fromUri(it))
            exoPlayer.prepare()
        }
    }

    val srtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch(Dispatchers.IO) {
                val rawText = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { reader -> reader.readText() }.orEmpty()
                val lines = parseSrt(rawText)
                withContext(Dispatchers.Main) {
                    srtLines = lines
                    Toast.makeText(context, "字幕解析成功，共 ${lines.size} 条", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (selectedVideoUri != null) {
                AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer } }, modifier = Modifier.fillMaxSize())
            } else {
                Text("请先选择视频文件")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Button(onClick = { videoPicker.launch(arrayOf("video/*")) }) { Text("选视频") }
            Button(onClick = { srtPicker.launch(arrayOf("*/*")) }) { Text("选字幕(SRT)") }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = {
                val videoUri = selectedVideoUri
                if (videoUri == null || srtLines.isEmpty()) {
                    Toast.makeText(context, "请先选择视频和字幕", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                isExporting = true
                scope.launch {
                    val segments = withContext(Dispatchers.Default) { clipper.findFunnySegments(srtLines) }
                    if (segments.isEmpty()) {
                        isExporting = false; exportProgress = ""
                        Toast.makeText(context, "没有找到符合关键词的片段", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val outputDir = File(context.getExternalFilesDir(null), "DongHuang_Clips").apply { mkdirs() }
                    var successCount = 0
                    segments.forEachIndexed { index, segment ->
                        exportProgress = "正在导出: ${index + 1}/${segments.size}"
                        val safeReason = sanitizeFileNamePart(segment.reason).ifBlank { "片段" }
                        val outFile = File(outputDir, "片段_${index + 1}_$safeReason.mp4")
                        val ok = withContext(Dispatchers.Main) { exportSingleClipSuspend(clipper, videoUri, segment, outFile) }
                        if (ok) successCount++
                    }
                    isExporting = false
                    exportProgress = "完成 $successCount/${segments.size} 段 -> ${outputDir.absolutePath}"
                    Toast.makeText(context, "导出结束：成功 $successCount/${segments.size} 段", Toast.LENGTH_LONG).show()
                }
            },
            enabled = !isExporting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isExporting) exportProgress.ifBlank { "正在导出..." } else "一键自动分析并切片")
        }
    }

    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }
}

@UnstableApi
private suspend fun exportSingleClipSuspend(clipper: SemiAutoClipper, sourceVideoUri: Uri, segment: ClipSegment, outputFile: File): Boolean = suspendCancellableCoroutine { cont ->
    clipper.exportSingleClip(
        sourceVideoUri = sourceVideoUri, segment = segment, outputFile = outputFile,
        onSuccess = { if (cont.isActive) cont.resume(true) },
        onError = { if (cont.isActive) cont.resume(false) }
    )
}

private fun sanitizeFileNamePart(raw: String): String {
    return raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_").trim().take(12)
}

fun parseSrt(srtText: String): List<Triple<Long, Long, String>> {
    val lines = mutableListOf<Triple<Long, Long, String>>()
    val normalized = srtText.replace("\r\n", "\n").replace("\r", "\n").trim()
    if (normalized.isEmpty()) return lines
    val blocks = normalized.split(Regex("\\n\\s*\\n"))
    for (block in blocks) {
        val parts = block.lines().filter { it.isNotBlank() }
        if (parts.size >= 2) {
            val timeLine = if (parts[0].contains("-->")) parts[0] else parts.getOrElse(1) { "" }
            val textStartIndex = if (parts[0].contains("-->")) 1 else 2
            val text = parts.drop(textStartIndex).joinToString(" ").trim()
            val times = timeLine.split("-->")
            if (times.size == 2 && text.isNotEmpty()) {
                val start = parseTimeToMs(times[0]); val end = parseTimeToMs(times[1])
                if (start != null && end != null) lines.add(Triple(start, end, text))
            }
        }
    }
    return lines
}

fun parseTimeToMs(time: String): Long? {
    return try {
        val parts = time.trim().replace(",", ".").split(":")
        if (parts.size != 3) return null
        val hours = parts[0].trim().toLong(); val minutes = parts[1].trim().toLong(); val seconds = parts[2].trim().toDouble()
        (hours * 3_600_000L) + (minutes * 60_000L) + (seconds * 1000.0).toLong()
    } catch (_: Exception) { null }
}
