package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.SceneVisualRole
import com.example.data.TargetAudience
import com.example.data.VideoAspectRatio
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.withTimeout

private const val TAG = "AiTryOnImageService"
private const val IMAGE_TIMEOUT_MS = 60_000L

/**
 * Generates realistic fashion haul unboxing, piece showcase, and Men/Women mirror try-on
 * scene frames from the user's real product photo(s) using Gemini Nano Banana 2.1.
 * Surfaces real backend/billing/App Check errors transparently (no fake mock fallbacks).
 */
class AiTryOnImageService {

    private fun modelFor(ratio: VideoAspectRatio): GenerativeModel {
        val aspect = when (ratio) {
            VideoAspectRatio.REELS_9_16 -> AspectRatio.PORTRAIT_9x16
            VideoAspectRatio.SQUARE_1_1 -> AspectRatio.SQUARE_1x1
            VideoAspectRatio.WIDE_16_9 -> AspectRatio.LANDSCAPE_16x9
        }
        return Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspect)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
    }

    suspend fun generateSceneFrame(
        referencePhoto: Bitmap,
        productName: String,
        userDetails: String,
        audience: TargetAudience,
        role: SceneVisualRole,
        aspectRatio: VideoAspectRatio
    ): Bitmap {
        val promptText = buildPrompt(
            productName = productName,
            userDetails = userDetails,
            audience = audience,
            role = role
        )
        val model = modelFor(aspectRatio)
        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = model.generateContent(
                content {
                    image(referencePhoto)
                    text(promptText)
                }
            )
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
        }
        if (bitmap == null) {
            Log.e(TAG, "Nano Banana returned no image part for role=$role")
            throw IllegalStateException("AI did not return an image for this scene.")
        }
        return bitmap
    }

    private fun buildPrompt(
        productName: String,
        userDetails: String,
        audience: TargetAudience,
        role: SceneVisualRole
    ): String {
        val itemDesc = listOf(productName.trim(), userDetails.trim())
            .filter { it.isNotBlank() }
            .joinToString(" — ")
            .ifBlank { "the exact product shown in the attached photo" }

        val backdrop = when (audience) {
            TargetAudience.WOMEN ->
                "bright warm cozy aesthetic bedroom boutique wall in soft cream-peach daylight with green potted indoor plants, soft golden table lamp glow, and clean bokeh depth"
            TargetAudience.MEN ->
                "warm modern minimalist bedroom dressing room with sunlit cream-beige wall, light wood wardrobe accents, subtle green plant leaves, and soft studio natural daylight"
            TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT ->
                "clean warm sunlit aesthetic studio table and soft cream-peach backdrop with gentle plant shadow patterns and warm golden bokeh lighting"
        }

        val action = when (role) {
            SceneVisualRole.UNBOXING -> when (audience) {
                TargetAudience.WOMEN ->
                    "Two natural hands holding up the neatly packaged clear polybag combo haul reveal of the exact outfit/product from the attached photo ($itemDesc), centered cleanly so the exact colors, prints, and fabric are clearly visible."
                TargetAudience.MEN ->
                    "Two natural hands presenting the neatly unboxed boutique package reveal of the exact men's outfit/product from the attached photo ($itemDesc), centered cleanly so the exact colors, stitching, and details are clearly visible."
                TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT ->
                    "Two natural hands holding up and unboxing the exact product from the attached photo ($itemDesc), crisp lifestyle review angle showing packaging and exact item clearly."
            }
            SceneVisualRole.PIECE_SHOWCASE -> when (audience) {
                TargetAudience.WOMEN ->
                    "Two natural hands holding up the exact garment/dress/product from the attached photo ($itemDesc) by the top edges/shoulders against the wall, flat full-front view showcasing the exact print, neckline, sleeves, and flowing silhouette."
                TargetAudience.MEN ->
                    "Two natural hands holding up the exact men's garment/product from the attached photo ($itemDesc) neatly full-front against the wall, crisp showcase of collar, fabric texture, pattern, and exact color."
                TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT ->
                    "Clean crisp centered hero showcase of the exact product from the attached photo ($itemDesc) held naturally at eye level, highlighting design, finish, and exact color."
            }
            SceneVisualRole.TRY_ON, SceneVisualRole.CTA_OUTRO -> when (audience) {
                TargetAudience.WOMEN ->
                    "Photorealistic smiling stylish South Asian young woman wearing the EXACT outfit/dress from the attached photo ($itemDesc), standing in front of a cozy bedroom mirror taking a full-length mirror selfie fashion try-on. Preserve exact colors, pattern, cut, and fabric from the photo."
                TargetAudience.MEN ->
                    "Photorealistic confident stylish South Asian young man wearing the EXACT outfit/shirt/panjabi/product from the attached photo ($itemDesc), standing in front of a sleek modern bedroom mirror taking a natural full-length mirror selfie fashion try-on. Preserve exact colors, pattern, fit, and fabric from the photo."
                TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT ->
                    "Photorealistic stylish lifestyle shot showing a smiling South Asian young person naturally using or wearing the EXACT product from the attached photo ($itemDesc) in a cozy bright room. Preserve exact shape, color, and details."
            }
            SceneVisualRole.CLOSE_UP ->
                "Photorealistic close-up macro fashion/product review shot highlighting the exact fabric weave, stitching, surface finish, and authentic colors of the attached item ($itemDesc) in soft warm daylight."
            SceneVisualRole.STANDARD ->
                "Photorealistic commercial lifestyle product review photo showcasing the exact item from the attached photo ($itemDesc), preserving authentic colors, shape, and details."
        }

        return "$action Background: $backdrop. Shot on high-end smartphone camera for a vertical fashion haul review reel. Strictly no text, no watermarks, no logos, no price tags, no distorted hands."
    }
}
