package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.appcheck.getActiveDebugToken
import com.example.data.MusicMood
import com.example.data.ProductKind
import com.example.data.ScriptLanguage
import com.example.data.TargetAudience
import com.example.data.VideoAspectRatio
import com.example.data.VideoStyle
import com.example.data.VideoTemplate
import com.example.data.VoicePersona
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.RosePulse
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.viewmodel.AiDirectorState
import com.example.ui.viewmodel.StudioDraft
import java.io.File

@Composable
fun CreateStudioScreen(
    draft: StudioDraft,
    aiState: AiDirectorState,
    onAddPhotos: (List<android.net.Uri>) -> Unit,
    onRemovePhoto: (Int) -> Unit,
    onAudienceChange: (TargetAudience) -> Unit,
    onProductKindChange: (ProductKind) -> Unit,
    onVoicePersonaChange: (VoicePersona) -> Unit,
    onVoiceoverEnabledChange: (Boolean) -> Unit,
    onTemplateChange: (VideoTemplate) -> Unit,
    onProductNameChange: (String) -> Unit,
    onPromptChange: (String) -> Unit,
    onPriceOfferChange: (String) -> Unit,
    onCtaChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onAspectRatioChange: (VideoAspectRatio) -> Unit,
    onStyleChange: (VideoStyle) -> Unit,
    onMusicMoodChange: (MusicMood) -> Unit,
    onLanguageChange: (ScriptLanguage) -> Unit,
    onGenerateStoryboard: () -> Unit,
    onGenerateAndRenderNow: () -> Unit,
    onDismissError: () -> Unit
) {
    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3)
    ) { uris ->
        if (uris.isNotEmpty()) onAddPhotos(uris)
    }

    val isGenerating = aiState is AiDirectorState.Generating
    val heroPreviewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_studio_hero_1798128115786)
    } else null

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Studio Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 8.2f)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, StudioOutline.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_studio_hero_1798128115786,
                        contentDescription = "AdClip Studio banner",
                        placeholder = heroPreviewPainter,
                        error = heroPreviewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.15f),
                                        StudioObsidian.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp)
                    ) {
                        Surface(
                            color = CoralFlame.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, CoralFlame.copy(alpha = 0.6f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "AI Product Video Maker",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Dress & Product Review Reels",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Full-screen reels for dress, shoes & electronics — with human demo frames, smart animations, and detailed male/female voiceover.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            // 1. Video Format & Category (Haul Review vs Promo Ad + Women / Men / Product)
            item {
                StudioSectionCard(
                    stepLabel = "1",
                    title = "Video Type & Category",
                    subtitle = "Choose boutique haul review or commercial promo"
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        VideoTemplate.entries.forEach { template ->
                            val selected = draft.template == template
                            Surface(
                                color = if (selected) CoralFlame.copy(alpha = 0.20f) else StudioSurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) CoralFlame else StudioOutline
                                ),
                                onClick = { onTemplateChange(template) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .testTag("template_${template.name.lowercase()}")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = template.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) CoralFlame else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = template.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "For Which Category? (Auto detects Men / Women from photo)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        TargetAudience.entries.forEach { audience ->
                            val selected = draft.audience == audience
                            Surface(
                                color = if (selected) AmberGold.copy(alpha = 0.20f) else StudioSurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) AmberGold else StudioOutline
                                ),
                                onClick = { onAudienceChange(audience) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("audience_${audience.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(
                                        text = audience.shortLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) AmberGold else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Item Type (For Human Wearing / Using Demo)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        ProductKind.entries.forEach { kind ->
                            val selected = draft.productKind == kind
                            FilterChip(
                                selected = selected,
                                onClick = { onProductKindChange(kind) },
                                label = {
                                    Text(
                                        text = kind.shortLabel,
                                        maxLines = 1,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CoralFlame.copy(alpha = 0.22f),
                                    selectedLabelColor = CoralFlame
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("product_kind_${kind.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = CoralFlame,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI Voiceover inside MP4",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = if (draft.voiceoverEnabled) {
                                    "Auto matches Male/Female voice & ducks music"
                                } else {
                                    "Music only (no spoken narration in MP4)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = draft.voiceoverEnabled,
                            onCheckedChange = onVoiceoverEnabledChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = CoralFlame
                            ),
                            modifier = Modifier.testTag("studio_voiceover_switch")
                        )
                    }

                    if (draft.voiceoverEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            VoicePersona.entries.forEach { persona ->
                                val selected = draft.voicePersona == persona
                                Surface(
                                    color = if (selected) CoralFlame.copy(alpha = 0.20f) else StudioSurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) CoralFlame else StudioOutline
                                    ),
                                    onClick = { onVoicePersonaChange(persona) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("voice_persona_${persona.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text(
                                            text = persona.shortLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) CoralFlame else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Product Photos Card
            item {
                StudioSectionCard(
                    stepLabel = "2",
                    title = "Dress / Product Photos (${draft.photoPaths.size}/3)",
                    subtitle = "Add top, bottom, full outfit, or product angles"
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        draft.photoPaths.forEachIndexed { idx, path ->
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                            ) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = "Product photo ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = CircleShape,
                                    onClick = { onRemovePhoto(idx) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .testTag("remove_photo_$idx")
                                ) {
                                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.TopEnd) {
                                        Box(
                                            modifier = Modifier
                                                .padding(4.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.72f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Remove photo",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (draft.photoPaths.size < 3) {
                            Surface(
                                color = StudioSurfaceElevated,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                onClick = {
                                    multiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .height(96.dp)
                                    .weight(1f)
                                    .testTag("pick_product_photo_button")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.AddPhotoAlternate,
                                        contentDescription = "Add product photo",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = if (draft.photoPaths.isEmpty()) "Select Photo" else "Add More",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Script / Description Input Card
            item {
                StudioSectionCard(
                    stepLabel = "3",
                    title = "What should the review say?",
                    subtitle = "Write in Bangla, Banglish, English, or Hindi"
                ) {
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = StudioOutline,
                        focusedContainerColor = StudioSurfaceElevated,
                        unfocusedContainerColor = StudioSurfaceElevated
                    )
                    OutlinedTextField(
                        value = draft.productName,
                        onValueChange = onProductNameChange,
                        label = { Text("Dress / Product Name (optional)") },
                        placeholder = {
                            Text(
                                when (draft.productKind) {
                                    ProductKind.SHOES_FOOTWEAR -> "e.g. Lightweight Running Sneakers"
                                    ProductKind.ELECTRONICS_GADGET -> "e.g. Wireless Earbuds / Smart Watch"
                                    ProductKind.ACCESSORY_BEAUTY -> "e.g. Leather Watch / Skincare Serum"
                                    else -> when (draft.audience) {
                                        TargetAudience.AUTO -> "e.g. Cotton Panjabi / Kurti / Shoes / Earbuds"
                                        TargetAudience.WOMEN -> "e.g. Floral Top & Palazzo Set"
                                        TargetAudience.MEN -> "e.g. Premium Cotton Panjabi / Shirt"
                                        TargetAudience.UNISEX_PRODUCT -> "e.g. Wireless Earbuds Combo"
                                    }
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_name_input")
                    )

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = draft.userPrompt,
                        onValueChange = onPromptChange,
                        label = { Text("Write details, fabric, specs, fit & offer *") },
                        placeholder = {
                            Text(
                                when (draft.productKind) {
                                    ProductKind.SHOES_FOOTWEAR -> "e.g. Breathable mesh, soft cushion sole, non-slip grip, sizes 39-44, price 1,290 taka, cash on delivery…"
                                    ProductKind.ELECTRONICS_GADGET -> "e.g. Deep bass, 24h battery backup, fast USB-C charging, waterproof, 1 year warranty, cash on delivery…"
                                    ProductKind.ACCESSORY_BEAUTY -> "e.g. Gentle daily formula, authentic quality, long-lasting finish, special combo offer…"
                                    else -> when (draft.audience) {
                                        TargetAudience.AUTO -> "e.g. Soft fabric or build quality, comfort/specs, price 890 taka, cash on delivery…"
                                        TargetAudience.WOMEN -> "e.g. Soft georgette top with flared white palazzo, comfortable party wear, under 700, cash on delivery…"
                                        TargetAudience.MEN -> "e.g. Slim fit breathable linen shirt, wrinkle-free fabric, everyday & office look, size M-XXL…"
                                        TargetAudience.UNISEX_PRODUCT -> "e.g. Lightweight combo pack, waterproof, 1 year warranty, today only 30% discount…"
                                    }
                                }
                            )
                        },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_prompt_input")
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = draft.priceOffer,
                            onValueChange = onPriceOfferChange,
                            label = { Text("Price / Offer") },
                            placeholder = { Text("৳1,290 • 30% OFF") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("price_offer_input")
                        )
                        OutlinedTextField(
                            value = draft.ctaText,
                            onValueChange = onCtaChange,
                            label = { Text("CTA Button") },
                            placeholder = { Text("Order Now") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cta_text_input")
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Script Language",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        ScriptLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = draft.language == lang,
                                onClick = { onLanguageChange(lang) },
                                label = { Text(lang.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
            }

            // 4. Duration, Format, Style & Music
            item {
                StudioSectionCard(
                    stepLabel = "4",
                    title = "Video Length, Style & Music",
                    subtitle = "Choose duration from 20 to 30 seconds"
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Timer, contentDescription = null, tint = AmberGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Duration", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(20, 25, 30).forEach { sec ->
                            val selected = draft.targetDurationSec == sec
                            Surface(
                                color = if (selected) CoralFlame.copy(alpha = 0.22f) else StudioSurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) CoralFlame else StudioOutline
                                ),
                                onClick = { onDurationChange(sec) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("duration_${sec}s_chip")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${sec}s",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) CoralFlame else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("Format", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        VideoAspectRatio.entries.forEach { ratio ->
                            val selected = draft.aspectRatio == ratio
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f) else StudioSurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.secondary else StudioOutline
                                ),
                                onClick = { onAspectRatioChange(ratio) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .testTag("ratio_${ratio.label.replace(':', '_')}_chip")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = ratio.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = ratio.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("Visual Theme", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        VideoStyle.entries.forEach { style ->
                            val selected = draft.style == style
                            Surface(
                                color = if (selected) StudioSurfaceElevated else StudioSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) Color(style.accentHex) else StudioOutline
                                ),
                                onClick = { onStyleChange(style) },
                                modifier = Modifier
                                    .width(126.dp)
                                    .height(64.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(18.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(style.bgTopHex), Color(style.accentHex), Color(style.secondaryHex))
                                                )
                                            )
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = style.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = CoralFlame, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Background Music", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        MusicMood.entries.forEach { mood ->
                            FilterChip(
                                selected = draft.musicMood == mood,
                                onClick = { onMusicMoodChange(mood) },
                                label = { Text(mood.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }
            }

            // Error banner if AI failed
            if (aiState is AiDirectorState.Error) {
                item {
                    val context = LocalContext.current
                    val isAppCheckError = aiState.message.contains("app check", ignoreCase = true)
                    val debugToken = remember(aiState.message) {
                        if (isAppCheckError && BuildConfig.DEBUG) getActiveDebugToken(context) else null
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = aiState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onDismissError) {
                                    Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (isAppCheckError && debugToken != null) {
                                Text(
                                    text = "On a physical phone, register this debug token once in Firebase Console → App Check → Apps → com.aistudio.friendsocial.krtvpx → Manage debug tokens:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = StudioSurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, StudioOutline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = debugToken,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AmberGold,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", debugToken))
                                                Toast.makeText(context, "Debug token copied!", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.testTag("copy_appcheck_token_button")
                                        ) {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = "Copy App Check debug token",
                                                tint = CoralFlame,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Primary CTAs
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (draft.canGenerate && !isGenerating) {
                                    Brush.horizontalGradient(listOf(CoralFlame, RosePulse))
                                } else {
                                    Brush.horizontalGradient(listOf(StudioOutline, StudioOutline))
                                }
                            )
                            .clickable(enabled = draft.canGenerate && !isGenerating) {
                                onGenerateStoryboard()
                            }
                            .testTag("generate_storyboard_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isGenerating) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "AI Directing Scenes…",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (draft.canGenerate) Color.White else Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Create AI Storyboard (${draft.targetDurationSec}s)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (draft.canGenerate) Color.White else Color.White.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        enabled = draft.canGenerate && !isGenerating,
                        onClick = onGenerateAndRenderNow,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("quick_generate_video_button")
                    ) {
                        Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("One-Tap: Generate & Render MP4")
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun StudioSectionCard(
    stepLabel: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = StudioSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, StudioOutline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(CoralFlame.copy(alpha = 0.2f))
                        .border(1.dp, CoralFlame.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stepLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = CoralFlame
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}
