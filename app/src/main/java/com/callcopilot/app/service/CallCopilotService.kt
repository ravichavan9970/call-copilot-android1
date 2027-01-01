package com.callcopilot.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.callcopilot.app.CallCopilotApp
import com.callcopilot.app.CopilotEngine
import com.callcopilot.app.CopilotUiState
import com.callcopilot.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Foreground microphone service keeping continuous AudioRecord/VAD listening,
 * call-state awareness, and the optional floating HUD alive when switching to Phone/Dialer.
 */
class CallCopilotService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: CopilotEngine
    private var observerStarted = false

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        engine = (application as CallCopilotApp).copilotEngine
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val token = intent?.getLongExtra(EXTRA_SESSION_TOKEN, -1L) ?: -1L

        when (action) {
            ACTION_STOP -> {
                // Ignore stale ACTION_STOP intents queued before a newer Start Listening tap.
                if (token > 0L && token < engine.currentSessionToken()) {
                    return START_STICKY
                }
                engine.stopSession(fromService = true)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isServiceRunning = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                engine.pauseListening()
            }
            ACTION_RESUME -> {
                engine.resumeListening()
            }
            ACTION_SHOW_HUD -> {
                engine.forceShowFloatingHud()
            }
            ACTION_ARM -> {
                if (token > 0L && token < engine.currentSessionToken()) {
                    return START_STICKY
                }
                val promoted = promoteToForeground(engine.uiState.value)
                if (promoted) {
                    engine.markServiceArmed()
                } else {
                    isServiceRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_START -> {
                if (token > 0L && token < engine.currentSessionToken()) {
                    return START_STICKY
                }
                val promoted = promoteToForeground(engine.uiState.value)
                if (promoted) {
                    engine.markServicePromoted()
                    engine.startCaptureInternal()
                } else {
                    isServiceRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            else -> {
                promoteToForeground(engine.uiState.value)
            }
        }

        if (!observerStarted) {
            observerStarted = true
            serviceScope.launch {
                engine.uiState
                    .distinctUntilChangedBy {
                        "${it.isListening}|${it.isHrServiceArmed}|${it.settings.secondDeviceMode}|${it.isGenerating}|${it.listenerStatus}|${it.callStatus}|${it.isSpeakerphoneOn}|${it.needsCallConsentPrompt}|${it.effectsStatus.waitingForMic}|${it.effectsStatus.micSilencedByOs}|${it.isHudVisible}"
                    }
                    .collect { state ->
                        if (state.isSessionActive || state.isHrServiceArmed) {
                            updateNotification(state)
                        }
                    }
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground(state: CopilotUiState): Boolean {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(state), type)
            true
        } catch (e: Exception) {
            engine.onForegroundServiceFailed("Background mic service blocked (${e.javaClass.simpleName}). Running in-app fallback.")
            false
        }
    }

    private fun updateNotification(state: CopilotUiState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(state)) }
    }

    private fun buildNotification(state: CopilotUiState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeAction = if (state.isListening) {
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_pause,
                "Pause",
                serviceActionIntent(ACTION_PAUSE, 1)
            ).build()
        } else {
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_play,
                if (state.isHrServiceArmed) "Listen" else "Resume",
                serviceActionIntent(ACTION_RESUME, 2)
            ).build()
        }

        val showHudAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_view,
            "HUD",
            serviceActionIntent(ACTION_SHOW_HUD, 4)
        ).build()

        val stopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            serviceActionIntent(ACTION_STOP, 3, engine.currentSessionToken())
        ).build()

        val title = when {
            state.effectsStatus.micSilencedByOs -> "SIM call mic blocked"
            state.effectsStatus.waitingForMic -> "Waiting for mic..."
            state.isGenerating -> "Answering..."
            state.needsCallConsentPrompt && !state.isListening -> "Call detected — Tap to listen"
            state.isListening && state.settings.secondDeviceMode -> "2nd Device / Laptop Mode"
            state.isListening && state.effectsStatus.aecActive -> "Listening to HR (AEC On)"
            state.isListening -> "Listening to HR..."
            state.isHrServiceArmed -> "HR Live Call Mode Armed"
            else -> "Call Copilot Paused"
        }

        val text = when {
            state.effectsStatus.micSilencedByOs -> "Tap to switch to 2nd Device / Laptop Mode."
            state.effectsStatus.waitingForMic -> "Phone app holds the mic — retrying automatically..."
            state.isHrServiceArmed && !state.isListening && state.callStatus.name == "IDLE" ->
                "Waiting for incoming or outgoing call..."
            state.needsCallConsentPrompt && !state.isListening ->
                "Turn on speakerphone and tap Resume to listen."
            state.partialTranscript.isNotBlank() -> state.partialTranscript
            state.lastQuestion.isNotBlank() -> "Last Q: ${state.lastQuestion}"
            state.isListening && state.settings.secondDeviceMode -> "Listening continuously via mic + VAD..."
            else -> state.listenerStatus
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(pauseOrResumeAction)
            .addAction(showHudAction)
            .addAction(stopAction)
            .build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int, sessionToken: Long = -1L): PendingIntent {
        val intent = Intent(this, CallCopilotService::class.java).apply {
            this.action = action
            if (sessionToken > 0L) putExtra(EXTRA_SESSION_TOKEN, sessionToken)
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live Listening Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Call Copilot microphone listening active during live calls."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
        if (nm.getNotificationChannel(CALL_PROMPT_CHANNEL_ID) == null) {
            val alertChannel = NotificationChannel(
                CALL_PROMPT_CHANNEL_ID,
                "HR Call Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Prompts to start Call Copilot when an HR call connects and background mic start is restricted."
            }
            nm.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        isServiceRunning = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "call_copilot_live_channel"
        const val CALL_PROMPT_CHANNEL_ID = "call_copilot_call_prompt"
        private const val NOTIFICATION_ID = 2041
        private const val CALL_PROMPT_NOTIFICATION_ID = 2042

        const val ACTION_ARM = "com.callcopilot.app.action.ARM"
        const val ACTION_START = "com.callcopilot.app.action.START"
        const val ACTION_PAUSE = "com.callcopilot.app.action.PAUSE"
        const val ACTION_RESUME = "com.callcopilot.app.action.RESUME"
        const val ACTION_SHOW_HUD = "com.callcopilot.app.action.SHOW_HUD"
        const val ACTION_STOP = "com.callcopilot.app.action.STOP"
        const val EXTRA_SESSION_TOKEN = "extra_session_token"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        fun armService(context: Context, sessionToken: Long): Boolean {
            val intent = Intent(context, CallCopilotService::class.java).apply {
                action = ACTION_ARM
                putExtra(EXTRA_SESSION_TOKEN, sessionToken)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun startService(context: Context, sessionToken: Long): Boolean {
            val intent = Intent(context, CallCopilotService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_TOKEN, sessionToken)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun showCallStartPromptNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CALL_PROMPT_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CALL_PROMPT_CHANNEL_ID,
                    "HR Call Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Prompts to start Call Copilot when an HR call connects and background mic start is restricted."
                }
                nm.createNotificationChannel(channel)
            }
            val openIntent = PendingIntent.getActivity(
                context,
                99,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_PROMPT_START_LISTENING, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CALL_PROMPT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("HR call active — Tap to start listening")
                .setContentText("Android 14+ blocked background mic start. Tap here and turn on Speakerphone.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            runCatching { nm.notify(CALL_PROMPT_NOTIFICATION_ID, notification) }
        }

        fun cancelCallStartPromptNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { nm.cancel(CALL_PROMPT_NOTIFICATION_ID) }
        }

        fun stopService(context: Context, sessionToken: Long) {
            if (!isServiceRunning) return
            val intent = Intent(context, CallCopilotService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_SESSION_TOKEN, sessionToken)
            }
            runCatching { context.startService(intent) }
        }
    }
}
