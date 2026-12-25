package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.appcheck.configureAppCheck
import com.example.ui.screens.CreateStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.StoryboardEditorScreen
import com.example.ui.screens.VideoPlayerDialog
import com.example.ui.theme.AdClipStudioTheme
import com.example.ui.theme.CoralFlame
import com.example.ui.theme.RosePulse
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSurface
import com.example.ui.viewmodel.AdClipViewModel
import com.example.ui.viewmodel.StudioTab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            AdClipStudioTheme {
                AdClipStudioApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdClipStudioApp(
    viewModel: AdClipViewModel = viewModel()
) {
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val aiImageState by viewModel.aiImageState.collectAsStateWithLifecycle()
    val voiceoverState by viewModel.voiceoverState.collectAsStateWithLifecycle()
    val renderState by viewModel.renderState.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val playingProject by viewModel.playingProject.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    if (activeTab != StudioTab.CREATE) {
        BackHandler {
            viewModel.selectTab(StudioTab.CREATE)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(StudioObsidian)) {
        val useRail = maxWidth >= 720.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    containerColor = StudioSurface,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    Spacer(Modifier.size(16.dp))
                    StudioTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { TabIcon(tab = tab, selected = selected) },
                            label = { Text(tab.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = CoralFlame,
                                selectedTextColor = CoralFlame,
                                indicatorColor = CoralFlame.copy(alpha = 0.16f)
                            )
                        )
                    }
                }
            }

            Scaffold(
                containerColor = StudioObsidian,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = StudioObsidian,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Brush.linearGradient(listOf(CoralFlame, RosePulse))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.MovieCreation,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "AdClip Studio",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.startNewDraft() },
                                modifier = Modifier.testTag("new_video_draft_button")
                            ) {
                                Icon(
                                    Icons.Default.AddCircle,
                                    contentDescription = "New video project",
                                    tint = CoralFlame
                                )
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = StudioSurface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab = tab, selected = selected) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CoralFlame,
                                        selectedTextColor = CoralFlame,
                                        indicatorColor = CoralFlame.copy(alpha = 0.16f)
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (activeTab) {
                        StudioTab.CREATE -> CreateStudioScreen(
                            draft = draft,
                            aiState = aiState,
                            onAddPhotos = viewModel::addProductPhotos,
                            onRemovePhoto = viewModel::removePhotoAt,
                            onAudienceChange = viewModel::updateAudience,
                            onProductKindChange = viewModel::updateProductKind,
                            onVoicePersonaChange = viewModel::updateVoicePersona,
                            onVoiceoverEnabledChange = viewModel::updateVoiceoverEnabled,
                            onTemplateChange = viewModel::updateTemplate,
                            onProductNameChange = viewModel::updateProductName,
                            onPromptChange = viewModel::updateUserPrompt,
                            onPriceOfferChange = viewModel::updatePriceOffer,
                            onCtaChange = viewModel::updateCtaText,
                            onDurationChange = viewModel::updateTargetDuration,
                            onAspectRatioChange = viewModel::updateAspectRatio,
                            onStyleChange = viewModel::updateStyle,
                            onMusicMoodChange = viewModel::updateMusicMood,
                            onLanguageChange = viewModel::updateLanguage,
                            onGenerateStoryboard = { viewModel.generateAiStoryboard(autoRenderAfter = false) },
                            onGenerateAndRenderNow = { viewModel.generateAiStoryboard(autoRenderAfter = true) },
                            onDismissError = viewModel::dismissAiError
                        )

                        StudioTab.STORYBOARD -> StoryboardEditorScreen(
                            draft = draft,
                            renderState = renderState,
                            aiImageState = aiImageState,
                            voiceoverState = voiceoverState,
                            onUpdateScene = viewModel::updateScene,
                            onAddScene = viewModel::addBlankScene,
                            onRemoveScene = viewModel::removeScene,
                            onMoveScene = viewModel::moveScene,
                            onMusicVolumeChange = viewModel::updateMusicVolume,
                            onVoicePersonaChange = viewModel::updateVoicePersona,
                            onVoiceoverEnabledChange = viewModel::updateVoiceoverEnabled,
                            onGenerateAllVoiceovers = { viewModel.generateAllVoiceovers(renderAfter = false) },
                            onGenerateVoiceoverForScene = viewModel::generateVoiceoverForScene,
                            onDismissVoiceoverError = viewModel::dismissVoiceoverError,
                            onRenderVideo = viewModel::renderCurrentVideo,
                            onCancelRender = viewModel::cancelRender,
                            onDismissRenderState = viewModel::dismissRenderState,
                            onOpenPlayer = viewModel::openPlayer,
                            onGoToCreate = { viewModel.selectTab(StudioTab.CREATE) },
                            onRegenerateAi = { viewModel.generateAiStoryboard(autoRenderAfter = false) },
                            onGenerateAllHaulVisuals = viewModel::generateAllHaulVisuals,
                            onGenerateAiImageForScene = viewModel::generateAiImageForScene,
                            onClearGeneratedImage = viewModel::clearGeneratedImageForScene,
                            onDismissAiImageError = viewModel::dismissAiImageError
                        )

                        StudioTab.LIBRARY -> LibraryScreen(
                            projects = projects,
                            onPlay = viewModel::openPlayer,
                            onEdit = viewModel::loadProjectIntoEditor,
                            onSaveToGallery = viewModel::saveToGallery,
                            onShare = viewModel::shareProject,
                            onDelete = viewModel::deleteProject,
                            onClearAll = viewModel::clearAllProjects,
                            onCreateNew = { viewModel.selectTab(StudioTab.CREATE) }
                        )
                    }
                }
            }
        }
    }

    playingProject?.let { project ->
        VideoPlayerDialog(
            project = project,
            onDismiss = viewModel::closePlayer,
            onSaveToGallery = { viewModel.saveToGallery(project) },
            onShare = { viewModel.shareProject(project) },
            onEditScenes = { viewModel.loadProjectIntoEditor(project) }
        )
    }
}

@Composable
private fun TabIcon(tab: StudioTab, selected: Boolean) {
    val icon = when (tab) {
        StudioTab.CREATE -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
        StudioTab.STORYBOARD -> Icons.Outlined.ViewCarousel
        StudioTab.LIBRARY -> if (selected) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary
    }
    Icon(imageVector = icon, contentDescription = tab.label)
}
