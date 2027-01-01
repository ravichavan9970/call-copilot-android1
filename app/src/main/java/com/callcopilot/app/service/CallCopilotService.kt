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
        engine = (application as CallCopilotApp).copilotEngine
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                engine.stopSession()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                engine.pauseListening()
            }
            ACTION_RESUME -> {
                engine.resumeListening()
            }
            ACTION_TOGGLE_HUD -> {
                engine.toggleFloatingHud()
            }
            ACTION_START -> {
                promoteToForeground(engine.uiState.value)
                engine.startCaptureInternal()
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
                        "${it.isListening}|${it.listenerStatus}|${it.callStatus}|${it.isSpeakerphoneOn}|${it.needsCallConsentPrompt}"
                    }
                    .collect { state ->
                        if (state.isSessionActive) {
                            updateNotification(state)
                        }
                    }
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground(state: CopilotUiState) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(state), type)
        } catch (_: Exception) {
            engine.reportError("Could not start microphone service. Please open Call Copilot and tap Start Listening again.")
            stopSelf()
        }
    }

    private fun updateNotification(state: CopilotUiState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(state))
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
                "Resume",
                serviceActionIntent(ACTION_RESUME, 2)
            ).build()
        }

        val stopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            serviceActionIntent(ACTION_STOP, 3)
        ).build()

        val title = when {
            state.needsCallConsentPrompt && !state.isListening -> "Call detected — Confirm consent"
            state.isListening && state.effectsStatus.aecActive -> "Call Copilot Listening (AEC On)"
            state.isListening -> "Call Copilot Listening"
            else -> "Call Copilot Paused"
        }

        val text = when {
            state.needsCallConsentPrompt && !state.isListening -> "Turn on speakerphone and tap Resume to listen."
            state.partialTranscript.isNotBlank() -> state.partialTranscript
            state.lastQuestion.isNotBlank() -> "Last Q: ${state.lastQuestion}"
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
            .addAction(stopAction)
            .build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CallCopilotService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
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

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "call_copilot_live_channel"
        private const val NOTIFICATION_ID = 2041

        const val ACTION_START = "com.callcopilot.app.action.START"
        const val ACTION_PAUSE = "com.callcopilot.app.action.PAUSE"
        const val ACTION_RESUME = "com.callcopilot.app.action.RESUME"
        const val ACTION_STOP = "com.callcopilot.app.action.STOP"
        const val ACTION_TOGGLE_HUD = "com.callcopilot.app.action.TOGGLE_HUD"

        fun startService(context: Context) {
            val intent = Intent(context, CallCopilotService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, CallCopilotService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
