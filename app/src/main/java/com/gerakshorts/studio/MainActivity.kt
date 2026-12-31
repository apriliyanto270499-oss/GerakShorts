package com.gerakshorts.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gerakshorts.studio.ui.StudioViewModel
import com.gerakshorts.studio.ui.components.AiGeneratorDialog
import com.gerakshorts.studio.ui.screens.EditorScreen
import com.gerakshorts.studio.ui.screens.ExportDialog
import com.gerakshorts.studio.ui.screens.HomeScreen
import com.gerakshorts.studio.ui.screens.SettingsScreen
import com.gerakshorts.studio.ui.theme.GerakShortsTheme
import com.gerakshorts.studio.ui.theme.StudioBg

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GerakShortsTheme {
                GerakShortsApp()
            }
        }
    }
}

private enum class Screen { HOME, EDITOR, SETTINGS }

@Composable
private fun GerakShortsApp(vm: StudioViewModel = viewModel()) {
    val projects by vm.projects.collectAsState()
    val currentProject by vm.currentProject.collectAsState()
    val settings by vm.settings.collectAsState()
    val isGeneratingAi by vm.isGeneratingAi.collectAsState()
    val aiError by vm.aiError.collectAsState()
    val isFetchingImage by vm.isFetchingImage.collectAsState()
    val exportState by vm.exportState.collectAsState()
    val toastMessage by vm.toastMessage.collectAsState()

    var screen by remember { mutableStateOf(Screen.HOME) }
    var previousScreen by remember { mutableStateOf(Screen.HOME) }
    var showAiDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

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
                        onNewProject = {
                            vm.createNewProject()
                            screen = Screen.EDITOR
                        },
                        onOpenAiGenerator = {
                            vm.clearAiError()
                            showAiDialog = true
                        },
                        onOpenTemplate = { tpl ->
                            vm.createFromTemplate(tpl)
                            screen = Screen.EDITOR
                        },
                        onOpenProject = { proj ->
                            vm.openProject(proj)
                            screen = Screen.EDITOR
                        },
                        onDeleteProject = { id -> vm.deleteProject(id) },
                        onOpenSettings = {
                            previousScreen = Screen.HOME
                            screen = Screen.SETTINGS
                        }
                    )
                }

                Screen.EDITOR -> {
                    val proj = currentProject
                    if (proj == null) {
                        screen = Screen.HOME
                    } else {
                        EditorScreen(
                            project = proj,
                            bitmapCache = vm.bitmapCache,
                            isFetchingImage = isFetchingImage,
                            onBack = {
                                vm.stopPreviewSpeech()
                                screen = Screen.HOME
                            },
                            onOpenExport = {
                                vm.resetExportState()
                                showExportDialog = true
                            },
                            onUpdateProject = { vm.updateProject(it) },
                            onUpdateScene = { vm.updateScene(it) },
                            onAddScene = { vm.addScene(it) },
                            onDuplicateScene = { vm.duplicateScene(it) },
                            onDeleteScene = { vm.deleteScene(it) },
                            onMoveScene = { id, dir -> vm.moveScene(id, dir) },
                            onPickGalleryImage = { s, uri, cb -> vm.importImageForScene(s, uri, cb) },
                            onGenerateFreeImage = { s, prompt, cb -> vm.fetchFreeAiImageForScene(s, prompt, cb) },
                            onTestVoice = { text, rate -> vm.speakPreview(text, rate) }
                        )
                    }
                }

                Screen.SETTINGS -> {
                    SettingsScreen(
                        settings = settings,
                        onBack = { screen = previousScreen },
                        onSave = { vm.saveSettings(it) }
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
                previousScreen = screen
                screen = Screen.SETTINGS
            },
            onGenerate = { topic, style, count ->
                vm.generateWithAi(topic, style, count) {
                    showAiDialog = false
                    screen = Screen.EDITOR
                }
            }
        )
    }

    if (showExportDialog && currentProject != null) {
        ExportDialog(
            defaultHighRes = settings.defaultHighRes,
            defaultIncludeAudio = currentProject!!.includeVoiceover,
            exportState = exportState,
            onDismiss = {
                showExportDialog = false
                vm.resetExportState()
            },
            onStartExport = { res, includeAudio -> vm.startExport(res, includeAudio) },
            onCancelExport = { vm.cancelExport() }
        )
    }
}
