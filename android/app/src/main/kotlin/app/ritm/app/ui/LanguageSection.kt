package app.ritm.app.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import app.ritm.app.R

/** The app's language options; names of languages are written in that language. */
enum class AppLanguage(val tag: String) { SYSTEM(""), ROMANIAN("ro"), ENGLISH("en") }

/** Language picker: the app switches at once and remembers the choice. */
@Composable
fun LanguageSection() {
    val current = currentAppLanguage()
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium)
        AppLanguage.entries.forEach { language ->
            val label = when (language) {
                AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
                AppLanguage.ROMANIAN -> "Română"
                AppLanguage.ENGLISH -> "English"
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (language == current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .heightIn(min = 48.dp)
                    .selectable(selected = language == current, role = Role.RadioButton, onClick = { setAppLanguage(language) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 12.dp))
                if (language == current) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.padding(end = 12.dp), tint = Iris)
                }
            }
        }
    }
}

fun currentAppLanguage(): AppLanguage {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    return AppLanguage.entries.firstOrNull { it != AppLanguage.SYSTEM && tags.startsWith(it.tag) } ?: AppLanguage.SYSTEM
}

/** Applies at once (the screen is recreated) and is kept across restarts. */
fun setAppLanguage(language: AppLanguage) {
    val locales = if (language == AppLanguage.SYSTEM) LocaleListCompat.getEmptyLocaleList()
    else LocaleListCompat.forLanguageTags(language.tag)
    AppCompatDelegate.setApplicationLocales(locales)
}
