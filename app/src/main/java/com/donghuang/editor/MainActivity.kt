package com.donghuang.editor

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.donghuang.editor.ai.Cue
import com.donghuang.editor.ai.PickedSegment
import com.donghuang.editor.ai.OfflineSpeechRecognizer
import com.donghuang.editor.ai.SemiAutoClipper
import com.donghuang.editor.ai.buildSrtForSegment
import com.donghuang.editor.ai.label
import com.donghuang.editor.ai.pickSegments
import com.donghuang.editor.editor.core.ClipRange
import com.donghuang.editor.editor.core.CommentaryOverlay
import com.donghuang.editor.editor.core.CropMode
import com.donghuang.editor.editor.core.commentaryToSrt
import com.donghuang.editor.editor.core.mapRangeToSource
import com.donghuang.editor.editor.core.overlaysForRange
import com.donghuang.editor.editor.ui.ClipEditorDialog
import com.donghuang.editor.editor.ui.FullScreenClipPlayerDialog
import com.donghuang.editor.storage.ClipLibrary
import com.donghuang.editor.storage.ProducedClip
import com.donghuang.editor.update.AppUpdate
import com.donghuang.editor.update.AppUpdater
import com.donghuang.editor.util.AudioTrackInfo
import com.donghuang.editor.util.AudioTrackInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private val backgroundColor = Color(0xFF10100F)
private val cardColor = Color(0xFF1A1917)
private val goldColor = Color(0xFFD8B46A)
private val darkGoldColor = Color(0xFF8F7446)
private val disabledColor = Color(0xFF393733)
private const val DAILY_CLIP_TARGET = 3

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                AppEntry()
            }
        }
    }
}

@Composable
private fun AppEntry() {
    var showSplash by remember { mutableStateOf(true) }
    if (showSplash) {
        StartupSplash(onFinished = { showSplash = false })
    } else {
        DongHuangEditorScreen()
    }
}

@Composable
private fun StartupSplash(onFinished: () -> Unit) {
    val backgroundAlpha = remember { Animatable(0f) }
    val glowScale = remember { Animatable(0.82f) }
    val avatarAlpha = remember { Animatable(0f) }
    val avatarOffset = remember { Animatable(20f) }
    val titleAlpha = remember { Animatable(0f) }
    val letterSpacing = remember { Animatable(12f) }
    val subtitleAlpha = remember { Animatable(0f) }
    val wholeAlpha = remember { Animatable(1f) }
    val highlightProgress = remember { Animatable(0f) }
    val highlighted = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch {
                delay(1_400)
                highlightProgress.animateTo(1f, tween(200))
                highlighted.animateTo(1f, tween(150))
                delay(650)
                highlighted.animateTo(0f, tween(200))
            }
            launch { glowScale.animateTo(1f, tween(400)) }
            backgroundAlpha.animateTo(1f, tween(400))
            launch { avatarOffset.animateTo(0f, tween(500)) }
            avatarAlpha.animateTo(1f, tween(500))
            launch { letterSpacing.animateTo(2.4f, tween(500)) }
            titleAlpha.animateTo(1f, tween(500))
            delay(200)
            subtitleAlpha.animateTo(1f, tween(300))
            delay(100)
            wholeAlpha.animateTo(0f, tween(200))
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor.copy(alpha = backgroundAlpha.value * wholeAlpha.value)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(300.dp * glowScale.value)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        goldColor.copy(alpha = 0.30f * backgroundAlpha.value * wholeAlpha.value),
                        goldColor.copy(alpha = 0.10f * backgroundAlpha.value * wholeAlpha.value),
                        Color.Transparent
                    )
                )
            )
        }

        Column(
            modifier = Modifier.padding(bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(com.donghuang.editor.R.drawable.splash_line_art),
                contentDescription = "黑底白线双人头像",
                modifier = Modifier
                    .size(150.dp)
                    .graphicsLayer {
                        alpha = avatarAlpha.value * wholeAlpha.value
                        translationY = avatarOffset.value * density
                    }
            )

            Row(
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha.value * wholeAlpha.value
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "東",
                    color = goldColor.copy(alpha = titleAlpha.value * wholeAlpha.value),
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = letterSpacing.value.sp
                )
                Text(
                    "黄",
                    color = Color(
                        red = (goldColor.red + (Color.White.red - goldColor.red) * highlighted.value),
                        green = (goldColor.green + (Color.White.green - goldColor.green) * highlighted.value),
                        blue = (goldColor.blue + (Color.White.blue - goldColor.blue) * highlighted.value),
                        alpha = titleAlpha.value * wholeAlpha.value
                    ),
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = letterSpacing.value.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "剪辑",
                color = goldColor.copy(alpha = subtitleAlpha.value * wholeAlpha.value),
                fontSize = 17.sp,
                letterSpacing = 3.sp
            )
        }

        if (highlightProgress.value > 0f && highlightProgress.value < 1f && titleAlpha.value > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 168.dp)
                    .size(width = 52.dp, height = 2.dp)
                    .graphicsLayer {
                        translationX = (highlightProgress.value - 0.5f) * 70.dp.toPx()
                        alpha = (1f - highlightProgress.value) * wholeAlpha.value
                    }
                    .background(Color.White)
            )
        }
    }
}

@UnstableApi
@Composable
fun DongHuangEditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipper = remember { SemiAutoClipper(context.applicationContext) }
    val inspector = remember { AudioTrackInspector(context.applicationContext) }
    val speechRecognizer = remember { OfflineSpeechRecognizer(context.applicationContext) }
    val library = remember { ClipLibrary(context.applicationContext) }
    val appUpdater = remember { AppUpdater(context.applicationContext) }
    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var selectedVideoName by remember { mutableStateOf("") }
    var cues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    var audioInfo by remember { mutableStateOf<AudioTrackInfo?>(null) }
    var isCheckingAudio by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var operationError by remember { mutableStateOf<String?>(null) }
    var producedClips by remember { mutableStateOf(emptyList<ProducedClip>()) }
    var clipToSave by remember { mutableStateOf<ProducedClip?>(null) }
    var clipToEdit by remember { mutableStateOf<ProducedClip?>(null) }
    var clipToPlay by remember { mutableStateOf<ProducedClip?>(null) }
    var showTranscriptEditor by remember { mutableStateOf(false) }
    var transcriptDraft by remember { mutableStateOf("") }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateInProgress by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0f) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<AppUpdate?>(null) }
    var stagedUpdateApk by remember { mutableStateOf<File?>(null) }

    val unknownSourcesSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val apk = stagedUpdateApk
        if (appUpdater.canInstallPackages() && apk != null) {
            context.startActivity(appUpdater.install(apk))
        }
    }

    fun requestInstallUpdate(apk: File) {
        stagedUpdateApk = apk
        if (appUpdater.canInstallPackages()) {
            context.startActivity(appUpdater.install(apk))
        } else {
            unknownSourcesSettings.launch(appUpdater.unknownSourcesSettingsIntent())
        }
    }

    fun checkForAppUpdate() {
        if (updateInProgress) return
        updateInProgress = true
        updateMessage = null
        scope.launch {
            try {
                availableUpdate = withContext(Dispatchers.IO) {
                    appUpdater.checkForUpdate()
                }
                if (availableUpdate == null) {
                    updateMessage = "目前已是最新版本"
                } else {
                    showUpdateDialog = true
                }
            } catch (exception: Exception) {
                updateMessage = exception.message ?: "检查更新失败，请稍后重试"
            } finally {
                updateInProgress = false
            }
        }
    }

    fun downloadAndInstallUpdate(update: AppUpdate) {
        if (updateInProgress) return
        updateInProgress = true
        updateProgress = 0f
        updateMessage = null
        scope.launch {
            try {
                val apk = appUpdater.download(update) { updateProgress = it }
                showUpdateDialog = false
                requestInstallUpdate(apk)
            } catch (exception: Exception) {
                updateMessage = exception.message ?: "下载更新失败，请稍后重试"
            } finally {
                updateInProgress = false
            }
        }
    }

    fun refreshLibrary() {
        try {
            producedClips = library.list()
            operationError = null
        } catch (exception: Exception) {
            operationError = exception.message ?: "读取成品箱失败"
        }
    }

    LaunchedEffect(Unit) {
        refreshLibrary()
    }

    val galleryPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = clipToSave
        clipToSave = null
        if (granted && target != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { library.saveToGallery(target) }
                    Toast.makeText(context, "已保存到系统相册/Movies/東黄剪辑", Toast.LENGTH_LONG).show()
                } catch (exception: Exception) {
                    operationError = exception.message ?: "保存到系统相册失败"
                }
            }
        } else if (target != null) {
            operationError = "需要存储权限才能保存到系统相册"
        }
    }

    fun saveToGallery(clip: ProducedClip) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            clipToSave = clip
            galleryPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { library.saveToGallery(clip) }
                Toast.makeText(context, "已保存到系统相册/Movies/東黄剪辑", Toast.LENGTH_LONG).show()
            } catch (exception: Exception) {
                operationError = exception.message ?: "保存到系统相册失败"
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedVideoUri = uri
            selectedVideoName = queryDisplayName(context, uri) ?: "已选择视频"
            audioInfo = null
            cues = emptyList()
            isCheckingAudio = true
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                operationError = "视频访问授权无法保留，重启应用后可能需要重新选择"
            }
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            scope.launch {
                val result = withContext(Dispatchers.IO) { inspector.inspect(uri) }
                audioInfo = result
                isCheckingAudio = false
                if (!result.accepted) {
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val todayClips = producedClips.count { isToday(it.createdAt) && !it.isRevision }
    val remainingToday = (DAILY_CLIP_TARGET - todayClips).coerceAtLeast(0)
    val hasValidAudio = audioInfo?.accepted == true
    val readyToStart = selectedVideoUri != null && hasValidAudio &&
        !isCheckingAudio && !isRunning && remainingToday > 0
    val mainButtonText = when {
        isRunning -> "⏳ 出片中…去流水线看进度"
        selectedVideoUri == null || isCheckingAudio || !hasValidAudio ->
            "请先选一个有声音的视频"
        remainingToday == 0 -> "今日已完成 ${DAILY_CLIP_TARGET} 条"
        cues.isEmpty() -> "🚀 自动识别语音并出片·今日${minOf(DAILY_CLIP_TARGET, remainingToday)}条"
        else -> "🚀 开始自动出片·今日${minOf(DAILY_CLIP_TARGET, remainingToday)}条"
    }

    suspend fun exportOne(
        sourceUri: Uri,
        picked: PickedSegment,
        gainDb: Float,
        batchPrefix: String,
        isRevision: Boolean = false,
        cropMode: CropMode = CropMode.ORIGINAL,
        cropZoom: Float = 1.25f,
        cropFocusX: Float = 0.5f,
        cropFocusY: Float = 0.5f,
        commentary: List<CommentaryOverlay> = emptyList(),
        saveCommentary: Boolean = false
    ): ProducedClip {
        val outputDirectory = withContext(Dispatchers.IO) {
            if (!library.directory.exists() && !library.directory.mkdirs()) {
                throw IllegalStateException("无法创建成品目录")
            }
            library.directory
        }
        val safeName = sanitizeFileNamePart(picked.title).ifBlank { "片段" }
        val base = "${batchPrefix}_${safeName}_${picked.fingerprint.take(6)}"
        val videoFile = File(outputDirectory, "$base.mp4")
        val subtitleFile = File(outputDirectory, "$base.srt")
        val commentaryFile = File(outputDirectory, "$base.commentary.srt")
        try {
            exportSingleClipSuspend(
                clipper = clipper,
                sourceVideoUri = sourceUri,
                segment = picked.toClipSegment(),
                outputFile = videoFile,
                gainDb = gainDb,
                cropMode = cropMode,
                cropZoom = cropZoom,
                cropFocusX = cropFocusX,
                cropFocusY = cropFocusY,
                textOverlays = commentary
            )
            withContext(Dispatchers.IO) {
                if (!videoFile.isFile || videoFile.length() == 0L) {
                    throw IllegalStateException("视频导出完成回调后没有有效 MP4 文件")
                }
                subtitleFile.writeText(buildSrtForSegment(picked), Charsets.UTF_8)
                if (saveCommentary) {
                    commentaryFile.writeText(commentaryToSrt(commentary), Charsets.UTF_8)
                }
                library.saveRecord(
                    videoFile,
                    subtitleFile,
                    picked.toClipSegment(),
                    picked.durationMs,
                    sourceUri,
                    gainDb,
                    isRevision,
                    commentaryFile.takeIf { saveCommentary },
                    cropMode,
                    cropZoom,
                    cropFocusX,
                    cropFocusY
                )
            }
            return ProducedClip(
                videoFile = videoFile,
                subtitleFile = subtitleFile,
                title = picked.title,
                tag = picked.primaryChannel.label,
                startMs = picked.startMs,
                endMs = picked.endMs,
                durationMs = picked.durationMs,
                sourceUri = sourceUri.toString(),
                gainDb = gainDb,
                createdAt = System.currentTimeMillis(),
                isRevision = isRevision,
                commentaryFile = commentaryFile.takeIf { saveCommentary },
                cropMode = cropMode,
                cropZoom = cropZoom,
                cropFocusX = cropFocusX,
                cropFocusY = cropFocusY
            )
        } catch (exception: Exception) {
            withContext(Dispatchers.IO) {
                library.removePartial(videoFile, subtitleFile, commentaryFile)
            }
            throw exception
        }
    }

    fun startExport() {
        val sourceUri = selectedVideoUri ?: return
        val health = audioInfo?.takeIf { it.accepted } ?: return
        if (isRunning || remainingToday <= 0) return
        isRunning = true
        operationError = null
        scope.launch {
            try {
                val recognizedCues = if (cues.isEmpty()) {
                    if (!speechRecognizer.isModelReady()) {
                        progressText = "首次使用，准备下载离线识别模型…"
                        withContext(Dispatchers.IO) {
                            speechRecognizer.downloadModels { status ->
                                withContext(Dispatchers.Main) { progressText = status }
                            }
                        }
                    }
                    progressText = "正在本机识别视频语音…"
                    withContext(Dispatchers.IO) {
                        speechRecognizer.transcribe(sourceUri) { positionUs, durationUs ->
                            val percent = if (durationUs > 0L) {
                                (positionUs * 100 / durationUs).coerceIn(0L, 100L)
                            } else {
                                0L
                            }
                            withContext(Dispatchers.Main) {
                                progressText = "正在本机识别语音 $percent%"
                            }
                        }
                    }.also { recognized ->
                        cues = recognized
                    }
                } else {
                    cues
                }
                if (recognizedCues.isEmpty()) {
                    throw IllegalStateException("没有识别到清晰语音，确认视频有声音后再试")
                }
                val selected = withContext(Dispatchers.Default) {
                    pickSegments(recognizedCues, targetCount = remainingToday, talentQuota = 1)
                }
                if (selected.isEmpty()) {
                    throw IllegalStateException("没有找到满足双人对话/才艺门槛的片段")
                }
                val batchPrefix = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                var completed = 0
                for ((index, segment) in selected.withIndex()) {
                    progressText = "正在导出第 ${index + 1}/${selected.size} 条：${segment.title}"
                    val clip = exportOne(sourceUri, segment, health.gainDb, batchPrefix)
                    completed++
                    producedClips = listOf(clip) + producedClips
                    progressText = "已完成 $completed/${selected.size} 条"
                }
                Toast.makeText(context, "出片完成：$completed 条", Toast.LENGTH_LONG).show()
            } catch (exception: Exception) {
                operationError = exception.message ?: "导出失败"
                Toast.makeText(context, operationError, Toast.LENGTH_LONG).show()
            } finally {
                isRunning = false
                progressText = ""
                refreshLibrary()
            }
        }
    }

    fun exportEditedClip(
        clip: ProducedClip,
        ranges: List<ClipRange>,
        cropMode: CropMode,
        cropZoom: Float,
        cropFocusX: Float,
        cropFocusY: Float,
        commentary: List<CommentaryOverlay>
    ) {
        if (isRunning) return
        if (ranges.isEmpty() || ranges.any {
                it.endMs - it.startMs < 1_000L ||
                    mapRangeToSource(it, clip.startMs, clip.endMs, clip.durationMs) == null
            }
        ) {
            operationError = "每段需保留至少 1 秒，且不能超出原片段范围"
            return
        }
        isRunning = true
        operationError = null
        clipToEdit = null
        scope.launch {
            try {
                val sourceUri = Uri.parse(clip.sourceUri)
                val sourceCues = withContext(Dispatchers.IO) {
                    parseSubtitle(clip.subtitleFile.readText(Charsets.UTF_8)).map { cue ->
                        cue.copy(
                            startMs = cue.startMs + clip.startMs,
                            endMs = cue.endMs + clip.startMs
                        )
                    }
                }
                val batchPrefix = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                for ((index, range) in ranges.withIndex()) {
                    val sourceRange = mapRangeToSource(
                        range,
                        clip.startMs,
                        clip.endMs,
                        clip.durationMs
                    ) ?: throw IllegalArgumentException("选取范围超出原片段边界")
                    val picked = PickedSegment(
                        startMs = sourceRange.startMs,
                        endMs = sourceRange.endMs,
                        durationMs = range.endMs - range.startMs,
                        primaryChannel = com.donghuang.editor.ai.SegmentChannel.entries
                            .firstOrNull { it.label == clip.tag }
                            ?: com.donghuang.editor.ai.SegmentChannel.STORY,
                        allChannels = emptyList(),
                        score = 0f,
                        speakerCount = 0,
                        hookLine = clip.title,
                        title = "${clip.title}（调整版${index + 1}）",
                        fingerprint = "${System.currentTimeMillis()}_${range.startMs}_${range.endMs}",
                        sourceCues = sourceCues
                    )
                    progressText = "正在导出调整版 ${index + 1}/${ranges.size}：${clip.title}"
                    val newClip = exportOne(
                        sourceUri = sourceUri,
                        picked = picked,
                        gainDb = clip.gainDb,
                        batchPrefix = batchPrefix,
                        isRevision = true,
                        cropMode = cropMode,
                        cropZoom = cropZoom,
                        cropFocusX = cropFocusX,
                        cropFocusY = cropFocusY,
                        commentary = overlaysForRange(commentary, range),
                        saveCommentary = true
                    )
                    producedClips = listOf(newClip) + producedClips
                }
                clipToEdit = null
                Toast.makeText(context, "调整版已保存 ${ranges.size} 段，原片段保留", Toast.LENGTH_SHORT).show()
            } catch (exception: Exception) {
                operationError = exception.message ?: "重剪失败"
            } finally {
                isRunning = false
                progressText = ""
                refreshLibrary()
            }
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = backgroundColor) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = "東黄剪辑",
                color = goldColor,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = "本地视频选片 · 音轨自动检查",
                color = Color(0xFFB5A992),
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .background(Color.Black, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selectedVideoUri != null) {
                            AndroidView(
                                factory = { viewContext ->
                                    PlayerView(viewContext).apply {
                                        player = exoPlayer
                                        useController = true
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("选择本地录屏开始", color = Color(0xFF8D8981))
                        }
                    }
                }

                item {
                    Column {
                        OutlinedButton(
                            onClick = { videoPicker.launch(arrayOf("video/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isRunning
                        ) {
                            Text("① 选择本地视频", color = goldColor)
                        }
                        Text(
                            "② 自动识别语音字幕 · ③ 分析片段并逐条导出",
                            color = Color(0xFF8D8981),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }

                if (selectedVideoName.isNotBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardColor),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                if (selectedVideoName.isNotBlank()) {
                                    Text(
                                        "视频 · $selectedVideoName",
                                        color = Color(0xFFE7E2D8),
                                        fontSize = 12.sp
                                    )
                                }
                                if (cues.isNotEmpty()) {
                                    Text(
                                        "已自动识别 ${cues.size} 条语音字幕",
                                        color = Color(0xFF79D49A),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            transcriptDraft = cuesToSrt(cues)
                                            showTranscriptEditor = true
                                        },
                                        enabled = !isRunning,
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Text("查看 / 修改识别字幕", color = goldColor)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    AudioHealthCard(audioInfo, isCheckingAudio, selectedVideoUri != null)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("今日成片", color = goldColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "$todayClips/$DAILY_CLIP_TARGET",
                            color = Color(0xFFB5A992),
                            fontSize = 13.sp
                        )
                    }
                }

                if (producedClips.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardColor),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                "剪好的视频和对应字幕会显示在这里",
                                color = Color(0xFF8D8981),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(producedClips, key = { it.videoFile.absolutePath }) { clip ->
                        ClipCard(
                            clip = clip,
                            isBusy = isRunning,
                            onPlay = {
                                exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(clip.videoFile)))
                                exoPlayer.prepare()
                                exoPlayer.play()
                                clipToPlay = clip
                            },
                            onRecut = { clipToEdit = clip },
                            onSave = { saveToGallery(clip) }
                        )
                    }
                }
            }

            Text(
                "首次使用会下载离线中文模型；识别在本机运行，不上传视频或声音。",
                color = Color(0xFF8D8981),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    updateMessage.orEmpty(),
                    color = if (updateMessage?.contains("失败") == true) {
                        Color(0xFFFF8B80)
                    } else {
                        Color(0xFFB5A992)
                    },
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = ::checkForAppUpdate,
                    enabled = !updateInProgress
                ) {
                    Text(
                        if (updateInProgress && availableUpdate == null) "检查中…" else "检查更新",
                        color = goldColor
                    )
                }
            }
            if (updateInProgress && availableUpdate != null) {
                LinearProgressIndicator(
                    progress = { updateProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = goldColor,
                    trackColor = disabledColor
                )
                Text(
                    "正在下载更新 ${(updateProgress * 100).toInt()}%",
                    color = goldColor,
                    fontSize = 11.sp
                )
            }
            operationError?.let {
                Text(
                    text = it,
                    color = Color(0xFFFF8B80),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            if (isRunning) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = goldColor,
                    trackColor = disabledColor
                )
                Text(progressText, color = goldColor, fontSize = 12.sp)
            }
            Button(
                onClick = ::startExport,
                enabled = readyToStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (readyToStart) Color(0xFF228B57) else disabledColor,
                    disabledContainerColor = disabledColor,
                    contentColor = Color.White,
                    disabledContentColor = Color(0xFFB5B2AC)
                )
            ) {
                Text(mainButtonText, fontWeight = FontWeight.Bold)
            }
        }
    }
    clipToEdit?.let { clip ->
        ClipEditorDialog(
            clip = clip,
            onDismiss = { clipToEdit = null },
            onExport = { ranges, cropMode, cropZoom, cropFocusX, cropFocusY, overlays ->
                exportEditedClip(
                    clip,
                    ranges,
                    cropMode,
                    cropZoom,
                    cropFocusX,
                    cropFocusY,
                    overlays
                )
            }
        )
    }
    clipToPlay?.let { clip ->
        FullScreenClipPlayerDialog(
            clip = clip,
            player = exoPlayer,
            onDismiss = { clipToPlay = null }
        )
    }
    if (showTranscriptEditor) {
        AlertDialog(
            onDismissRequest = { showTranscriptEditor = false },
            containerColor = cardColor,
            title = { Text("自动识别字幕", color = goldColor, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "可修正识别错字；保留时间码，并保留“说话人A:”标签以辅助区分说话人。",
                        color = Color(0xFFB5A992),
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = transcriptDraft,
                        onValueChange = { transcriptDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .padding(top = 8.dp),
                        minLines = 10
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val editedCues = parseSubtitle(transcriptDraft)
                    if (editedCues.isEmpty()) {
                        operationError = "字幕内容无法解析，请保留字幕时间码格式"
                    } else {
                        cues = editedCues
                        showTranscriptEditor = false
                        operationError = null
                    }
                }) {
                    Text("保存字幕修改")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTranscriptEditor = false }) {
                    Text("取消", color = goldColor)
                }
            }
        )
    }
    if (showUpdateDialog) {
        val update = availableUpdate
        AlertDialog(
            onDismissRequest = {
                if (!updateInProgress) showUpdateDialog = false
            },
            containerColor = cardColor,
            title = { Text("发现新版本", color = goldColor, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "東黄剪辑 ${update?.versionName.orEmpty()}",
                        color = Color(0xFFE7E2D8)
                    )
                    Text(
                        "下载完成后会调用 Android 安装界面。直接覆盖更新通常会保留已下载的离线语音模型和成片。",
                        color = Color(0xFFB5A992),
                        fontSize = 13.sp
                    )
                    if (updateInProgress) {
                        LinearProgressIndicator(
                            progress = { updateProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = goldColor,
                            trackColor = disabledColor
                        )
                        Text(
                            "下载中 ${(updateProgress * 100).toInt()}%",
                            color = goldColor,
                            fontSize = 12.sp
                        )
                    }
                    updateMessage?.let { Text(it, color = Color(0xFFFF8B80), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(
                    onClick = { update?.let(::downloadAndInstallUpdate) },
                    enabled = !updateInProgress && update != null
                ) {
                    Text(if (updateInProgress) "下载中…" else "下载并安装")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showUpdateDialog = false },
                    enabled = !updateInProgress
                ) {
                    Text("稍后", color = goldColor)
                }
            }
        )
    }
}

@Composable
private fun AudioHealthCard(
    audioInfo: AudioTrackInfo?,
    isChecking: Boolean,
    hasSelectedVideo: Boolean
) {
    val content = when {
        isChecking -> "正在自动检查视频音轨与音量…"
        !hasSelectedVideo -> "选完视频后会自动检查音轨"
        audioInfo == null -> "音轨检查未完成"
        else -> audioInfo.message
    }
    val color = when {
        isChecking -> goldColor
        audioInfo?.accepted == true -> Color(0xFF79D49A)
        hasSelectedVideo -> Color(0xFFFF8B80)
        else -> Color(0xFFB5A992)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = cardColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("音轨体检", color = goldColor, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(3.dp))
            Text(content, color = color, fontSize = 13.sp)
            audioInfo?.let {
                if (it.trackIndex >= 0) {
                    Text(
                        "已选音轨 ${it.trackIndex + 1} · ${it.channels} 声道 · ${it.sampleRate} Hz",
                        color = Color(0xFFAAA69E),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipCard(
    clip: ProducedClip,
    isBusy: Boolean,
    onPlay: () -> Unit,
    onRecut: () -> Unit,
    onSave: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = clip.videoFile.absolutePath) {
        value = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(clip.videoFile.absolutePath)
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (exception: Exception) {
                android.util.Log.w("DongHuangClipCard", "Could not read clip thumbnail", exception)
                null
            } finally {
                retriever.release()
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = cardColor),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = "视频封面",
                        modifier = Modifier.size(width = 92.dp, height = 66.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 92.dp, height = 66.dp)
                            .background(Color(0xFF302B22), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("封面", color = darkGoldColor, fontSize = 12.sp)
                    }
                }
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(clip.tag, color = goldColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(clip.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${formatDuration(clip.durationMs)} · ${formatDate(clip.createdAt)}",
                        color = Color(0xFFAAA69E),
                        fontSize = 12.sp
                    )
                    Text("字幕：${clip.subtitleFile.name}", color = Color(0xFF8D8981), fontSize = 10.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onPlay, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("▶ 播放", color = goldColor, fontSize = 12.sp)
                }
                OutlinedButton(onClick = onRecut, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("✂ 调整", color = goldColor, fontSize = 12.sp)
                }
                OutlinedButton(onClick = onSave, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("💾 存相册", color = goldColor, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ClipTrimDialog(
    clip: ProducedClip,
    onDismiss: () -> Unit,
    onExport: (Long, Long) -> Unit
) {
    val context = LocalContext.current
    val durationSeconds = (clip.durationMs / 1_000f).coerceAtLeast(1f)
    var selectedRange by remember(clip.videoFile.absolutePath) {
        mutableStateOf(0f..durationSeconds)
    }
    val previewPlayer = remember(clip.videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(clip.videoFile)))
            prepare()
        }
    }

    DisposableEffect(previewPlayer) {
        onDispose { previewPlayer.release() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cardColor,
        title = { Text("调整成片", color = goldColor, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            player = previewPlayer
                            useController = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "拖动两端调整保留范围，原成片不会被覆盖",
                    color = Color(0xFFB5A992),
                    fontSize = 13.sp
                )
                RangeSlider(
                    value = selectedRange,
                    onValueChange = { selectedRange = it },
                    valueRange = 0f..durationSeconds,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "${formatDuration((selectedRange.start * 1_000).toLong())} – " +
                        formatDuration((selectedRange.endInclusive * 1_000).toLong()),
                    color = goldColor,
                    fontSize = 13.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExport(
                        (selectedRange.start * 1_000).toLong(),
                        (selectedRange.endInclusive * 1_000).toLong()
                    )
                },
                enabled = selectedRange.endInclusive - selectedRange.start >= 1f
            ) {
                Text("导出调整版")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("取消", color = goldColor)
            }
        }
    )
}

@UnstableApi
private suspend fun exportSingleClipSuspend(
    clipper: SemiAutoClipper,
    sourceVideoUri: Uri,
    segment: com.donghuang.editor.ai.ClipSegment,
    outputFile: File,
    gainDb: Float,
    cropMode: CropMode = CropMode.ORIGINAL,
    cropZoom: Float = 1.25f,
    cropFocusX: Float = 0.5f,
    cropFocusY: Float = 0.5f,
    textOverlays: List<CommentaryOverlay> = emptyList()
) = suspendCancellableCoroutine<Unit> { continuation ->
    clipper.exportSingleClip(
        sourceVideoUri = sourceVideoUri,
        segment = segment,
        outputFile = outputFile,
        gainDb = gainDb,
        cropMode = cropMode,
        cropZoom = cropZoom,
        cropFocusX = cropFocusX,
        cropFocusY = cropFocusY,
        textOverlays = textOverlays,
        onSuccess = { if (continuation.isActive) continuation.resume(Unit) },
        onError = { message ->
            if (continuation.isActive) {
                continuation.resumeWith(Result.failure(IllegalStateException(message)))
            }
        }
    )
}

internal fun parseSubtitle(rawText: String): List<Cue> {
    val result = mutableListOf<Cue>()
    val normalized = rawText
        .removePrefix("\uFEFF")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
    val blocks = normalized.split(Regex("\\n\\s*\\n"))
    val timestamp = Regex("""(\d+):(\d+):(\d+)[,.](\d+)""")
    val speakerPrefix = Regex("""^([\u4e00-\u9fa5A-Za-z]{1,6})[:：]\s*""")

    for (block in blocks) {
        val lines = block.lines().map(String::trim).filter(String::isNotEmpty)
        val timeLineIndex = lines.indexOfFirst { "-->" in it }
        if (timeLineIndex < 0) continue
        val times = lines[timeLineIndex].split("-->")
        if (times.size != 2) continue
        val start = parseTimeToMs(times[0], timestamp) ?: continue
        val end = parseTimeToMs(times[1], timestamp) ?: continue
        if (end <= start) continue

        var text = lines.drop(timeLineIndex + 1).joinToString(" ").trim()
        if (text.isBlank()) continue
        val speaker = speakerPrefix.find(text)
        val label = speaker?.groupValues?.get(1)
        if (speaker != null) text = text.removeRange(speaker.range).trim()
        text = text.replace(Regex("<[^>]*>"), "").trim()
        if (text.isNotBlank()) result.add(Cue(start, end, text, label))
    }

    return result.sortedBy { it.startMs }
}

private fun cuesToSrt(cues: List<Cue>): String {
    fun formatTime(milliseconds: Long): String {
        val hours = (milliseconds / 3_600_000).toString().padStart(2, '0')
        val minutes = ((milliseconds % 3_600_000) / 60_000).toString().padStart(2, '0')
        val seconds = ((milliseconds % 60_000) / 1_000).toString().padStart(2, '0')
        val millis = (milliseconds % 1_000).toString().padStart(3, '0')
        return "$hours:$minutes:$seconds,$millis"
    }

    return cues.mapIndexed { index, cue ->
        val speakerPrefix = cue.speakerLabel?.let { label ->
            val speakerNumber = label.substringAfter("speaker-", "0").toIntOrNull() ?: 0
            val speakerName = ('A'.code + speakerNumber).toChar()
            "说话人$speakerName: "
        }.orEmpty()
        "${index + 1}\n${formatTime(cue.startMs)} --> ${formatTime(cue.endMs)}\n" +
            "$speakerPrefix${cue.text}\n"
    }.joinToString("\n")
}

private fun parseTimeToMs(value: String, regex: Regex): Long? {
    val match = regex.find(value) ?: return null
    val hours = match.groupValues[1].toLongOrNull() ?: return null
    val minutes = match.groupValues[2].toLongOrNull() ?: return null
    val seconds = match.groupValues[3].toLongOrNull() ?: return null
    val fraction = match.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: return null
    return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + fraction
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME))
            } else {
                null
            }
        }

private fun sanitizeFileNamePart(raw: String): String =
    raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_").trim().take(32)

private fun isToday(timestamp: Long): Boolean {
    val formatter = SimpleDateFormat("yyyyMMdd", Locale.US)
    return formatter.format(Date(timestamp)) == formatter.format(Date())
}

internal fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds / 1_000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
