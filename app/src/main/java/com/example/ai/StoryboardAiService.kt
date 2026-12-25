package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.MotionType
import com.example.data.ProductKind
import com.example.data.SceneVisualRole
import com.example.data.ScriptLanguage
import com.example.data.TargetAudience
import com.example.data.TransitionType
import com.example.data.VideoScene
import com.example.data.VideoStyle
import com.example.data.VideoTemplate
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "StoryboardAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class GeneratedStoryboard(
    val title: String,
    val detectedAudience: TargetAudience,
    val detectedProductKind: ProductKind,
    val scenes: List<VideoScene>
)

class StoryboardAiService {

    private val storyboardSchema = Schema.obj(
        properties = mapOf(
            "videoTitle" to Schema.string(description = "Short punchy campaign title (max 6 words)"),
            "detectedAudience" to Schema.enumeration(
                values = listOf("men", "women", "unisex_product"),
                description = "Inspect the attached photo directly: 'men' for men's/gents clothing, shoes & items, 'women' for women's/ladies clothing, shoes & items, 'unisex_product' for general gadgets/electronics/unisex items"
            ),
            "detectedProductKind" to Schema.enumeration(
                values = listOf("dress_garment", "shoes_footwear", "electronics_gadget", "accessory_beauty", "general_product"),
                description = "Inspect the attached photo carefully: 'dress_garment' for clothing/jacket/shirt/kurti/panjabi/dress, 'shoes_footwear' for sneakers/shoes/heels/sandals/boots, 'electronics_gadget' for earbuds/watch/appliance/phone/lamp/speaker/trimmer/tech, 'accessory_beauty' for bag/perfume/sunglasses/skincare/jewelry, 'general_product' for anything else"
            ),
            "scenes" to Schema.array(
                description = "5 to 6 sequential promotional review video scenes totaling the exact target duration",
                items = Schema.obj(
                    properties = mapOf(
                        "durationSec" to Schema.integer(description = "Scene length in seconds (4 to 8)"),
                        "headline" to Schema.string(description = "Short bold on-screen headline (2 to 6 words)"),
                        "subtitle" to Schema.string(description = "Clear supporting detail line (max 14 words)"),
                        "badge" to Schema.string(description = "Short promo pill tag like NEW, HOT DEAL, SMOOTH FIT, TOP PICK (max 2 words, or empty string)"),
                        "pinLabel" to Schema.string(description = "Very short 1-3 word callout pointer label for pin_point scenes (e.g. 'Soft Fabric', 'Grip Sole', 'Fast Charge', 'Clean Stitch')"),
                        "narration" to Schema.string(description = "Detailed, warm, helpful first-person spoken advisor explanation (16-24 words, 2 crisp natural sentences) in the user's selected language covering EVERY detail the user wrote"),
                        "spokenScript" to Schema.string(description = "Same exact spoken explanation optimized for natural TTS pronunciation (if language is Banglish, write it in natural বাংলা script so pronunciation is perfect; otherwise identical to narration)"),
                        "motion" to Schema.enumeration(
                            values = listOf("pin_point", "shake_reveal", "smooth_glide", "try_on_zoom", "zoom_in", "zoom_out", "pan_left", "pan_right", "float_up", "ken_burns"),
                            description = "Dynamic showcase animation applied to the product photo"
                        ),
                        "transition" to Schema.enumeration(
                            values = listOf("fade", "slide_left", "zoom_pop"),
                            description = "Transition entering this scene"
                        ),
                        "photoIndex" to Schema.integer(description = "Zero-based index of which uploaded product photo fits this scene best"),
                        "visualRole" to Schema.enumeration(
                            values = listOf("unboxing", "piece_showcase", "try_on", "close_up", "cta_outro", "standard"),
                            description = "Visual framing role for this scene in a full-screen human review reel"
                        )
                    )
                )
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are an elite short-form product & fashion review reel director creating full-screen 25-35 second speaking review videos for Reels, TikTok, and YouTube Shorts. " +
                "First, inspect the attached product photo(s) carefully to identify: " +
                "(1) detectedAudience ('men', 'women', or 'unisex_product') and " +
                "(2) detectedProductKind ('dress_garment', 'shoes_footwear', 'electronics_gadget', 'accessory_beauty', or 'general_product'). " +
                "Write the narration & spokenScript as a REAL, HELPFUL, TRUSTED FIRST-PERSON HUMAN ADVISOR matching that gender: " +
                "if it's men's clothing/shoes, sound like a confident stylish young man explaining why it looks and feels great; " +
                "if it's women's clothing/shoes, sound like a warm stylish young woman reviewing it honestly; " +
                "if it's electronics/gadgets, clearly explain real-life use, build quality, key features, and why it's worth buying. " +
                "EXPLAIN THOROUGHLY — never write vague 6-word lines! Write 2 crisp natural sentences (16-24 words per scene) explaining exact details visible in the photo PLUS every single detail the user wrote (fabric/sole/battery/specs, comfort, sizing/fit or usage tips, occasion, price, offer, delivery, warranty). Never invent false technical specs. " +
                "Vary dynamic motion across scenes: 'shake_reveal' (attention-grabbing sway), 'pin_point' (with crisp pinLabel), 'smooth_glide' (silky light sheen showing smooth finish), and 'try_on_zoom' (human wearing/using spotlight)."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = storyboardSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateStoryboard(
        productName: String,
        userPrompt: String,
        priceOffer: String,
        ctaText: String,
        targetDurationSec: Int,
        style: VideoStyle,
        language: ScriptLanguage,
        productBitmaps: List<Bitmap>,
        audience: TargetAudience = TargetAudience.AUTO,
        productKind: ProductKind = ProductKind.AUTO,
        template: VideoTemplate = VideoTemplate.HAUL_REVIEW
    ): GeneratedStoryboard {
        val photoCount = productBitmaps.size.coerceAtLeast(1)
        val sceneCount = if (targetDurationSec >= 28) 6 else 5
        val audienceInstruction = if (audience == TargetAudience.AUTO) {
            "AUTO-DETECT from the attached photo whether this is Men's/Gents ('men'), Women's/Ladies ('women'), or a general unisex product ('unisex_product'). Set detectedAudience accurately."
        } else {
            "Target Category / Audience requested by user: ${audience.promptLabel}. Set detectedAudience accordingly."
        }
        val kindInstruction = if (productKind == ProductKind.AUTO) {
            "AUTO-DETECT product kind from the photo: 'dress_garment', 'shoes_footwear', 'electronics_gadget', 'accessory_beauty', or 'general_product'. Set detectedProductKind accurately."
        } else {
            "Product Kind selected by user: ${productKind.label} ('${productKind.apiKey}'). Set detectedProductKind to '${productKind.apiKey}'."
        }
        val promptContent = content {
            productBitmaps.take(3).forEach { bmp ->
                image(bmp)
            }
            text(
                buildString {
                    appendLine("Create a $sceneCount-scene ${template.label} full-screen speaking review video storyboard totaling EXACTLY $targetDurationSec seconds.")
                    appendLine(audienceInstruction)
                    appendLine(kindInstruction)
                    appendLine("Number of uploaded product photos available: $photoCount (use photoIndex from 0 to ${photoCount - 1}).")
                    appendLine("Product / Dress / Shoe / Gadget Name: ${productName.ifBlank { "Detect from photo" }}")
                    appendLine("User Instructions / Script Details (MUST be thoroughly explained in narration!): ${userPrompt.trim()}")
                    if (priceOffer.isNotBlank()) appendLine("Price / Special Offer: ${priceOffer.trim()}")
                    if (ctaText.isNotBlank()) appendLine("Preferred Call-To-Action: ${ctaText.trim()}")
                    appendLine("Visual Style: ${style.label}")
                    appendLine("Language Rule: ${language.promptDirective}")
                    appendLine("IMPORTANT Detailed Explanation & Voiceover Rule:")
                    appendLine("- Every scene MUST have a rich, clear, helpful first-person advisor 'narration' (16-24 words, 2 natural sentences) explaining the product honestly — cover material/build/features, real-life comfort or performance, how/where to wear or use it, and every single point the user wrote.")
                    appendLine("- If language is Banglish, write 'narration' in Banglish and write 'spokenScript' in natural বাংলা script so the voiceover pronunciation is crisp and native.")
                    appendLine("- For all other languages, set 'spokenScript' equal to 'narration'.")
                    appendLine("- Give EVERY 'pin_point' scene a crisp 1-3 word 'pinLabel' pointing at the exact key feature (e.g. 'Soft Fabric', 'Grip Sole', 'Premium Zipper', 'Smart Control', 'Smooth Finish').")
                    appendLine("Sequence Requirements:")
                    if (template == VideoTemplate.HAUL_REVIEW) {
                        appendLine("  • Scene 1 (visualRole=\"unboxing\", motion=\"shake_reveal\"): Punchy hook & first-look reveal naming the item, color & why it stands out.")
                        appendLine("  • Scene 2 (visualRole=\"piece_showcase\", motion=\"pin_point\"): Pin-pointer callout deeply explaining material/build/key design features.")
                        if (sceneCount >= 6) {
                            appendLine("  • Scene 3 (visualRole=\"piece_showcase\", motion=\"shake_reveal\"): Highlight fit, comfort, stitching/sole/controls & real quality.")
                            appendLine("  • Scene 4 (visualRole=\"close_up\", motion=\"smooth_glide\"): Smooth light sheen close-up describing texture, durability & finish.")
                            appendLine("  • Scene 5 (visualRole=\"try_on\", motion=\"try_on_zoom\"): Real human wearing/using advisor advice — styling tip, occasion, or daily use value.")
                            appendLine("  • Scene 6 (visualRole=\"cta_outro\", motion=\"smooth_glide\"): Honest final recommendation, exact price/offer/delivery/warranty, and CTA ('${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        } else {
                            appendLine("  • Scene 3 (visualRole=\"close_up\", motion=\"smooth_glide\"): Smooth light sheen close-up describing texture, comfort, build & finish.")
                            appendLine("  • Scene 4 (visualRole=\"try_on\", motion=\"try_on_zoom\"): Real human wearing/using advisor advice — styling/usage tip, who it's best for & real look.")
                            appendLine("  • Scene 5 (visualRole=\"cta_outro\", motion=\"pin_point\"): Honest final recommendation, exact price/offer/delivery/warranty, and CTA ('${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        }
                    } else {
                        appendLine("- Scene 1 (motion=\"shake_reveal\"): Strong hook introducing the product & why people love it.")
                        appendLine("- Middle scenes: Mix 'pin_point' (with pinLabel), 'smooth_glide', and 'try_on_zoom' thoroughly explaining every feature, comfort/performance, and real usage.")
                        appendLine("- Final scene (visualRole=\"cta_outro\", motion=\"smooth_glide\"): Recap value, exact price/offer, and strong CTA.")
                    }
                    appendLine("- Total of all durationSec values must equal $targetDurationSec seconds.")
                }
            )
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI returned an empty storyboard response.")
        }

        val root = JSONObject(jsonText)
        val detectedAudience = if (audience == TargetAudience.AUTO) {
            val parsed = TargetAudience.fromKey(root.optString("detectedAudience"))
            if (parsed == TargetAudience.AUTO) TargetAudience.UNISEX_PRODUCT else parsed
        } else {
            audience
        }
        val detectedProductKind = if (productKind == ProductKind.AUTO) {
            val parsed = ProductKind.fromKey(root.optString("detectedProductKind"))
            if (parsed == ProductKind.AUTO) ProductKind.GENERAL_PRODUCT else parsed
        } else {
            productKind
        }
        val title = root.optString("videoTitle").ifBlank {
            productName.ifBlank {
                if (template == VideoTemplate.HAUL_REVIEW) "${detectedAudience.shortLabel} ${detectedProductKind.shortLabel} Review" else "Product Promo Video"
            }
        }
        val scenesArray = root.getJSONArray("scenes")
        val rawScenes = mutableListOf<VideoScene>()
        for (i in 0 until scenesArray.length()) {
            val s = scenesArray.optJSONObject(i) ?: continue
            val rawPhotoIdx = s.optInt("photoIndex", i % photoCount).coerceIn(0, photoCount - 1)
            val fallbackRole = when {
                template == VideoTemplate.HAUL_REVIEW && i == 0 -> SceneVisualRole.UNBOXING
                template == VideoTemplate.HAUL_REVIEW && i == scenesArray.length() - 1 -> SceneVisualRole.CTA_OUTRO
                template == VideoTemplate.HAUL_REVIEW && i == scenesArray.length() - 2 -> SceneVisualRole.TRY_ON
                template == VideoTemplate.HAUL_REVIEW && i == 1 -> SceneVisualRole.PIECE_SHOWCASE
                template == VideoTemplate.HAUL_REVIEW -> SceneVisualRole.CLOSE_UP
                i == scenesArray.length() - 1 -> SceneVisualRole.CTA_OUTRO
                else -> SceneVisualRole.STANDARD
            }
            val parsedRole = SceneVisualRole.fromKey(s.optString("visualRole")).let {
                if (it == SceneVisualRole.STANDARD && template == VideoTemplate.HAUL_REVIEW) fallbackRole else it
            }
            val narration = s.optString("narration").trim()
            val spokenScript = s.optString("spokenScript").trim().ifBlank { narration }
            val pinLabel = s.optString("pinLabel").trim().ifBlank { s.optString("badge").trim() }
            rawScenes.add(
                VideoScene(
                    durationSec = s.optInt("durationSec", targetDurationSec / sceneCount).coerceIn(3, 8),
                    headline = s.optString("headline").trim(),
                    subtitle = s.optString("subtitle").trim(),
                    badge = s.optString("badge").trim(),
                    narration = narration,
                    spokenScript = spokenScript,
                    pinLabel = pinLabel,
                    motion = MotionType.fromKey(s.optString("motion")),
                    transition = TransitionType.fromKey(s.optString("transition")),
                    photoIndex = rawPhotoIdx,
                    visualRole = parsedRole
                )
            )
        }

        if (rawScenes.isEmpty()) {
            throw IllegalStateException("AI did not generate any scenes. Try adding more product details.")
        }

        val normalized = normalizeDurations(rawScenes, targetDurationSec)
        return GeneratedStoryboard(
            title = title,
            detectedAudience = detectedAudience,
            detectedProductKind = detectedProductKind,
            scenes = normalized
        )
    }

    private fun normalizeDurations(scenes: List<VideoScene>, targetTotal: Int): List<VideoScene> {
        val mutable = scenes.toMutableList()
        var currentTotal = mutable.sumOf { it.durationSec }
        var guard = 0
        while (currentTotal != targetTotal && guard < 100) {
            guard++
            if (currentTotal < targetTotal) {
                val idx = mutable.indices.minByOrNull { mutable[it].durationSec } ?: break
                if (mutable[idx].durationSec >= 9) break
                mutable[idx] = mutable[idx].copy(durationSec = mutable[idx].durationSec + 1)
                currentTotal++
            } else {
                val idx = mutable.indices.maxByOrNull { mutable[it].durationSec } ?: break
                if (mutable[idx].durationSec <= 2) break
                mutable[idx] = mutable[idx].copy(durationSec = mutable[idx].durationSec - 1)
                currentTotal--
            }
        }
        return mutable
    }
}
