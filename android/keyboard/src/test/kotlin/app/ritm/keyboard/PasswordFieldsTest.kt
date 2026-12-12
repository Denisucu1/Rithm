package app.ritm.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordFieldsTest {
    private val text = InputType.TYPE_CLASS_TEXT
    private val number = InputType.TYPE_CLASS_NUMBER

    @Test
    fun `all password variations are ignored`() {
        listOf(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            number or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            // flags do not hide a password variation
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        ).forEach {
            assertTrue("inputType $it", PasswordFields.isPassword(it))
            assertFalse("inputType $it", PasswordFields.mayRecord(it, 0))
        }
    }

    @Test
    fun `ordinary fields are recorded`() {
        listOf(
            text,
            text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            text or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            number,
            InputType.TYPE_CLASS_PHONE,
        ).forEach {
            assertFalse("inputType $it", PasswordFields.isPassword(it))
            assertTrue("inputType $it", PasswordFields.mayRecord(it, 0))
        }
    }

    @Test
    fun `incognito fields are not recorded`() {
        assertFalse(PasswordFields.mayRecord(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
    }
}
