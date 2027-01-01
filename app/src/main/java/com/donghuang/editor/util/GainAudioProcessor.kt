package com.donghuang.editor.util

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

class GainAudioProcessor(gainDb: Float) : BaseAudioProcessor() {
    private val multiplier = 10.0.pow(gainDb / 20.0).toFloat()
    private var encoding = C.ENCODING_INVALID

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        encoding = inputAudioFormat.encoding
        return if (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= Float.SIZE_BYTES) {
                    output.putFloat((inputBuffer.order(ByteOrder.nativeOrder()).float * multiplier).coerceIn(-1f, 1f))
                }
            }
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= Short.SIZE_BYTES) {
                    val amplified = (inputBuffer.short * multiplier).toInt().coerceIn(
                        Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()
                    )
                    output.putShort(amplified.toShort())
                }
            }
        }
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }
}
