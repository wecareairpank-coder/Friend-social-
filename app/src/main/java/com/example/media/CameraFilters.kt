package com.example.media

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Real-time studio camera & video color-grading filters applied directly
 * via native hardware ColorMatrixColorFilter on CameraX PreviewView and VideoPlayer TextureView.
 */
data class CameraFilterPreset(
    val id: String,
    val label: String,
    val swatchColors: List<Color>,
    val saturation: Float = 1f,
    val contrast: Float = 1f,
    val brightness: Float = 0f,
    val redScale: Float = 1f,
    val greenScale: Float = 1f,
    val blueScale: Float = 1f,
    val sepiaAmount: Float = 0f,
    val overlayColor: Color = Color.Transparent,
    val softGlow: Boolean = false
)

object CameraFilters {
    val all: List<CameraFilterPreset> = listOf(
        CameraFilterPreset(
            id = "Original",
            label = "Original",
            swatchColors = listOf(Color(0xFF4B5563), Color(0xFF9CA3AF)),
        ),
        CameraFilterPreset(
            id = "Beauty Glow",
            label = "Beauty",
            swatchColors = listOf(Color(0xFFFFD6E0), Color(0xFFFFF1D6)),
            saturation = 1.08f,
            contrast = 0.96f,
            brightness = 18f,
            redScale = 1.05f,
            greenScale = 1.01f,
            blueScale = 0.98f,
            overlayColor = Color(0xFFFFE4EC).copy(alpha = 0.11f),
            softGlow = true
        ),
        CameraFilterPreset(
            id = "Golden",
            label = "Golden",
            swatchColors = listOf(Color(0xFFD4AF37), Color(0xFFFFE08A)),
            saturation = 1.22f,
            contrast = 1.06f,
            brightness = 10f,
            redScale = 1.12f,
            greenScale = 1.03f,
            blueScale = 0.84f,
            overlayColor = Color(0xFFFFC857).copy(alpha = 0.10f),
            softGlow = true
        ),
        CameraFilterPreset(
            id = "Soft Rose",
            label = "Rose",
            swatchColors = listOf(Color(0xFFF472B6), Color(0xFFFDE68A)),
            saturation = 1.12f,
            contrast = 1.00f,
            brightness = 12f,
            redScale = 1.10f,
            greenScale = 0.95f,
            blueScale = 1.02f,
            overlayColor = Color(0xFFF9A8D4).copy(alpha = 0.10f),
            softGlow = true
        ),
        CameraFilterPreset(
            id = "Cinema",
            label = "Cinema",
            swatchColors = listOf(Color(0xFF0F766E), Color(0xFFEA580C)),
            saturation = 1.16f,
            contrast = 1.22f,
            brightness = -8f,
            redScale = 1.06f,
            greenScale = 1.00f,
            blueScale = 1.08f,
            overlayColor = Color(0xFF0B253A).copy(alpha = 0.10f)
        ),
        CameraFilterPreset(
            id = "Sunset",
            label = "Sunset",
            swatchColors = listOf(Color(0xFFF97316), Color(0xFFEC4899)),
            saturation = 1.28f,
            contrast = 1.08f,
            brightness = 6f,
            redScale = 1.18f,
            greenScale = 0.96f,
            blueScale = 0.82f,
            overlayColor = Color(0xFFFB7185).copy(alpha = 0.10f),
            softGlow = true
        ),
        CameraFilterPreset(
            id = "Sapphire",
            label = "Sapphire",
            swatchColors = listOf(Color(0xFF1D4ED8), Color(0xFF38BDF8)),
            saturation = 1.12f,
            contrast = 1.10f,
            brightness = 0f,
            redScale = 0.86f,
            greenScale = 0.98f,
            blueScale = 1.18f,
            overlayColor = Color(0xFF1E3A8A).copy(alpha = 0.11f)
        ),
        CameraFilterPreset(
            id = "Emerald",
            label = "Emerald",
            swatchColors = listOf(Color(0xFF047857), Color(0xFF6EE7B7)),
            saturation = 1.14f,
            contrast = 1.08f,
            brightness = 4f,
            redScale = 0.90f,
            greenScale = 1.14f,
            blueScale = 1.00f,
            overlayColor = Color(0xFF065F46).copy(alpha = 0.08f)
        ),
        CameraFilterPreset(
            id = "Vintage",
            label = "Vintage",
            swatchColors = listOf(Color(0xFF92400E), Color(0xFFD6D3D1)),
            saturation = 0.78f,
            contrast = 0.94f,
            brightness = 8f,
            redScale = 1.08f,
            greenScale = 1.00f,
            blueScale = 0.86f,
            sepiaAmount = 0.38f,
            overlayColor = Color(0xFFD9B38C).copy(alpha = 0.10f)
        ),
        CameraFilterPreset(
            id = "Noir",
            label = "Noir",
            swatchColors = listOf(Color(0xFF111827), Color(0xFFE5E7EB)),
            saturation = 0f,
            contrast = 1.32f,
            brightness = -4f,
            redScale = 1f,
            greenScale = 1f,
            blueScale = 1f,
            overlayColor = Color.Black.copy(alpha = 0.08f)
        )
    )

    fun byId(name: String): CameraFilterPreset =
        all.firstOrNull { it.id.equals(name, ignoreCase = true) || it.label.equals(name, ignoreCase = true) }
            ?: all.first()

    /**
     * Build a blended Android ColorMatrix scaling effect strength by [intensity] (0f..1f).
     */
    fun buildColorMatrix(preset: CameraFilterPreset, intensity: Float = 1f): ColorMatrix? {
        val t = intensity.coerceIn(0f, 1f)
        if (preset.id == "Original" || t <= 0.01f) return null

        val result = ColorMatrix()

        // 1. Saturation
        val sat = lerp(1f, preset.saturation, t)
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        result.postConcat(satMatrix)

        // 2. Sepia blend (for Vintage film)
        if (preset.sepiaAmount > 0f) {
            val s = preset.sepiaAmount * t
            val sepia = ColorMatrix(
                floatArrayOf(
                    lerp(1f, 0.393f, s), lerp(0f, 0.769f, s), lerp(0f, 0.189f, s), 0f, 0f,
                    lerp(0f, 0.349f, s), lerp(1f, 0.686f, s), lerp(0f, 0.168f, s), 0f, 0f,
                    lerp(0f, 0.272f, s), lerp(0f, 0.534f, s), lerp(1f, 0.131f, s), 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            result.postConcat(sepia)
        }

        // 3. Contrast, RGB channel tint, and brightness
        val c = lerp(1f, preset.contrast, t)
        val r = lerp(1f, preset.redScale, t) * c
        val g = lerp(1f, preset.greenScale, t) * c
        val b = lerp(1f, preset.blueScale, t) * c
        val translate = 128f * (1f - c) + preset.brightness * t

        val tone = ColorMatrix(
            floatArrayOf(
                r, 0f, 0f, 0f, translate,
                0f, g, 0f, 0f, translate,
                0f, 0f, b, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        result.postConcat(tone)
        return result
    }

    /**
     * Apply hardware-accelerated ColorMatrix directly to a TextureView / PreviewView
     * without rebinding CameraX or resetting MediaPlayer.
     */
    fun applyToView(view: View?, preset: CameraFilterPreset, intensity: Float = 1f) {
        if (view == null) return
        val matrix = buildColorMatrix(preset, intensity)
        if (matrix == null) {
            view.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
            view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
        }
    }

    fun overlayBrush(preset: CameraFilterPreset, intensity: Float = 1f): Brush {
        val t = intensity.coerceIn(0f, 1f)
        if (preset.id == "Original" || t <= 0.01f) {
            return Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
        }
        val tint = preset.overlayColor.copy(alpha = preset.overlayColor.alpha * t)
        return if (preset.softGlow) {
            Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.09f * t),
                    tint,
                    Color.Black.copy(alpha = 0.08f * t)
                )
            )
        } else {
            Brush.verticalGradient(listOf(tint, Color.Transparent, tint))
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
