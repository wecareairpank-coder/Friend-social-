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
    val scenes: List<VideoScene>
)

class StoryboardAiService {

    private val storyboardSchema = Schema.obj(
        properties = mapOf(
            "videoTitle" to Schema.string(description = "Short punchy campaign title (max 6 words)"),
            "scenes" to Schema.array(
                description = "5 to 6 sequential promotional video scenes totaling the exact target duration",
                items = Schema.obj(
                    properties = mapOf(
                        "durationSec" to Schema.integer(description = "Scene length in seconds (3 to 7)"),
                        "headline" to Schema.string(description = "Short bold on-screen headline (2 to 6 words)"),
                        "subtitle" to Schema.string(description = "Concise supporting caption (max 12 words)"),
                        "badge" to Schema.string(description = "Short promo pill tag like NEW, HOT DEAL, 50% OFF, TOP PICK (max 2 words, or empty string)"),
                        "narration" to Schema.string(description = "Natural spoken voiceover sentence matching scene duration"),
                        "motion" to Schema.enumeration(
                            values = listOf("zoom_in", "zoom_out", "pan_left", "pan_right", "float_up", "ken_burns"),
                            description = "Camera motion applied to the product photo"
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
            "You are an elite short-form fashion & product review reel director creating 20-30 second videos for Reels, TikTok, and YouTube Shorts. " +
                "Inspect the attached product photo(s) carefully for colors, prints, fabrics, fit, shape, and selling points. " +
                "Follow every detail written by the user faithfully — do not invent false prices, fake certifications, or claims the user didn't give. " +
                "When creating a Haul Review video (Women's fashion, Men's fashion, or general product review), pace the scenes like a viral boutique haul reel: " +
                "unboxing/combo reveal intro header -> piece-by-piece clean showcase -> detail/second-piece angle -> stylish mirror try-on or lifestyle fit -> warm Follow & Comment 'Link' CTA outro. " +
                "Keep on-screen headlines short, punchy, and ultra-readable for mobile video."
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
        audience: TargetAudience = TargetAudience.WOMEN,
        template: VideoTemplate = VideoTemplate.HAUL_REVIEW
    ): GeneratedStoryboard {
        val photoCount = productBitmaps.size.coerceAtLeast(1)
        val sceneCount = if (targetDurationSec >= 28) 6 else 5
        val promptContent = content {
            productBitmaps.take(3).forEach { bmp ->
                image(bmp)
            }
            text(
                buildString {
                    appendLine("Create a $sceneCount-scene ${template.label} video storyboard totaling EXACTLY $targetDurationSec seconds.")
                    appendLine("Target Category / Audience: ${audience.promptLabel}")
                    appendLine("Number of uploaded product photos available: $photoCount (use photoIndex from 0 to ${photoCount - 1}).")
                    appendLine("Product / Dress Name: ${productName.ifBlank { "Detect from photo" }}")
                    appendLine("User Instructions / Script Details: ${userPrompt.trim()}")
                    if (priceOffer.isNotBlank()) appendLine("Price / Special Offer: ${priceOffer.trim()}")
                    if (ctaText.isNotBlank()) appendLine("Preferred Call-To-Action: ${ctaText.trim()}")
                    appendLine("Visual Style: ${style.label}")
                    appendLine("Language Rule: ${language.promptDirective}")
                    appendLine("Requirements:")
                    if (template == VideoTemplate.HAUL_REVIEW) {
                        appendLine("- Follow this EXACT viral dress & product haul review sequence:")
                        appendLine("  • Scene 1 (visualRole=\"unboxing\"): Stylish boutique header title (e.g. 'Top Picks', 'New Find', 'Best Combo', or product name) & combo/package reveal subtitle.")
                        appendLine("  • Scene 2 (visualRole=\"piece_showcase\"): Hold-up / front hero showcase of the main dress, top, shirt, or product.")
                        if (sceneCount >= 6) {
                            appendLine("  • Scene 3 (visualRole=\"piece_showcase\"): Second piece, matching palazzo/bottoms, or alternate angle showcase.")
                            appendLine("  • Scene 4 (visualRole=\"close_up\"): Fabric, print, stitching, or standout product detail close-up.")
                            appendLine("  • Scene 5 (visualRole=\"try_on\"): Stylish ${audience.shortLabel.lowercase()} mirror selfie try-on / lifestyle fit showcase.")
                            appendLine("  • Scene 6 (visualRole=\"cta_outro\"): Punchy review verdict, offer/price highlight if provided, and CTA (e.g. '${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        } else {
                            appendLine("  • Scene 3 (visualRole=\"close_up\" or \"piece_showcase\"): Second piece, matching item, or close-up fabric/build detail.")
                            appendLine("  • Scene 4 (visualRole=\"try_on\"): Stylish ${audience.shortLabel.lowercase()} mirror selfie try-on / lifestyle fit showcase.")
                            appendLine("  • Scene 5 (visualRole=\"cta_outro\"): Punchy review verdict, offer/price highlight if provided, and CTA (e.g. '${ctaText.ifBlank { "Follow & Comment 'Link'" }}').")
                        }
                    } else {
                        appendLine("- Scene 1 (visualRole=\"standard\"): Punchy attention-grabbing hook.")
                        appendLine("- Middle scenes (visualRole=\"piece_showcase\" or \"close_up\"): Highlight features/benefits strictly matching the photo and user text.")
                        appendLine("- Final scene (visualRole=\"cta_outro\"): Highlight the offer (if provided) and the CTA.")
                    }
                    appendLine("- Vary motion and transition across consecutive scenes so the video feels dynamic.")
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
        val title = root.optString("videoTitle").ifBlank {
            productName.ifBlank {
                if (template == VideoTemplate.HAUL_REVIEW) "${audience.shortLabel} Haul Review" else "Product Promo Video"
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
            rawScenes.add(
                VideoScene(
                    durationSec = s.optInt("durationSec", targetDurationSec / sceneCount).coerceIn(3, 8),
                    headline = s.optString("headline").trim(),
                    subtitle = s.optString("subtitle").trim(),
                    badge = s.optString("badge").trim(),
                    narration = s.optString("narration").trim(),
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
        return GeneratedStoryboard(title = title, scenes = normalized)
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
