package app.ritm.app.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextAlign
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
    TODAY(R.string.tab_today, Icons.Rounded.Home),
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
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = Iris,
                                indicatorColor = Iris,
                            ),
                            icon = { Icon(t.icon, null, Modifier.size(26.dp)) },
                            label = {
                                Text(
                                    stringResource(t.label), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (tab == t) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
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
