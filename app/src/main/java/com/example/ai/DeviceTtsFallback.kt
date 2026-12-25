package com.example.ai

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.ScriptLanguage
import com.example.data.TargetAudience
import com.example.data.VoicePersona
import com.example.video.BackgroundMusicSynth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs

private const val TAG = "DeviceTtsFallback"
private const val INIT_TIMEOUT_MS = 10_000L
private const val SYNTH_TIMEOUT_MS = 25_000L

/**
 * Real on-device Android TextToSpeech fallback that synthesizes genuine spoken WAV audio
 * directly into PCM samples for mixing inside the MP4 whenever the cloud Gemini TTS
 * free-tier daily quota (10 requests/day) is exhausted.
 */
class DeviceTtsFallback(private val context: Context) {

    suspend fun synthesizeSceneVoice(
        spokenText: String,
        resolvedAudience: TargetAudience,
        voicePersona: VoicePersona,
        language: ScriptLanguage
    ): ShortArray = withContext(Dispatchers.IO) {
        val cleanText = spokenText.trim()
        require(cleanText.isNotBlank()) { "Empty narration text." }

        val tempFile = File(context.cacheDir, "tts_fallback_${UUID.randomUUID()}.wav")
        var tts: TextToSpeech? = null
        try {
            val initialized = withTimeout(INIT_TIMEOUT_MS) {
                suspendCancellableCoroutine<TextToSpeech?> { cont ->
                    var instance: TextToSpeech? = null
                    instance = TextToSpeech(context.applicationContext) { status ->
                        if (cont.isActive) {
                            if (status == TextToSpeech.SUCCESS) cont.resume(instance)
                            else cont.resume(null)
                        } else {
                            runCatching { instance?.shutdown() }
                        }
                    }
                    cont.invokeOnCancellation {
                        runCatching { instance?.stop() }
                        runCatching { instance?.shutdown() }
                    }
                }
            } ?: throw IllegalStateException("Device voice engine could not initialize.")
            tts = initialized

            val locale = pickBestLocale(initialized, cleanText, language)
            initialized.language = locale

            val isMale = voicePersona.isMaleFor(resolvedAudience)
            selectGenderVoiceIfAvailable(initialized, locale, isMale)
            initialized.setPitch(if (isMale) 0.86f else 1.12f)
            initialized.setSpeechRate(if (isMale) 0.96f else 0.98f)

            val utteranceId = "adclip_${UUID.randomUUID()}"
            val synthOk = withTimeout(SYNTH_TIMEOUT_MS) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    initialized.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) {
                            if (id == utteranceId && cont.isActive) cont.resume(true)
                        }

                        @Deprecated("Deprecated in API 21")
                        override fun onError(id: String?) {
                            if (id == utteranceId && cont.isActive) cont.resume(false)
                        }

                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && cont.isActive) cont.resume(false)
                        }
                    })
                    val params = Bundle().apply {
                        putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
                    }
                    val rc = initialized.synthesizeToFile(cleanText, params, tempFile, utteranceId)
                    if (rc != TextToSpeech.SUCCESS && cont.isActive) {
                        cont.resume(false)
                    }
                    cont.invokeOnCancellation {
                        runCatching { initialized.stop() }
                    }
                }
            }

            if (!synthOk || !tempFile.exists() || tempFile.length() < 128L) {
                throw IllegalStateException("Device voice could not synthesize this line.")
            }

            val bytes = tempFile.readBytes()
            val (pcmNative, nativeRate) = decodeWav(bytes)
            if (pcmNative.isEmpty()) {
                throw IllegalStateException("Device voice returned empty audio.")
            }
            val resampled = resampleLinear(pcmNative, nativeRate, BackgroundMusicSynth.SAMPLE_RATE)
            normalizePeak(resampled, targetFraction = 0.86f)
        } finally {
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            runCatching { tempFile.delete() }
        }
    }

    private fun pickBestLocale(tts: TextToSpeech, text: String, language: ScriptLanguage): Locale {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }

        val candidates = when {
            hasBengali || language == ScriptLanguage.BANGLA -> listOf(
                Locale("bn", "BD"), Locale("bn", "IN"), Locale("hi", "IN"), Locale("en", "IN"), Locale.US
            )
            hasDevanagari || language == ScriptLanguage.HINDI -> listOf(
                Locale("hi", "IN"), Locale("en", "IN"), Locale.US
            )
            language == ScriptLanguage.BANGLISH -> listOf(
                Locale("en", "IN"), Locale("bn", "BD"), Locale("hi", "IN"), Locale.US
            )
            language == ScriptLanguage.ENGLISH -> listOf(
                Locale("en", "IN"), Locale.US, Locale.UK
            )
            else -> listOf(Locale.getDefault(), Locale("hi", "IN"), Locale("bn", "BD"), Locale("en", "IN"), Locale.US)
        }

        for (loc in candidates) {
            val availability = runCatching { tts.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                return loc
            }
        }
        return Locale.getDefault()
    }

    private fun selectGenderVoiceIfAvailable(tts: TextToSpeech, locale: Locale, preferMale: Boolean) {
        runCatching {
            val matching = tts.voices?.filter { v ->
                !v.isNetworkConnectionRequired && v.locale.language.equals(locale.language, ignoreCase = true)
            }.orEmpty()
            if (matching.isEmpty()) return

            val keywords = if (preferMale) {
                listOf("male", "-m-", "_m_", "rishi", "vikram", "madhav", "hemant", "dinesh", "prakash", "ene", "sfd", "x-end")
            } else {
                listOf("female", "-f-", "_f_", "lekha", "kalpana", "aditi", "priya", "hia", "sfg", "x-iob", "x-hia")
            }
            val match = matching.firstOrNull { voice ->
                val name = voice.name.lowercase()
                keywords.any { it in name }
            }
            if (match != null) {
                tts.voice = match
                Log.d(TAG, "Selected device voice=${match.name} preferMale=$preferMale")
            }
        }
    }

    private fun decodeWav(bytes: ByteArray): Pair<ShortArray, Int> {
        var pos = 12
        var sampleRate = 22_050
        var channels = 1
        var dataOffset = 44
        var dataSize = (bytes.size - 44).coerceAtLeast(0)
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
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
        } else {
            dataOffset = 0
            dataSize = bytes.size
        }

        val totalFrames = dataSize / (2 * channels)
        if (totalFrames <= 0) return ShortArray(0) to sampleRate
        val out = ShortArray(totalFrames)
        for (i in 0 until totalFrames) {
            var sum = 0
            val frameBase = dataOffset + i * 2 * channels
            for (c in 0 until channels) {
                val lo = bytes[frameBase + c * 2].toInt() and 0xFF
                val hi = bytes[frameBase + c * 2 + 1].toInt()
                sum += ((hi shl 8) or lo).toShort().toInt()
            }
            out[i] = (sum / channels).toShort()
        }
        return out to sampleRate
    }

    private fun resampleLinear(input: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (input.isEmpty() || srcRate == dstRate) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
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
        val gain = (targetPeak.toDouble() / peak.toDouble()).coerceAtMost(3.0)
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
