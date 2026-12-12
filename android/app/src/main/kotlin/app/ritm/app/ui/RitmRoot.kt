package app.ritm.app.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph

private val RitmColors = lightColorScheme(
    primary = Color(0xFF2F5D62),
    secondary = Color(0xFF5E8B7E),
    background = Color(0xFFF7F5F0),
    surface = Color(0xFFFFFFFF),
)

enum class Tab(val label: Int, val icon: Int) {
    TODAY(R.string.tab_today, android.R.drawable.ic_menu_today),
    TYPING(R.string.tab_typing, android.R.drawable.ic_menu_edit),
    SETTINGS(R.string.tab_settings, android.R.drawable.ic_menu_preferences),
}

@Composable
fun RitmRoot() {
    val graph = LocalContext.current.appGraph
    val settings by graph.settings.settings.collectAsStateWithLifecycle()

    MaterialTheme(colorScheme = RitmColors) {
        if (!settings.consentGiven) {
            OnboardingScreen()
            return@MaterialTheme
        }
        val pendingMessage by graph.messages.pending.collectAsStateWithLifecycle()
        val messageOpen by graph.messages.open.collectAsStateWithLifecycle()
        pendingMessage?.takeIf { messageOpen }?.let { message ->
            GentleMessageScreen(message, onUnderstood = graph.messages::acknowledge)
            return@MaterialTheme
        }
        var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(painterResource(t.icon), contentDescription = null) },
                            label = { Text(stringResource(t.label)) },
                        )
                    }
                }
            },
        ) { padding ->
            // Edge-to-edge windows are not resized for the keyboard: pad the content by the IME
            // inset (minus the bottom bar it already clears), so a focused field scrolls into view.
            val modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
            when (tab) {
                Tab.TODAY -> TodayScreen(modifier)
                Tab.TYPING -> TypingRhythmScreen(modifier)
                Tab.SETTINGS -> SettingsScreen(modifier)
            }
        }
    }
}
