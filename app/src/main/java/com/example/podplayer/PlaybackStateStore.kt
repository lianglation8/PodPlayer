package com.example.podplayer

import android.content.Context
import org.json.JSONArray

// ✅ 主界面播放队列快照的持久化（SharedPreferences，应用私有 XML 文件，与 PlaylistManager 同风格）：
// 修复"应用完全退出后重新进入，播放界面只显示上次播放那一首"的问题——
// 此前仅持久化最后一首歌（MainActivity.saveLastPlayedSong），完整列表只存在内存中，
// 进程被杀后即丢失。现把整个队列（全部歌曲 URI + 当前歌曲 URI + 播放顺序）落盘，
// 启动时按 URI 逐个重建 Song 恢复列表。
object PlaybackStateStore {

    private const val PREFS_NAME = "playback_queue_state"
    private const val KEY_QUEUE_URIS = "queue_uris"
    private const val KEY_CURRENT_URI = "current_uri"
    private const val KEY_ORDER_MODE = "order_mode"

    // 保存队列快照：uris 为全部歌曲的内容 URI；currentUri 为当前（上次）播放歌曲的 URI，可为 null
    fun save(context: Context, uris: List<String>, currentUri: String?, orderMode: Int) {
        val array = JSONArray()
        uris.forEach { array.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUEUE_URIS, array.toString())
            .putString(KEY_CURRENT_URI, currentUri)
            .putInt(KEY_ORDER_MODE, orderMode)
            .apply()
    }

    // 读取队列快照中的全部歌曲 URI（未保存过或 JSON 损坏时返回空列表，避免崩溃）
    fun loadQueueUris(context: Context): List<String> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUEUE_URIS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).map { array.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // 读取当前（上次）播放歌曲的 URI（可能为 null）
    fun loadCurrentUri(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT_URI, null)
    }

    // 读取播放顺序模式（与 PlaybackQueue.ORDER_* 对应，异常值回退顺序播放）
    fun loadOrderMode(context: Context): Int {
        val mode = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ORDER_MODE, PlaybackQueue.ORDER_SEQUENTIAL)
        return if (mode in 0..2) mode else PlaybackQueue.ORDER_SEQUENTIAL
    }

    // 清空队列快照（清空播放列表时调用）
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_QUEUE_URIS)
            .remove(KEY_CURRENT_URI)
            .remove(KEY_ORDER_MODE)
            .apply()
    }
}