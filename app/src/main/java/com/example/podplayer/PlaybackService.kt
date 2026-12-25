package com.example.podplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.session.MediaButtonReceiver

// ✅ 前台播放服务：实现"锁屏 / 通知栏 / 耳机"的简化播放控制界面。
//    - 持有 MediaSessionCompat：统一接收系统媒体按键（耳机、锁屏控件、Android 13+ 媒体卡片）；
//    - 常驻 MediaStyle 通知：显示歌名/艺术家 + 上一首/播放暂停/下一首按钮
//      （Android 10+ 自动附带进度条），即用户需要的"简化播放界面"；
//    - 播完自动切歌（按 PlaybackQueue 的播放顺序），锁屏状态下也能继续播放下一首；
//    - 服务本身不持有播放器：始终通过进程级单例 AudioPlayerManager 操作，
//      与 MainActivity 共享同一个 ExoPlayer 实例。
class PlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "podplayer_playback"
        private const val CHANNEL_NAME = "正在播放"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.example.podplayer.action.START"
        const val ACTION_TOGGLE = "com.example.podplayer.action.TOGGLE"
        const val ACTION_NEXT = "com.example.podplayer.action.NEXT"
        const val ACTION_PREVIOUS = "com.example.podplayer.action.PREVIOUS"
        const val ACTION_STOP = "com.example.podplayer.action.STOP"

        // ✅ 媒体会话支持的播放控制操作（锁屏控件/媒体卡片据此显示按钮）
        private const val PLAYBACK_ACTIONS = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SEEK_TO or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                PlaybackStateCompat.ACTION_STOP

        // ✅ MainActivity 开始播放时调用（后台启动限制下必须用 startForegroundService）
        fun start(context: Context) {
            val intent = Intent(context, PlaybackService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        // ✅ 彻底停止服务（如清空播放列表时）
        fun stopNow(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }

    private lateinit var mediaSession: MediaSessionCompat
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isForegroundStarted = false
    private var radioInterrupted = false

    // ✅ 播放器事件 → 刷新媒体会话状态与通知（播放/暂停图标、进度条）
    private val playerListener = object : AudioPlayerManager.PlaybackListener {
        override fun onProgressUpdate(position: Long, duration: Long) {}

        override fun onPlaybackStateChanged(isPlaying: Boolean) {
            mainHandler.post {
                if (isPlaying) radioInterrupted = false
                updateMediaSessionState()
                if (isForegroundStarted) {
                    notifyNotification(buildNotification())
                }
            }
        }

        override fun onPlaybackCompleted() {
            // ✅ 播完自动切歌（按播放顺序），锁屏状态下也能继续
            mainHandler.post {
                if (PlaybackQueue.currentSong?.isLiveRadio == true) {
                    radioInterrupted = true
                    updateMediaSessionState()
                    if (isForegroundStarted) notifyNotification(buildNotification())
                } else {
                    handlePlaybackCompleted()
                }
            }
        }

        override fun onBufferingChanged(isBuffering: Boolean) {
            if (PlaybackQueue.currentSong?.isLiveRadio != true) return
            mainHandler.post {
                // 缓冲开始表示断流；只有重新进入真正播放状态才清除断流标记。
                // 不能因错误后的 IDLE 回调把“连接中断”状态误清掉。
                if (isBuffering && !AudioPlayerManager.isPlaying()) {
                    radioInterrupted = true
                }
                updateMediaSessionState()
                if (isForegroundStarted) notifyNotification(buildNotification())
            }
        }

        override fun onPlayerError(message: String) {
            if (PlaybackQueue.currentSong?.isLiveRadio != true) return
            mainHandler.post {
                radioInterrupted = true
                updateMediaSessionState()
                if (isForegroundStarted) notifyNotification(buildNotification())
            }
        }
    }

    // ✅ 媒体会话回调：锁屏控件 / 耳机按键 / 系统媒体卡片 的统一控制入口
    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            radioInterrupted = false
            if (AudioPlayerManager.isPlaybackActive()) {
                AudioPlayerManager.resume()
            } else {
                // ✅ 进程被杀后通过媒体按键恢复：重放队列中的当前曲目（从头开始）
                PlaybackQueue.currentSong?.let { song ->
                    AudioPlayerManager.play(song)
                }
            }
            ensureForeground()
            updateMediaSessionState()
        }

        override fun onPause() {
            AudioPlayerManager.pause()
            updateMediaSessionState()
        }

        override fun onSkipToNext() {
            if (PlaybackQueue.currentSong?.isLiveRadio == true) return
            skipTo(PlaybackQueue.nextIndex(auto = false))
        }

        override fun onSkipToPrevious() {
            if (PlaybackQueue.currentSong?.isLiveRadio == true) return
            skipTo(PlaybackQueue.previousIndex())
        }

        override fun onSeekTo(pos: Long) {
            if (PlaybackQueue.currentSong?.isLiveRadio == true) return
            AudioPlayerManager.seekTo(pos)
            updateMediaSessionState()
        }

        override fun onStop() {
            AudioPlayerManager.stop()
            removeNotificationAndStop()
        }
    }

    override fun onCreate() {
        super.onCreate()
        AudioPlayerManager.init(applicationContext)
        createNotificationChannel()
        mediaSession = MediaSessionCompat(this, "PodPlayerSession").apply {
            setCallback(sessionCallback)
            isActive = true
        }
        AudioPlayerManager.addPlaybackListener(playerListener)
        updateMediaSessionState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                // ✅ 通知栏/锁屏的播放-暂停按钮
                if (AudioPlayerManager.isPlaying()) {
                    AudioPlayerManager.pause()
                    updateMediaSessionState()
                } else {
                    sessionCallback.onPlay()
                }
            }
            ACTION_NEXT -> {
                ensureForeground()
                skipTo(PlaybackQueue.nextIndex(auto = false))
            }
            ACTION_PREVIOUS -> {
                ensureForeground()
                skipTo(PlaybackQueue.previousIndex())
            }
            ACTION_STOP -> {
                // ✅ 通知被划掉 / 用户选择停止：停止播放并结束服务
                AudioPlayerManager.stop()
                removeNotificationAndStop()
                return START_NOT_STICKY
            }
            Intent.ACTION_MEDIA_BUTTON -> {
                // ✅ 耳机/蓝牙媒体按键：解析后路由到 sessionCallback（onPlay/onPause 等）
                MediaButtonReceiver.handleIntent(mediaSession, intent)
            }
            // ACTION_START 或系统重启服务（intent 为 null）：仅确保前台通知存在
            else -> Unit
        }
        // ✅ startForegroundService 启动后必须尽快进入前台状态
        ensureForeground()
        updateMediaSessionState()
        return START_NOT_STICKY
    }

    // ✅ 切到指定位置并播放（锁屏"上一首/下一首"入口）
    private fun skipTo(index: Int) {
        val song = PlaybackQueue.songs.getOrNull(index) ?: return
        PlaybackQueue.applyPosition(index)
        AudioPlayerManager.play(song)
        ensureForeground()
        updateMediaSessionState()
    }

    // ✅ 一首歌播完后的自动切歌逻辑（与界面设置的播放顺序一致；
    //    单曲循环由播放器 REPEAT_MODE_ONE 无缝实现，不会走到这里）
    private fun handlePlaybackCompleted() {
        if (PlaybackQueue.currentSong?.isLiveRadio == true) {
            radioInterrupted = true
            updateMediaSessionState()
            if (isForegroundStarted) notifyNotification(buildNotification())
            return
        }
        val next = PlaybackQueue.nextIndex(auto = true)
        if (next == -1) {
            // ✅ 顺序模式播完整个列表：停止播放、移除通知并结束服务
            AudioPlayerManager.stop()
            removeNotificationAndStop()
        } else {
            skipTo(next)
        }
    }

    private fun ensureForeground() {
        if (isForegroundStarted) return
        // ✅ targetSdk 34+ 要求启动前台服务时声明类型（Android 10+ 用带类型的重载）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
        isForegroundStarted = true
    }

    // ✅ 把播放器状态同步给媒体会话（锁屏进度条与按钮状态的数据来源）
    private fun updateMediaSessionState() {
        val song = PlaybackQueue.currentSong
        val liveRadio = song?.isLiveRadio == true
        val state = when {
            !AudioPlayerManager.isPlaybackActive() -> PlaybackStateCompat.STATE_NONE
            AudioPlayerManager.isBuffering() -> PlaybackStateCompat.STATE_BUFFERING
            AudioPlayerManager.isPlaying() -> PlaybackStateCompat.STATE_PLAYING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val speed =
            if (state == PlaybackStateCompat.STATE_PLAYING) AudioPlayerManager.currentSpeed else 0f
        val actions = if (liveRadio) {
            PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_STOP
        } else {
            PLAYBACK_ACTIONS
        }
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(
                    state,
                    if (liveRadio) PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN
                    else AudioPlayerManager.getCurrentPosition(),
                    speed
                )
                .build()
        )
        // ✅ 同步元数据：锁屏/媒体卡片显示的歌曲标题与艺术家
        val title = song?.title ?: AudioPlayerManager.currentTitle ?: "音乐播放器"
        val artist = song?.artist ?: AudioPlayerManager.currentArtist ?: ""
        mediaSession.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                .putLong(
                    MediaMetadataCompat.METADATA_KEY_DURATION,
                    if (liveRadio) -1L else AudioPlayerManager.getDuration()
                )
                .build()
        )
    }

    // ✅ MediaStyle 通知：锁屏/下拉通知栏中的"简化播放界面"（标题 + 播放控制按钮）
    private fun buildNotification(): Notification {
        val song = PlaybackQueue.currentSong
        val title = song?.title ?: AudioPlayerManager.currentTitle ?: "音乐播放器"
        val artist = song?.artist ?: AudioPlayerManager.currentArtist ?: ""
        val playing = AudioPlayerManager.isPlaying()
        val liveRadio = song?.isLiveRadio == true
        val notificationText =
            if (liveRadio && radioInterrupted) "连接中断，点击播放重试" else artist

        // 点击通知主体回到播放器界面（已有实例则复用，避免重复创建）
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle(title)
            .setContentText(notificationText)
            .setContentIntent(contentIntent)
            .setDeleteIntent(servicePendingIntent(ACTION_STOP, 10))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        val playPauseAction = NotificationCompat.Action.Builder(
            if (playing) R.drawable.ic_pause else R.drawable.ic_play,
            if (playing) "暂停" else "播放",
            servicePendingIntent(ACTION_TOGGLE, 12)
        ).build()
        val style = androidx.media.app.NotificationCompat.MediaStyle()
            .setMediaSession(mediaSession.sessionToken)
        if (liveRadio) {
            // ✅ 直播流没有可跳转进度；通知栏只保留播放/暂停，避免显示无意义的上一首/下一首。
            builder.addAction(playPauseAction)
            style.setShowActionsInCompactView(0)
        } else {
            builder.addAction(
                R.drawable.ic_rewind,
                "上一首",
                servicePendingIntent(ACTION_PREVIOUS, 11)
            )
            builder.addAction(playPauseAction)
            builder.addAction(
                R.drawable.ic_fast_forward,
                "下一首",
                servicePendingIntent(ACTION_NEXT, 13)
            )
            style.setShowActionsInCompactView(0, 1, 2)
        }
        return builder.setStyle(style).build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun notifyNotification(notification: Notification) {
        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            )
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun removeNotificationAndStop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isForegroundStarted = false
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // ✅ 用户从"最近任务"划掉应用：停止播放并清理通知
        AudioPlayerManager.stop()
        removeNotificationAndStop()
    }

    override fun onDestroy() {
        AudioPlayerManager.removePlaybackListener(playerListener)
        mediaSession.isActive = false
        mediaSession.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
