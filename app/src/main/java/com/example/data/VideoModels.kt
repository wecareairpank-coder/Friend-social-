package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class TargetAudience(val label: String, val shortLabel: String, val promptLabel: String) {
    AUTO("Auto Detect", "Auto", "Auto-detect directly from the attached photo whether this is Men's fashion, Women's fashion, or a general unisex product"),
    WOMEN("Women's Fashion", "Women", "Women's dress / fashion / lifestyle product"),
    MEN("Men's Fashion", "Men", "Men's dress / shirt / panjabi / lifestyle product"),
    UNISEX_PRODUCT("General Product", "Product", "Unisex product / gadget / accessory / combo");

    companion object {
        fun fromKey(key: String?): TargetAudience = when (key?.trim()?.lowercase()) {
            "women", "woman", "female", "ladies", "girls" -> WOMEN
            "men", "man", "male", "gents", "boys" -> MEN
            "unisex_product", "product", "unisex", "general" -> UNISEX_PRODUCT
            else -> AUTO
        }
    }
}

enum class ProductKind(val apiKey: String, val label: String, val shortLabel: String) {
    AUTO("auto", "Auto Detect", "Auto"),
    DRESS_GARMENT("dress_garment", "Dress / Apparel", "Dress"),
    SHOES_FOOTWEAR("shoes_footwear", "Shoes / Footwear", "Shoes"),
    ELECTRONICS_GADGET("electronics_gadget", "Electronics / Gadget", "Gadget"),
    ACCESSORY_BEAUTY("accessory_beauty", "Accessory / Beauty", "Accessory"),
    GENERAL_PRODUCT("general_product", "General Product", "Product");

    companion object {
        fun fromKey(key: String?): ProductKind =
            entries.firstOrNull { it.apiKey.equals(key?.trim(), ignoreCase = true) } ?: AUTO
    }
}

enum class VoicePersona(val label: String, val shortLabel: String, val geminiVoiceName: String?) {
    AUTO("Auto (Match Gender)", "Auto", null),
    MALE("Male Advisor", "Male Voice", "Charon"),
    FEMALE("Female Advisor", "Female Voice", "Aoede");

    fun resolveVoiceName(resolvedAudience: TargetAudience): String = when (this) {
        MALE -> "Charon"
        FEMALE -> "Aoede"
        AUTO -> when (resolvedAudience) {
            TargetAudience.MEN -> "Charon"
            TargetAudience.WOMEN -> "Aoede"
            else -> "Charon"
        }
    }

    fun isMaleFor(resolvedAudience: TargetAudience): Boolean =
        resolveVoiceName(resolvedAudience) == "Charon"
}

enum class VideoTemplate(val label: String, val subtitle: String, val defaultCta: String) {
    HAUL_REVIEW(
        label = "Haul Review",
        subtitle = "Unbox → Show → Try-On → Link CTA",
        defaultCta = "Follow & Comment 'Link'"
    ),
    STUDIO_PROMO(
        label = "Promo Ad",
        subtitle = "Sleek commercial spotlight video",
        defaultCta = "Order Now"
    )
}

enum class SceneVisualRole(val apiKey: String, val label: String) {
    UNBOXING("unboxing", "Unboxing"),
    PIECE_SHOWCASE("piece_showcase", "Showcase"),
    TRY_ON("try_on", "Try-On"),
    CLOSE_UP("close_up", "Detail"),
    CTA_OUTRO("cta_outro", "Outro CTA"),
    STANDARD("standard", "Scene");

    companion object {
        fun fromKey(key: String?): SceneVisualRole =
            entries.firstOrNull { it.apiKey.equals(key?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

enum class VideoAspectRatio(
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int
) {
    REELS_9_16("9:16", "Reels / TikTok", 720, 1280),
    SQUARE_1_1("1:1", "Feed / Post", 720, 720),
    WIDE_16_9("16:9", "YouTube / Wide", 1280, 720);

    val floatRatio: Float get() = width.toFloat() / height.toFloat()
}

enum class VideoStyle(
    val label: String,
    val bgTopHex: Long,
    val bgBottomHex: Long,
    val accentHex: Long,
    val secondaryHex: Long,
    val cardHex: Long,
    val textHex: Long,
    val isLight: Boolean = false,
    val usesBoutiqueBackdrop: Boolean = false
) {
    BOUTIQUE_HAUL(
        label = "Boutique Haul",
        bgTopHex = 0xFFFFF3E4,
        bgBottomHex = 0xFFF2CFAF,
        accentHex = 0xFFE11D74,
        secondaryHex = 0xFFF59E0B,
        cardHex = 0xFFFFFFFF,
        textHex = 0xFF2B1B17,
        isLight = true,
        usesBoutiqueBackdrop = true
    ),
    MENS_EDITORIAL(
        label = "Men's Editorial",
        bgTopHex = 0xFF1E242E,
        bgBottomHex = 0xFF0E1218,
        accentHex = 0xFFD99A4E,
        secondaryHex = 0xFF60A5FA,
        cardHex = 0xFF252C38,
        textHex = 0xFFF8FAFC
    ),
    LUXURY_DARK(
        label = "Luxury Dark",
        bgTopHex = 0xFF10131C,
        bgBottomHex = 0xFF07090F,
        accentHex = 0xFFF5C451,
        secondaryHex = 0xFFFF7A18,
        cardHex = 0xFF1A2030,
        textHex = 0xFFFFFFFF
    ),
    VIBRANT_POP(
        label = "Vibrant Pop",
        bgTopHex = 0xFF28102B,
        bgBottomHex = 0xFF0E1428,
        accentHex = 0xFFFF3D68,
        secondaryHex = 0xFFFFB703,
        cardHex = 0xFF231936,
        textHex = 0xFFFFFFFF
    ),
    WARM_STUDIO(
        label = "Warm Studio",
        bgTopHex = 0xFF261A14,
        bgBottomHex = 0xFF100B09,
        accentHex = 0xFFFF7A18,
        secondaryHex = 0xFFF6D365,
        cardHex = 0xFF2B1F1A,
        textHex = 0xFFFFFFFF
    ),
    CYBER_GLOW(
        label = "Cyber Glow",
        bgTopHex = 0xFF071B2B,
        bgBottomHex = 0xFF0B0E1D,
        accentHex = 0xFF22D3EE,
        secondaryHex = 0xFFA855F7,
        cardHex = 0xFF122338,
        textHex = 0xFFFFFFFF
    ),
    MINIMAL_CLEAN(
        label = "Minimal Clean",
        bgTopHex = 0xFFF4F6FA,
        bgBottomHex = 0xFFE3E8F2,
        accentHex = 0xFF111827,
        secondaryHex = 0xFFFF5A36,
        cardHex = 0xFFFFFFFF,
        textHex = 0xFF111827,
        isLight = true
    )
}

enum class MusicMood(val label: String, val bpm: Int) {
    MODERN_POP("Trendy Haul", 122),
    UPBEAT("Upbeat Beat", 118),
    LUXURY("Luxury Chill", 88),
    CINEMATIC("Cinematic", 96),
    SILENT("No Music", 0)
}

enum class MotionType(val apiKey: String, val label: String) {
    PIN_POINT("pin_point", "Pin Pointer"),
    SHAKE_REVEAL("shake_reveal", "Shake & Sway"),
    SMOOTH_GLIDE("smooth_glide", "Smooth Shine"),
    TRY_ON_ZOOM("try_on_zoom", "Wear / Fit"),
    ZOOM_IN("zoom_in", "Zoom In"),
    ZOOM_OUT("zoom_out", "Zoom Out"),
    PAN_LEFT("pan_left", "Pan Left"),
    PAN_RIGHT("pan_right", "Pan Right"),
    FLOAT_UP("float_up", "Float Up"),
    KEN_BURNS("ken_burns", "Ken Burns");

    companion object {
        fun fromKey(key: String?): MotionType =
            entries.firstOrNull { it.apiKey.equals(key?.trim(), ignoreCase = true) } ?: SMOOTH_GLIDE
    }
}

enum class TransitionType(val apiKey: String, val label: String) {
    FADE("fade", "Fade"),
    SLIDE_LEFT("slide_left", "Slide"),
    ZOOM_POP("zoom_pop", "Zoom Pop");

    companion object {
        fun fromKey(key: String?): TransitionType =
            entries.firstOrNull { it.apiKey.equals(key?.trim(), ignoreCase = true) } ?: FADE
    }
}

enum class ScriptLanguage(val label: String, val promptDirective: String) {
    AUTO("Auto", "Match the exact language used in the user's product description."),
    BANGLISH("Banglish", "Write all headlines, subtitles, badges, and narration in natural Banglish (Bengali written in English letters)."),
    BANGLA("বাংলা", "Write all headlines, subtitles, badges, and narration in natural Bengali (বাংলা script)."),
    ENGLISH("English", "Write all headlines, subtitles, badges, and narration in crisp persuasive English."),
    HINDI("हिन्दी", "Write all headlines, subtitles, badges, and narration in natural Hindi.")
}

data class VideoScene(
    val id: String = UUID.randomUUID().toString(),
    val durationSec: Int = 5,
    val headline: String = "",
    val subtitle: String = "",
    val badge: String = "",
    val narration: String = "",
    val spokenScript: String = "",
    val pinLabel: String = "",
    val motion: MotionType = MotionType.SMOOTH_GLIDE,
    val transition: TransitionType = TransitionType.FADE,
    val photoIndex: Int = 0,
    val visualRole: SceneVisualRole = SceneVisualRole.STANDARD,
    val generatedImagePath: String? = null,
    val voiceAudioPath: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("durationSec", durationSec)
        put("headline", headline)
        put("subtitle", subtitle)
        put("badge", badge)
        put("narration", narration)
        put("spokenScript", spokenScript)
        put("pinLabel", pinLabel)
        put("motion", motion.apiKey)
        put("transition", transition.apiKey)
        put("photoIndex", photoIndex)
        put("visualRole", visualRole.apiKey)
        put("generatedImagePath", generatedImagePath ?: "")
        put("voiceAudioPath", voiceAudioPath ?: "")
    }

    companion object {
        fun fromJson(obj: JSONObject): VideoScene = VideoScene(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            durationSec = obj.optInt("durationSec", 5).coerceIn(2, 12),
            headline = obj.optString("headline"),
            subtitle = obj.optString("subtitle"),
            badge = obj.optString("badge"),
            narration = obj.optString("narration"),
            spokenScript = obj.optString("spokenScript"),
            pinLabel = obj.optString("pinLabel"),
            motion = MotionType.fromKey(obj.optString("motion")),
            transition = TransitionType.fromKey(obj.optString("transition")),
            photoIndex = obj.optInt("photoIndex", 0).coerceAtLeast(0),
            visualRole = SceneVisualRole.fromKey(obj.optString("visualRole")),
            generatedImagePath = obj.optString("generatedImagePath").takeIf { it.isNotBlank() },
            voiceAudioPath = obj.optString("voiceAudioPath").takeIf { it.isNotBlank() }
        )
    }
}

data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val productName: String,
    val userPrompt: String,
    val priceOffer: String,
    val ctaText: String,
    val targetDurationSec: Int,
    val aspectRatio: VideoAspectRatio,
    val style: VideoStyle,
    val musicMood: MusicMood,
    val musicVolume: Float = 0.72f,
    val language: ScriptLanguage = ScriptLanguage.AUTO,
    val audience: TargetAudience = TargetAudience.AUTO,
    val productKind: ProductKind = ProductKind.AUTO,
    val voicePersona: VoicePersona = VoicePersona.AUTO,
    val voiceoverEnabled: Boolean = true,
    val template: VideoTemplate = VideoTemplate.HAUL_REVIEW,
    val photoPaths: List<String> = emptyList(),
    val scenes: List<VideoScene> = emptyList(),
    val videoPath: String? = null,
    val thumbnailPath: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val totalSceneDurationSec: Int get() = scenes.sumOf { it.durationSec }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("productName", productName)
        put("userPrompt", userPrompt)
        put("priceOffer", priceOffer)
        put("ctaText", ctaText)
        put("targetDurationSec", targetDurationSec)
        put("aspectRatio", aspectRatio.name)
        put("style", style.name)
        put("musicMood", musicMood.name)
        put("musicVolume", musicVolume.toDouble())
        put("language", language.name)
        put("audience", audience.name)
        put("productKind", productKind.name)
        put("voicePersona", voicePersona.name)
        put("voiceoverEnabled", voiceoverEnabled)
        put("template", template.name)
        put("photoPaths", JSONArray().apply { photoPaths.forEach { put(it) } })
        put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })
        put("videoPath", videoPath ?: "")
        put("thumbnailPath", thumbnailPath ?: "")
        put("createdAtMs", createdAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): VideoProject {
            val photos = mutableListOf<String>()
            val photoArr = obj.optJSONArray("photoPaths")
            if (photoArr != null) {
                for (i in 0 until photoArr.length()) {
                    val p = photoArr.optString(i)
                    if (p.isNotBlank()) photos.add(p)
                }
            }
            val sceneList = mutableListOf<VideoScene>()
            val sceneArr = obj.optJSONArray("scenes")
            if (sceneArr != null) {
                for (i in 0 until sceneArr.length()) {
                    val s = sceneArr.optJSONObject(i) ?: continue
                    sceneList.add(VideoScene.fromJson(s))
                }
            }
            return VideoProject(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = obj.optString("title", "Product Video"),
                productName = obj.optString("productName"),
                userPrompt = obj.optString("userPrompt"),
                priceOffer = obj.optString("priceOffer"),
                ctaText = obj.optString("ctaText"),
                targetDurationSec = obj.optInt("targetDurationSec", 25).coerceIn(20, 30),
                aspectRatio = VideoAspectRatio.entries.firstOrNull { it.name == obj.optString("aspectRatio") }
                    ?: VideoAspectRatio.REELS_9_16,
                style = VideoStyle.entries.firstOrNull { it.name == obj.optString("style") }
                    ?: VideoStyle.BOUTIQUE_HAUL,
                musicMood = MusicMood.entries.firstOrNull { it.name == obj.optString("musicMood") }
                    ?: MusicMood.MODERN_POP,
                musicVolume = obj.optDouble("musicVolume", 0.72).toFloat().coerceIn(0f, 1f),
                language = ScriptLanguage.entries.firstOrNull { it.name == obj.optString("language") }
                    ?: ScriptLanguage.AUTO,
                audience = TargetAudience.entries.firstOrNull { it.name == obj.optString("audience") }
                    ?: TargetAudience.AUTO,
                productKind = ProductKind.entries.firstOrNull { it.name == obj.optString("productKind") }
                    ?: ProductKind.AUTO,
                voicePersona = VoicePersona.entries.firstOrNull { it.name == obj.optString("voicePersona") }
                    ?: VoicePersona.AUTO,
                voiceoverEnabled = obj.optBoolean("voiceoverEnabled", true),
                template = VideoTemplate.entries.firstOrNull { it.name == obj.optString("template") }
                    ?: VideoTemplate.HAUL_REVIEW,
                photoPaths = photos,
                scenes = sceneList,
                videoPath = obj.optString("videoPath").takeIf { it.isNotBlank() },
                thumbnailPath = obj.optString("thumbnailPath").takeIf { it.isNotBlank() },
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
            )
        }
    }
}
