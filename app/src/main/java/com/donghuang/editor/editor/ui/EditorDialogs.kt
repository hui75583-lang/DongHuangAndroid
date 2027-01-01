package com.donghuang.editor.editor.ui

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.donghuang.editor.ai.Cue
import com.donghuang.editor.parseSubtitle
import com.donghuang.editor.formatDuration
import com.donghuang.editor.editor.core.ClipRange
import com.donghuang.editor.editor.core.CommentaryOverlay
import com.donghuang.editor.editor.core.CropMode
import com.donghuang.editor.editor.core.TimelineState
import com.donghuang.editor.editor.core.suggestCommentary
import com.donghuang.editor.storage.ProducedClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

private val editorCardColor = Color(0xFF1A1917)
private val editorGoldColor = Color(0xFFD8B46A)
private val editorMutedColor = Color(0xFFB5A992)

@UnstableApi
@Composable
fun ClipEditorDialog(
    clip: ProducedClip,
    onDismiss: () -> Unit,
    onExport: (List<ClipRange>, CropMode, Float, Float, Float, List<CommentaryOverlay>) -> Unit
) {
    val context = LocalContext.current
    val previewPlayer = remember(clip.videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(clip.videoFile)))
            prepare()
        }
    }
    DisposableEffect(previewPlayer) {
        onDispose { previewPlayer.release() }
    }
    val durationMs = clip.durationMs.coerceAtLeast(1_000L)
    val durationSeconds = durationMs / 1_000f
    var previewPositionMs by remember(clip.videoFile.absolutePath) { mutableStateOf(0L) }
    var timeline by remember(clip.videoFile.absolutePath) {
        mutableStateOf(
            TimelineState(
                selection = ClipRange(0L, durationMs),
                cropMode = clip.cropMode,
                cropZoom = clip.cropZoom,
                cropFocusX = clip.cropFocusX,
                cropFocusY = clip.cropFocusY
            )
        )
    }
    val loadedSource by produceState(false to emptyList<Cue>(), clip.subtitleFile.absolutePath) {
        value = withContext(Dispatchers.IO) {
            true to runCatching { parseSubtitle(clip.subtitleFile.readText(Charsets.UTF_8)) }
                .getOrDefault(emptyList())
        }
    }
    val sourceCues = loadedSource.second
    val loadedOverlaysState by produceState(
        Triple(false, false, emptyList<CommentaryOverlay>()),
        clip.commentaryFile?.absolutePath
    ) {
        value = withContext(Dispatchers.IO) {
            val savedFile = clip.commentaryFile?.takeIf { it.isFile }
            val overlays = savedFile?.let { file ->
                runCatching { parseSubtitle(file.readText(Charsets.UTF_8)) }
                    .getOrDefault(emptyList())
                    .mapIndexed { index, cue ->
                        CommentaryOverlay("saved-$index", cue.startMs, cue.endMs, cue.text)
                    }
            }.orEmpty()
            Triple(true, savedFile != null, overlays)
        }
    }
    val loadedOverlays = loadedOverlaysState.third
    var initialized by remember(clip.videoFile.absolutePath) { mutableStateOf(false) }
    LaunchedEffect(loadedSource.first, loadedOverlaysState.first) {
        if (!initialized && loadedSource.first && loadedOverlaysState.first) {
            timeline = timeline.copy(
                overlays = if (loadedOverlaysState.second) loadedOverlays
                else suggestCommentary(sourceCues, durationMs)
            )
            initialized = true
        }
    }
    LaunchedEffect(previewPlayer) {
        while (true) {
            previewPositionMs = previewPlayer.currentPosition
            delay(100L)
        }
    }
    val currentRange = timeline.selection
    val segments = timeline.segments()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = editorCardColor,
        title = { Text("编辑成片", color = editorGoldColor, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clipToBounds()
                ) {
                    AndroidView(
                        factory = { viewContext ->
                            texturePlayerView(viewContext).apply {
                                player = previewPlayer
                                useController = true
                                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = if (timeline.cropMode == CropMode.CENTER_ZOOM) {
                                    timeline.cropZoom
                                } else {
                                    1f
                                }
                                scaleX = scale
                                scaleY = scale
                                translationX = (0.5f - timeline.cropFocusX) *
                                    (scale - 1f) * size.width
                                translationY = (0.5f - timeline.cropFocusY) *
                                    (scale - 1f) * size.height
                            }
                    )
                    timeline.overlays.firstOrNull {
                        it.text.isNotBlank() && previewPositionMs in it.startMs until it.endMs
                    }?.let { overlay ->
                        Text(
                            overlay.text,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xB8000000))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
                Text("选择保留范围，再添加切点；每段会单独导出，原片不会覆盖。", color = editorMutedColor, fontSize = 12.sp)
                RangeSlider(
                    value = currentRange.startMs / 1_000f..currentRange.endMs / 1_000f,
                    onValueChange = {
                        timeline = timeline.copy(
                            selection = ClipRange(
                                (it.start * 1_000).roundToLong(),
                                (it.endInclusive * 1_000).roundToLong()
                            )
                        )
                    },
                    valueRange = 0f..durationSeconds,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "${formatDuration(currentRange.startMs)} – ${formatDuration(currentRange.endMs)}",
                    color = editorGoldColor,
                    fontSize = 13.sp
                )
                Text(
                    "播放头 ${formatDuration(previewPositionMs.coerceIn(0L, durationMs))}",
                    color = editorMutedColor,
                    fontSize = 12.sp
                )
                Slider(
                    value = previewPositionMs.coerceIn(0L, durationMs) / 1_000f,
                    onValueChange = { seconds ->
                        val position = (seconds * 1_000).roundToLong()
                        previewPlayer.seekTo(position)
                        previewPositionMs = position
                    },
                    valueRange = 0f..durationSeconds,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            timeline = timeline.splitAt(previewPositionMs)
                        },
                        enabled = segments.any {
                            previewPositionMs - it.startMs >= 1_000L &&
                                it.endMs - previewPositionMs >= 1_000L
                        }
                    ) { Text("在播放头拆分", color = editorGoldColor) }
                    Text("当前 ${segments.size} 段", color = editorMutedColor, modifier = Modifier.align(Alignment.CenterVertically))
                }
                timeline.splitPoints.sorted().forEach { point ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("切点 ${formatDuration(point)}", color = editorMutedColor, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { timeline = timeline.copy(splitPoints = timeline.splitPoints - point) }) {
                            Text("删除切点", color = editorGoldColor)
                        }
                    }
                }
                Text("画面重构", color = editorGoldColor, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { timeline = timeline.copy(cropMode = CropMode.ORIGINAL) }) {
                        Text(if (timeline.cropMode == CropMode.ORIGINAL) "✓ 原比例" else "原比例", color = editorGoldColor)
                    }
                    OutlinedButton(onClick = { timeline = timeline.copy(cropMode = CropMode.CENTER_ZOOM) }) {
                        Text(if (timeline.cropMode == CropMode.CENTER_ZOOM) "✓ 居中近景" else "居中近景", color = editorGoldColor)
                    }
                }
                if (timeline.cropMode == CropMode.CENTER_ZOOM) {
                    Text(
                        "裁切放大 ${(timeline.cropZoom * 100).roundToLong()}%",
                        color = editorMutedColor,
                        fontSize = 12.sp
                    )
                    Slider(
                        value = timeline.cropZoom,
                        onValueChange = { timeline = timeline.copy(cropZoom = it) },
                        valueRange = 1f..2f
                    )
                    Text("左右构图", color = editorMutedColor, fontSize = 12.sp)
                    Slider(
                        value = timeline.cropFocusX,
                        onValueChange = { timeline = timeline.copy(cropFocusX = it) },
                        valueRange = 0f..1f
                    )
                    Text("上下构图", color = editorMutedColor, fontSize = 12.sp)
                    Slider(
                        value = timeline.cropFocusY,
                        onValueChange = { timeline = timeline.copy(cropFocusY = it) },
                        valueRange = 0f..1f
                    )
                }
                Text(
                    "解释文字（旁白字幕）· 本地基础字幕建议，不是 AI 生成",
                    color = editorGoldColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                if (!initialized) {
                    Text("正在读取本地字幕…", color = editorMutedColor, fontSize = 12.sp)
                } else if (timeline.overlays.isEmpty()) {
                    Text("尚无解释文字，可自动生成建议或自行添加。", color = editorMutedColor, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { timeline = timeline.copy(overlays = suggestCommentary(sourceCues, durationMs)) },
                        enabled = sourceCues.isNotEmpty()
                    ) { Text("生成本地建议", color = editorGoldColor) }
                    OutlinedButton(
                        onClick = {
                            val range = currentRange
                            timeline = timeline.copy(overlays = timeline.overlays + CommentaryOverlay(
                                id = "manual-${System.nanoTime()}",
                                startMs = range.startMs,
                                endMs = range.endMs,
                                text = ""
                            ))
                        }
                    ) { Text("添加解释文字", color = editorGoldColor) }
                }
                timeline.overlays.forEachIndexed { index, overlay ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF25231F), RoundedCornerShape(10.dp))
                            .padding(9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("文字 ${index + 1}", color = editorMutedColor, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                timeline = timeline.copy(overlays = timeline.overlays.filterNot { it.id == overlay.id })
                            }) {
                                Text("删除", color = editorGoldColor)
                            }
                        }
                        OutlinedTextField(
                            value = overlay.text,
                            onValueChange = { text ->
                                timeline = timeline.copy(overlays = timeline.overlays.map {
                                    if (it.id == overlay.id) it.copy(text = text) else it
                                })
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("写一句帮助理解剧情的提示") },
                            minLines = 1,
                            maxLines = 3
                        )
                        val start = overlay.startMs.coerceIn(0L, durationMs - 1L)
                        val end = overlay.endMs.coerceIn(start + 1L, durationMs)
                        RangeSlider(
                            value = start / 1_000f..end / 1_000f,
                            onValueChange = { range ->
                                val newStart = (range.start * 1_000).roundToLong()
                                val newEnd = (range.endInclusive * 1_000).roundToLong()
                                timeline = timeline.copy(overlays = timeline.overlays.map {
                                    if (it.id == overlay.id) it.copy(
                                        startMs = newStart,
                                        endMs = maxOf(newEnd, newStart + 1L).coerceAtMost(durationMs)
                                    ) else it
                                })
                            },
                            valueRange = 0f..durationSeconds,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${formatDuration(start)} – ${formatDuration(end)}",
                            color = editorMutedColor,
                            fontSize = 11.sp
                        )
                    }
                }
                Text(
                    "解释文字会烧录进 MP4，并附带 SRT；可在预览中检查时间和位置。",
                    color = editorMutedColor,
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExport(
                        segments,
                        timeline.cropMode,
                        timeline.cropZoom,
                        timeline.cropFocusX,
                        timeline.cropFocusY,
                        timeline.overlays.filter { it.text.isNotBlank() }
                    )
                },
                enabled = segments.isNotEmpty()
            ) { Text("导出 ${segments.size} 段") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("取消", color = editorGoldColor) }
        }
    )
}

@UnstableApi
@Composable
fun FullScreenClipPlayerDialog(
    clip: ProducedClip,
    player: ExoPlayer,
    onDismiss: () -> Unit
) {
    var zoom by remember(clip.videoFile.absolutePath) { mutableStateOf(1f) }
    var offsetX by remember(clip.videoFile.absolutePath) { mutableStateOf(0f) }
    var offsetY by remember(clip.videoFile.absolutePath) { mutableStateOf(0f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(2_800L)
            controlsVisible = false
        }
    }
    LaunchedEffect(player) {
        while (true) {
            isPlaying = player.isPlaying
            delay(250L)
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.pause() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                            zoom = nextZoom
                            val maxX = size.width * (nextZoom - 1f) / 2f
                            val maxY = size.height * (nextZoom - 1f) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            controlsVisible = true
                        }
                    }
                    .clickable { controlsVisible = !controlsVisible }
            ) {
                AndroidView(
                    factory = { viewContext ->
                        texturePlayerView(viewContext).apply {
                            this.player = player
                            useController = false
                            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { controlsVisible = !controlsVisible }
                        .clipToBounds()
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offsetX
                            translationY = offsetY
                        }
                )
                if (controlsVisible) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(Color(0x88000000))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("收起", color = Color.White, modifier = Modifier.clickable(onClick = onDismiss))
                        Text(
                            clip.title,
                            color = Color.White,
                            modifier = Modifier.weight(1f).padding(start = 16.dp),
                            maxLines = 1
                        )
                        Text(
                            "点按隐藏控制 · 双指缩放",
                            color = Color(0xFFDDD6C8),
                            fontSize = 11.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0x88000000))
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isPlaying) "暂停" else "播放",
                            color = Color.White,
                            modifier = Modifier.clickable {
                                if (player.isPlaying) player.pause() else player.play()
                                isPlaying = player.isPlaying
                            }
                        )
                        Text("缩放 ${(zoom * 100).roundToLong()}%", color = editorMutedColor)
                        Text(
                            "重置缩放",
                            color = Color.White,
                            modifier = Modifier.clickable {
                                zoom = 1f
                                offsetX = 0f
                                offsetY = 0f
                            }
                        )
                    }
                }

            }
        }
    }
}

private fun texturePlayerView(context: android.content.Context): PlayerView =
    LayoutInflater.from(context).inflate(
        com.donghuang.editor.R.layout.player_texture,
        null,
        false
    ) as PlayerView
