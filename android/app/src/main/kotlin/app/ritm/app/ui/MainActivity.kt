package app.ritm.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.ritm.app.appGraph
import app.ritm.app.messages.GentleNotifier

/** AppCompatActivity so the language chosen in Settings also applies on Android 12 and lower. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOpenMessage(intent)
        setContent { RitmRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenMessage(intent)
    }

    /** Tapping the gentle notification opens the full-screen message. */
    private fun handleOpenMessage(intent: Intent?) {
        if (intent?.getBooleanExtra(GentleNotifier.EXTRA_OPEN_MESSAGE, false) == true) {
            appGraph.messages.openMessage()
            intent.removeExtra(GentleNotifier.EXTRA_OPEN_MESSAGE)
        }
    }
}
