package app.ritm.app

import app.ritm.app.api.RitmApiFactory
import app.ritm.app.messages.AlertChecker
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AlertCheckerTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer(); server.start() }
    @After fun stop() { server.close() }

    private fun checker() = AlertChecker(RitmApiFactory.create(server.url("/").toString()), "rk_test", "test-user-1")

    private val twoAlerts = """
        {"user_id":"test-user-1","alerts":[
          {"alert_id":"alr_2","user_id":"test-user-1","created_at":"2026-12-12T03:15:02Z","as_of_date":"2026-12-11",
           "score":-0.9,"signals":{"keyboard":-0.4,"gait":-1.9,"sleep":-1.6,"gps":-2.3,"screen":0.2},
           "reason":"Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days."},
          {"alert_id":"alr_1","user_id":"test-user-1","created_at":"2026-11-01T03:15:02Z","as_of_date":"2026-10-31",
           "score":-0.8,"signals":{"gait":-1.7},"reason":"x"}
        ]}
    """.trimIndent()

    @Test
    fun `the newest alert becomes one message with the changed areas, most changed first`() = runTest {
        server.enqueue(MockResponse(code = 200, body = twoAlerts))
        val message = checker().newMessage(lastAlertId = null)!!
        assertEquals("alr_2", message.alertId)
        assertEquals("2026-12-11", message.asOfDate)
        assertEquals(listOf("gps", "gait", "sleep"), message.areas)

        val request = server.takeRequest()
        assertEquals("/users/test-user-1/alerts", request.url.encodedPath)
        assertEquals("rk_test", request.headers["X-API-Key"])
    }

    @Test
    fun `an alert already shown does not come back`() = runTest {
        server.enqueue(MockResponse(code = 200, body = twoAlerts))
        assertNull(checker().newMessage(lastAlertId = "alr_2"))
    }

    @Test
    fun `no alerts, server errors and network errors give no message`() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"user_id":"test-user-1","alerts":[]}"""))
        assertNull(checker().newMessage(null))
        server.enqueue(MockResponse(code = 500, body = "{}"))
        assertNull(checker().newMessage(null))
        server.close()
        assertNull(checker().newMessage(null))
    }
}
