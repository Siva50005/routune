package com.routune.app.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.routune.app.MainActivity
import com.routune.app.R
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.location.LocationTrackingService
import com.routune.app.presentation.components.formatDistance
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JourneyNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeSource,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun starting(): Notification = base(R.string.notification_recording)
        .setContentText(context.getString(R.string.notification_waiting_gps))
        .build()

    fun showRecording(journey: Journey, songTitle: String?) {
        val isPaused = journey.status == JourneyStatus.PAUSED
        val now = time.wallMs()
        val distance = formatDistance(context, journey.distanceM)
        val builder = base(if (isPaused) R.string.notification_paused else R.string.notification_recording)
            .setContentText(
                if (songTitle == null || isPaused) distance
                else context.getString(R.string.notification_distance_song, distance, songTitle),
            )
        if (isPaused) {
            builder.setShowWhen(false)
                .addAction(R.drawable.ic_play, R.string.action_resume, LocationTrackingService.resumeIntent(context), 1)
        } else {
            // The system counts the seconds itself, so the notification needn't be posted for every one.
            builder.setUsesChronometer(true).setWhen(now - journey.activeDurationMs(now)).setShowWhen(true)
                .addAction(R.drawable.ic_pause, R.string.action_pause, LocationTrackingService.pauseIntent(context), 2)
        }
        builder.addAction(R.drawable.ic_stop, R.string.action_end, LocationTrackingService.endIntent(context), 3)
        post(RECORDING_ID, builder.build())
    }

    fun showInterrupted() {
        val notification = NotificationCompat.Builder(context, channel())
            .setSmallIcon(R.drawable.ic_route)
            .setContentTitle(context.getString(R.string.notification_interrupted))
            .setContentText(context.getString(R.string.notification_interrupted_text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        post(INTERRUPTED_ID, notification)
    }

    fun clearInterrupted() = manager.cancel(INTERRUPTED_ID)

    private fun post(id: Int, notification: Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, notification)
    }

    private fun base(title: Int) = NotificationCompat.Builder(context, channel())
        .setSmallIcon(R.drawable.ic_route)
        .setContentTitle(context.getString(title))
        .setContentIntent(openApp())
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        // Hides distance and song on a locked screen that is set to hide sensitive content.
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

    private fun NotificationCompat.Builder.addAction(icon: Int, label: Int, intent: Intent, code: Int) = addAction(
        icon,
        context.getString(label),
        PendingIntent.getService(context, code, intent, PendingIntent.FLAG_IMMUTABLE),
    )

    private fun openApp() = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun channel(): String {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(R.string.notification_channel_text) },
        )
        return CHANNEL
    }

    companion object {
        const val RECORDING_ID = 1001
        private const val INTERRUPTED_ID = 1002
        private const val CHANNEL = "journey"
    }
}
