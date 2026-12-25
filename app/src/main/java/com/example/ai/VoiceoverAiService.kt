package com.example.ai

import android.util.Log
import com.example.data.ScriptLanguage
import com.example.data.TargetAudience
import com.example.data.VoicePersona
import com.example.video.BackgroundMusicSynth
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlin.math.abs

private const val TAG = "VoiceoverAiService"
private const val TTS_TIMEOUT_MS = 35_000L
private val RATE_REGEX = Regex("rate\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)

/**
 * Generates natural, human-sounding male (Charon) or female (Aoede) spoken product-review
 * voiceover directly via Firebase AI Logic (gemini-3.1-flash-tts-preview, no billing required).
 * Returns mono 16-bit PCM resampled to BackgroundMusicSynth.SAMPLE_RATE (44100 Hz) so it mixes
 * cleanly with background music inside the exported MP4.
 */
class VoiceoverAiService {

    @OptIn(PublicPreviewAPI::class)
    private fun ttsModel(voiceName: String): GenerativeModel = Firebase.ai.generativeModel(
        modelName = "gemini-3.1-flash-tts-preview",
        generationConfig = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(voice = Voice(voiceName))
        }
    )

    suspend fun synthesizeSceneVoice(
        spokenText: String,
        resolvedAudience: TargetAudience,
        voicePersona: VoicePersona,
        language: ScriptLanguage
    ): ShortArray {
        val cleanText = spokenText.trim()
        require(cleanText.isNotBlank()) { "Empty narration text." }

        val voiceName = voicePersona.resolveVoiceName(resolvedAudience)
        val advisorTone = if (voiceName == "Charon") {
            "confident, friendly young man giving honest fashion and product advice"
        } else {
            "warm, stylish, friendly young woman giving honest fashion and product advice"
        }
        val langHint = when (language) {
            ScriptLanguage.BANGLA, ScriptLanguage.BANGLISH -> "Speak naturally in warm conversational Bengali/Bangla."
            ScriptLanguage.HINDI -> "Speak naturally in warm conversational Hindi."
            ScriptLanguage.ENGLISH -> "Speak naturally in crisp friendly English."
            ScriptLanguage.AUTO -> "Speak naturally in the exact language of the script below."
        }
        val prompt = "Read ONLY the exact review line below aloud like a $advisorTone for a short social reel. $langHint Do not add intro words or extra commentary.\n\n$cleanText"

        val model = ttsModel(voiceName)
        val audioPart = try {
            withTimeout(TTS_TIMEOUT_MS) {
                val response = model.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull { part ->
                        part.mimeType.startsWith("audio/", ignoreCase = true) && part.inlineData.isNotEmpty()
                    }
            }
        } catch (e: CancellationException) {
            throw e
        }

        if (audioPart == null) {
            Log.e(TAG, "TTS model returned no audio part (voice=$voiceName)")
            throw IllegalStateException("AI voiceover returned no audio. Please retry.")
        }

        val (pcmNative, nativeRate) = decodeAudioPart(audioPart.inlineData, audioPart.mimeType)
        if (pcmNative.isEmpty()) {
            throw IllegalStateException("AI voiceover audio buffer was empty.")
        }
        val resampled = resampleLinear(pcmNative, nativeRate, BackgroundMusicSynth.SAMPLE_RATE)
        return normalizePeak(resampled, targetFraction = 0.88f)
    }

    private fun decodeAudioPart(bytes: ByteArray, mimeType: String): Pair<ShortArray, Int> {
        // Check if WAV container (RIFF....WAVE)
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() && bytes[11] == 'E'.code.toByte()
        ) {
            var pos = 12
            var sampleRate = 24_000
            var channels = 1
            var dataOffset = 44
            var dataSize = bytes.size - 44
            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = readIntLE(bytes, pos + 4).coerceAtLeast(0)
                if (chunkId == "fmt " && pos + 20 <= bytes.size) {
                    channels = readShortLE(bytes, pos + 10).coerceAtLeast(1)
                    sampleRate = readIntLE(bytes, pos + 12).coerceIn(8_000, 96_000)
                } else if (chunkId == "data") {
                    dataOffset = pos + 8
                    dataSize = chunkSize.coerceAtMost(bytes.size - dataOffset)
                    break
                }
                pos += 8 + chunkSize
            }
            val mono = decodePcm16Mono(bytes, dataOffset, dataSize, channels)
            return mono to sampleRate
        }

        // Raw signed 16-bit LE PCM (typical Gemini TTS output: audio/L16;rate=24000 or audio/pcm;rate=24000)
        val parsedRate = RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.coerceIn(8_000, 96_000) ?: 24_000
        return decodePcm16Mono(bytes, 0, bytes.size, channels = 1) to parsedRate
    }

    private fun decodePcm16Mono(bytes: ByteArray, offset: Int, length: Int, channels: Int): ShortArray {
        val totalFrames = length / (2 * channels)
        if (totalFrames <= 0) return ShortArray(0)
        val out = ShortArray(totalFrames)
        for (i in 0 until totalFrames) {
            var sum = 0
            val frameBase = offset + i * 2 * channels
            for (c in 0 until channels) {
                val lo = bytes[frameBase + c * 2].toInt() and 0xFF
                val hi = bytes[frameBase + c * 2 + 1].toInt()
                sum += ((hi shl 8) or lo).toShort().toInt()
            }
            out[i] = (sum / channels).toShort()
        }
        return out
    }

    private fun resampleLinear(input: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (input.isEmpty() || srcRate == dstRate) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = ((input.size / ratio).toInt()).coerceAtLeast(1)
        val out = ShortArray(outLen)
        val lastIdx = input.size - 1
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = (idx0 + 1).coerceIn(0, lastIdx)
            val frac = srcPos - idx0
            val v = input[idx0] * (1.0 - frac) + input[idx1] * frac
            out[i] = v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun normalizePeak(samples: ShortArray, targetFraction: Float): ShortArray {
        var peak = 1
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        val targetPeak = (Short.MAX_VALUE * targetFraction).toInt()
        val gain = (targetPeak.toDouble() / peak.toDouble()).coerceAtMost(3.2)
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            out[i] = (samples[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun readIntLE(src: ByteArray, offset: Int): Int =
        (src[offset].toInt() and 0xFF) or
            ((src[offset + 1].toInt() and 0xFF) shl 8) or
            ((src[offset + 2].toInt() and 0xFF) shl 16) or
            ((src[offset + 3].toInt() and 0xFF) shl 24)

    private fun readShortLE(src: ByteArray, offset: Int): Int =
        (src[offset].toInt() and 0xFF) or ((src[offset + 1].toInt() and 0xFF) shl 8)
}
