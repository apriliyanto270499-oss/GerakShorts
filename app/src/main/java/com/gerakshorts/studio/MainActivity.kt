package com.gerakshorts.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gerakshorts.studio.data.ErrorLog
import com.gerakshorts.studio.ui.StudioViewModel
import com.gerakshorts.studio.ui.components.AiGeneratorDialog
import com.gerakshorts.studio.ui.screens.AudioBrowserScreen
import com.gerakshorts.studio.ui.screens.EditorScreen
import com.gerakshorts.studio.ui.screens.ExportDialog
import com.gerakshorts.studio.ui.screens.HomeScreen
import com.gerakshorts.studio.ui.screens.SettingsScreen
import com.gerakshorts.studio.ui.theme.GerakShortsTheme
import com.gerakshorts.studio.ui.theme.StudioBg

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLog.installCrashHandler(application)
        ErrorLog.record("App", "MainActivity onCreate")
        enableEdgeToEdge()
        setContent {
            GerakShortsTheme {
                GerakShortsApp()
            }
        }
    }
}

private enum class Screen { HOME, EDITOR, SETTINGS, AUDIO_BROWSER }

@Composable
private fun GerakShortsApp(vm: StudioViewModel = viewModel()) {
    val projects by vm.projects.collectAsState()
    val currentProject by vm.currentProject.collectAsState()
    val settings by vm.settings.collectAsState()
    val isGeneratingAi by vm.isGeneratingAi.collectAsState()
    val aiError by vm.aiError.collectAsState()
    val isFetchingImage by vm.isFetchingImage.collectAsState()
    val exportState by vm.exportState.collectAsState()
    val coverState by vm.coverState.collectAsState()
    val presets by vm.presets.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val toastMessage by vm.toastMessage.collectAsState()

    var screenName by rememberSaveable { mutableStateOf(Screen.HOME.name) }
    var previousScreenName by rememberSaveable { mutableStateOf(Screen.HOME.name) }
    var audioTargetSceneId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAiDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var isAppInForeground by remember { mutableStateOf(true) }

    val screen = runCatching { Screen.valueOf(screenName) }.getOrDefault(Screen.HOME)
    val previousScreen = runCatching { Screen.valueOf(previousScreenName) }.getOrDefault(Screen.HOME)
    fun navigateTo(target: Screen) {
        screenName = target.name
    }
    fun setPrevScreen(prev: Screen) {
        previousScreenName = prev.name
    }

    BackHandler(enabled = screen == Screen.EDITOR || screen == Screen.SETTINGS) {
        when (screen) {
            Screen.EDITOR -> {
                vm.flushPendingSave()
                vm.stopPreviewSpeech()
                navigateTo(Screen.HOME)
            }
            Screen.SETTINGS -> navigateTo(previousScreen)
            else -> Unit
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isAppInForeground = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isAppInForeground
            }
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                vm.flushPendingSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.consumeMessage()
    }

    Scaffold(
        containerColor = StudioBg,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { outerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(outerPadding)
        ) {
            when (screen) {
                Screen.HOME -> {
                    HomeScreen(
                        projects = projects,
                        presets = presets,
                        onNewProject = {
                            vm.createNewProject()
                            navigateTo(Screen.EDITOR)
                        },
                        onOpenAiGenerator = {
                            vm.clearAiError()
                            showAiDialog = true
                        },
                        onOpenTemplate = { tpl ->
                            vm.createFromTemplate(tpl)
                            navigateTo(Screen.EDITOR)
                        },
                        onOpenProject = { proj ->
                            vm.openProject(proj)
                            navigateTo(Screen.EDITOR)
                        },
                        onDeleteProject = { id -> vm.deleteProject(id) },
                        onOpenSettings = {
                            setPrevScreen(Screen.HOME)
                            navigateTo(Screen.SETTINGS)
                        },
                        onApplyPreset = { preset ->
                            val target = projects.firstOrNull()
                            if (target != null) {
                                vm.applyPresetToProject(preset, target)
                                navigateTo(Screen.EDITOR)
                            } else vm.showMessage("Buat proyek dulu sebelum menerapkan preset.")
                        },
                        onDeletePreset = { vm.deletePreset(it) },
                        onExportBackup = { proj, uri -> vm.exportBackup(uri, proj) },
                        onImportBackup = { uri -> vm.importBackup(uri) }
                    )
                }

                Screen.EDITOR -> {
                    val proj = currentProject
                    if (proj == null) {
                        navigateTo(Screen.HOME)
                    } else {
                        EditorScreen(
                            project = proj,
                            bitmapCache = vm.bitmapCache,
                            previewQuality = settings.previewQuality,
                            canUndo = canUndo,
                            canRedo = canRedo,
                            presets = presets,
                            isFetchingImage = isFetchingImage,
                            isPausedExternally = !isAppInForeground || showAiDialog || showExportDialog,
                            onBack = {
                                vm.flushPendingSave()
                                vm.stopPreviewSpeech()
                                navigateTo(Screen.HOME)
                            },
                            onOpenExport = {
                                vm.flushPendingSave()
                                vm.resetExportState()
                                showExportDialog = true
                            },
                            onUpdateProject = { saveImmediately, transform -> vm.updateProject(saveImmediately, transform) },
                            onUpdateScene = { vm.updateScene(it) },
                            onAddScene = { vm.addScene(it) },
                            onDuplicateScene = { vm.duplicateScene(it) },
                            onDeleteScene = { vm.deleteScene(it) },
                            onMoveScene = { id, dir -> vm.moveScene(id, dir) },
                            onPickGalleryImage = { s, uri, cb -> vm.importImageForScene(s, uri, cb) },
                            onGenerateFreeImage = { s, prompt, cb -> vm.fetchFreeAiImageForScene(s, prompt, cb) },
                            onPickSceneAudio = { s, uri, cb -> vm.importAudioForScene(s, uri, true, cb) },
                            onOpenSpeechmaBrowser = { sc ->
                                audioTargetSceneId = sc?.id
                                vm.flushPendingSave()
                                vm.stopPreviewSpeech()
                                navigateTo(Screen.AUDIO_BROWSER)
                            },
                            onRemoveSceneAudio = { s, cb -> vm.removeAudioFromScene(s, cb) },
                            onPickBgmUri = { uri -> vm.importBgmFromUri(uri) },
                            onRemoveBgm = { vm.removeBgm() },
                            onPreviewAudio = { path -> vm.playAudioPreview(path) },
                            onPrepareTtsPreview = { text, rate -> vm.prepareTtsPreviewAudio(text, rate) },
                            onStopSpeech = { vm.stopPreviewSpeech() },
                            onTestVoice = { text, rate -> vm.speakPreview(text, rate) },
                            onUndo = { vm.undo() },
                            onRedo = { vm.redo() },
                            onSavePreset = { vm.savePreset(it) },
                            onApplyPreset = { vm.applyPreset(it) },
                            onImportSubtitles = { vm.importSubtitles(it) },
                            onTranscribeAudio = { scene, done -> vm.transcribeSceneAudio(scene, done) }
                        )
                    }
                }

                Screen.AUDIO_BROWSER -> {
                    val proj = currentProject
                    if (proj == null) {
                        navigateTo(Screen.HOME)
                    } else {
                        val targetScene = proj.scenes.firstOrNull { it.id == audioTargetSceneId }
                        val targetIdx = proj.scenes.indexOfFirst { it.id == audioTargetSceneId }
                        val isForBgm = targetScene == null
                        val label = if (targetScene != null) {
                            "Adegan ${targetIdx + 1}: ${targetScene.headline}"
                        } else {
                            "Musik Latar (BGM)"
                        }
                        val fullScript = proj.scenes
                            .mapIndexed { i, sc -> "${i + 1}. ${sc.narration}" }
                            .joinToString("\n")
                        AudioBrowserScreen(
                            targetLabel = label,
                            narrationText = targetScene?.narration.orEmpty(),
                            fullScriptText = fullScript,
                            isForBgm = isForBgm,
                            onBack = {
                                vm.stopPreviewSpeech()
                                navigateTo(Screen.EDITOR)
                            },
                            onAudioReady = { audio, fitDuration ->
                                vm.stopPreviewSpeech()
                                if (targetScene != null) {
                                    vm.attachAudioToScene(targetScene.id, audio, fitDuration)
                                } else {
                                    vm.attachBgm(audio)
                                }
                                navigateTo(Screen.EDITOR)
                            },
                            onPreviewAudio = { path -> vm.playAudioPreview(path) },
                            onShowMessage = { msg -> vm.showMessage(msg) }
                        )
                    }
                }

                Screen.SETTINGS -> {
                    SettingsScreen(
                        settings = settings,
                        onBack = { navigateTo(previousScreen) },
                        onSave = { vm.saveSettings(it) },
                        errorReportText = { vm.errorReportText() },
                        onClearErrorLog = { vm.clearErrorLog() }
                    )
                }
            }
        }
    }

    if (showAiDialog) {
        AiGeneratorDialog(
            settings = settings,
            isLoading = isGeneratingAi,
            errorMessage = aiError,
            onDismiss = { showAiDialog = false },
            onOpenSettings = {
                showAiDialog = false
                setPrevScreen(screen)
                navigateTo(Screen.SETTINGS)
            },
            onGenerate = { topic, style, count ->
                vm.generateWithAi(topic, style, count) {
                    showAiDialog = false
                    navigateTo(Screen.EDITOR)
                }
            }
        )
    }

    if (showExportDialog && currentProject != null) {
        ExportDialog(
            defaultHighRes = settings.defaultHighRes,
            defaultIncludeAudio = currentProject!!.includeVoiceover,
            project = currentProject!!,
            exportState = exportState,
            coverState = coverState,
            onDismiss = {
                showExportDialog = false
                vm.resetExportState()
                vm.resetCoverState()
            },
            onStartExport = { res, includeAudio -> vm.startExport(res, includeAudio) },
            onCancelExport = { vm.cancelExport() },
            onUpdateProject = { saveImmediately, transform -> vm.updateProject(saveImmediately, transform) },
            onExportCover = { res -> vm.exportCover(res) },
            onResetCoverState = { vm.resetCoverState() }
        )
    }
}
