package com.example.podplayer

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

// ✅ MVBOX 作品空间中的一条可播放作品（与 Windows 版 MvboxTrack 对应）：
//    mediaUrl 为音频直链（交给 ExoPlayer 直接播放），pageUrl 为作品网页地址。
data class MvboxTrack(
    val userId: String,
    val opusId: Long,
    val songName: String,
    val albumName: String,
    val mediaUrl: String,
    val pageUrl: String,
    val visitTotal: Int
) {
    // 列表副标题：专辑名 · 播放次数（缺失的字段自动跳过）
    val subtitle: String
        get() = listOf(albumName, if (visitTotal > 0) "${visitTotal} 次播放" else "")
            .filter { it.isNotBlank() }
            .joinToString(" · ")
}

// ✅ 一页解析结果：曲目列表 + 服务端分页信息
data class MvboxPage(
    val tracks: List<MvboxTrack>,
    val currentPage: Int,
    val totalPages: Int,
    val totalRecords: Int
)

// ✅ “网站”功能的解析服务（移植自 Windows 版 MvboxWebService）。
//    仅支持 MVBOX 作品空间地址 space.mvbox.cn/{用户ID}/{fc|yc|bz}/，
//    曲目来自分页接口 OpusCtl/related.htm（返回 JSON），而不是通用网页抓取。
object MvboxWebService {
    data class SpaceUrl(val userId: String, val opusType: String)

    const val OPUS_TYPE_FC = "fc" // 翻唱
    const val OPUS_TYPE_YC = "yc" // 原创
    const val OPUS_TYPE_BZ = "bz" // 伴奏
    private val SUPPORTED_OPUS_TYPES = setOf(OPUS_TYPE_FC, OPUS_TYPE_YC, OPUS_TYPE_BZ)
    private const val BASE_HOST = "space.mvbox.cn"
    private const val DEFAULT_UPLOAD_DOMAIN = "https://chuangshicdn.data.mvbox.cn/"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 25_000

    // ✅ 解析用户输入的作品空间地址；格式不符合要求时返回 null（界面据此提示）。
    //    允许省略协议头（自动补 https://），主机名与作品类型不区分大小写。
    fun parseSpaceUrl(input: String?): SpaceUrl? {
        if (input.isNullOrBlank()) return null
        var candidate = input.trim()
        if (!candidate.contains("://")) candidate = "https://$candidate"
        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return null
        }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host != BASE_HOST && host != "www.$BASE_HOST") return null
        val segments = uri.path?.split('/')?.filter { it.isNotEmpty() } ?: return null
        // 作品空间地址只允许 /{用户ID}/{fc|yc|bz}/，拒绝尾部夹带其他路径。
        if (segments.size != 2) return null
        val userId = segments[0]
        val opusType = segments[1].lowercase(Locale.ROOT)
        if (userId.isEmpty() || !userId.all { it in '0'..'9' }) return null
        if (opusType !in SUPPORTED_OPUS_TYPES) return null
        return SpaceUrl(userId, opusType)
    }

    // ✅ 规范化地址（用于收藏去重与回显）：统一为 https://space.mvbox.cn/{用户ID}/{类型}/
    fun canonicalUrl(input: String): String? {
        val space = parseSpaceUrl(input) ?: return null
        return "https://$BASE_HOST/${space.userId}/${space.opusType}/"
    }

    // ✅ 获取指定页的作品列表（阻塞网络调用，须在后台线程执行）。
    //    currentPage 从 1 开始；返回服务端修正后的页码与总页数。
    fun getPage(userId: String, opusType: String, currentPage: Int): MvboxPage {
        require(userId.isNotEmpty() && userId.all { it in '0'..'9' }) { "MVBOX 用户编号格式不正确" }
        require(opusType in SUPPORTED_OPUS_TYPES) { "不支持的 MVBOX 作品类型" }
        require(currentPage >= 1) { "页码必须从 1 开始" }

        val requestUrl = "https://$BASE_HOST/OpusCtl/related.htm" +
            "?userId=${encode(userId)}&opusType=${encode(opusType)}&curPage=$currentPage"
        val body = requestText(requestUrl)
        return parsePage(body, userId, opusType, currentPage)
    }

    // ✅ JSON → MvboxPage。接口结构：modelMap.opusInfoList（曲目数组）、
    //    modelMap.curPage（当前页）、modelMap.pageNumber（总页数）、modelMap.recordNumber（总记录数）；
    //    曲目字段：userId、opus_id、opus_name、album_name、file_url、upload_domain、visitTotal。
    fun parsePage(body: String, userId: String, opusType: String, requestedPage: Int): MvboxPage {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw IOException("MVBOX 返回的数据不是有效的 JSON", e)
        }
        val modelMap = root.optJSONObject("modelMap")
            ?: throw IOException("MVBOX 返回的数据中没有曲目列表")
        val array = modelMap.optJSONArray("opusInfoList")
            ?: throw IOException("MVBOX 返回的数据中没有曲目列表")

        val tracks = ArrayList<MvboxTrack>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val opusId = item.optLong("opus_id", 0L)
            val fileUrl = item.optString("file_url").trim()
            // 没有作品编号或音频地址的记录无法播放，直接跳过
            if (opusId <= 0 || fileUrl.isEmpty()) continue
            val trackUserId = item.optLong("userId", 0L).takeIf { it > 0 }?.toString() ?: userId
            tracks += MvboxTrack(
                userId = trackUserId,
                opusId = opusId,
                songName = item.optString("opus_name").trim().ifEmpty { "作品 $opusId" },
                albumName = item.optString("album_name").trim().ifEmpty { "未知专辑" },
                mediaUrl = buildMediaUrl(item.optString("upload_domain"), fileUrl),
                pageUrl = "https://$BASE_HOST/$trackUserId/$opusType/$opusId.html",
                visitTotal = item.optInt("visitTotal", 0)
            )
        }

        return MvboxPage(
            tracks = tracks,
            currentPage = modelMap.optInt("curPage", 0).takeIf { it > 0 } ?: requestedPage,
            totalPages = maxOf(1, modelMap.optInt("pageNumber", 0)),
            totalRecords = maxOf(0, modelMap.optInt("recordNumber", 0))
        )
    }

    // ✅ 计算音频直链：file_url 已是绝对地址时直接使用（http 升级为 https）；
    //    相对地址拼接到 upload_domain（缺省为 MVBOX 创世 CDN 域名）。
    fun buildMediaUrl(uploadDomain: String?, fileUrl: String): String {
        val trimmed = fileUrl.trim()
        if (trimmed.isEmpty()) return ""

        // 协议相对地址（//host/path）：按 https 补全协议头
        if (trimmed.startsWith("//")) {
            return try {
                normalizeScheme(URI("https:$trimmed"))
            } catch (_: Exception) {
                "https:$trimmed"
            }
        }

        val absolute = try {
            URI(trimmed)
        } catch (_: Exception) {
            null
        }
        if (absolute?.isAbsolute == true) return normalizeScheme(absolute)

        val baseText = uploadDomain?.trim().orEmpty().ifEmpty { DEFAULT_UPLOAD_DOMAIN }
        val base = try {
            URI(baseText).takeIf { it.isAbsolute }
        } catch (_: Exception) {
            null
        } ?: URI(DEFAULT_UPLOAD_DOMAIN)

        val resolved = try {
            base.resolve(trimmed)
        } catch (_: Exception) {
            null
        }
        // 兜底：按字符串拼接（基址去掉末尾斜杠 + 相对路径去掉开头斜杠）
        val result = resolved ?: URI(base.toString().trimEnd('/') + "/" + trimmed.trimStart('/'))
        return normalizeScheme(result)
    }

    // ✅ http → https（与 Windows 版 ForceHttps 一致），并把协议名统一为小写
    private fun normalizeScheme(uri: URI): String {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return uri.toString()
        val target = if (scheme == "http") "https" else scheme
        return try {
            URI(target, uri.authority, uri.path, uri.query, uri.fragment).toString()
        } catch (_: Exception) {
            uri.toString()
        }
    }

    private fun requestText(urlString: String): String {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "https://$BASE_HOST/")
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("MVBOX 服务器返回错误码 $code")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
