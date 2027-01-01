package com.donghuang.editor.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioTrackInfo(
    val trackIndex: Int,
    val mimeType: String,
    val channels: Int,
    val sampleRate: Int,
    val meanDb: Float,
    val gainDb: Float,
    val accepted: Boolean,
    val message: String
)

class AudioTrackInspector(private val context: Context) {
    fun inspect(uri: Uri): AudioTrackInfo {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val candidates = (0 until extractor.trackCount).mapNotNull { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@mapNotNull null
                if (!mime.startsWith("audio/")) return@mapNotNull null
                val channels = format.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 0)
                val sampleRate = format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 0)
                if (channels <= 0 || sampleRate <= 0) return@mapNotNull null
                Track(index, format, mime, channels, sampleRate)
            }
            val selected = candidates.maxByOrNull { it.channels.toLong() * it.sampleRate }
                ?: return AudioTrackInfo(
                    trackIndex = -1,
                    mimeType = "",
                    channels = 0,
                    sampleRate = 0,
                    meanDb = -999f,
                    gainDb = 0f,
                    accepted = false,
                    message = "没有可解码的音轨"
                )

            extractor.selectTrack(selected.index)
            decoder = MediaCodec.createDecoderByType(selected.mime)
            decoder.configure(selected.format, null, null, 0)
            decoder.start()

            val durationUs = selected.format.getLongOrDefault(MediaFormat.KEY_DURATION, -1L)
            val level = decodeLevel(extractor, decoder, durationUs)
            val meanDb = if (level <= 0.0) Float.NEGATIVE_INFINITY else (20.0 * log10(level)).toFloat()
            val gainDb = when {
                meanDb < -55f -> 0f
                meanDb <= -42f -> (-30f - meanDb).coerceIn(0f, 24f)
                else -> 0f
            }
            val message = when {
                meanDb < -55f -> "音轨几乎静音（${formatDb(meanDb)}），请换一个有声音的视频"
                meanDb <= -42f -> "音量偏小（${formatDb(meanDb)}），将自动增益 ${gainDb.toInt()} dB"
                else -> "音轨正常（${selected.channels}ch · ${selected.sampleRate}Hz · ${formatDb(meanDb)}）"
            }
            return AudioTrackInfo(
                selected.index,
                selected.mime,
                selected.channels,
                selected.sampleRate,
                meanDb,
                gainDb,
                meanDb >= -55f,
                message
            )
        } catch (exception: Exception) {
            Log.e(TAG, "Audio inspection failed", exception)
            return AudioTrackInfo(
                -1, "", 0, 0, -999f, 0f, false,
                "无法检查视频音轨：${exception.localizedMessage ?: "解码失败"}"
            )
        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {
            }
            decoder?.release()
            extractor.release()
        }
    }

    private fun decodeLevel(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        durationUs: Long
    ): Double {
        val bufferInfo = MediaCodec.BufferInfo()
        var sumSquares = 0.0
        var sampleCount = 0L
        val windows = if (durationUs <= 0L) {
            listOf(0L to UNKNOWN_DURATION_SAMPLE_US)
        } else if (durationUs <= SAMPLE_WINDOW_US) {
            listOf(0L to Long.MAX_VALUE)
        } else {
            val lastStart = (durationUs - SAMPLE_WINDOW_US).coerceAtLeast(0L)
            (0..4).map { index ->
                val start = lastStart * index / 4
                start to start + SAMPLE_WINDOW_US
            }.distinct()
        }

        windows.forEachIndexed { index, (windowStartUs, windowEndUs) ->
            if (index > 0) {
                decoder.flush()
                extractor.seekTo(windowStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            var inputEnded = false
            var outputEnded = false
            while (!outputEnded) {
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Audio decoder input buffer unavailable")
                        inputBuffer.clear()
                        val sampleTime = extractor.sampleTime
                        if (sampleTime < 0L || sampleTime > windowEndUs) {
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

                when (val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> if (outputIndex >= 0) {
                        val outputBuffer = decoder.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && bufferInfo.size > 0) {
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val format = decoder.outputFormat
                            val encoding = format.getIntegerOrDefault(
                                MediaFormat.KEY_PCM_ENCODING,
                                android.media.AudioFormat.ENCODING_PCM_16BIT
                            )
                            when (encoding) {
                                android.media.AudioFormat.ENCODING_PCM_FLOAT -> {
                                    val samples = outputBuffer.slice().order(ByteOrder.nativeOrder()).asFloatBuffer()
                                    while (samples.hasRemaining()) {
                                        val value = samples.get().toDouble()
                                        sumSquares += value * value
                                        sampleCount++
                                    }
                                }
                                android.media.AudioFormat.ENCODING_PCM_16BIT -> {
                                    val samples = outputBuffer.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
                                    while (samples.hasRemaining()) {
                                        val value = samples.get().toDouble() / Short.MAX_VALUE
                                        sumSquares += value * value
                                        sampleCount++
                                    }
                                }
                                else -> throw IllegalStateException("Unsupported decoded PCM format: $encoding")
                            }
                        }
                        outputEnded = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
        }

        return if (sampleCount == 0L) 0.0 else sqrt(sumSquares / sampleCount)
    }

    private data class Track(
        val index: Int,
        val format: MediaFormat,
        val mime: String,
        val channels: Int,
        val sampleRate: Int
    )

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default

    private fun MediaFormat.getLongOrDefault(key: String, default: Long): Long =
        if (containsKey(key)) getLong(key) else default

    private fun formatDb(db: Float): String =
        if (db.isInfinite()) "-∞ dB" else "${"%.1f".format(db)} dB"

    private companion object {
        const val TAG = "AudioTrackInspector"
        const val TIMEOUT_US = 10_000L
        const val SAMPLE_WINDOW_US = 4_000_000L
        const val UNKNOWN_DURATION_SAMPLE_US = 20_000_000L
    }
}
