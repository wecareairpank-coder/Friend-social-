package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ProductKind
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
 * Generates realistic photorealistic HUMAN-USING-IT showcase frames from the user's product photo(s)
 * using Gemini Nano Banana 2.1:
 * - Dresses/Apparel: Men/Women wearing the exact outfit in a bright mirror try-on.
 * - Shoes/Footwear: Men/Women wearing the exact shoes on their feet walking/posing.
 * - Electronics/Gadgets: Men/Women holding, wearing, or actively operating the exact device in real life.
 * - Accessories/Beauty & General Products: Natural lifestyle human demo shots.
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
        productKind: ProductKind = ProductKind.DRESS_GARMENT,
        role: SceneVisualRole,
        aspectRatio: VideoAspectRatio
    ): Bitmap {
        val promptText = buildPrompt(
            productName = productName,
            userDetails = userDetails,
            audience = audience,
            productKind = productKind,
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
            Log.e(TAG, "Nano Banana returned no image part for role=$role kind=$productKind")
            throw IllegalStateException("AI did not return an image for this scene.")
        }
        return bitmap
    }

    private fun buildPrompt(
        productName: String,
        userDetails: String,
        audience: TargetAudience,
        productKind: ProductKind,
        role: SceneVisualRole
    ): String {
        val itemDesc = listOf(productName.trim(), userDetails.trim())
            .filter { it.isNotBlank() }
            .joinToString(" — ")
            .ifBlank { "the exact product shown in the attached photo" }

        val personNoun = when (audience) {
            TargetAudience.WOMEN -> "smiling stylish South Asian young woman"
            TargetAudience.MEN -> "confident stylish South Asian young man"
            TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT -> "smiling stylish South Asian young adult"
        }

        val backdrop = when (productKind) {
            ProductKind.SHOES_FOOTWEAR ->
                "bright modern minimalist interior wooden floor and sunlit urban balcony doorway with clean natural daylight and subtle green plant shadows"
            ProductKind.ELECTRONICS_GADGET ->
                "sleek sunlit modern home studio desk or bright cozy living room with warm ambient rim lighting, soft depth of field, and clean neutral tones"
            ProductKind.ACCESSORY_BEAUTY ->
                "bright warm aesthetic vanity corner in soft golden daylight with mirror reflections and gentle bokeh"
            else -> when (audience) {
                TargetAudience.WOMEN ->
                    "bright warm cozy aesthetic bedroom boutique wall in soft cream-peach daylight with green potted indoor plants, soft golden table lamp glow, and clean bokeh depth"
                TargetAudience.MEN ->
                    "warm modern minimalist bedroom dressing room with sunlit cream-beige wall, light wood wardrobe accents, subtle green plant leaves, and soft studio natural daylight"
                TargetAudience.AUTO, TargetAudience.UNISEX_PRODUCT ->
                    "clean warm sunlit aesthetic studio room with soft cream-peach backdrop, gentle plant shadow patterns, and golden bokeh lighting"
            }
        }

        val action = when (role) {
            SceneVisualRole.UNBOXING -> when (productKind) {
                ProductKind.SHOES_FOOTWEAR ->
                    "Photorealistic two natural hands opening a sleek clean shoe box revealing the EXACT pair of shoes from the attached photo ($itemDesc), centered cleanly showing exact colors, sole, and shape."
                ProductKind.ELECTRONICS_GADGET ->
                    "Photorealistic two natural hands unboxing and revealing the EXACT electronic product/gadget from the attached photo ($itemDesc) out of clean minimal packaging, sharp modern tech review framing."
                else ->
                    "Photorealistic two natural hands holding up the neatly unboxed boutique reveal of the EXACT item from the attached photo ($itemDesc), centered cleanly so exact colors, pattern, and details are clearly visible."
            }

            SceneVisualRole.PIECE_SHOWCASE -> when (productKind) {
                ProductKind.SHOES_FOOTWEAR ->
                    "Photorealistic $personNoun sitting naturally and holding up one of the EXACT shoes from the attached photo ($itemDesc) toward the camera to show the sole, stitching, and exact design while wearing casual matching outfit."
                ProductKind.ELECTRONICS_GADGET ->
                    "Photorealistic $personNoun holding the EXACT electronic product/gadget from the attached photo ($itemDesc) cleanly toward the camera, pointing gently to its key button/screen/finish like a trusted tech reviewer."
                ProductKind.ACCESSORY_BEAUTY ->
                    "Photorealistic $personNoun holding the EXACT accessory/product from the attached photo ($itemDesc) at eye level, showing exact texture, clasp, shine, and proportions."
                else ->
                    "Photorealistic two natural hands holding up the EXACT garment/dress from the attached photo ($itemDesc) neatly full-front against the wall, showcasing the exact print, collar, sleeves, stitching, and silhouette."
            }

            SceneVisualRole.TRY_ON, SceneVisualRole.CTA_OUTRO -> when (productKind) {
                ProductKind.SHOES_FOOTWEAR ->
                    "Photorealistic full-body vertical lifestyle shot of a $personNoun WEARING the EXACT pair of shoes from the attached photo ($itemDesc) on their feet, taking a natural confident stride so the shoes are prominently visible in sharp focus. Preserve exact shoe color, sole, laces/strap, and silhouette."
                ProductKind.ELECTRONICS_GADGET ->
                    "Photorealistic vertical lifestyle review shot of a $personNoun ACTIVELY USING or WEARING the EXACT electronic product/gadget from the attached photo ($itemDesc) in real life (if earbuds/headphones/smartwatch, wear them; if appliance/lamp/speaker/trimmer/device, hold and operate it naturally). Preserve exact design, color, buttons, and finish."
                ProductKind.ACCESSORY_BEAUTY ->
                    "Photorealistic vertical lifestyle shot of a $personNoun naturally WEARING, HOLDING, or APPLYING the EXACT item from the attached photo ($itemDesc) with a warm genuine smile. Preserve exact shape, color, and logo-free details."
                else ->
                    "Photorealistic full-length mirror selfie fashion try-on of a $personNoun WEARING the EXACT outfit/dress/jacket/shirt from the attached photo ($itemDesc), standing naturally so the entire outfit fits clearly in frame. Preserve exact colors, pattern, cut, buttons/zipper, and fabric."
            }

            SceneVisualRole.CLOSE_UP -> when (productKind) {
                ProductKind.SHOES_FOOTWEAR ->
                    "Photorealistic close-up low-angle shot of a $personNoun wearing the EXACT shoes from the attached photo ($itemDesc) on their feet, highlighting exact sole grip, cushioning, stitching, and surface material."
                ProductKind.ELECTRONICS_GADGET ->
                    "Photorealistic macro close-up review shot of natural human hands operating the EXACT electronic product/gadget from the attached photo ($itemDesc), highlighting build quality, controls, ports, and sleek finish."
                else ->
                    "Photorealistic close-up macro fashion/product review shot highlighting the exact fabric weave, stitching, surface finish, and authentic colors of the attached item ($itemDesc) in soft warm daylight."
            }

            SceneVisualRole.STANDARD ->
                "Photorealistic vertical lifestyle product review shot featuring a $personNoun naturally using or showcasing the EXACT item from the attached photo ($itemDesc), preserving authentic colors, shape, and details."
        }

        return "$action Background: $backdrop. Shot on high-end smartphone camera for a vertical full-screen Reels/TikTok product review. Strictly no text, no watermarks, no logos, no price tags, no distorted hands or extra limbs."
    }
}
