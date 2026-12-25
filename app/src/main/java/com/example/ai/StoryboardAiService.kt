package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.MotionType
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
    val scenes: List<VideoScene>
)

class StoryboardAiService {

    private val storyboardSchema = Schema.obj(
        properties = mapOf(
            "videoTitle" to Schema.string(description = "Short punchy campaign title (max 6 words)"),
            "detectedAudience" to Schema.enumeration(
                values = listOf("men", "women", "unisex_product"),
                description = "Inspect the attached photo directly: 'men' for men's/gents clothing & items, 'women' for women's/ladies clothing & items, 'unisex_product' for general gadgets/accessories/unisex items"
            ),
            "scenes" to Schema.array(
                description = "5 to 6 sequential promotional review video scenes totaling the exact target duration",
                items = Schema.obj(
                    properties = mapOf(
                        "durationSec" to Schema.integer(description = "Scene length in seconds (3 to 7)"),
                        "headline" to Schema.string(description = "Short bold on-screen headline (2 to 6 words)"),
                        "subtitle" to Schema.string(description = "Concise supporting caption (max 12 words)"),
                        "badge" to Schema.string(description = "Short promo pill tag like NEW, HOT DEAL, SMOOTH FIT, TOP PICK (max 2 words, or empty string)"),
                        "pinLabel" to Schema.string(description = "Very short 1-3 word callout pointer label for pin_point scenes (e.g. 'Soft Fabric', 'Clean Stitch', 'Slim Fit', 'Premium Finish')"),
                        "narration" to Schema.string(description = "Natural first-person spoken advisor line (10-18 words) in the user's selected language & script covering the user's details"),
                        "spokenScript" to Schema.string(description = "Same exact spoken line optimized for natural TTS pronunciation (if language is Banglish, write it in natural বাংলা script so pronunciation is perfect; otherwise identical to narration)"),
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
                            description = "Visual framing role for this scene in a fashion haul review or promo reel"
                        )
                    )
                )
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are an elite short-form fashion & product review reel director creating 20-30 second speaking review videos for Reels, TikTok, and YouTube Shorts. " +
                "First, inspect the attached product photo(s) carefully to identify whether the item is MEN'S (gents), WOMEN'S (ladies), or a GENERAL UNISEX PRODUCT. " +
                "Set detectedAudience accurately ('men', 'women', or 'unisex_product'). " +
                "Write the narration & spokenScript as a REAL FIRST-PERSON ADVISOR matching that gender: if it's men's clothing, write like a stylish, trustworthy young man giving honest advice about the dress; if it's women's clothing, write like a friendly, stylish woman giving honest advice. " +
                "Include EVERY detail the user wrote (fabric, fit, price, offer, comfort, delivery, etc.) truthfully — never invent false claims. " +
                "Keep every spoken line concise enough to speak naturally in 3-6 seconds (about 10-16 words per scene). " +
                "Vary the dynamic visual motion across scenes: use 'shake_reveal' (shaking/wiggling the dress to grab attention), 'pin_point' (pointing to a feature with pinLabel), 'smooth_glide' (smooth silk light sheen showcasing softness/quality), and 'try_on_zoom' (wear/fit look spotlight)."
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
        template: VideoTemplate = VideoTemplate.HAUL_REVIEW
    ): GeneratedStoryboard {
        val photoCount = productBitmaps.size.coerceAtLeast(1)
        val sceneCount = if (targetDurationSec >= 28) 6 else 5
        val audienceInstruction = if (audience == TargetAudience.AUTO) {
            "AUTO-DETECT from the attached photo whether this is Men's/Gents fashion ('men'), Women's/Ladies fashion ('women'), or a general unisex product ('unisex_product'). Set detectedAudience accurately."
        } else {
            "Target Category / Audience requested by user: ${audience.promptLabel}. Set detectedAudience accordingly."
        }
        val promptContent = content {
            productBitmaps.take(3).forEach { bmp ->
                image(bmp)
            }
            text(
                buildString {
                    appendLine("Create a $sceneCount-scene ${template.label} speaking review video storyboard totaling EXACTLY $targetDurationSec seconds.")
                    appendLine(audienceInstruction)
                    appendLine("Number of uploaded product photos available: $photoCount (use photoIndex from 0 to ${photoCount - 1}).")
                    appendLine("Product / Dress Name: ${productName.ifBlank { "Detect from photo" }}")
                    appendLine("User Instructions / Script Details (MUST be covered faithfully in narration!): ${userPrompt.trim()}")
                    if (priceOffer.isNotBlank()) appendLine("Price / Special Offer: ${priceOffer.trim()}")
                    if (ctaText.isNotBlank()) appendLine("Preferred Call-To-Action: ${ctaText.trim()}")
                    appendLine("Visual Style: ${style.label}")
                    appendLine("Language Rule: ${language.promptDirective}")
                    appendLine("IMPORTANT Voiceover Rule:")
                    appendLine("- Every scene MUST have a natural, spoken first-person advisor 'narration' (10-16 words) that directly advises the buyer about the dress/product using EVERY point the user wrote.")
                    appendLine("- If language is Banglish, write 'narration' in Banglish and write 'spokenScript' in natural বাংলা script so the voiceover sounds native and clear.")
                    appendLine("- For all other languages, set 'spokenScript' equal to 'narration'.")
                    appendLine("- Give EVERY 'pin_point' scene a crisp 1-3 word 'pinLabel' pointing at the key part of the dress/product (e.g. 'Soft Fabric', 'Premium Collar', 'Clean Stitch', 'Smooth Finish').")
                    appendLine("Sequence Requirements:")
                    if (template == VideoTemplate.HAUL_REVIEW) {
                        appendLine("  • Scene 1 (visualRole=\"unboxing\", motion=\"shake_reveal\"): Attention-grabbing reveal shaking/swaying the dress/product smoothly with a stylish top header title.")
                        appendLine("  • Scene 2 (visualRole=\"piece_showcase\", motion=\"pin_point\"): Pin-pointer callout highlighting the main dress/shirt feature, print, or collar with a concise pinLabel.")
                        if (sceneCount >= 6) {
                            appendLine("  • Scene 3 (visualRole=\"piece_showcase\", motion=\"shake_reveal\"): Alternate showcase sway highlighting fit, comfort, or second piece.")
                            appendLine("  • Scene 4 (visualRole=\"close_up\", motion=\"smooth_glide\"): Smooth light sheen glide across the fabric showing softness, smoothness & finish.")
                            appendLine("  • Scene 5 (visualRole=\"try_on\", motion=\"try_on_zoom\"): Wear/fit advisor spotlight showing how great it looks worn.")
                            appendLine("  • Scene 6 (visualRole=\"cta_outro\", motion=\"smooth_glide\"): Honest final advice, price/offer highlight if provided, and CTA ('${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        } else {
                            appendLine("  • Scene 3 (visualRole=\"close_up\", motion=\"smooth_glide\"): Smooth light sheen glide across the fabric showing softness, smoothness & finish.")
                            appendLine("  • Scene 4 (visualRole=\"try_on\", motion=\"try_on_zoom\"): Wear/fit advisor spotlight showing how great it looks worn.")
                            appendLine("  • Scene 5 (visualRole=\"cta_outro\", motion=\"pin_point\"): Honest final advice, price/offer highlight if provided, and CTA ('${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        }
                    } else {
                        appendLine("- Scene 1 (motion=\"shake_reveal\"): Punchy attention-grabbing hook.")
                        appendLine("- Middle scenes: Mix 'pin_point' (with pinLabel), 'smooth_glide', and 'try_on_zoom' highlighting every detail the user wrote.")
                        appendLine("- Final scene (visualRole=\"cta_outro\", motion=\"smooth_glide\"): Highlight the offer (if provided) and the CTA.")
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
        val title = root.optString("videoTitle").ifBlank {
            productName.ifBlank {
                if (template == VideoTemplate.HAUL_REVIEW) "${detectedAudience.shortLabel} Haul Review" else "Product Promo Video"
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
        return GeneratedStoryboard(title = title, detectedAudience = detectedAudience, scenes = normalized)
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
