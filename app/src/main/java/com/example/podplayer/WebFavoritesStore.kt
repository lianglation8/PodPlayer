package com.example.podplayer

import android.content.Context
import org.json.JSONArray
import java.io.File

// ✅ “网站”页收藏的作品空间地址：保存为应用私有目录下的 JSON 文件
//    （filesDir/web_favorites.json，与电台收藏 RadioFavoritesStore 同一风格）。
//    另用 SharedPreferences 记住上次输入的网址，重新打开应用时回填到地址框（不自动解析）。
object WebFavoritesStore {
    private const val FILE_NAME = "web_favorites.json"
    private const val PREFS_NAME = "web_state"
    private const val KEY_LAST_URL = "last_url"
    private const val MAX_FAVORITES = 50

    @Synchronized
    fun load(context: Context): List<String> {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            (0 until array.length())
                .mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, urls: List<String>) {
        val array = JSONArray()
        urls.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_FAVORITES)
            .forEach { array.put(it) }
        File(context.filesDir, FILE_NAME).writeText(array.toString())
    }

    fun isFavorite(context: Context, url: String): Boolean =
        load(context).any { it == url.trim() }

    @Synchronized
    fun update(context: Context, oldUrl: String, newUrl: String): Boolean {
        val favorites = load(context)
        val oldKey = oldUrl.trim()
        val newKey = newUrl.trim()
        if (favorites.none { it == oldKey }) return false
        val updated = mutableListOf<String>()
        favorites.forEach { current ->
            if (current == oldKey) updated += newKey else updated += current
        }
        save(context, updated)
        return true
    }

    @Synchronized
    fun remove(context: Context, url: String): Boolean {
        val key = url.trim()
        val favorites = load(context)
        val updated = favorites.filterNot { it == key }
        if (updated.size == favorites.size) return false
        save(context, updated)
        return true
    }

    // ✅ 切换收藏状态，返回切换后的状态（true = 已收藏）
    @Synchronized
    fun toggle(context: Context, url: String): Boolean {
        val key = url.trim()
        val favorites = load(context)
        val existing = favorites.any { it == key }
        val updated = if (existing) {
            favorites.filterNot { it == key }
        } else {
            listOf(key) + favorites
        }
        save(context, updated)
        return !existing
    }

    fun saveLastUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_URL, url.trim())
            .apply()
    }

    fun loadLastUrl(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_URL, "") ?: ""
}
