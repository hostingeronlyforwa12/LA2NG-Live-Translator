package com.suaralive.translator.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.suaralive.translator.model.SubtitleFontFamily
import com.suaralive.translator.model.SupportedOptions
import kotlin.math.roundToInt

/**
 * Floating Subtitle Overlay LA2NG Live (Ultra-Low Latency):
 * - Tema modern Midnight Navy + Cyan + Champagne Gold selaras icon LA2NG.
 * - Tombol ▶ Start / ■ Stop langsung di overlay (mode Standby ramping).
 * - Render subtitle INSTAN (nol antrean delay) dengan rolling window agar tak pernah macet.
 */
class FloatingOverlayManager(
    private val context: Context,
    private val onStartStopClicked: () -> Unit,
    private val onTargetLanguageChanged: (String) -> Unit,
    private val onCloseRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: LinearLayout? = null
    private var statusDot: View? = null
    private var langBadge: TextView? = null
    private var langPickerRow: HorizontalScrollView? = null
    private var langChipContainer: LinearLayout? = null
    private var isLangPickerOpen = false
    private var statusLabel: TextView? = null
    private var actionButton: TextView? = null
    private var subtitleContainer: LinearLayout? = null
    private var originalTextView: TextView? = null
    private var translatedTextView: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    private var isShowing = false
    private var isTranslating = false
    private var showOriginal = true
    private var opacity = 0.86f
    private var fontSizeSp = 15f
    private var fontFamily = SubtitleFontFamily.SANS
    private var currentLangCode = "ID"

    fun show(
        opacity: Float,
        fontSizeSp: Float,
        fontFamily: SubtitleFontFamily,
        showOriginal: Boolean,
        langCode: String,
        translating: Boolean
    ) {
        mainHandler.post {
            this.opacity = opacity
            this.fontSizeSp = fontSizeSp
            this.fontFamily = fontFamily
            this.showOriginal = showOriginal
            this.currentLangCode = langCode.uppercase()
            this.isTranslating = translating

            if (isShowing) {
                applyState()
                return@post
            }

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(10), dp(11))
                background = makeCardBackground(opacity, translating)
                elevation = dp(14).toFloat()
            }

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val dot = View(context).apply {
                background = makeDotDrawable(translating)
                layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply {
                    marginEnd = dp(7)
                }
            }
            statusDot = dot

            val brand = TextView(context).apply {
                text = "LA2NG"
                setTextColor(Color.WHITE)
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            }

            val badge = TextView(context).apply {
                text = "$currentLangCode ▾"
                setTextColor(Color.parseColor("#F2D28B"))
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(6), dp(2), dp(6), dp(2))
                background = makePillBackground(Color.argb(110, 26, 46, 71))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    isLangPickerOpen = !isLangPickerOpen
                    langPickerRow?.visibility = if (isLangPickerOpen) View.VISIBLE else View.GONE
                    if (isLangPickerOpen) rebuildLangChips()
                }
            }
            langBadge = badge

            val statusTv = TextView(context).apply {
                text = if (translating) "Live" else "Standby"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 10.5f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            statusLabel = statusTv

            val btnAction = TextView(context).apply {
                text = if (translating) "■ Stop" else "▶ Start"
                setTextColor(if (translating) Color.parseColor("#FCA5A5") else Color.parseColor("#08111E"))
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(11), dp(4), dp(11), dp(4))
                background = makePillBackground(
                    if (translating) Color.argb(130, 127, 29, 29)
                    else Color.parseColor("#5CE1F5")
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(4) }
                setOnClickListener { onStartStopClicked() }
            }
            actionButton = btnAction

            val btnClose = TextView(context).apply {
                text = "✕"
                setTextColor(Color.parseColor("#64748B"))
                textSize = 13f
                setPadding(dp(8), dp(2), dp(4), dp(2))
                setOnClickListener { onCloseRequested() }
            }

            header.addView(dot)
            header.addView(brand)
            header.addView(badge)
            header.addView(statusTv)
            header.addView(btnAction)
            header.addView(btnClose)

            val subBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(7), dp(4), 0)
                visibility = if (translating) View.VISIBLE else View.GONE
            }
            subtitleContainer = subBox

            val origTv = TextView(context).apply {
                text = ""
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = (fontSizeSp - 2.5f).coerceAtLeast(10f)
                typeface = resolveTypeface(fontFamily, bold = false)
                maxLines = 2
                setLineSpacing(dp(1).toFloat(), 1f)
                visibility = if (showOriginal) View.VISIBLE else View.GONE
            }
            originalTextView = origTv

            val transTv = TextView(context).apply {
                text = "Mendengarkan…"
                setTextColor(Color.WHITE)
                textSize = fontSizeSp
                typeface = resolveTypeface(fontFamily, bold = true)
                setLineSpacing(dp(2).toFloat(), 1f)
                maxLines = 3
            }
            translatedTextView = transTv

            subBox.addView(origTv)
            subBox.addView(transTv)

            container.addView(header)

            val chipContainer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            langChipContainer = chipContainer

            val pickerScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                visibility = View.GONE
                setPadding(0, dp(6), 0, dp(2))
                addView(chipContainer)
            }
            langPickerRow = pickerScroll
            container.addView(pickerScroll)
            container.addView(subBox)

            val lp = WindowManager.LayoutParams(
                (context.resources.displayMetrics.widthPixels * 0.90f).roundToInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = dp(160)
            }

            attachDragListener(container, lp)

            windowManager.addView(container, lp)
            rootView = container
            params = lp
            isShowing = true
        }
    }

    fun setTranslatingState(translating: Boolean, statusText: String? = null) {
        mainHandler.post {
            isTranslating = translating
            if (statusText != null) statusLabel?.text = statusText
            applyState()
        }
    }

    fun updateSubtitles(original: String, translated: String) {
        mainHandler.post {
            if (!isShowing) return@post
            if (showOriginal) {
                originalTextView?.text = original.trim()
            }
            if (translated.isNotBlank()) {
                translatedTextView?.text = translated.trim()
            }
        }
    }

    fun updateStatus(statusText: String) {
        mainHandler.post {
            statusLabel?.text = statusText
        }
    }

    fun dismiss() {
        mainHandler.post {
            if (!isShowing) return@post
            rootView?.let {
                try {
                    windowManager.removeView(it)
                } catch (_: Exception) {
                }
            }
            rootView = null
            params = null
            isShowing = false
        }
    }

    private fun applyState() {
        rootView?.background = makeCardBackground(opacity, isTranslating)
        statusDot?.background = makeDotDrawable(isTranslating)
        langBadge?.text = "$currentLangCode ▾"
        if (isTranslating) {
            actionButton?.text = "■ Stop"
            actionButton?.setTextColor(Color.parseColor("#FCA5A5"))
            actionButton?.background = makePillBackground(Color.argb(130, 127, 29, 29))
            subtitleContainer?.visibility = View.VISIBLE
            translatedTextView?.text = "Mendengarkan…"
        } else {
            actionButton?.text = "▶ Start"
            actionButton?.setTextColor(Color.parseColor("#08111E"))
            actionButton?.background = makePillBackground(Color.parseColor("#5CE1F5"))
            subtitleContainer?.visibility = View.GONE
            statusLabel?.text = "Standby"
        }
        originalTextView?.apply {
            textSize = (fontSizeSp - 2.5f).coerceAtLeast(10f)
            typeface = resolveTypeface(fontFamily, bold = false)
            visibility = if (showOriginal) View.VISIBLE else View.GONE
        }
        translatedTextView?.apply {
            textSize = fontSizeSp
            typeface = resolveTypeface(fontFamily, bold = true)
        }
    }

    private fun trimRolling(input: String, maxChars: Int): String {
        val clean = input.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= maxChars) return clean
        val tail = clean.takeLast(maxChars)
        val firstSpace = tail.indexOf(' ')
        return if (firstSpace in 1..24) "…" + tail.substring(firstSpace + 1) else "…$tail"
    }

    private fun attachDragListener(view: View, lp: WindowManager.LayoutParams) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = initX + (event.rawX - touchX).roundToInt()
                    lp.y = initY + (event.rawY - touchY).roundToInt()
                    try {
                        windowManager.updateViewLayout(view, lp)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun makeCardBackground(opacity: Float, active: Boolean): GradientDrawable {
        val alpha = (opacity.coerceIn(0.35f, 1f) * 255).roundToInt()
        val strokeColor = if (active) Color.argb(150, 92, 225, 245) else Color.argb(65, 255, 255, 255)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(Color.argb(alpha, 10, 20, 34))
            setStroke(dp(1), strokeColor)
        }
    }

    private fun makePillBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(999).toFloat()
        setColor(color)
    }

    private fun makeDotDrawable(active: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(if (active) Color.parseColor("#34D399") else Color.parseColor("#64748B"))
    }

    private fun resolveTypeface(family: SubtitleFontFamily, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        return when (family) {
            SubtitleFontFamily.SANS -> Typeface.create(Typeface.SANS_SERIF, style)
            SubtitleFontFamily.CONDENSED -> Typeface.create("sans-serif-condensed", style)
            SubtitleFontFamily.SERIF -> Typeface.create(Typeface.SERIF, style)
            SubtitleFontFamily.MONOSPACE -> Typeface.create(Typeface.MONOSPACE, style)
            SubtitleFontFamily.SYSTEM -> Typeface.create(Typeface.DEFAULT, style)
        }
    }

    private fun rebuildLangChips() {
        val row = langChipContainer ?: return
        row.removeAllViews()
        SupportedOptions.languages.forEach { lang ->
            val selected = lang.code.equals(currentLangCode, ignoreCase = true)
            val chip = TextView(context).apply {
                text = "${lang.shortLabel} ${lang.label.substringBefore(" (")}"
                setTextColor(if (selected) Color.parseColor("#08111E") else Color.parseColor("#E2E8F0"))
                textSize = 10f
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setPadding(dp(9), dp(4), dp(9), dp(4))
                background = makePillBackground(
                    if (selected) Color.parseColor("#F2D28B")
                    else Color.argb(135, 30, 48, 72)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5) }
                setOnClickListener {
                    currentLangCode = lang.code.uppercase()
                    langBadge?.text = "$currentLangCode ▾"
                    isLangPickerOpen = false
                    langPickerRow?.visibility = View.GONE
                    onTargetLanguageChanged(lang.code)
                }
            }
            row.addView(chip)
        }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
