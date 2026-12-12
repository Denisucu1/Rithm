package app.ritm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ritm.app.R
import app.ritm.app.messages.GentleMessage
import app.ritm.app.messages.MessageWording

private val Calm = Color(0xFF2F5D62)
private val Paper = Color(0xFFF7F5F0)
private val Ink = Color(0xFF1F2A2C)

/**
 * Full-screen, large-print message for older people. Calm colours, short sentences, one big
 * button. It states first that nothing is urgent and recommends talking to the family doctor.
 */
@Composable
fun GentleMessageScreen(message: GentleMessage, onUnderstood: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(stringResource(R.string.message_title), color = Calm, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.message_not_urgent), color = Ink, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium)
        Text(MessageWording.changedSentence(context, message), color = Ink, fontSize = 24.sp, lineHeight = 33.sp)
        Text(stringResource(R.string.message_reasons), color = Ink, fontSize = 24.sp, lineHeight = 33.sp)
        Text(stringResource(R.string.message_suggestion), color = Ink, fontSize = 24.sp, lineHeight = 33.sp)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onUnderstood,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        ) { Text(stringResource(R.string.message_understood), fontSize = 24.sp) }
        Text(stringResource(R.string.message_footer), color = Ink.copy(alpha = 0.7f), fontSize = 18.sp, lineHeight = 24.sp)
    }
}
