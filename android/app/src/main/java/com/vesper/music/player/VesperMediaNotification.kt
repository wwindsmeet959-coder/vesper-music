package com.vesper.music.player

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.support.v4.media.app.NotificationCompat.MediaStyle
import android.support.v4.media.session.MediaSessionCompat
import com.vesper.music.MainActivity
import com.vesper.music.data.VesperTrack

/** System media card used by lock screens, notification shade and OEM live surfaces. */
object VesperMediaNotification {
    private const val CHANNEL_ID = "vesper_playback"
    private const val NOTIFICATION_ID = 4107

    fun publish(
        context: Context,
        session: MediaSessionCompat,
        track: VesperTrack,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
        lyric: String?,
    ) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        val actions = listOf(
            action(context, VesperMediaActionReceiver.ACTION_PREVIOUS, android.R.drawable.ic_media_previous, "Previous"),
            action(context, VesperMediaActionReceiver.ACTION_PLAY_PAUSE, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "Pause" else "Play"),
            action(context, VesperMediaActionReceiver.ACTION_NEXT, android.R.drawable.ic_media_next, "Next"),
        )
        val openApp = PendingIntent.getActivity(
            context,
            4108,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val duration = durationMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val position = positionMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val content = lyric?.takeIf(String::isNotBlank) ?: track.artist
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.vesper.music.R.drawable.vesper_icon_foreground)
            .setContentTitle(track.title)
            .setContentText(content)
            .setSubText("Vesper · ${track.artist}")
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .setShowWhen(false)
            .setProgress(duration, position, duration == 0)
            .setStyle(MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .addAction(actions[0])
            .addAction(actions[1])
            .addAction(actions[2])
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    private fun action(context: Context, action: String, icon: Int, title: String): NotificationCompat.Action {
        val intent = Intent(context, VesperMediaActionReceiver::class.java).setAction(action)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(icon, title, pendingIntent).build()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Vesper playback", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Now playing controls and live track details"
                setShowBadge(false)
            },
        )
    }
}
