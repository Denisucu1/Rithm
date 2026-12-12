package app.ritm.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import app.ritm.keyboard.PasswordFields
import app.ritm.keyboard.RitmKeyboard

/**
 * The Ritm input method. Typing works in every field; timing is recorded only where
 * [PasswordFields.mayRecord] allows it. Nothing about which keys are pressed is stored or logged.
 */
class RitmInputMethodService : InputMethodService() {

    private var keyboardView: KeyboardView? = null
    private var recording = false

    override fun onCreateInputView(): View =
        KeyboardView(this, onAction = ::perform, onTiming = ::onTiming).also { keyboardView = it }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        recording = PasswordFields.mayRecord(info.inputType, info.imeOptions)
        keyboardView?.showLetters()
        updateAutoCapitalisation(info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        recording = false
        RitmKeyboard.onKeyboardHidden()
    }

    private fun onTiming(downTs: Long, upTs: Long, isBackspace: Boolean) {
        if (recording) RitmKeyboard.onKeystroke(downTs, upTs, isBackspace)
    }

    private fun perform(action: KeyAction) {
        val ic = currentInputConnection ?: return
        val view = keyboardView
        when (action) {
            is KeyAction.Text -> {
                val upper = view != null && view.shiftState != KeyboardView.ShiftState.OFF
                ic.commitText(if (upper) action.upper else action.lower, 1)
            }
            KeyAction.Space -> ic.commitText(" ", 1)
            KeyAction.Backspace -> {
                if (!TextUtils.isEmpty(ic.getSelectedText(0))) ic.commitText("", 1)
                else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            KeyAction.Enter -> {
                val info = currentInputEditorInfo
                val imeAction = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
                val multiLine = info != null && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
                val noEnterAction = info != null && (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                if (!multiLine && !noEnterAction && imeAction != EditorInfo.IME_ACTION_NONE &&
                    imeAction != EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    ic.performEditorAction(imeAction)
                } else {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
            }
            else -> Unit
        }
        currentInputEditorInfo?.let(::updateAutoCapitalisation)
    }

    private fun updateAutoCapitalisation(info: EditorInfo) {
        val view = keyboardView ?: return
        if (view.shiftState == KeyboardView.ShiftState.LOCKED) return
        val caps = currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0
        view.shiftState = if (caps != 0) KeyboardView.ShiftState.ONCE else KeyboardView.ShiftState.OFF
    }
}
