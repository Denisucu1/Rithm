package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.app.sync.SyncScheduler

/** Consent screen: states plainly what is and is not collected before anything is recorded. */
@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyLarge)

        BulletCard(
            title = stringResource(R.string.onboarding_collected_title),
            items = listOf(
                R.string.onboarding_collected_typing,
                R.string.onboarding_collected_daily,
                R.string.onboarding_collected_ids,
            ),
        )
        BulletCard(
            title = stringResource(R.string.onboarding_not_collected_title),
            items = listOf(
                R.string.onboarding_not_text,
                R.string.onboarding_not_passwords,
                R.string.onboarding_not_gps,
                R.string.onboarding_not_names,
            ),
        )
        Text(stringResource(R.string.onboarding_purpose), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.onboarding_withdraw), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                context.appGraph.settings.update { it.copy(consentGiven = true) }
                SyncScheduler.scheduleDaily(context)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.onboarding_agree)) }
    }
}

@Composable
private fun BulletCard(title: String, items: List<Int>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            items.forEach { Text("•  " + stringResource(it), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
