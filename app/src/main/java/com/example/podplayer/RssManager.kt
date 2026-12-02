package com.example.podplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// ✅ RSS 订阅源数据模型：
// id 唯一标识；name RSS 名称；url RSS 订阅地址
data class RssSource(
    val id: Long,
    val name: String,
    val url: String
)

// ✅ RSS 订阅持久化管理（SharedPreferences + JSON，应用私有存储，与 PlaylistManager 同风格）：
// 存储结构：[{"id":...,"name":"...","url":"https://..."}, ...]
object RssManager {

    private const val PREFS_NAME = "rss_sources"
    private const val KEY_RSS_JSON = "rss_json"

    // 读取全部 RSS 订阅（未创建过或 JSON 损坏时回退为空列表，避免崩溃）
    fun load(context: Context): MutableList<RssSource> {
        val result = mutableListOf<RssSource>()
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RSS_JSON, null) ?: return result
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result.add(RssSource(obj.getLong("id"), obj.getString("name"), obj.getString("url")))
            }
        } catch (_: Exception) {
            // 解析失败按空列表处理
        }
        return result
    }

    // 保存全部 RSS 订阅
    fun save(context: Context, sources: List<RssSource>) {
        val array = JSONArray()
        sources.forEach { source ->
            val obj = JSONObject()
            obj.put("id", source.id)
            obj.put("name", source.name)
            obj.put("url", source.url)
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RSS_JSON, array.toString())
            .apply()
    }

    // 新增 RSS 订阅（返回新建的对象）
    fun addRss(context: Context, name: String, url: String): RssSource {
        val sources = load(context)
        val source = RssSource(System.currentTimeMillis(), name, url)
        sources.add(source)
        save(context, sources)
        return source
    }

    // 删除 RSS 订阅
    fun deleteRss(context: Context, rssId: Long) {
        val sources = load(context)
        sources.removeAll { it.id == rssId }
        save(context, sources)
    }

    // ✅ 编辑 RSS 订阅（按 id 更新名称与地址；id 保持不变，不影响既有引用与列表顺序）
    fun updateRss(context: Context, rssId: Long, newName: String, newUrl: String) {
        val sources = load(context)
        val index = sources.indexOfFirst { it.id == rssId }
        if (index >= 0) {
            sources[index] = sources[index].copy(name = newName, url = newUrl)
            save(context, sources)
        }
    }
}