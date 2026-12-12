package app.ritm.app.messages

import app.ritm.app.api.AlertDto
import app.ritm.app.api.RitmApi
import java.io.IOException

/** Turns the newest stored alert into a [GentleMessage], once per alert. */
class AlertChecker(private val api: RitmApi, private val apiKey: String, private val userId: String) {

    /** Returns a message for the newest alert if it differs from [lastAlertId], else null. */
    suspend fun newMessage(lastAlertId: String?): GentleMessage? {
        val response = try {
            api.alerts(apiKey, userId)
        } catch (e: IOException) {
            return null
        }
        if (!response.isSuccessful) return null
        val newest = response.body()?.alerts?.firstOrNull() ?: return null
        if (newest.alertId == lastAlertId) return null
        return newest.toMessage()
    }

    companion object {
        /** Sources at or below this z took part in the alert (docs/contract.md 5.3). */
        private const val CHANGED_Z = -1.5

        fun AlertDto.toMessage(): GentleMessage {
            val known = signals.filterKeys { it in MessageWording.AREAS }
            val changed = known.filterValues { it <= CHANGED_Z }.ifEmpty { known }
            return GentleMessage(
                alertId = alertId,
                asOfDate = asOfDate,
                areas = changed.entries.sortedBy { it.value }.map { it.key }.take(3),
            )
        }
    }
}
