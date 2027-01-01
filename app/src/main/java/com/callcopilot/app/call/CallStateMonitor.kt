package com.callcopilot.app.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.callcopilot.app.data.CallStatus

/**
 * Monitors cellular call lifecycle (IDLE / RINGING / ACTIVE) using TelephonyCallback on API 31+
 * with PhoneStateListener fallback on API 26–30, plus checks whether speakerphone output is active.
 */
class CallStateMonitor(
    private val context: Context,
    private val onCallStatusChanged: (CallStatus) -> Unit
) {
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var registered = false

    private var telephonyCallback: TelephonyCallback? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    fun hasPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun start() {
        if (registered || telephonyManager == null || !hasPhoneStatePermission()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        onCallStatusChanged(mapState(state))
                    }
                }
                telephonyManager.registerTelephonyCallback(context.mainExecutor, cb)
                telephonyCallback = cb
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        onCallStatusChanged(mapState(state))
                    }
                }
                @Suppress("DEPRECATION")
                telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
            }
            registered = true
        } catch (_: SecurityException) {
            registered = false
        }
    }

    fun stop() {
        if (!registered || telephonyManager == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                telephonyCallback?.let { telephonyManager.unregisterTelephonyCallback(it) }
                telephonyCallback = null
            } else {
                @Suppress("DEPRECATION")
                legacyListener?.let { telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE) }
                legacyListener = null
            }
        } catch (_: Exception) {
        }
        registered = false
    }

    fun isSpeakerphoneOn(): Boolean {
        val am = audioManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun mapState(state: Int): CallStatus = when (state) {
        TelephonyManager.CALL_STATE_RINGING -> CallStatus.RINGING
        TelephonyManager.CALL_STATE_OFFHOOK -> CallStatus.ACTIVE
        else -> CallStatus.IDLE
    }
}
