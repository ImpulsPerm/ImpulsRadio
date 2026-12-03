package com.edurda77.impuls.ui.swervice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.edurda77.impuls.R
import com.edurda77.impuls.data.repository.RadioMetadataParser
import com.edurda77.impuls.domain.repository.DataStoreRepository
import com.edurda77.impuls.ui.MainActivity
import com.google.common.collect.ImmutableList
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
@UnstableApi
class MusicPlayerService : MediaSessionService() {

    private var session: MediaSession? = null
    private var metadataJob: Job? = null

    @Inject
    lateinit var parser: RadioMetadataParser

    @Inject
    lateinit var player: Player

    @Inject
    lateinit var dataStoreRepository: DataStoreRepository

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlaybackState(isPlaying)
            if (isPlaying) {
                updateAudioSessionId()
                startMetadataPolling()
            } else {
                stopMetadataPolling()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
        setupNotificationProvider()
        setupPlayer()
        setupMediaSession()
        setListener(MediaSessionServiceListener())
    }

    private fun ensureNotificationChannels() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID_PLAYBACK) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID_PLAYBACK,
                    getString(R.string.app_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        if (manager.getNotificationChannel(CHANNEL_ID_ERROR) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID_ERROR,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }

    private fun setupNotificationProvider() {
        setMediaNotificationProvider(object : MediaNotification.Provider {
            override fun createNotification(
                mediaSession: MediaSession,
                customLayout: ImmutableList<CommandButton>,
                actionFactory: MediaNotification.ActionFactory,
                onNotificationChangedCallback: MediaNotification.Provider.Callback
            ): MediaNotification {
                return MediaNotification(
                    NOTIFICATION_ID_PLAYBACK,
                    buildPlaybackNotification(mediaSession, actionFactory)
                )
            }

            override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle) = false

            override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo {
                return MediaNotification.Provider.NotificationChannelInfo(
                    CHANNEL_ID_PLAYBACK,
                    getString(R.string.app_name)
                )
            }
        })
    }

    private fun setupPlayer() {
        player.addListener(playerListener)
    }

    private fun setupMediaSession() {
        session = MediaSession.Builder(this, player)
            .setSessionActivity(getSingleTopActivity())
            .build()
        updateAudioSessionId()
    }

    private fun updateAudioSessionId() {
        val audioSessionId = (player as? ExoPlayer)?.audioSessionId ?: return
        if (audioSessionId > 0) {
            lifecycleScope.launch(Dispatchers.IO) {
                dataStoreRepository.setSessionId(audioSessionId)
            }
        }
    }

    private fun updatePlaybackState(isPlaying: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) {
            dataStoreRepository.setIsPlay(isPlaying)
        }
    }

    private fun startMetadataPolling() {
        metadataJob?.cancel()
        metadataJob = lifecycleScope.launch(Dispatchers.Main) {
            while (isActive) {
                val pl = player
                if (pl.isPlaying) {
                    val currentUri = pl.currentMediaItem?.localConfiguration?.uri.toString()
                    val song = parser.getCurrentTrack(currentUri)
                    if (!song.isNullOrBlank()) {
                        val currentMediaItem = pl.currentMediaItem
                        if (currentMediaItem != null && currentMediaItem.mediaMetadata.title != song) {
                            val newMetadata = currentMediaItem.mediaMetadata.buildUpon()
                                .setTitle(song)
                                .build()
                            val newItem = currentMediaItem.buildUpon()
                                .setMediaId(song)
                                .setMediaMetadata(newMetadata)
                                .build()
                            pl.replaceMediaItem(pl.currentMediaItemIndex, newItem)
                        }
                    }
                }
                delay(5000L)
            }
        }
    }

    private fun stopMetadataPolling() {
        metadataJob?.cancel()
        metadataJob = null
    }

    private fun buildPlaybackNotification(
        session: MediaSession,
        actionFactory: MediaNotification.ActionFactory
    ): android.app.Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val currentItem = player.currentMediaItem
        val trackTitle = currentItem?.mediaMetadata?.title?.toString()
            ?: currentItem?.mediaId
            ?: getString(R.string.now_is_played)

        val isPlaying = player.isPlaying
        val playPauseIconRes = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseTitle = if (isPlaying) "Pause" else "Play"
        val playPauseAction = actionFactory.createMediaAction(
            session,
            IconCompat.createWithResource(this, playPauseIconRes),
            playPauseTitle,
            Player.COMMAND_PLAY_PAUSE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID_PLAYBACK)
            .setSmallIcon(R.drawable.logo_w)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(trackTitle)
            .setContentIntent(pendingIntent)
            .addAction(playPauseAction)
            .setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0)
            )
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopMetadataPolling()
        player.removeListener(playerListener)
        session?.run {
            release()
            session = null
        }
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private fun getSingleTopActivity(): PendingIntent {
        return PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    @OptIn(UnstableApi::class)
    private inner class MediaSessionServiceListener : Listener {
        override fun onForegroundServiceStartNotAllowedException() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val notificationManager = NotificationManagerCompat.from(this@MusicPlayerService)

            val builder = NotificationCompat.Builder(this@MusicPlayerService, CHANNEL_ID_ERROR)
                .setSmallIcon(R.drawable.logo_w)
                .setContentTitle(getString(R.string.notification_content_title))
                .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.notification_content_text)))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(getBackStackedActivity())

            try {
                notificationManager.notify(NOTIFICATION_ID_ERROR, builder.build())
            } catch (_: SecurityException) {
                // Ignore if notification permission is not granted
            }
        }
    }

    private fun getBackStackedActivity(): PendingIntent {
        return TaskStackBuilder.create(this).run {
            addNextIntent(Intent(this@MusicPlayerService, MainActivity::class.java))
            getPendingIntent(0, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }!!
    }

    companion object {
        private const val NOTIFICATION_ID_PLAYBACK = 1
        private const val NOTIFICATION_ID_ERROR = 123
        private const val CHANNEL_ID_PLAYBACK = "impuls_playback_channel_id"
        private const val CHANNEL_ID_ERROR = "impuls_error_channel_id"
    }
}
