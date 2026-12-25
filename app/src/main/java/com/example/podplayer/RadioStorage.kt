package com.example.podplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

// ✅ 收藏电台直接保存为应用私有目录下的 JSON 文件（filesDir/radio_favorites.json）。
//    与 SharedPreferences 相比，完整电台对象更易检查、备份和后续扩展。
object RadioFavoritesStore {
    private const val FILE_NAME = "radio_favorites.json"

    @Synchronized
    fun load(context: Context): List<RadioStation> {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(RadioStation::fromJson)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, stations: List<RadioStation>) {
        val array = JSONArray()
        stations.distinctBy { it.uuid }.forEach { array.put(it.toJson()) }
        File(context.filesDir, FILE_NAME).writeText(array.toString())
    }

    fun isFavorite(context: Context, station: RadioStation): Boolean =
        load(context).any { it.uuid == station.uuid }

    @Synchronized
    fun update(context: Context, station: RadioStation): Boolean {
        val stations = load(context)
        val index = stations.indexOfFirst { it.uuid == station.uuid }
        if (index == -1) return false
        val updated = stations.toMutableList()
        updated[index] = station
        save(context, updated)
        return true
    }

    @Synchronized
    fun remove(context: Context, uuid: String): Boolean {
        val stations = load(context)
        val updated = stations.filterNot { it.uuid == uuid }
        if (updated.size == stations.size) return false
        save(context, updated)
        return true
    }

    @Synchronized
    fun toggle(context: Context, station: RadioStation): Boolean {
        val stations = load(context)
        val existing = stations.any { it.uuid == station.uuid }
        val updated = if (existing) {
            stations.filterNot { it.uuid == station.uuid }
        } else {
            stations + station
        }
        save(context, updated)
        return !existing
    }

    // ✅ 收藏电台的语言/标签形成搜索偏好；出现次数越高，随机搜索时越容易选中。
    fun preferenceTerms(context: Context): List<Pair<String, Int>> {
        val counts = mutableMapOf<String, Int>()
        load(context).forEach { station ->
            val languages = station.language.split(',', ';', '|')
                .map { it.trim() }
                .filter { it.length >= 2 && !it.equals("music", ignoreCase = true) }
            val tags = station.tags.split(',', ';', '|')
                .map { it.trim() }
                .filter { it.length >= 2 && !it.equals("music", ignoreCase = true) }
            // 语言比普通标签更能代表用户偏好（如 Cantonese/粤语），给予更高权重。
            languages.forEach { addPreference(counts, it, 3) }
            tags.forEach { addPreference(counts, it, 1) }
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key to it.value }
    }

    private fun addPreference(counts: MutableMap<String, Int>, term: String, weight: Int) {
        val key = term.lowercase(Locale.ROOT)
        counts[key] = (counts[key] ?: 0) + weight
    }
}

// ✅ 电台播放状态保存为 radio_state.json：当前电台、触发关键词和最近收听历史。
//    这样 Activity 重建后仍能恢复完整电台信息，同时不占用本地音乐队列快照。
object RadioRuntimeStore {
    private const val FILE_NAME = "radio_state.json"
    private const val MAX_HISTORY = 30

    @Synchronized
    fun load(context: Context): RadioRuntimeState {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return RadioRuntimeState()
            val root = JSONObject(file.readText())
            val current = root.optJSONObject("current")?.let(RadioStation::fromJson)
            val historyArray = root.optJSONArray("history") ?: JSONArray()
            val history = (0 until historyArray.length())
                .mapNotNull { index ->
                    historyArray.optJSONObject(index)?.let(RadioStation::fromJson)
                }
                .distinctBy { it.uuid }
                .take(MAX_HISTORY)
            RadioRuntimeState(
                current = current,
                keyword = root.optString("keyword"),
                history = history
            )
        } catch (_: Exception) {
            RadioRuntimeState()
        }
    }

    @Synchronized
    fun save(context: Context, state: RadioRuntimeState) {
        val historyArray = JSONArray()
        state.history.distinctBy { it.uuid }
            .take(MAX_HISTORY)
            .forEach { historyArray.put(it.toJson()) }
        val root = JSONObject().apply {
            state.current?.let { put("current", it.toJson()) }
            put("keyword", state.keyword)
            put("history", historyArray)
        }
        File(context.filesDir, FILE_NAME).writeText(root.toString())
    }
}
