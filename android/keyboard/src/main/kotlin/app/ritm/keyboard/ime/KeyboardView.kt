package app.ritm.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * A minimal keyboard built from plain views. Each press is reported twice, through two separate
 * channels: [onAction] gets what the key does (to edit the text field), [onTiming] gets only the
 * press and release timestamps and the backspace flag. The timing channel has no access to the
 * key, by construction.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KeyboardView(
    context: Context,
    private val onAction: (KeyAction) -> Unit,
    private val onTiming: (downTs: Long, upTs: Long, isBackspace: Boolean) -> Unit,
) : LinearLayout(context) {

    enum class ShiftState { OFF, ONCE, LOCKED }

    var shiftState: ShiftState = ShiftState.OFF
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    private var symbolsLayer = false
    private var lastShiftTapMs = 0L
    private val repeatHandler = Handler(Looper.getMainLooper())

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#1F2A2C"))
        val pad = dp(4)
        setPadding(pad, pad, pad, pad + dp(8))
        // Android 15+ draws the IME window edge-to-edge: keep the bottom row above the navigation bar.
        setOnApplyWindowInsetsListener { v, insets ->
            val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            }
            v.setPadding(pad, pad, pad, pad + dp(8) + navBottom)
            insets
        }
        render()
    }

    fun showLetters() {
        symbolsLayer = false
        render()
    }

    private fun render() {
        removeAllViews()
        val rows = if (symbolsLayer) KeyboardLayouts.symbols else KeyboardLayouts.letters
        rows.forEach { row ->
            val rowView = LinearLayout(context).apply { orientation = HORIZONTAL }
            row.forEach { spec ->
                val params = LayoutParams(0, dp(50), spec.weight).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                rowView.addView(keyView(spec), params)
            }
            addView(rowView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun label(spec: KeySpec): String = spec.label ?: when (val a = spec.action) {
        is KeyAction.Text -> if (shiftState != ShiftState.OFF && !symbolsLayer) a.upper else a.lower
        else -> ""
    }

    private fun keyView(spec: KeySpec): TextView {
        val special = spec.action !is KeyAction.Text
        val shiftActive = spec.action == KeyAction.Shift && shiftState != ShiftState.OFF
        val idle = { keyBackground(pressed = false, special = special, active = shiftActive) }
        val key = TextView(context).apply {
            text = label(spec)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (special) 16f else 21f)
            background = idle()
            isClickable = true
            contentDescription = spec.label ?: label(spec)
        }

        var downTs = 0L
        val isBackspace = spec.action == KeyAction.Backspace
        val alternates = (spec.action as? KeyAction.Text)?.alternates.orEmpty()
        var popup: AlternatesPopup? = null
        val longPress = Runnable {
            popup = AlternatesPopup(key, alternates.map(::caseOf)).also { it.show() }
            key.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        // Only keys that type or delete are timed; Shift and layer switches are not typing rhythm
        // (the Chrome extension skips modifier keys the same way).
        val timed = spec.action !is KeyAction.Shift && spec.action !is KeyAction.ToSymbols &&
            spec.action !is KeyAction.ToLetters
        val repeat = object : Runnable {
            override fun run() {
                onAction(KeyAction.Backspace)
                repeatHandler.postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
        key.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downTs = SystemClock.uptimeMillis()
                    v.background = keyBackground(pressed = true, special = special, active = false)
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (isBackspace) {
                        onAction(KeyAction.Backspace)
                        repeatHandler.postDelayed(repeat, REPEAT_DELAY_MS)
                    }
                    if (alternates.isNotEmpty()) repeatHandler.postDelayed(longPress, LONG_PRESS_MS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    popup?.select(event.rawX)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val upTs = SystemClock.uptimeMillis()
                    repeatHandler.removeCallbacks(repeat)
                    repeatHandler.removeCallbacks(longPress)
                    v.background = idle()
                    if (timed) onTiming(downTs, upTs, isBackspace)
                    // A diacritic picked from the long-press popup replaces the base letter.
                    val picked = popup?.let { p -> p.dismiss(); alternates[p.selected] }
                    popup = null
                    if (!isBackspace) handle(picked?.let { KeyAction.Text(it) } ?: spec.action)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    repeatHandler.removeCallbacks(repeat)
                    repeatHandler.removeCallbacks(longPress)
                    popup?.dismiss()
                    popup = null
                    v.background = idle()
                    true
                }
                else -> true
            }
        }
        return key
    }

    private fun caseOf(letter: String): String =
        if (shiftState != ShiftState.OFF && !symbolsLayer) letter.uppercase() else letter

    /**
     * Small row of diacritics shown above a held key. The finger slides over it; the letter under
     * the finger is highlighted and is typed when the finger lifts.
     */
    private inner class AlternatesPopup(private val anchor: TextView, private val labels: List<String>) {
        var selected = 0
            private set
        private val cellWidth = maxOf(anchor.width, dp(48))
        private val cellHeight = dp(56)
        private val cells = labels.map { label ->
            TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            }
        }
        private val window = PopupWindow(
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.parseColor("#3A4749"))
                }
                cells.forEach { addView(it, LayoutParams(cellWidth, cellHeight)) }
            },
            cellWidth * labels.size,
            cellHeight,
        ).apply { isClippingEnabled = false }

        fun show() {
            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            window.showAtLocation(anchor, Gravity.NO_GRAVITY, loc[0], loc[1] - cellHeight - dp(6))
            highlight()
        }

        fun select(rawX: Float) {
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            selected = ((rawX - loc[0]) / cellWidth).toInt().coerceIn(0, labels.lastIndex)
            highlight()
        }

        fun dismiss() = window.dismiss()

        private fun highlight() = cells.forEachIndexed { i, cell ->
            cell.background = if (i == selected) GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor("#5E8B7E"))
            } else null
        }
    }

    private fun handle(action: KeyAction) {
        when (action) {
            KeyAction.Shift -> {
                val now = SystemClock.uptimeMillis()
                shiftState = when {
                    shiftState == ShiftState.OFF && now - lastShiftTapMs < DOUBLE_TAP_MS -> ShiftState.LOCKED
                    shiftState == ShiftState.OFF -> ShiftState.ONCE
                    shiftState == ShiftState.ONCE && now - lastShiftTapMs < DOUBLE_TAP_MS -> ShiftState.LOCKED
                    else -> ShiftState.OFF
                }
                lastShiftTapMs = now
            }
            KeyAction.ToSymbols -> { symbolsLayer = true; render() }
            KeyAction.ToLetters -> { symbolsLayer = false; render() }
            is KeyAction.Text -> {
                onAction(action)
                if (shiftState == ShiftState.ONCE) shiftState = ShiftState.OFF
            }
            else -> onAction(action)
        }
    }

    private fun keyBackground(pressed: Boolean, special: Boolean, active: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        setColor(
            Color.parseColor(
                when {
                    pressed -> "#5E8B7E"
                    active -> "#2F5D62"
                    special -> "#3A4749"
                    else -> "#4A5759"
                },
            ),
        )
        setStroke(dp(2), Color.parseColor("#1F2A2C"))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REPEAT_DELAY_MS = 450L
        const val REPEAT_INTERVAL_MS = 60L
        const val DOUBLE_TAP_MS = 350L
        const val LONG_PRESS_MS = 400L
    }
}
