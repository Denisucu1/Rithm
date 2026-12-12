package app.ritm.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Privacy rule 2: password fields are fully ignored (docs/contract.md section 8). */
object PasswordFields {

    fun isPassword(inputType: Int): Boolean {
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /**
     * Whether typing in this field may be timed: never in password fields, and also not when the
     * app asks for incognito typing (IME_FLAG_NO_PERSONALIZED_LEARNING).
     */
    fun mayRecord(inputType: Int, imeOptions: Int): Boolean =
        !isPassword(inputType) && (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0
}
