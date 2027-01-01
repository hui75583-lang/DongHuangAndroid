package com.donghuang.editor.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

class OfflineSpeechRecognizer(context: Context) {
    private val appContext = context.applicationContext
    private val modelRoot = File(appContext.filesDir, "speech_models")
    private val chineseModelDirectory = File(modelRoot, "vosk-model-small-cn-0.22")
    private val speakerModelDirectory = File(modelRoot, "vosk-model-spk-0.4")

    fun isModelReady(): Boolean =
        File(chineseModelDirectory, "am/final.mdl").isFile &&
            File(speakerModelDirectory, "final.ext.raw").isFile

    suspend fun downloadModels(onProgress: suspend (String) -> Unit) = withContext(Dispatchers.IO) {
        if (isModelReady()) return@withContext
        if (!modelRoot.exists() && !modelRoot.mkdirs()) {
            throw IllegalStateException("无法创建语音模型目录")
        }
        downloadAndExtract(
            URL(CHINESE_MODEL_URL),
            File(modelRoot, "chinese-model.zip"),
            File(modelRoot, "chinese-model.part"),
            chineseModelDirectory,
            "正在下载中文识别模型",
            onProgress
        )
        downloadAndExtract(
            URL(SPEAKER_MODEL_URL),
            File(modelRoot, "speaker-model.zip"),
            File(modelRoot, "speaker-model.part"),
            speakerModelDirectory,
            "正在下载说话人识别模型",
            onProgress
        )
        if (!isModelReady()) {
            throw IllegalStateException("下载的语音模型文件不完整，请重试")
        }
    }

    suspend fun transcribe(
        videoUri: Uri,
        onProgress: suspend (Long, Long) -> Unit
    ): List<Cue> = withContext(Dispatchers.IO) {
        if (!isModelReady()) throw IllegalStateException("请先下载语音识别模型")

        Model(chineseModelDirectory.absolutePath).use { model ->
            SpeakerModel(speakerModelDirectory.absolutePath).use { speakerModel ->
                Recognizer(model, TARGET_SAMPLE_RATE.toFloat(), speakerModel).use { recognizer ->
                    recognizer.setWords(true)
                    val cues = mutableListOf<Cue>()
                    val speakerClusters = mutableListOf<FloatArray>()
                    val extractor = MediaExtractor()
                    var decoder: MediaCodec? = null
                    try {
                        extractor.setDataSource(appContext, videoUri, null)
                        val audioTrackIndex = (0 until extractor.trackCount)
                            .mapNotNull { index ->
                                val format = extractor.getTrackFormat(index)
                                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@mapNotNull null
                                if (!mime.startsWith("audio/")) return@mapNotNull null
                                val channels = format.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 0)
                                val sampleRate = format.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, 0)
                                if (channels <= 0 || sampleRate <= 0) return@mapNotNull null
                                Triple(index, format, channels.toLong() * sampleRate)
                            }
                            .maxByOrNull { it.third }
                            ?: throw IllegalStateException("视频没有可识别的音轨")

                        val format = audioTrackIndex.second
                        val mime = format.getString(MediaFormat.KEY_MIME)
                            ?: throw IllegalStateException("音轨格式无法识别")
                        val durationUs = format.longOrDefault(MediaFormat.KEY_DURATION, 0L)
                        extractor.selectTrack(audioTrackIndex.first)
                        decoder = MediaCodec.createDecoderByType(mime).apply {
                            configure(format, null, null, 0)
                            start()
                        }

                        var inputEnded = false
                        var outputEnded = false
                        var sampleRate = format.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, TARGET_SAMPLE_RATE)
                        var channelCount = format.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1)
                        var pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT
                        var resamplePhase = 0L
                        val bufferInfo = MediaCodec.BufferInfo()

                        while (!outputEnded) {
                            coroutineContext.ensureActive()
                            if (!inputEnded) {
                                val inputIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                                if (inputIndex >= 0) {
                                    val inputBuffer = decoder.getInputBuffer(inputIndex)
                                        ?: throw IllegalStateException("音频解码器输入缓冲区不可用")
                                    inputBuffer.clear()
                                    val sampleTime = extractor.sampleTime
                                    if (sampleTime < 0L) {
                                        decoder.queueInputBuffer(
                                            inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                        )
                                        inputEnded = true
                                    } else {
                                        val size = extractor.readSampleData(inputBuffer, 0)
                                        if (size < 0) {
                                            decoder.queueInputBuffer(
                                                inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                            )
                                            inputEnded = true
                                        } else {
                                            decoder.queueInputBuffer(
                                                inputIndex, 0, size, sampleTime, extractor.sampleFlags
                                            )
                                            extractor.advance()
                                        }
                                    }
                                }
                            }

                            when (val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)) {
                                MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                    val outputFormat = decoder.outputFormat
                                    sampleRate = outputFormat.intOrDefault(
                                        MediaFormat.KEY_SAMPLE_RATE,
                                        sampleRate
                                    )
                                    channelCount = outputFormat.intOrDefault(
                                        MediaFormat.KEY_CHANNEL_COUNT,
                                        channelCount
                                    )
                                    pcmEncoding = outputFormat.intOrDefault(
                                        MediaFormat.KEY_PCM_ENCODING,
                                        android.media.AudioFormat.ENCODING_PCM_16BIT
                                    )
                                }
                                MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                                else -> if (outputIndex >= 0) {
                                    val output = decoder.getOutputBuffer(outputIndex)
                                    if (output != null && bufferInfo.size > 0) {
                                        val mono = decodeMonoSamples(
                                            output,
                                            bufferInfo.offset,
                                            bufferInfo.size,
                                            channelCount,
                                            pcmEncoding
                                        )
                                        val (resampled, nextPhase) = resampleTo16k(
                                            mono,
                                            sampleRate,
                                            resamplePhase
                                        )
                                        resamplePhase = nextPhase
                                        if (resampled.isNotEmpty() &&
                                            recognizer.acceptWaveForm(resampled, resampled.size)
                                        ) {
                                            appendResult(recognizer.result, cues, speakerClusters)
                                        }
                                    }
                                    if (durationUs > 0L && bufferInfo.presentationTimeUs >= 0L) {
                                        onProgress(bufferInfo.presentationTimeUs, durationUs)
                                    }
                                    outputEnded = bufferInfo.flags and
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                    decoder.releaseOutputBuffer(outputIndex, false)
                                }
                            }
                        }
                        appendResult(recognizer.finalResult, cues, speakerClusters)
                    } finally {
                        try {
                            decoder?.stop()
                        } catch (_: IllegalStateException) {
                        }
                        decoder?.release()
                        extractor.release()
                    }
                    mergeRecognizedCues(cues.sortedBy { it.startMs })
                }
            }
        }
    }

    private suspend fun downloadAndExtract(
        url: URL,
        archive: File,
        partial: File,
        destination: File,
        title: String,
        onProgress: suspend (String) -> Unit
    ) {
        if (File(destination, "am/final.mdl").isFile ||
            File(destination, "final.ext.raw").isFile
        ) return
        onProgress("$title…")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("模型下载失败：HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            if (!partial.renameTo(archive)) {
                throw IllegalStateException("无法保存已下载的语音模型")
            }
            extractModelArchive(archive, destination)
        } finally {
            connection.disconnect()
            partial.delete()
            archive.delete()
        }
    }

    private fun extractModelArchive(archive: File, destination: File) {
        val staging = File(modelRoot, "${destination.name}.extracting")
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IllegalStateException("无法准备模型解压目录")
        try {
            ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val output = File(staging, entry.name)
                    val canonicalRoot = staging.canonicalFile
                    if (output.canonicalFile != canonicalRoot &&
                        !output.canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
                    ) {
                        throw IllegalStateException("语音模型压缩包包含无效路径")
                    }
                    if (entry.isDirectory) {
                        if (!output.exists() && !output.mkdirs()) {
                            throw IllegalStateException("无法创建模型目录")
                        }
                    } else {
                        output.parentFile?.let {
                            if (!it.exists() && !it.mkdirs()) throw IllegalStateException("无法创建模型文件目录")
                        }
                        output.outputStream().use { fileOutput ->
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                fileOutput.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val requiredFile = if (destination.name == chineseModelDirectory.name) {
                File(staging, "${destination.name}/am/final.mdl")
            } else {
                File(staging, "${destination.name}/final.ext.raw")
            }
            val actualRoot = if (requiredFile.isFile) File(staging, destination.name) else {
                staging.listFiles()?.firstOrNull { it.isDirectory } ?: staging
            }
            val actualRequired = if (destination.name == chineseModelDirectory.name) {
                File(actualRoot, "am/final.mdl")
            } else {
                File(actualRoot, "final.ext.raw")
            }
            if (!actualRequired.isFile) {
                throw IllegalStateException("下载文件不是有效的${destination.name}模型")
            }
            destination.deleteRecursively()
            if (!actualRoot.renameTo(destination)) {
                throw IllegalStateException("无法安装已下载的语音模型")
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun appendResult(
        json: String,
        destination: MutableList<Cue>,
        speakerClusters: MutableList<FloatArray>
    ) {
        val result = JSONObject(json)
        val speakerVector = result.optJSONArray("spk")?.let { values ->
            FloatArray(values.length()) { index -> values.optDouble(index).toFloat() }
        }
        val speakerLabel = speakerVector?.let { vector ->
            val best = speakerClusters.indices.maxByOrNull { cosineSimilarity(vector, speakerClusters[it]) }
            if (best != null && cosineSimilarity(vector, speakerClusters[best]) >= SPEAKER_SIMILARITY_THRESHOLD) {
                "speaker-$best"
            } else {
                speakerClusters.add(vector)
                "speaker-${speakerClusters.lastIndex}"
            }
        }
        val words = result.optJSONArray("result") ?: return
        for (index in 0 until words.length()) {
            val word = words.optJSONObject(index) ?: continue
            val text = word.optString("word").trim()
            val start = (word.optDouble("start", -1.0) * 1_000).toLong()
            val end = (word.optDouble("end", -1.0) * 1_000).toLong()
            if (text.isNotEmpty() && start >= 0L && end > start) {
                destination.add(Cue(start, end, text, speakerLabel))
            }
        }
    }

    private fun mergeRecognizedCues(words: List<Cue>): List<Cue> {
        val merged = mutableListOf<Cue>()
        for (word in words) {
            val previous = merged.lastOrNull()
            if (previous != null &&
                previous.speakerLabel == word.speakerLabel &&
                word.startMs - previous.endMs <= WORD_JOIN_GAP_MS &&
                word.endMs - previous.startMs <= MAX_CUE_DURATION_MS
            ) {
                val separator = if (previous.text.any { it in '\u4e00'..'\u9fff' } ||
                    word.text.any { it in '\u4e00'..'\u9fff' }
                ) "" else " "
                merged[merged.lastIndex] = previous.copy(
                    endMs = word.endMs,
                    text = previous.text + separator + word.text
                )
            } else {
                merged.add(word)
            }
        }
        return merged
    }

    private fun cosineSimilarity(first: FloatArray, second: FloatArray): Float {
        if (first.size != second.size || first.isEmpty()) return 0f
        var dot = 0f
        var firstNorm = 0f
        var secondNorm = 0f
        for (index in first.indices) {
            dot += first[index] * second[index]
            firstNorm += first[index] * first[index]
            secondNorm += second[index] * second[index]
        }
        val denominator = kotlin.math.sqrt(firstNorm * secondNorm)
        return if (denominator == 0f) 0f else dot / denominator
    }

    private fun decodeMonoSamples(
        buffer: java.nio.ByteBuffer,
        offset: Int,
        size: Int,
        channels: Int,
        encoding: Int
    ): FloatArray {
        val input = buffer.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        input.position(offset)
        input.limit(offset + size)
        val frameSize = when (encoding) {
            android.media.AudioFormat.ENCODING_PCM_FLOAT -> Float.SIZE_BYTES
            else -> Short.SIZE_BYTES
        } * channels
        val frames = size / frameSize
        return FloatArray(frames) { frame ->
            var sum = 0f
            repeat(channels) { channel ->
                sum += if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                    input.float
                } else {
                    input.short.toFloat() / Short.MAX_VALUE
                }
            }
            (sum / channels).coerceIn(-1f, 1f)
        }
    }

    private fun resampleTo16k(
        input: FloatArray,
        inputRate: Int,
        initialPhase: Long
    ): Pair<ShortArray, Long> {
        if (inputRate <= 0 || inputRate == TARGET_SAMPLE_RATE) {
            return ShortArray(input.size) { index ->
                (input[index] * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            } to initialPhase
        }
        var phase = initialPhase
        val output = ArrayList<Short>(input.size * TARGET_SAMPLE_RATE / inputRate + 1)
        for (sample in input) {
            phase += TARGET_SAMPLE_RATE
            while (phase >= inputRate) {
                output.add(
                    (sample * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                )
                phase -= inputRate
            }
        }
        return output.toShortArray() to phase
    }

    private fun MediaFormat.intOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default

    private fun MediaFormat.longOrDefault(key: String, default: Long): Long =
        if (containsKey(key)) getLong(key) else default

    private companion object {
        const val CHINESE_MODEL_URL =
            "https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip"
        const val SPEAKER_MODEL_URL =
            "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip"
        const val TARGET_SAMPLE_RATE = 16_000
        const val CODEC_TIMEOUT_US = 10_000L
        const val WORD_JOIN_GAP_MS = 500L
        const val MAX_CUE_DURATION_MS = 4_000L
        const val SPEAKER_SIMILARITY_THRESHOLD = 0.75f
    }
}
