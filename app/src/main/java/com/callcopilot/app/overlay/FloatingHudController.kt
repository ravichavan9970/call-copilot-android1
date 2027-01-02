package com.callcopilot.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.callcopilot.app.CopilotUiState
import com.callcopilot.app.data.CallStatus
import com.callcopilot.app.ui.components.formatLatency
import kotlin.math.abs

/**
 * Compact, transparent, user-controlled floating HUD overlay drawn via SYSTEM_ALERT_WINDOW
 * so live transcripts and streaming answers stay visible over the Phone/Dialer app.
 */
class FloatingHudController(
    private val context: Context,
    private val onTogglePause: () -> Unit,
    private val onCycleMode: () -> Unit,
    private val onConfirmConsentAndStart: () -> Unit,
    private val onOpenApp: () -> Unit,
    private val onDismissTemporarily: () -> Unit,
    private val onAttachStateChanged: (visible: Boolean, errorMessage: String?) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: LinearLayout? = null
    private var expandedCard: LinearLayout? = null
    private var collapsedPill: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var minimized = false
    private var isAutoCollapsedForMicBlock = false
    private var savedExpandedWidth = 0
    private var savedExpandedGravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    private var savedExpandedX = 0
    private var savedExpandedY = 0

    private var statusDot: View? = null
    private var statusText: TextView? = null
    private var spkBadge: TextView? = null
    private var modeChip: TextView? = null
    private var pauseBtn: TextView? = null
    private var minBtn: TextView? = null
    private var bodyContainer: LinearLayout? = null
    private var consentBanner: LinearLayout? = null
    private var consentText: TextView? = null
    private var consentActionBtn: Button? = null
    private var transcriptText: TextView? = null
    private var answerScroll: ScrollView? = null
    private var answerText: TextView? = null
    private var latencyText: TextView? = null
    private var lastRenderedQuestion: String = ""
    private var currentScrollHeightPx: Int = 0

    fun canDrawOverlays(): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (_: Exception) {
        false
    }

    fun isShowing(): Boolean {
        val view = rootView ?: return false
        return view.isAttachedToWindow
    }

    fun show(state: CopilotUiState, resetPosition: Boolean = false) {
        mainHandler.post {
            if (!canDrawOverlays()) {
                cleanupDeadRef()
                onAttachStateChanged(false, "Grant 'Display over other apps' permission in Settings to show the Floating HUD.")
                return@post
            }

            // Re-attach cleanly if the OS/OEM silently detached our overlay view.
            val existing = rootView
            if (existing != null && !existing.isAttachedToWindow) {
                runCatching { windowManager.removeViewImmediate(existing) }
                cleanupDeadRef()
            }

            if (rootView == null) {
                val error = createAndAttach()
                if (error != null) {
                    onAttachStateChanged(false, error)
                    return@post
                }
            } else if (resetPosition && !isAutoCollapsedForMicBlock) {
                resetToDefaultPosition()
            } else if (!isAutoCollapsedForMicBlock) {
                clampToScreenBounds()
            }

            minimized = false
            bodyContainer?.visibility = View.VISIBLE
            minBtn?.text = "–"
            render(state)
            onAttachStateChanged(isShowing(), null)
        }
    }

    fun update(state: CopilotUiState) {
        mainHandler.post {
            val view = rootView ?: return@post
            if (!view.isAttachedToWindow) {
                cleanupDeadRef()
                onAttachStateChanged(false, null)
                return@post
            }
            render(state)
        }
    }

    fun hide() {
        mainHandler.post {
            val view = rootView
            if (view != null) {
                runCatching { windowManager.removeView(view) }
            }
            cleanupDeadRef()
            onAttachStateChanged(false, null)
        }
    }

    private fun cleanupDeadRef() {
        rootView = null
        expandedCard = null
        collapsedPill = null
        answerScroll = null
        params = null
        isAutoCollapsedForMicBlock = false
        currentScrollHeightPx = 0
        lastRenderedQuestion = ""
    }

    private fun resetToDefaultPosition() {
        val lp = params ?: return
        val view = rootView ?: return
        val density = context.resources.displayMetrics.density
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.width = (context.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost((340 * density).toInt())
        lp.x = 0
        lp.y = (76 * density).toInt()
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    private fun clampToScreenBounds() {
        val lp = params ?: return
        val view = rootView ?: return
        val dm = context.resources.displayMetrics
        val maxAbsX = ((dm.widthPixels - lp.width) / 2).coerceAtLeast(0)
        val minY = (24 * dm.density).toInt()
        val maxY = (dm.heightPixels - (84 * dm.density).toInt()).coerceAtLeast(minY)
        val clampedX = lp.x.coerceIn(-maxAbsX, maxAbsX)
        val clampedY = lp.y.coerceIn(minY, maxY)
        if (clampedX != lp.x || clampedY != lp.y) {
            lp.x = clampedX
            lp.y = clampedY
            runCatching { windowManager.updateViewLayout(view, lp) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAndAttach(): String? {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val hudWidth = (dm.widthPixels * 0.90f).toInt().coerceAtMost((340 * density).toInt())

        val lp = WindowManager.LayoutParams(
            hudWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = (76 * density).toInt()
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20B1220"))
                cornerRadius = 16 * density
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#2DD4BF"))
            }
            val pad = (10 * density).toInt()
            setPadding(pad, (8 * density).toInt(), pad, pad)
        }
        expandedCard = container

        // Draggable header bar
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (6 * density).toInt())
        }

        val dot = View(context).apply {
            val size = (8 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply { rightMargin = (6 * density).toInt() }
            background = roundedBg("#64748B", 4 * density)
        }
        statusDot = dot

        val status = TextView(context).apply {
            text = "Call Copilot"
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onOpenApp() }
        }
        statusText = status

        val spk = TextView(context).apply {
            text = "SPK"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = (5 * density).toInt() }
        }
        spkBadge = spk

        val modeBtn = TextView(context).apply {
            text = "Bullets"
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBg("#123B41", 8 * density)
            setPadding((7 * density).toInt(), (3 * density).toInt(), (7 * density).toInt(), (3 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = (5 * density).toInt() }
            setOnClickListener { onCycleMode() }
        }
        modeChip = modeBtn

        val pause = makeActionPill("⏸", "#1B2740", "#F1F5F9", density) { onTogglePause() }
        pauseBtn = pause

        val min = makeActionPill("–", "#1B2740", "#94A3B8", density) {
            minimized = !minimized
            bodyContainer?.visibility = if (minimized) View.GONE else View.VISIBLE
            minBtn?.text = if (minimized) "+" else "–"
        }
        minBtn = min

        val close = makeActionPill("✕", "#3B1822", "#FB7185", density) { onDismissTemporarily() }

        header.addView(dot)
        header.addView(status)
        header.addView(spk)
        header.addView(modeBtn)
        header.addView(pause)
        header.addView(min)
        header.addView(close)

        // Enable dragging the HUD via header bar with strict screen-bounds clamping.
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val touchSlop = 6 * density
        header.setOnTouchListener { _, event ->
            val currentParams = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = currentParams.x
                    initialY = currentParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) moved = true
                    if (moved) {
                        val metrics = context.resources.displayMetrics
                        val maxAbsX = ((metrics.widthPixels - currentParams.width) / 2).coerceAtLeast(0)
                        val minY = (24 * metrics.density).toInt()
                        val maxY = (metrics.heightPixels - (84 * metrics.density).toInt()).coerceAtLeast(minY)
                        currentParams.x = (initialX + dx.toInt()).coerceIn(-maxAbsX, maxAbsX)
                        currentParams.y = (initialY + dy.toInt()).coerceIn(minY, maxY)
                        runCatching { windowManager.updateViewLayout(root, currentParams) }
                    }
                    true
                }
                else -> moved
            }
        }

        // Collapsible content body
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        bodyContainer = body

        val consentBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#2B2110", 10 * density)
            val cp = (8 * density).toInt()
            setPadding(cp, cp, cp, cp)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (6 * density).toInt() }
            visibility = View.GONE
        }
        val consentMsg = TextView(context).apply {
            text = "Call detected — Turn on Speakerphone & confirm consent to listen."
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        }
        consentText = consentMsg
        val consentAction = Button(context).apply {
            text = "Consent & Listen"
            isAllCaps = false
            setTextColor(Color.parseColor("#042F2E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBg("#2DD4BF", 8 * density)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (34 * density).toInt()
            ).apply { topMargin = (6 * density).toInt() }
            setOnClickListener { onConfirmConsentAndStart() }
        }
        consentActionBtn = consentAction
        consentBox.addView(consentMsg)
        consentBox.addView(consentAction)
        consentBanner = consentBox

        val transcript = TextView(context).apply {
            text = "Waiting for live speech..."
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        transcriptText = transcript

        val initialScrollHeight = (180 * density).toInt()
        currentScrollHeightPx = initialScrollHeight
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                initialScrollHeight
            )
            background = roundedBg("#131C30", 10 * density)
            val sp = (8 * density).toInt()
            setPadding(sp, sp, sp, sp)
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            isNestedScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_ALWAYS
        }
        answerScroll = scroll
        val answer = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            text = "Instant answer will stream here..."
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(2 * density, 1.14f)
        }
        answerText = answer
        scroll.addView(answer)

        val latency = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(0, (4 * density).toInt(), 0, 0)
            visibility = View.GONE
        }
        latencyText = latency

        body.addView(consentBox)
        body.addView(transcript)
        body.addView(scroll)
        body.addView(latency)

        container.addView(header)
        container.addView(body)

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20B1220"))
                cornerRadius = 18 * density
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#FB7185"))
            }
            setPadding((9 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
            visibility = View.GONE
        }
        val pillDot = View(context).apply {
            val size = (8 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply { rightMargin = (6 * density).toInt() }
            background = roundedBg("#FB7185", 4 * density)
        }
        val pillLabel = TextView(context).apply {
            text = "Mic blocked"
            setTextColor(Color.parseColor("#FDA4AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        pill.addView(pillDot)
        pill.addView(pillLabel)
        collapsedPill = pill

        // Draggable collapsed top-right pill (tapping opens the app to switch to 2nd Device / Laptop Mode).
        var pillInitX = 0
        var pillInitY = 0
        var pillTouchX = 0f
        var pillTouchY = 0f
        var pillMoved = false
        pill.setOnTouchListener { _, event ->
            val currentParams = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    pillInitX = currentParams.x
                    pillInitY = currentParams.y
                    pillTouchX = event.rawX
                    pillTouchY = event.rawY
                    pillMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - pillTouchX
                    val dy = event.rawY - pillTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) pillMoved = true
                    if (pillMoved) {
                        val metrics = context.resources.displayMetrics
                        val maxX = (metrics.widthPixels - (110 * metrics.density).toInt()).coerceAtLeast(0)
                        val minY = (24 * metrics.density).toInt()
                        val maxY = (metrics.heightPixels - (64 * metrics.density).toInt()).coerceAtLeast(minY)
                        // Gravity.END measures x inward from the right edge.
                        currentParams.x = (pillInitX - dx.toInt()).coerceIn(0, maxX)
                        currentParams.y = (pillInitY + dy.toInt()).coerceIn(minY, maxY)
                        runCatching { windowManager.updateViewLayout(root, currentParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!pillMoved) onOpenApp()
                    true
                }
                else -> pillMoved
            }
        }

        root.addView(container)
        root.addView(pill)

        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                onAttachStateChanged(true, null)
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (rootView === v) {
                    cleanupDeadRef()
                    onAttachStateChanged(false, null)
                }
            }
        })

        return try {
            windowManager.addView(root, lp)
            rootView = root
            params = lp
            null
        } catch (e: Exception) {
            cleanupDeadRef()
            "Could not display Floating HUD: ${e.message ?: "Check overlay permission in phone Settings."}"
        }
    }

    private fun render(state: CopilotUiState) {
        val density = context.resources.displayMetrics.density
        val root = rootView
        val lp = params

        // Auto-collapse into a tiny draggable top-right pill when Android blocks the mic during a SIM call.
        val micBlocked = state.effectsStatus.micSilencedByOs
        if (root != null && lp != null) {
            if (micBlocked && !isAutoCollapsedForMicBlock) {
                savedExpandedWidth = lp.width
                savedExpandedGravity = lp.gravity
                savedExpandedX = lp.x
                savedExpandedY = lp.y
                isAutoCollapsedForMicBlock = true
                expandedCard?.visibility = View.GONE
                collapsedPill?.visibility = View.VISIBLE
                lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                lp.gravity = Gravity.TOP or Gravity.END
                lp.x = (10 * density).toInt()
                lp.y = (96 * density).toInt()
                runCatching { windowManager.updateViewLayout(root, lp) }
                return
            } else if (!micBlocked && isAutoCollapsedForMicBlock) {
                isAutoCollapsedForMicBlock = false
                collapsedPill?.visibility = View.GONE
                expandedCard?.visibility = View.VISIBLE
                lp.width = if (savedExpandedWidth > 0) savedExpandedWidth else (context.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost((340 * density).toInt())
                lp.gravity = savedExpandedGravity
                lp.x = savedExpandedX
                lp.y = savedExpandedY
                runCatching { windowManager.updateViewLayout(root, lp) }
            }
        }
        if (micBlocked) return

        val activeColor = when {
            state.effectsStatus.waitingForMic -> "#F59E0B"
            state.isGenerating -> "#2DD4BF"
            state.isSpeakingDetected -> "#34D399"
            state.isListening -> "#34D399"
            state.isHrServiceArmed -> "#2DD4BF"
            state.callStatus == CallStatus.ACTIVE -> "#F59E0B"
            else -> "#64748B"
        }
        statusDot?.background = roundedBg(activeColor, 4 * density)
        statusText?.text = when {
            state.effectsStatus.waitingForMic -> "Waiting for mic..."
            state.isGenerating -> "Answering..."
            state.isSpeakingDetected -> "Hearing HR..."
            state.settings.secondDeviceMode && state.isListening -> "2nd Device · Live"
            state.isListening && state.effectsStatus.aecActive -> "Listening to HR (AEC)"
            state.isListening -> "Listening to HR..."
            state.isHrServiceArmed -> "Armed — Waiting for call"
            state.callStatus == CallStatus.ACTIVE -> "Call Active"
            else -> "Paused"
        }

        if (state.isSpeakerphoneOn) {
            spkBadge?.text = "SPK ON"
            spkBadge?.setTextColor(Color.parseColor("#34D399"))
            spkBadge?.background = roundedBg("#0E3328", 6 * density)
        } else {
            spkBadge?.text = "SPK OFF"
            spkBadge?.setTextColor(Color.parseColor("#F59E0B"))
            spkBadge?.background = roundedBg("#33230C", 6 * density)
        }

        modeChip?.text = state.settings.answerMode.label
        pauseBtn?.text = if (state.isListening) "⏸" else "▶"

        val showConsent = (state.needsCallConsentPrompt && !state.isListening) ||
            (state.callStatus == CallStatus.ACTIVE && !state.isSpeakerphoneOn)
        val showConsentButton = state.needsCallConsentPrompt && !state.isListening
        consentBanner?.visibility = if (showConsent) View.VISIBLE else View.GONE
        consentActionBtn?.visibility = if (showConsentButton) View.VISIBLE else View.GONE
        if (showConsent) {
            consentText?.text = when {
                showConsentButton && state.isSpeakerphoneOn ->
                    "Call active (Speakerphone ON). Confirm consent to start listening."
                showConsentButton ->
                    "Call active — turn on Speakerphone and confirm consent to listen."
                else ->
                    "Tap Speakerphone so I can hear the HR clearly (ensure consent)."
            }
        }

        val liveLine = state.partialTranscript.ifBlank { state.lastQuestion }
        transcriptText?.text = if (liveLine.isNotBlank()) "Q: $liveLine" else state.listenerStatus

        // Expand the HUD scroll area dynamically for Detailed / Paragraph modes so long answers aren't cramped or cut off.
        val screenHeightPx = context.resources.displayMetrics.heightPixels
        val targetScrollHeight = when (state.settings.answerMode) {
            com.callcopilot.app.data.AnswerMode.BULLETS -> (180 * density).toInt()
            com.callcopilot.app.data.AnswerMode.PARAGRAPH -> (220 * density).toInt()
            com.callcopilot.app.data.AnswerMode.DETAILED ->
                (320 * density).toInt().coerceAtMost((screenHeightPx * 0.44f).toInt())
        }
        if (targetScrollHeight != currentScrollHeightPx) {
            answerScroll?.let { scrollView ->
                val slp = scrollView.layoutParams
                if (slp != null) {
                    slp.height = targetScrollHeight
                    scrollView.layoutParams = slp
                    currentScrollHeightPx = targetScrollHeight
                    if (root != null && lp != null) {
                        runCatching { windowManager.updateViewLayout(root, lp) }
                    }
                    clampToScreenBounds()
                }
            }
        }
        if (state.lastQuestion.isNotBlank() && state.lastQuestion != lastRenderedQuestion) {
            lastRenderedQuestion = state.lastQuestion
            answerScroll?.post { answerScroll?.scrollTo(0, 0) }
        }

        val rawAnswer = when {
            state.streamingAnswer.isNotBlank() -> state.streamingAnswer
            state.isGenerating -> "Streaming answer..."
            !state.errorMessage.isNullOrBlank() -> state.errorMessage
            else -> "Waiting for a question grounded in your active docs..."
        }
        answerText?.text = formatOverlayMarkdown(rawAnswer)

        val lat = formatLatency(state.currentFirstTokenMs, state.currentTotalMs)
        val docsTag = if (state.currentDocsUsed.isNotEmpty()) {
            " · ${state.currentDocsUsed.first().take(16)}"
        } else {
            ""
        }
        if (lat.isNotBlank()) {
            latencyText?.visibility = View.VISIBLE
            latencyText?.text = "$lat$docsTag"
        } else {
            latencyText?.visibility = View.GONE
        }
    }

    private fun makeActionPill(
        label: String,
        bgHex: String,
        textHex: String,
        density: Float,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(bgHex, 8 * density)
            val size = (24 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply { leftMargin = (4 * density).toInt() }
            setOnClickListener { onClick() }
        }
    }

    private fun roundedBg(hex: String, radiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(hex))
            cornerRadius = radiusPx
        }
    }

    private fun formatOverlayMarkdown(raw: String): CharSequence {
        val builder = SpannableStringBuilder()
        val lines = raw.replace("\r\n", "\n").lines()
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            val cleanLine = when {
                trimmed.startsWith("- ") -> "• " + trimmed.drop(2)
                trimmed.startsWith("* ") -> "• " + trimmed.drop(2)
                trimmed.startsWith("### ") -> trimmed.drop(4)
                trimmed.startsWith("## ") -> trimmed.drop(3)
                else -> line
            }
            if (cleanLine.startsWith("•")) {
                val start = builder.length
                builder.append("•")
                builder.setSpan(
                    ForegroundColorSpan(Color.parseColor("#2DD4BF")),
                    start,
                    start + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                appendBold(builder, cleanLine.drop(1))
            } else {
                appendBold(builder, cleanLine)
            }
            if (idx < lines.lastIndex) builder.append('\n')
        }
        return builder
    }

    private fun appendBold(builder: SpannableStringBuilder, text: String) {
        var cursor = 0
        while (cursor < text.length) {
            val open = text.indexOf("**", cursor)
            if (open == -1) {
                builder.append(text.substring(cursor))
                break
            }
            val close = text.indexOf("**", open + 2)
            if (close == -1) {
                builder.append(text.substring(cursor))
                break
            }
            builder.append(text.substring(cursor, open))
            val bStart = builder.length
            builder.append(text.substring(open + 2, close))
            builder.setSpan(StyleSpan(Typeface.BOLD), bStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            cursor = close + 2
        }
    }
}
