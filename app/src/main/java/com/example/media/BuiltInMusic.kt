package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SharedMusicTrack
import com.example.ui.theme.ChampagneGold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

data class BuiltInTrack(
    val id: String,
    val title: String,
    val mood: String,
    val bpm: Int,
    val chordsHz: List<List<Double>>,
    val melodyHz: List<Double>,
    val style: String
)

/**
 * Royalty-free music library bundled directly inside Friend Social.
 * Tracks are synthesized on-device into compact cached WAV loops — zero external URLs required.
 */
object BuiltInMusicLibrary {
    const val ORIGINAL_SOUND = "Original Sound"

    val tracks: List<BuiltInTrack> = listOf(
        BuiltInTrack(
            id = ORIGINAL_SOUND,
            title = ORIGINAL_SOUND,
            mood = "Camera / Video audio",
            bpm = 0,
            chordsHz = emptyList(),
            melodyHz = emptyList(),
            style = "none"
        ),
        BuiltInTrack(
            id = "Midnight Gold",
            title = "Midnight Gold",
            mood = "Warm Lo-Fi",
            bpm = 84,
            chordsHz = listOf(
                listOf(220.0, 261.63, 329.63, 392.0),   // Am7
                listOf(174.61, 220.0, 261.63, 329.63),  // Fmaj7
                listOf(196.0, 246.94, 293.66, 392.0),   // G6
                listOf(164.81, 196.0, 246.94, 329.63)   // Em7
            ),
            melodyHz = listOf(523.25, 493.88, 440.0, 392.0, 440.0, 523.25, 587.33, 493.88),
            style = "lofi"
        ),
        BuiltInTrack(
            id = "Sapphire Pulse",
            title = "Sapphire Pulse",
            mood = "Chill Synth",
            bpm = 108,
            chordsHz = listOf(
                listOf(130.81, 196.0, 246.94, 329.63),  // Cmaj7
                listOf(146.83, 220.0, 261.63, 329.63),  // Dm9
                listOf(110.0, 164.81, 261.63, 329.63),  // Am7
                listOf(123.47, 196.0, 246.94, 293.66)   // G/B
            ),
            melodyHz = listOf(523.25, 659.25, 783.99, 659.25, 587.33, 659.25, 783.99, 987.77),
            style = "pulse"
        ),
        BuiltInTrack(
            id = "Sunset Breeze",
            title = "Sunset Breeze",
            mood = "Acoustic Calm",
            bpm = 92,
            chordsHz = listOf(
                listOf(196.0, 246.94, 293.66, 369.99),  // Gmaj7
                listOf(164.81, 196.0, 246.94, 293.66),  // Em7
                listOf(130.81, 196.0, 246.94, 329.63),  // Cmaj7
                listOf(146.83, 220.0, 293.66, 369.99)   // Dmaj7
            ),
            melodyHz = listOf(392.0, 493.88, 587.33, 493.88, 440.0, 587.33, 659.25, 587.33),
            style = "acoustic"
        ),
        BuiltInTrack(
            id = "Royal Piano",
            title = "Royal Piano",
            mood = "Luxury Piano",
            bpm = 76,
            chordsHz = listOf(
                listOf(146.83, 220.0, 261.63, 349.23),  // Dm7
                listOf(116.54, 174.61, 220.0, 293.66),  // Bbmaj7
                listOf(130.81, 196.0, 261.63, 329.63),  // Cmaj7
                listOf(110.0, 164.81, 220.0, 261.63)    // Am7
            ),
            melodyHz = listOf(587.33, 523.25, 440.0, 523.25, 587.33, 698.46, 659.25, 523.25),
            style = "piano"
        ),
        BuiltInTrack(
            id = "Upbeat Vibe",
            title = "Upbeat Vibe",
            mood = "Happy Pop",
            bpm = 118,
            chordsHz = listOf(
                listOf(261.63, 329.63, 392.0),          // C
                listOf(196.0, 246.94, 293.66),          // G
                listOf(220.0, 261.63, 329.63),          // Am
                listOf(174.61, 220.0, 261.63)           // F
            ),
            melodyHz = listOf(523.25, 587.33, 659.25, 783.99, 659.25, 783.99, 880.0, 783.99),
            style = "pop"
        )
    )

    fun findById(id: String): BuiltInTrack? =
        tracks.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

    suspend fun getOrRenderTrackFile(context: Context, trackId: String): File? = withContext(Dispatchers.IO) {
        val track = findById(trackId) ?: return@withContext null
        if (track.style == "none" || track.chordsHz.isEmpty()) return@withContext null
        val dir = File(context.cacheDir, "built_in_music").apply { mkdirs() }
        val safeName = track.id.lowercase().replace(Regex("[^a-z0-9]+"), "_")
        val file = File(dir, "fs_${safeName}_v1.wav")
        if (file.exists() && file.length() > 1000L) return@withContext file

        val sampleRate = 22_050
        val beatSec = 60.0 / track.bpm.coerceAtLeast(60)
        val chordBeats = 4.0
        val totalSec = track.chordsHz.size * chordBeats * beatSec
        val totalSamples = (totalSec * sampleRate).toInt()
        val pcm = ShortArray(totalSamples)

        val chordLenSec = chordBeats * beatSec
        val melStepSec = beatSec / if (track.style == "pulse" || track.style == "pop") 2.0 else 1.0

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val chordIdx = ((t / chordLenSec).toInt()) % track.chordsHz.size
            val chordLocalT = t - (chordIdx * chordLenSec)
            val chord = track.chordsHz[chordIdx]

            // Smooth warm pad / chord voice
            val chordEnv = minOf(1.0, chordLocalT / 0.08) * exp(-chordLocalT * if (track.style == "piano") 0.9 else 0.45)
            var sum = 0.0
            for (hz in chord) {
                sum += sin(2.0 * PI * hz * t) * 0.11
                if (track.style == "pulse") {
                    sum += sin(2.0 * PI * hz * 2.0 * t) * 0.03
                }
            }
            var sample = sum * chordEnv

            // Gentle bass anchor
            val bassHz = chord.first() * 0.5
            val beatLocalT = t % beatSec
            val bassEnv = minOf(1.0, beatLocalT / 0.015) * exp(-beatLocalT * if (track.style == "pop") 5.0 else 2.2)
            sample += sin(2.0 * PI * bassHz * t) * 0.22 * bassEnv

            // Melodic motif / arpeggio
            if (track.melodyHz.isNotEmpty()) {
                val melIdx = (t / melStepSec).toInt() % track.melodyHz.size
                val melLocalT = t % melStepSec
                val melHz = track.melodyHz[melIdx]
                val melEnv = minOf(1.0, melLocalT / 0.012) * exp(-melLocalT * if (track.style == "piano") 3.8 else 4.6)
                val tone = sin(2.0 * PI * melHz * t) + 0.22 * sin(2.0 * PI * melHz * 2.0 * t)
                sample += tone * 0.13 * melEnv
            }

            // Subtle percussive kick pulse for groove styles
            if (track.style == "lofi" || track.style == "pop" || track.style == "pulse") {
                val kickT = t % (beatSec * 2.0)
                if (kickT < 0.14) {
                    val kFreq = 110.0 * exp(-kickT * 18.0) + 42.0
                    val kEnv = exp(-kickT * 24.0)
                    sample += sin(2.0 * PI * kFreq * kickT) * 0.20 * kEnv
                }
            }

            val clipped = sample.coerceIn(-0.92, 0.92)
            pcm[i] = (clipped * Short.MAX_VALUE).toInt().toShort()
        }

        val wav = AppSoundPlayer.wrapPcmAsWav(pcm, sampleRate)
        FileOutputStream(file).use { it.write(wav) }
        file
    }
}

/**
 * Plays any Friend Social built-in track in a smooth loop with volume control.
 */
class BuiltInMusicPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var activeTrackId: String? = null

    suspend fun playTrack(trackId: String, volume: Float = 0.55f, muted: Boolean = false) {
        if (trackId.isBlank() || trackId == BuiltInMusicLibrary.ORIGINAL_SOUND) {
            stop()
            return
        }
        if (activeTrackId == trackId && player != null) {
            setMuted(muted, volume)
            try {
                if (player?.isPlaying == false) player?.start()
            } catch (_: Exception) {
            }
            return
        }
        stop()
        val file = BuiltInMusicLibrary.getOrRenderTrackFile(context, trackId) ?: return
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                isLooping = true
                val vol = if (muted) 0f else volume.coerceIn(0f, 1f)
                setVolume(vol, vol)
                setOnPreparedListener { start() }
                prepareAsync()
            }
            player = mp
            activeTrackId = trackId
        } catch (_: Exception) {
        }
    }

    fun playFile(file: File, key: String, volume: Float = 0.6f, muted: Boolean = false) {
        if (!file.exists() || file.length() <= 0L) {
            stop()
            return
        }
        if (activeTrackId == key && player != null) {
            setMuted(muted, volume)
            try {
                if (player?.isPlaying == false) player?.start()
            } catch (_: Exception) {
            }
            return
        }
        stop()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                isLooping = true
                val vol = if (muted) 0f else volume.coerceIn(0f, 1f)
                setVolume(vol, vol)
                setOnPreparedListener { start() }
                prepareAsync()
            }
            player = mp
            activeTrackId = key
        } catch (_: Exception) {
        }
    }

    fun setMuted(muted: Boolean, volume: Float = 0.55f) {
        try {
            val vol = if (muted) 0f else volume.coerceIn(0f, 1f)
            player?.setVolume(vol, vol)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        activeTrackId = null
    }
}

/**
 * Reusable built-in music picker with live tap-to-preview playback for Stories & Reels.
 */
@Composable
fun BuiltInMusicPicker(
    selectedTrack: String,
    previewingTrack: String?,
    onSelect: (String) -> Unit,
    onTogglePreview: (String) -> Unit,
    sharedTracks: List<SharedMusicTrack> = emptyList(),
    selectedSourceReelId: String = "",
    onSelectShared: ((SharedMusicTrack) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Friend Social Music", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text("Tap to preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            BuiltInMusicLibrary.tracks.forEach { track ->
                val isSelected = selectedSourceReelId.isBlank() && selectedTrack == track.id
                val isPreviewing = previewingTrack == track.id && track.style != "none"
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) ChampagneGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.clickable {
                        onSelect(track.id)
                        if (track.style != "none") {
                            onTogglePreview(track.id)
                        } else {
                            onTogglePreview(BuiltInMusicLibrary.ORIGINAL_SOUND)
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isPreviewing -> Icons.Default.Stop
                                track.style == "none" -> Icons.Default.VolumeUp
                                else -> Icons.Default.MusicNote
                            },
                            contentDescription = if (isPreviewing) "Stop preview" else "Select ${track.title}",
                            tint = if (isSelected || isPreviewing) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                track.title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                            )
                            Text(
                                if (isPreviewing) "Playing…" else track.mood,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPreviewing) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (sharedTracks.isNotEmpty() && onSelectShared != null) {
            Spacer(Modifier.size(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Saved App Sounds", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text("${sharedTracks.size} uploaded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                sharedTracks.take(20).forEach { sTrack ->
                    val key = if (sTrack.sourceReelId.isNotBlank()) "reel:${sTrack.sourceReelId}" else sTrack.builtInTrackId.ifBlank { sTrack.id }
                    val isSelected = (sTrack.sourceReelId.isNotBlank() && selectedSourceReelId == sTrack.sourceReelId) ||
                        (sTrack.sourceReelId.isBlank() && selectedSourceReelId.isBlank() && selectedTrack == sTrack.title)
                    val isPreviewing = previewingTrack == key
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) ChampagneGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.clickable { onSelectShared(sTrack) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isPreviewing) Icons.Default.Stop else Icons.Default.MusicNote,
                                contentDescription = if (isPreviewing) "Stop preview" else "Use ${sTrack.title}",
                                tint = if (isSelected || isPreviewing) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    sTrack.title.take(24),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                                )
                                Text(
                                    if (isPreviewing) "Playing…" else "@${sTrack.creatorUsername.ifBlank { "creator" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPreviewing) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
