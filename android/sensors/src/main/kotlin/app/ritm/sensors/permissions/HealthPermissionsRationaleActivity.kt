package app.ritm.sensors.permissions

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shown by Health Connect when the user asks why Ritm reads sleep and steps. */
class HealthPermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Why Ritm reads sleep and steps", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Ritm compares your daily sleep and step totals with your own usual range. " +
                                "Only daily summaries leave this phone. If several signals stay below " +
                                "your usual range for weeks, Ritm flags the change to the family members " +
                                "you chose and recommends a consultation.",
                        )
                        Text("You can revoke access at any time in Health Connect.")
                    }
                }
            }
        }
    }
}
