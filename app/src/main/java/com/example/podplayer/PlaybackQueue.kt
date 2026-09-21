package com.example.podplayer

import android.os.Handler
import android.os.Looper

// ✅ 播放队列（进程级单例）：MainActivity 与 PlaybackService 共享的"歌单快照 + 当前位置 + 播放顺序"。
//    - MainActivity 在开始播放 / 添加歌曲 / 删除歌曲 / 切换播放顺序时把状态镜像到这里；
//    - PlaybackService（锁屏 / 通知栏 / 耳机控制）据此实现"上一首 / 下一首 / 播完自动切歌"，
//      即使界面已退出前台甚至销毁也能正确工作。
object PlaybackQueue {

    // 播放顺序模式（与 MainActivity.playOrderMode 一一对应）
    const val ORDER_SEQUENTIAL = 0 // 顺序播放（播完整个列表自动停止）
    const val ORDER_REPEAT_ONE = 1 // 单曲循环
    const val ORDER_SHUFFLE = 2    // 乱序播放

    @Volatile
    var songs: List<Song> = emptyList()
        private set

    @Volatile
    var currentIndex: Int = -1
        private set

    @Volatile
    var orderMode: Int = ORDER_SEQUENTIAL
        private set

    // ✅ 当前曲目变化回调（保证在主线程回调）：MainActivity 注册，
    //    用于在锁屏/通知栏切歌后同步列表高亮、标题等界面状态
    var onPositionChanged: ((Int) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    val currentSong: Song?
        get() = songs.getOrNull(currentIndex)

    // MainActivity 开始播放某首歌：提交完整队列快照
    fun submit(list: List<Song>, index: Int, mode: Int) {
        songs = list
        currentIndex = index
        orderMode = mode
    }

    // 歌单内容变化（添加歌曲）时同步快照（保持当前位置不变）
    fun syncSongs(list: List<Song>) {
        songs = list
    }

    // 移除指定位置的歌曲并修正当前位置
    // （与 MainActivity.removeSong 的索引调整逻辑保持一致）
    fun removeAt(position: Int) {
        if (position !in songs.indices) return
        val mutable = songs.toMutableList()
        mutable.removeAt(position)
        songs = mutable
        currentIndex = when {
            songs.isEmpty() -> -1
            position < currentIndex -> currentIndex - 1
            position == currentIndex -> -1
            else -> currentIndex
        }
    }

    // 清空队列（清空播放列表时调用）
    fun clear() {
        songs = emptyList()
        currentIndex = -1
    }

    // 切换播放顺序模式
    fun setOrderMode(mode: Int) {
        orderMode = mode
    }

    // ✅ 切换到指定位置并通知界面（主线程回调）
    fun applyPosition(index: Int) {
        currentIndex = index
        onPositionChanged?.let { callback ->
            mainHandler.post { callback(index) }
        }
    }

    // ✅ 计算下一首的索引（无歌可放返回 -1）。
    //    auto = true 表示"播完自动切歌"：顺序模式播到列表末尾返回 -1（停止）；
    //    auto = false 表示用户手动点"下一首"：顺序/单曲循环都循环回绕到列表开头。
    fun nextIndex(auto: Boolean): Int {
        if (songs.isEmpty()) return -1
        if (currentIndex == -1) return 0
        return when (orderMode) {
            ORDER_REPEAT_ONE -> if (auto) currentIndex else (currentIndex + 1) % songs.size
            ORDER_SHUFFLE -> randomOtherIndex()
            else ->
                if (auto) {
                    val next = currentIndex + 1
                    if (next < songs.size) next else -1
                } else {
                    (currentIndex + 1) % songs.size
                }
        }
    }

    // ✅ 计算上一首的索引（手动操作：顺序/单曲循环回绕，乱序随机换一首）
    fun previousIndex(): Int {
        if (songs.isEmpty()) return -1
        if (currentIndex == -1) return 0
        return if (orderMode == ORDER_SHUFFLE) {
            randomOtherIndex()
        } else {
            (currentIndex - 1 + songs.size) % songs.size
        }
    }

    private fun randomOtherIndex(): Int {
        if (songs.size <= 1) return 0
        var index = songs.indices.random()
        while (index == currentIndex) {
            index = songs.indices.random()
        }
        return index
    }
}