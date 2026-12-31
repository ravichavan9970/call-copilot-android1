package com.callcopilot.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callcopilot.app.ui.screens.DocsScreen
import com.callcopilot.app.ui.screens.LiveScreen
import com.callcopilot.app.ui.screens.SettingsScreen
import com.callcopilot.app.ui.theme.CallCopilotTheme
import com.callcopilot.app.ui.theme.MidnightBg
import com.callcopilot.app.ui.theme.SurfaceCard
import com.callcopilot.app.ui.theme.TealAccent
import com.callcopilot.app.ui.theme.TealContainer
import com.callcopilot.app.ui.theme.TextMuted
import kotlinx.coroutines.launch

private enum class AppTab(val label: String) {
    LIVE("Live"),
    DOCS("Docs"),
    SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        setContent {
            CallCopilotTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                DisposableEffect(state.isListening) {
                    if (state.isListening) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                CallCopilotRoot(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }
}

@Composable
private fun CallCopilotRoot(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(AppTab.LIVE) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed for live listening.")
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.uploadDocument(uri)
        }
    }

    LaunchedEffect(state.infoMessage) {
        val msg = state.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MidnightBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = SurfaceCard,
                contentColor = TealAccent
            ) {
                NavigationBarItem(
                    selected = currentTab == AppTab.LIVE,
                    onClick = { currentTab = AppTab.LIVE },
                    icon = { Icon(Icons.Filled.Mic, contentDescription = null) },
                    label = { Text(AppTab.LIVE.label) },
                    colors = navItemColors()
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.DOCS,
                    onClick = { currentTab = AppTab.DOCS },
                    icon = { Icon(Icons.Filled.Description, contentDescription = null) },
                    label = { Text(AppTab.DOCS.label) },
                    colors = navItemColors()
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.SETTINGS,
                    onClick = { currentTab = AppTab.SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(AppTab.SETTINGS.label) },
                    colors = navItemColors()
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                AppTab.LIVE -> LiveScreen(
                    state = state,
                    onToggleListening = {
                        if (state.isListening) {
                            viewModel.stopListening()
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                viewModel.startListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    onAskQuestion = { q, mode -> viewModel.askQuestion(q, mode) },
                    onSelectMode = viewModel::selectAnswerMode,
                    onClearAnswer = viewModel::clearAnswer,
                    onClearHistory = viewModel::clearHistory,
                    onDismissTip = viewModel::dismissTipBanner,
                    onOpenDocs = { currentTab = AppTab.DOCS },
                    onOpenSettings = { currentTab = AppTab.SETTINGS },
                    onCopyFeedback = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )

                AppTab.DOCS -> DocsScreen(
                    state = state,
                    onPickDocument = {
                        documentPickerLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "text/plain",
                                "text/markdown",
                                "text/csv",
                                "application/octet-stream"
                            )
                        )
                    },
                    onToggleActive = viewModel::toggleDocument,
                    onPreview = viewModel::openDocumentPreview,
                    onDismissPreview = viewModel::closeDocumentPreview,
                    onDelete = viewModel::deleteDocument
                )

                AppTab.SETTINGS -> SettingsScreen(
                    state = state,
                    onSave = viewModel::saveSettings,
                    onTestConnection = viewModel::testGeminiConnection
                )
            }
        }
    }
}

@Composable
private fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = TealAccent,
    selectedTextColor = TealAccent,
    indicatorColor = TealContainer,
    unselectedIconColor = TextMuted,
    unselectedTextColor = TextMuted
)
