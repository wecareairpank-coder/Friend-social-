package com.example.video

import com.example.data.MusicMood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates clean, royalty-free 16-bit mono PCM background music matching the selected mood
 * with subtle scene-cut shimmer hits and smooth fade-in / fade-out envelopes.
 */
object BackgroundMusicSynth {
    const val SAMPLE_RATE = 44100

    fun synthesizePcm16(
        mood: MusicMood,
        durationMs: Long,
        volume: Float,
        sceneCutTimesMs: List<Long>
    ): ShortArray {
        if (mood == MusicMood.SILENT || volume <= 0.01f || durationMs <= 0L) {
            return ShortArray(0)
        }
        val totalSamples = ((durationMs / 1000.0) * SAMPLE_RATE).toInt().coerceAtLeast(1)
        val out = ShortArray(totalSamples)
        val clampedVolume = volume.coerceIn(0f, 1f)

        val bpm = mood.bpm.coerceAtLeast(80)
        val beatSec = 60.0 / bpm
        val barSec = beatSec * 4.0

        // Warm harmonic chord progressions (Hz)
        val chords: Array<DoubleArray> = when (mood) {
            MusicMood.UPBEAT -> arrayOf(
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 349.23), // Fmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 392.00)  // G6
            )
            MusicMood.LUXURY -> arrayOf(
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 349.23), // G7
                doubleArrayOf(164.81, 196.00, 246.94, 329.63)  // Em7
            )
            MusicMood.CINEMATIC -> arrayOf(
                doubleArrayOf(146.83, 220.00, 293.66, 349.23), // Dm
                doubleArrayOf(116.54, 174.61, 233.08, 293.66), // Bb
                doubleArrayOf(130.81, 196.00, 261.63, 329.63), // C
                doubleArrayOf(110.00, 164.81, 220.00, 261.63)  // Am
            )
            MusicMood.MODERN_POP -> arrayOf(
                doubleArrayOf(246.94, 293.66, 369.99, 440.00), // Bm7
                doubleArrayOf(196.00, 246.94, 293.66, 392.00), // G
                doubleArrayOf(146.83, 220.00, 293.66, 369.99), // D
                doubleArrayOf(164.81, 220.00, 277.18, 329.63)  // A/E
            )
            MusicMood.SILENT -> return ShortArray(0)
        }

        val cutTimesSec = sceneCutTimesMs.map { it / 1000.0 }.toDoubleArray()
        val durationSec = totalSamples.toDouble() / SAMPLE_RATE
        val fadeInSec = 0.85
        val fadeOutSec = 1.65

        var noiseSeed = 1337
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val chordIdx = ((t / barSec).toInt()) % chords.size
            val chord = chords[chordIdx]
            val barPos = t % barSec
            val beatPos = t % beatSec

            // Soft pad / chord bed
            var pad = 0.0
            for (note in chord) {
                pad += sin(2.0 * PI * note * t)
            }
            pad /= chord.size
            val padEnv = when (mood) {
                MusicMood.CINEMATIC -> 0.55 + 0.45 * sin(PI * (barPos / barSec))
                MusicMood.LUXURY -> 0.60 + 0.40 * exp(-barPos * 0.45)
                else -> 0.50 + 0.35 * exp(-beatPos * 2.2)
            }
            var sample = pad * 0.24 * padEnv

            // Warm sub bass
            val bassFreq = chord[0] * 0.5
            val bassEnv = if (mood == MusicMood.UPBEAT || mood == MusicMood.MODERN_POP) {
                0.35 + 0.65 * exp(-beatPos * 5.0)
            } else {
                0.65 + 0.35 * sin(PI * (barPos / barSec))
            }
            sample += sin(2.0 * PI * bassFreq * t) * 0.22 * bassEnv

            // Plucky melodic arpeggio
            if (mood == MusicMood.UPBEAT || mood == MusicMood.MODERN_POP || mood == MusicMood.LUXURY) {
                val stepDur = if (mood == MusicMood.LUXURY) beatSec else beatSec * 0.5
                val stepIdx = (t / stepDur).toInt()
                val stepPos = t % stepDur
                val arpNote = chord[stepIdx % chord.size] * if (stepIdx % 8 >= 4) 2.0 else 1.0
                val pluckEnv = exp(-stepPos * if (mood == MusicMood.LUXURY) 5.0 else 9.0)
                val pluckAmp = if (mood == MusicMood.LUXURY) 0.11 else 0.14
                sample += (sin(2.0 * PI * arpNote * t) + 0.25 * sin(4.0 * PI * arpNote * t)) * pluckAmp * pluckEnv
            }

            // Gentle percussive pulse
            if (mood == MusicMood.UPBEAT || mood == MusicMood.MODERN_POP) {
                // Soft kick on every beat
                val kickEnv = exp(-beatPos * 26.0)
                val kickFreq = 52.0 + 95.0 * exp(-beatPos * 35.0)
                sample += sin(2.0 * PI * kickFreq * beatPos) * 0.30 * kickEnv

                // Soft shaker/hat on off-beats
                val halfBeatPos = (t + beatSec * 0.5) % beatSec
                if (halfBeatPos < 0.06) {
                    noiseSeed = noiseSeed * 1664525 + 1013904223
                    val white = ((noiseSeed ushr 16) and 0x7FFF) / 16384.0 - 1.0
                    sample += white * 0.055 * exp(-halfBeatPos * 60.0)
                }
            } else if (mood == MusicMood.CINEMATIC) {
                // Deep distant pulse every 2 beats
                val pulsePos = t % (beatSec * 2.0)
                sample += sin(2.0 * PI * 60.0 * pulsePos) * 0.20 * exp(-pulsePos * 8.0)
            }

            // Subtle airy shimmer chime at each scene transition
            for (cutSec in cutTimesSec) {
                val dt = t - cutSec
                if (dt >= 0.0 && dt < 0.55) {
                    val chimeEnv = exp(-dt * 7.5)
                    sample += (sin(2.0 * PI * 880.0 * dt) + 0.4 * sin(2.0 * PI * 1318.5 * dt)) * 0.09 * chimeEnv
                }
            }

            // Master fade envelope
            var masterEnv = 1.0
            if (t < fadeInSec) masterEnv *= (t / fadeInSec)
            val remaining = durationSec - t
            if (remaining < fadeOutSec) masterEnv *= (remaining / fadeOutSec).coerceAtLeast(0.0)

            val scaled = (sample * masterEnv * clampedVolume * 0.85).coerceIn(-0.98, 0.98)
            out[i] = (scaled * Short.MAX_VALUE).toInt().toShort()
        }

        // Gentle peak normalization safeguard
        var peak = 1
        for (s in out) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        val targetPeak = (Short.MAX_VALUE * (0.78 * clampedVolume).coerceIn(0.15, 0.85)).toInt()
        if (peak > targetPeak && peak > 0) {
            val gain = targetPeak.toDouble() / peak.toDouble()
            for (i in out.indices) {
                out[i] = (out[i] * gain).toInt().toShort()
            }
        }
        return out
    }
}
