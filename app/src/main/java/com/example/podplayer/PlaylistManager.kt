package com.example.podplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// ✅ 播放列表（用户自建歌单）数据模型：
// id 唯一标识；name 列表名称；songUris 该列表内音乐文件的 URI 字符串
data class Playlist(
    val id: Long,
    var name: String,
    val songUris: MutableList<String> = mutableListOf()
)

// ✅ 播放列表持久化管理（SharedPreferences + JSON，应用私有存储，与 AppSettings 同风格）：
// 存储结构：[{"id":...,"name":"...","uris":["content://..."]}, ...]
object PlaylistManager {

    private const val PREFS_NAME = "playlists"
    private const val KEY_PLAYLISTS_JSON = "playlists_json"

    // 读取全部播放列表（未创建过或 JSON 损坏时回退为空列表，避免崩溃）
    fun load(context: Context): MutableList<Playlist> {
        val result = mutableListOf<Playlist>()
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PLAYLISTS_JSON, null) ?: return result
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val uris = mutableListOf<String>()
                val uriArray = obj.optJSONArray("uris")
                if (uriArray != null) {
                    for (j in 0 until uriArray.length()) uris.add(uriArray.getString(j))
                }
                result.add(Playlist(obj.getLong("id"), obj.getString("name"), uris))
            }
        } catch (_: Exception) {
            // 解析失败按空列表处理
        }
        return result
    }

    // 保存全部播放列表
    fun save(context: Context, playlists: List<Playlist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val obj = JSONObject()
            obj.put("id", playlist.id)
            obj.put("name", playlist.name)
            val uriArray = JSONArray()
            playlist.songUris.forEach { uriArray.put(it) }
            obj.put("uris", uriArray)
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PLAYLISTS_JSON, array.toString())
            .apply()
    }

    // 新增播放列表（返回新建的对象）
    fun addPlaylist(context: Context, name: String): Playlist {
        val playlists = load(context)
        val playlist = Playlist(System.currentTimeMillis(), name)
        playlists.add(playlist)
        save(context, playlists)
        return playlist
    }

    // 删除播放列表
    fun deletePlaylist(context: Context, playlistId: Long) {
        val playlists = load(context)
        playlists.removeAll { it.id == playlistId }
        save(context, playlists)
    }

    // 向指定播放列表追加歌曲（按 URI 去重），返回实际新增数量
    fun addSongsToPlaylist(context: Context, playlistId: Long, uris: List<String>): Int {
        val playlists = load(context)
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return 0
        var added = 0
        uris.forEach { uri ->
            if (uri !in playlist.songUris) {
                playlist.songUris.add(uri)
                added++
            }
        }
        if (added > 0) save(context, playlists)
        return added
    }

    // 从播放列表移除指定位置的歌曲
    fun removeSongAt(context: Context, playlistId: Long, index: Int): Boolean {
        val playlists = load(context)
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return false
        if (index !in playlist.songUris.indices) return false
        playlist.songUris.removeAt(index)
        save(context, playlists)
        return true
    }
}