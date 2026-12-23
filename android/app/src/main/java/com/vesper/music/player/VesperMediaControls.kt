package com.vesper.music.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat

/** Dispatches lock-screen and notification media buttons to the active Vesper session. */
class VesperMediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val controller = VesperMediaSession.current?.controller ?: return
        val controls = controller.transportControls
        when (intent.action) {
            ACTION_PREVIOUS -> controls.skipToPrevious()
            ACTION_PLAY_PAUSE -> {
                if (controller.playbackState?.state == PlaybackStateCompat.STATE_PLAYING) controls.pause() else controls.play()
            }
            ACTION_NEXT -> controls.skipToNext()
        }
    }

    companion object {
        const val ACTION_PREVIOUS = "com.vesper.music.action.PREVIOUS"
        const val ACTION_PLAY_PAUSE = "com.vesper.music.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.vesper.music.action.NEXT"
    }
}

/** App-process handle used by the notification action receiver. */
object VesperMediaSession {
    @Volatile var current: MediaSessionCompat? = null
}
