package com.example.podplayer

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.MediaMetadata
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.PlaybackParameters
import com.google.android.exoplayer2.audio.AudioAttributes
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.log10
import kotlin.math.roundToInt


// ✅ 进程级单例：持有应用级（applicationContext）的 ExoPlayer 实例。
//    - 横竖屏切换 / Activity 重建时播放器不被销毁，播放连续不中断；
//    - MainActivity（界面）与 PlaybackService（锁屏/通知栏控制）共享同一个播放器。
//    使用前须先调用 init(context)（主线程调用、幂等）。
object AudioPlayerManager {

    private var appContext: Context? = null
    private var player: ExoPlayer? = null
    private var currentMediaItem: MediaItem? = null
    private var currentUri: Uri? = null
    // ✅ 支持多个监听者：界面层与 PlaybackService 各自注册，互不覆盖
    private val playbackListeners = CopyOnWriteArrayList<PlaybackListener>()
    // ✅ 记住当前倍速，播放新媒体时自动应用
    private var playbackSpeed: Float = 1.0f

    // ✅ 当前曲目元数据（通知栏/锁屏标题显示用）
    var currentTitle: String? = null
        private set
    var currentArtist: String? = null
        private set
    
    interface PlaybackListener {
        fun onProgressUpdate(position: Long, duration: Long)
        fun onPlaybackStateChanged(isPlaying: Boolean)
        fun onPlaybackCompleted()

        // ✅ 正在缓冲/重新连接网络流时回调，供电台页面显示断流状态
        fun onBufferingChanged(isBuffering: Boolean) {}

        // ✅ 播放出错（文件缺失、格式不受支持等）时回调，向用户给出明确提示
        fun onPlayerError(message: String) {}
    }
    
    /**
     * ✅ 初始化播放器（幂等，需在主线程调用）：使用 applicationContext，
     *    保证播放器生命周期独立于 Activity，横竖屏切换/界面重建时播放不中断。
     */
    fun init(context: Context) {
        if (player != null) return
        appContext = context.applicationContext
        initializePlayer()
    }
    
    private fun initializePlayer() {
        val context = appContext ?: return
        player = ExoPlayer.Builder(context).build().apply {
            // ✅ 熄屏（锁屏）期间保持 CPU 唤醒，避免系统休眠导致播放中断（需 WAKE_LOCK 权限）
            setWakeMode(C.WAKE_MODE_LOCAL)
            // ✅ 设置默认音频属性以生成本播放器的音频会话 id（audioSessionId），
            //    供 LoudnessEnhancer 挂载实现 >100% 的音量放大；
            //    handleAudioFocus=false 不改变既有焦点行为
            setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    notifyBufferingChanged(state == Player.STATE_BUFFERING)
                    when (state) {
                        Player.STATE_READY -> {
                            notifyPlaybackStateChanged(isPlaying)
                        }
                        Player.STATE_ENDED -> {
                            notifyPlaybackCompleted()
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    // ✅ 播放/暂停状态变化（prepare 完成、暂停、恢复）同步给界面与服务
                    notifyPlaybackStateChanged(isPlaying)
                }

                override fun onPlayerError(error: PlaybackException) {
                    // ✅ 此前播放错误被静默吞掉，表现为"无法播放、时间戳不走"；现在明确暴露原因
                    val isNetworkMedia = currentUri?.scheme?.startsWith("http") == true
                    val reason = if (isNetworkMedia) {
                        when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                                "无法连接网络服务器（网络不可用或连接被拒绝）"
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            PlaybackException.ERROR_CODE_TIMEOUT ->
                                "连接网络服务器超时"
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                                "网络服务器返回错误"
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                                "网络音频格式不受支持或音频流已损坏"
                            PlaybackException.ERROR_CODE_DECODING_FAILED,
                            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                                "设备无法解码该网络音频"
                            else ->
                                "网络音频中断或服务器无响应"
                        }
                    } else {
                        when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                            PlaybackException.ERROR_CODE_IO_UNSPECIFIED ->
                                "音频文件无法读取"
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                                "音频容器格式不受支持"
                            PlaybackException.ERROR_CODE_DECODING_FAILED,
                            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                                "设备缺少该格式的音频解码器（如 WMA）"
                            else ->
                                "播放出错"
                        }
                    }
                    notifyError("$reason（${error.errorCodeName}）")
                }
            })
        }
    }
    
    // ✅ 播放队列中的歌曲：自动携带标题/艺术家元数据（供锁屏与通知栏显示）；
    //    MediaItem.fromUri 同时支持 http/https 网络流与 content:// 本地文件
    fun play(song: Song) {
        val path = song.filePath ?: return
        playInternal(Uri.parse(path), song.title, song.artist)
    }

    fun play(url: String, title: String? = null, artist: String? = null) {
        playInternal(Uri.parse(url), title, artist)
    }

    fun playLocalFile(uri: Uri, title: String? = null, artist: String? = null) {
        playInternal(uri, title, artist)
    }

    private fun playInternal(uri: Uri, title: String?, artist: String?) {
        currentTitle = title
        currentArtist = artist
        currentUri = uri
        // ✅ 用局部变量，避免 apply 块内裸写 currentMediaItem 被解析为 ExoPlayer 的同名属性
        // （Player.getCurrentMediaItem() 在 prepare 前为 null，曾导致点击播放即 NPE 闪退）
        val metadata = MediaMetadata.Builder()
            .setDisplayTitle(title)
            .setTitle(title)
            .setArtist(artist)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
        currentMediaItem = mediaItem
        player?.apply {
            // ✅ 按当前播放顺序模式设置循环：单曲循环由播放器内部无缝实现
            //    （切歌逻辑见 PlaybackQueue.nextIndex）
            repeatMode =
                if (PlaybackQueue.orderMode == PlaybackQueue.ORDER_REPEAT_ONE) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_OFF
                }
            setMediaItem(mediaItem)
            prepare()
            // ✅ prepare之后应用当前倍速，避免被setMediaItem重置
            playbackParameters = PlaybackParameters(playbackSpeed)
            playWhenReady = true
        }
    }
    
    fun pause() {
        player?.pause()
    }
    
    fun resume() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
            // ✅ stop()/播完后再点播放：重新加载当前曲目。
            //    对电台而言，这也是流结束后的重新连接入口。
            val item = currentMediaItem ?: return
            p.setMediaItem(item)
            p.prepare()
            p.playbackParameters = PlaybackParameters(playbackSpeed)
            p.playWhenReady = true
        } else {
            p.play()
        }
    }
    
    fun stop() {
        player?.stop()
    }
    
    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
    }

    fun getCurrentPosition(): Long {
        return player?.currentPosition ?: 0L
    }
    
    fun getDuration(): Long {
        val duration = player?.duration ?: 0L
        // ✅ 未就绪时 ExoPlayer 返回 C.TIME_UNSET（极大负值），必须防护，否则进度条上限会异常
        return if (duration == C.TIME_UNSET || duration < 0) 0L else duration
    }
    
    fun setVolume(volume: Float) {
        // ✅ ExoPlayer 流内增益仅支持 0.0~1.0（超出会被静默钳制回 1.0，且不产生任何放大效果）；
        //    100% 以上的音量放大统一由 setBoostPercent（LoudnessEnhancer 会话增益）实现
        player?.volume = volume.coerceIn(0f, 1f)
    }

    // ---------- ✅ 音量放大（>100%）：LoudnessEnhancer 挂载在播放器音频会话上 ----------
    // 背景：ExoPlayer 的 player.volume 只支持 0.0~1.0（1.0 即原声 unity gain），
    // 此前 200%/300% 直接传 2.0f/3.0f 会被钳制为 1.0，表现为"调到 100% 后音量无法再增大"。
    // 真正的超量放大需要用音频特效（LoudnessEnhancer）在本播放器的音频会话上叠加增益。

    private var loudnessEnhancer: LoudnessEnhancer? = null

    // 当前音量放大倍数（100/200/300；100 表示无放大）
    private var boostPercent: Int = 100

    val currentBoostPercent: Int
        get() = boostPercent

    /**
     * ✅ 应用音量放大倍数（100~300）：
     *    - 100%：关闭软件增益（系统媒体音量恢复为唯一音量来源）；
     *    - >100%：在播放器音频会话上挂 LoudnessEnhancer 做软件增益
     *      （200% ≈ +6.0dB，300% ≈ +9.5dB，换算公式 20·log10(倍数) dB）。
     *    设备不支持（会话特效创建失败）时返回 false，调用方应回退到 100% 并提示。
     */
    fun setBoostPercent(percent: Int): Boolean {
        val target = percent.coerceIn(100, 300)
        if (target <= 100) {
            try {
                loudnessEnhancer?.enabled = false
            } catch (_: Exception) {
                // 特效已被系统释放/失效：忽略，状态仍按无放大记录
            }
            boostPercent = 100
            return true
        }
        val sessionId = player?.audioSessionId ?: return false
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return false
        val enhancer = loudnessEnhancer ?: try {
            LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
        } catch (_: Exception) {
            // 个别设备上会话特效创建失败（无效会话 id 等）
            return false
        }
        // 增益换算：放大倍数 ratio → 20·log10(ratio) dB → ×100 转毫贝（mB）
        val gainMb = (2000.0 * log10(target / 100.0)).roundToInt()
        return try {
            enhancer.setTargetGain(gainMb)
            enhancer.enabled = true
            boostPercent = target
            true
        } catch (_: Exception) {
            // 启用失败：释放并回退为不可用，由调用方决定降级行为
            try {
                enhancer.release()
            } catch (_: Exception) {
            }
            loudnessEnhancer = null
            false
        }
    }
    
    fun setPlaybackSpeed(speed: Float) {
        // ✅ 保存倍速，播放新歌曲时自动应用
        playbackSpeed = speed
        player?.playbackParameters = PlaybackParameters(speed)
    }

    // ✅ 多监听者注册/注销：界面层在 onCreate/onDestroy 注册与注销，
    //    PlaybackService 在 onCreate/onDestroy 注册与注销
    fun addPlaybackListener(listener: PlaybackListener) {
        playbackListeners.addIfAbsent(listener)
    }

    fun removePlaybackListener(listener: PlaybackListener) {
        playbackListeners.remove(listener)
    }

    // ---------- ✅ 供 PlaybackService（媒体会话/通知）读取的播放状态 ----------

    fun isPlaying(): Boolean = player?.isPlaying ?: false

    // 是否有"进行中"的播放内容（已加载且未停止/未出错）
    fun isPlaybackActive(): Boolean {
        val p = player ?: return false
        return currentMediaItem != null && p.playbackState != Player.STATE_IDLE
    }

    // 正在缓冲（加载中），用于锁屏媒体卡片的状态显示
    fun isBuffering(): Boolean = player?.playbackState == Player.STATE_BUFFERING

    val currentSpeed: Float
        get() = playbackSpeed

    // ---------- ✅ 内部事件分发工具 ----------

    private fun notifyPlaybackStateChanged(isPlaying: Boolean) {
        playbackListeners.forEach { it.onPlaybackStateChanged(isPlaying) }
    }

    private fun notifyPlaybackCompleted() {
        playbackListeners.forEach { it.onPlaybackCompleted() }
    }

    private fun notifyBufferingChanged(isBuffering: Boolean) {
        playbackListeners.forEach { it.onBufferingChanged(isBuffering) }
    }

    private fun notifyError(message: String) {
        playbackListeners.forEach { it.onPlayerError(message) }
    }
}
