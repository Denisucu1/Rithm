package app.ritm.app.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph

enum class Tab(val label: Int, val icon: ImageVector) {
    TODAY(R.string.tab_today, Icons.Outlined.Today),
    WALK(R.string.tab_walk, Icons.AutoMirrored.Outlined.DirectionsWalk),
    TYPING(R.string.tab_typing, Icons.Outlined.Keyboard),
    SETTINGS(R.string.tab_settings, Icons.Outlined.Settings),
}

@Composable
fun RitmRoot() {
    val graph = LocalContext.current.appGraph
    val settings by graph.settings.settings.collectAsStateWithLifecycle()

    RitmTheme {
        if (!settings.consentGiven) {
            OnboardingScreen()
            return@RitmTheme
        }
        if (!settings.sensorsSetupDone) {
            SensorSetupScreen()
            return@RitmTheme
        }
        val pendingMessage by graph.messages.pending.collectAsStateWithLifecycle()
        val messageOpen by graph.messages.open.collectAsStateWithLifecycle()
        pendingMessage?.takeIf { messageOpen }?.let { message ->
            GentleMessageScreen(message, onUnderstood = graph.messages::acknowledge)
            return@RitmTheme
        }
        var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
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
                Tab.WALK -> WalkScreen(modifier)
                Tab.TYPING -> TypingRhythmScreen(modifier)
                Tab.SETTINGS -> SettingsScreen(modifier)
            }
        }
    }
}
