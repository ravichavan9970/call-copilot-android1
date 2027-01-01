package com.callcopilot.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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

        handleIntent(intent)

        setContent {
            CallCopilotTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                DisposableEffect(state.isListening || state.settings.secondDeviceMode) {
                    if (state.isListening || state.settings.secondDeviceMode) {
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_PROMPT_START_LISTENING, false) == true) {
            intent.removeExtra(EXTRA_PROMPT_START_LISTENING)
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.startListening()
            }
        }
    }

    companion object {
        const val EXTRA_PROMPT_START_LISTENING = "com.callcopilot.app.extra.PROMPT_START_LISTENING"
    }
}

@Composable
private fun CallCopilotRoot(
    state: CopilotUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(AppTab.LIVE) }

    val startPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.refreshPermissions()
        if (micGranted) {
            viewModel.startListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed for live listening.")
            }
        }
    }

    val phonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
        scope.launch {
            if (it) {
                snackbarHostState.showSnackbar("Call auto-detect enabled.")
            } else {
                snackbarHostState.showSnackbar("Phone state permission denied; you can still start listening manually.")
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Microphone permission granted."
                else "Microphone permission is required for live calls."
            )
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Notification permission granted."
                else "Enable notifications so the ongoing listening status stays visible."
            )
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.uploadDocument(uri)
        }
    }

    var askedNotifOnce by remember { mutableStateOf(false) }

    val openOverlaySettings: () -> Unit = {
        viewModel.markPendingAutoShowHud()
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
        }
    }

    val hrPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.refreshPermissions()
        if (micGranted) {
            viewModel.setHrLiveCallMode(true)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed for HR Live Call Mode.")
            }
        }
    }

    val checklistPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
        if (!Settings.canDrawOverlays(context)) {
            openOverlaySettings()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("All permissions granted! HR Live Call Mode is ready.")
            }
        }
    }

    val missingRuntimePermissions: () -> List<String> = {
        buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val handleToggleHrLiveCallMode: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setHrLiveCallMode(false)
        } else {
            val missing = missingRuntimePermissions()
            if (missing.isEmpty()) {
                viewModel.setHrLiveCallMode(true)
            } else {
                hrPermissionsLauncher.launch(missing.toTypedArray())
            }
        }
    }

    val secondDeviceMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            viewModel.setSecondDeviceMode(true)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is required for 2nd Device / Laptop Mode.")
            }
        }
    }

    val handleToggleSecondDeviceMode: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setSecondDeviceMode(false)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.setSecondDeviceMode(true)
        } else {
            secondDeviceMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleGrantAllMissingPermissions: () -> Unit = {
        val missing = missingRuntimePermissions()
        if (missing.isNotEmpty()) {
            checklistPermissionsLauncher.launch(missing.toTypedArray())
        } else if (!Settings.canDrawOverlays(context)) {
            openOverlaySettings()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("All HR Live Call permissions are already granted.")
            }
        }
    }

    val requestStartWithPermissions: () -> Unit = {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (!askedNotifOnce && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifOnce = true
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isEmpty()) {
            viewModel.startListening()
        } else {
            startPermissionsLauncher.launch(needed.toTypedArray())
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
                            when {
                                state.settings.hrLiveCallMode && state.isHrServiceArmed ->
                                    viewModel.pauseListening("Paused — HR Mode still armed")
                                state.settings.secondDeviceMode ->
                                    viewModel.pauseListening("Paused — 2nd Device Mode ON")
                                else -> viewModel.stopSession()
                            }
                        } else {
                            requestStartWithPermissions()
                        }
                    },
                    onToggleHrLiveCallMode = handleToggleHrLiveCallMode,
                    onToggleSecondDeviceMode = handleToggleSecondDeviceMode,
                    onConfirmConsentAndListen = requestStartWithPermissions,
                    onToggleHud = {
                        if (!state.hasOverlayPermission) {
                            openOverlaySettings()
                        } else {
                            viewModel.toggleFloatingHud()
                        }
                    },
                    onAskNow = viewModel::askNow,
                    onAskQuestion = { q, mode -> viewModel.askQuestion(q, mode) },
                    onSelectMode = viewModel::selectAnswerMode,
                    onToggleQuestionsOnly = viewModel::setQuestionsOnlyQuick,
                    onToggleIgnoreOwnVoice = viewModel::setIgnoreOwnVoiceQuick,
                    onToggleCustomPrompt = { enabled ->
                        if (enabled && state.settings.customSystemPrompt.isBlank()) {
                            currentTab = AppTab.SETTINGS
                            scope.launch {
                                snackbarHostState.showSnackbar("Add your custom system prompt below, then tap Save Prompt.")
                            }
                        } else {
                            viewModel.setCustomSystemPromptEnabledQuick(enabled)
                        }
                    },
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
                    onSaveCustomPrompt = viewModel::saveCustomSystemPrompt,
                    onTestConnection = viewModel::testGeminiConnection,
                    onToggleHrLiveCallMode = handleToggleHrLiveCallMode,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRequestPhonePermission = {
                        phonePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenOverlaySettings = openOverlaySettings,
                    onGrantAllMissingPermissions = handleGrantAllMissingPermissions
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
