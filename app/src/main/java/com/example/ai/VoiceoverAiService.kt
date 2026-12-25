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
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "VoiceoverAiService"
private const val TTS_TIMEOUT_MS = 35_000L
private const val BATCH_TTS_TIMEOUT_MS = 55_000L
private val RATE_REGEX = Regex("rate\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)

/**
 * Generates natural, human-sounding male (Charon) or female (Aoede) spoken product-review
 * voiceover directly via Firebase AI Logic (gemini-3.1-flash-tts-preview, no billing required).
 *
 * Uses single-request batch synthesis across all scenes to cut Free-Tier daily quota usage by 5x
 * (1 request per full video instead of 5), then splits the PCM waveform cleanly along natural pauses.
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

    fun isQuotaOrRateLimitError(e: Exception): Boolean {
        if (e is QuotaExceededException) return true
        val msg = e.message.orEmpty().lowercase()
        return "quota" in msg ||
            "rate limit" in msg ||
            "rate-limit" in msg ||
            "resource_exhausted" in msg ||
            "resource exhausted" in msg ||
            "free_tier_requests" in msg ||
            Regex("\\b429\\b").containsMatchIn(msg)
    }

    /**
     * Synthesizes all scene lines in ONE single API request (saving 80% of daily TTS quota)
     * and splits the resulting mono 44.1kHz PCM cleanly into per-scene segments.
     */
    suspend fun synthesizeAllScenesBatch(
        sceneLines: List<String>,
        resolvedAudience: TargetAudience,
        voicePersona: VoicePersona,
        language: ScriptLanguage
    ): List<ShortArray> {
        require(sceneLines.isNotEmpty()) { "No lines to synthesize." }
        if (sceneLines.size == 1) {
            return listOf(
                synthesizeSceneVoice(sceneLines.first(), resolvedAudience, voicePersona, language)
            )
        }

        val voiceName = voicePersona.resolveVoiceName(resolvedAudience)
        val advisorTone = if (voiceName == "Charon") {
            "confident, friendly young man giving honest fashion and product advice"
        } else {
            "warm, stylish, friendly young woman giving honest fashion and product advice"
        }
        val langHint = languageHint(language)
        val combined = sceneLines.joinToString("\n\n...\n\n") { it.trim() }
        val prompt = buildString {
            append("Read ONLY the exact review lines below aloud like a $advisorTone for a short social reel. ")
            append("$langHint ")
            append("Pause clearly for about 1.2 seconds of pure silence wherever you see '...' between paragraphs. ")
            append("Do not say dot, pause, scene number, or any extra intro words.\n\n")
            append(combined)
        }

        val pcmFull = invokeTts(voiceName, prompt, BATCH_TTS_TIMEOUT_MS)
        val segments = splitPcmBySilenceOrWeights(pcmFull, sceneLines)
        return segments.map { seg -> normalizePeak(seg, targetFraction = 0.88f) }
    }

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
        val prompt = "Read ONLY the exact review line below aloud like a $advisorTone for a short social reel. ${languageHint(language)} Do not add intro words or extra commentary.\n\n$cleanText"
        val pcm = invokeTts(voiceName, prompt, TTS_TIMEOUT_MS)
        return normalizePeak(pcm, targetFraction = 0.88f)
    }

    private fun languageHint(language: ScriptLanguage): String = when (language) {
        ScriptLanguage.BANGLA, ScriptLanguage.BANGLISH -> "Speak naturally in warm conversational Bengali/Bangla."
        ScriptLanguage.HINDI -> "Speak naturally in warm conversational Hindi."
        ScriptLanguage.ENGLISH -> "Speak naturally in crisp friendly English."
        ScriptLanguage.AUTO -> "Speak naturally in the exact language of the script below."
    }

    private suspend fun invokeTts(voiceName: String, prompt: String, timeoutMs: Long): ShortArray {
        val model = ttsModel(voiceName)
        val audioPart = try {
            withTimeout(timeoutMs) {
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
        return resampleLinear(pcmNative, nativeRate, BackgroundMusicSynth.SAMPLE_RATE)
    }

    /**
     * Splits a single batched narration waveform into N segments by locating the quietest RMS energy
     * valley near each text-weight-proportional boundary.
     */
    private fun splitPcmBySilenceOrWeights(pcm: ShortArray, lines: List<String>): List<ShortArray> {
        val count = lines.size
        if (count <= 1 || pcm.size < BackgroundMusicSynth.SAMPLE_RATE) {
            return List(count) { idx -> if (idx == 0) pcm else ShortArray(0) }
        }

        val sr = BackgroundMusicSynth.SAMPLE_RATE
        val winSize = (sr * 0.04f).toInt().coerceAtLeast(256) // 40ms window
        val numWins = pcm.size / winSize
        if (numWins < count * 4) {
            return proportionalSplit(pcm, lines)
        }

        val rms = FloatArray(numWins)
        for (w in 0 until numWins) {
            var sumSq = 0.0
            val base = w * winSize
            for (j in 0 until winSize) {
                val s = pcm[base + j].toDouble()
                sumSq += s * s
            }
            rms[w] = sqrt(sumSq / winSize).toFloat()
        }

        val weights = lines.map { it.trim().length.coerceAtLeast(8).toFloat() }
        val totalWeight = weights.sum().coerceAtLeast(1f)
        val cutSamples = IntArray(count - 1)
        var cumulative = 0f
        var minCutWin = 4

        for (i in 0 until count - 1) {
            cumulative += weights[i]
            val targetFrac = (cumulative / totalWeight).coerceIn(0.05f, 0.95f)
            val targetWin = (targetFrac * numWins).toInt()
            val searchRadius = (numWins * 0.14f).toInt().coerceAtLeast(8)
            val maxCutWin = (numWins - (count - 1 - i) * 6).coerceAtLeast(minCutWin + 1)
            val lo = (targetWin - searchRadius).coerceAtLeast(minCutWin)
            val hi = (targetWin + searchRadius).coerceAtMost(maxCutWin)

            var bestWin = targetWin.coerceIn(lo, hi)
            var bestScore = Float.MAX_VALUE
            for (w in lo..hi) {
                // Smooth over 3 windows (120ms) so momentary consonant dips aren't picked over true pauses
                val avgEnergy = ((rms.getOrElse(w - 1) { rms[w] }) + rms[w] + (rms.getOrElse(w + 1) { rms[w] })) / 3f
                val distPenalty = abs(w - targetWin).toFloat() / (searchRadius + 1f) * 380f
                val score = avgEnergy + distPenalty
                if (score < bestScore) {
                    bestScore = score
                    bestWin = w
                }
            }
            cutSamples[i] = (bestWin * winSize).coerceIn(0, pcm.size)
            minCutWin = bestWin + 5
        }

        val result = ArrayList<ShortArray>(count)
        var start = 0
        for (i in 0 until count) {
            val end = if (i < count - 1) cutSamples[i] else pcm.size
            val trimmed = trimSilenceEdges(pcm, start, end.coerceAtLeast(start))
            result.add(trimmed)
            start = end
        }
        return result
    }

    private fun proportionalSplit(pcm: ShortArray, lines: List<String>): List<ShortArray> {
        val weights = lines.map { it.trim().length.coerceAtLeast(8).toFloat() }
        val total = weights.sum().coerceAtLeast(1f)
        val out = ArrayList<ShortArray>(lines.size)
        var start = 0
        var acc = 0f
        for (i in lines.indices) {
            acc += weights[i]
            val end = if (i == lines.lastIndex) pcm.size else ((acc / total) * pcm.size).toInt().coerceIn(start, pcm.size)
            out.add(pcm.copyOfRange(start, end))
            start = end
        }
        return out
    }

    private fun trimSilenceEdges(pcm: ShortArray, from: Int, to: Int): ShortArray {
        if (to <= from) return ShortArray(0)
        val threshold = 420
        val pad = (BackgroundMusicSynth.SAMPLE_RATE * 0.08f).toInt()
        var first = from
        while (first < to && abs(pcm[first].toInt()) < threshold) first++
        var last = to - 1
        while (last > first && abs(pcm[last].toInt()) < threshold) last--
        val s = (first - pad).coerceAtLeast(from)
        val e = (last + pad).coerceAtMost(to)
        return if (e > s) pcm.copyOfRange(s, e) else pcm.copyOfRange(from, to)
    }

    private fun decodeAudioPart(bytes: ByteArray, mimeType: String): Pair<ShortArray, Int> {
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
        if (samples.isEmpty()) return samples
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
