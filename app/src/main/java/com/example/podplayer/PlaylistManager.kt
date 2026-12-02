package com.example.podplayer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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

    // ✅ 文件体检：检查一批歌曲 URI 对应的文件是否仍可访问（列表展示后的后台核对用）：
    //    向 ContentProvider 查询该 URI 是否仍有记录——文件在手机上被手动删除后，
    //    MediaStore / 文档提供器的查询会返回空游标或 null；授权失效会抛 SecurityException，
    //    均视为"已不存在"。查询是 IO 操作，应在后台线程调用。
    //    仅检查本地来源（content://、file://）；网络流等其它 scheme 不在检查范围。
    fun findMissingUris(context: Context, uris: List<String>): List<String> {
        val missing = mutableListOf<String>()
        for (uriString in uris) {
            if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) continue
            val exists = try {
                val cursor = context.contentResolver.query(
                    Uri.parse(uriString),
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null, null, null
                )
                cursor?.use { it.moveToFirst() } ?: false
            } catch (_: Exception) {
                false
            }
            if (!exists) missing.add(uriString)
        }
        return missing
    }

    // ✅ 批量移除播放列表中指定 URI 的歌曲（多选"移除所选"用），返回实际移除数量：
    //    一次 load/save，避免逐条 removeSongAt 反复读写持久化
    fun removeSongsByUris(context: Context, playlistId: Long, uris: Set<String>): Int {
        if (uris.isEmpty()) return 0
        val playlists = load(context)
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return 0
        var removed = 0
        val iterator = playlist.songUris.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() in uris) {
                iterator.remove()
                removed++
            }
        }
        if (removed > 0) save(context, playlists)
        return removed
    }
}