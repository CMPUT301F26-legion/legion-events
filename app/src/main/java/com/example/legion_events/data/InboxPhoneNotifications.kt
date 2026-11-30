/*
 * InboxPhoneNotifications.kt
 *
 * Purpose: Shows new Inbox items as phone notifications while the app runs (US 01.03.01, 01.03.02, 02.10.01),
 *   honouring the opt-out (US 01.10.01) and Android's notification permission.
 * Role: Data layer in MVC; Android and Firestore glue for InboxAlertWatcher.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.legion_events.MainActivity
import com.example.legion_events.R
import com.example.legion_events.controller.AlertCursor
import com.example.legion_events.model.InboxAlert
import com.example.legion_events.model.InboxAlertKind
import com.example.legion_events.model.LotteryResult
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private const val INBOX_CHANNEL = "inbox_updates"

/** Saves alert progress on this device, one entry per account and Inbox source. */
class PreferencesAlertCursor(private val preferences: SharedPreferences) : AlertCursor {
    override fun since(userId: String, source: String): Timestamp? =
        preferences.getLong(key(userId, source), -1).takeIf { it >= 0 }
            ?.let { Timestamp(it / 1000, ((it % 1000) * 1_000_000).toInt()) }

    override fun save(userId: String, source: String, at: Timestamp) {
        preferences.edit().putLong(key(userId, source), at.seconds * 1000 + at.nanoseconds / 1_000_000).apply()
    }

    private fun key(userId: String, source: String) = "alerts_since_${source}_$userId"
}

/** Follows the S11 notification switch on the user's own profile; missing means on, as in the Inbox. */
fun observeNotificationsEnabled(firestore: FirebaseFirestore, userId: String): Flow<Boolean> = callbackFlow {
    val listener = firestore.collection("users").document(userId).addSnapshotListener { snapshot, error ->
        if (error != null) close(error) else trySend(snapshot?.getBoolean("notificationsEnabled") ?: true)
    }
    awaitClose { listener.remove() }
}

/** Shows one alert; does nothing when Android notifications are off or not permitted. Tapping opens the Inbox. */
fun showInboxAlert(context: Context, userId: String, alert: InboxAlert) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val notifications = NotificationManagerCompat.from(context)
    if (!notifications.areNotificationsEnabled()) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(INBOX_CHANNEL, context.getString(R.string.inbox_notification_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }
    val (title, text) = when (alert.kind) {
        InboxAlertKind.LOTTERY_WON -> context.getString(LotteryResult.WON.title) to context.getString(LotteryResult.WON.message)
        InboxAlertKind.LOTTERY_LOST -> context.getString(LotteryResult.LOST.title) to context.getString(LotteryResult.LOST.message)
        InboxAlertKind.RESERVATION_CONFIRMED -> "Reservation confirmed" to "Your campsite is booked. View your reservation details."
        InboxAlertKind.RESERVATION_CANCELLED -> "Reservation cancelled" to "Your reservation has been cancelled and its dates released."
        InboxAlertKind.OWNER_NOTICE -> "Notice from a campsite owner" to alert.message.orEmpty()
    }
    val intent = Intent(context, MainActivity::class.java)
        .setData(Uri.Builder().scheme("legion-notification").authority("inbox").appendPath(alert.key).build())
        .putExtra(LOTTERY_INBOX_RECIPIENT, userId)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val openInbox = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, INBOX_CHANNEL)
        .setSmallIcon(R.drawable.ic_nav_inbox)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setOnlyAlertOnce(true)
        .setAutoCancel(true)
        .setContentIntent(openInbox)
        .build()
    // The Inbox item's ID as the tag lets a repeated snapshot update the same notification.
    notifications.notify(alert.key, 0, notification)
}
