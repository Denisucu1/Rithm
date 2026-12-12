package app.ritm.app.messages

import android.content.Context
import app.ritm.app.R

/**
 * Plain, calm wording for older people. Ritm flags changes and recommends a consultation; the
 * message never names a condition and never sounds like an emergency.
 */
object MessageWording {
    /** Everyday name of each signal source. */
    val AREAS: Map<String, Int> = mapOf(
        "keyboard" to R.string.area_keyboard,
        "gait" to R.string.area_gait,
        "gps" to R.string.area_gps,
        "sleep" to R.string.area_sleep,
        "activity" to R.string.area_activity,
        "screen" to R.string.area_screen,
    )

    /** "walking", "walking and sleep", "walking, sleep and how active you are". */
    fun areas(context: Context, sources: List<String>): String {
        val names = sources.mapNotNull { AREAS[it] }.map(context::getString)
        return when (names.size) {
            0 -> context.getString(R.string.area_everyday)
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " " + context.getString(R.string.list_and) + " " + names.last()
        }
    }

    fun changedSentence(context: Context, message: GentleMessage): String =
        context.getString(R.string.message_changed, areas(context, message.areas))
}
