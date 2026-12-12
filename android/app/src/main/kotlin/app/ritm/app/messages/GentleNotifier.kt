package app.ritm.app.messages

import android.Manifest
import android.app.LocaleManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.LocaleList
import android.os.Build
import android.widget.RemoteViews
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.ritm.app.R
import app.ritm.app.ui.MainActivity

/**
 * Posts the calm notification: no sound, no vibration, no pop-up over other apps, large text.
 */
object GentleNotifier {
    const val CHANNEL_ID = "ritm_gentle_messages"
    const val EXTRA_OPEN_MESSAGE = "app.ritm.app.OPEN_MESSAGE"
    private const val NOTIFICATION_ID = 4201

    /**
     * The language chosen in Settings, also when posting from a background sync: the application
     * context there may still carry the phone's language.
     */
    fun inAppLanguage(context: Context): Context {
        val tags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags().orEmpty()
        } else {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        }
        if (tags.isEmpty()) return context
        val config = Configuration(context.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tags)) }
        return context.createConfigurationContext(config)
    }

    fun ensureChannel(base: Context) {
        val context = inAppLanguage(base)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.message_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.message_channel_description)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Returns false when notifications are not allowed; the message still shows in the app. */
    fun post(base: Context, message: GentleMessage): Boolean {
        if (!canPost(base)) return false
        ensureChannel(base)
        val context = inAppLanguage(base)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_MESSAGE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = context.getString(R.string.message_title)
        val short = context.getString(R.string.message_notification_short)
        val long = context.getString(R.string.message_not_urgent) + " " +
            MessageWording.changedSentence(context, message) + " " +
            context.getString(R.string.message_suggestion)

        // Larger text than the system default, for older eyes.
        val collapsed = RemoteViews(context.packageName, R.layout.notification_gentle).apply {
            setTextViewText(R.id.gentle_title, title)
            setTextViewText(R.id.gentle_text, short)
        }
        val expanded = RemoteViews(context.packageName, R.layout.notification_gentle_expanded).apply {
            setTextViewText(R.id.gentle_title, title)
            setTextViewText(R.id.gentle_text, long)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ritm_message)
            .setContentTitle(title)
            .setContentText(short)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setColor(ContextCompat.getColor(context, R.color.ritm_calm))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    /** A sample message for demos and for checking how it looks. */
    fun sample(): GentleMessage = GentleMessage(alertId = "sample", asOfDate = "", areas = listOf("gait", "sleep"))
}
