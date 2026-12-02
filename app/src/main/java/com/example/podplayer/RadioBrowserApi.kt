package com.example.podplayer

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

// ✅ Radio Browser 无需 API Key。公开服务由多个镜像组成，因此先查询服务器列表，
//    并保留常用镜像作为回退，避免某个固定地址失效后整个电台功能不可用。
object RadioBrowserApi {
    private const val USER_AGENT = "PodPlayer/1.0 (com.example.podplayer)"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val CACHE_TTL_MS = 3 * 60 * 1000L

    private val fallbackServers = listOf(
        "https://de1.api.radio-browser.info",
        "https://de2.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info"
    )
    // ✅ Radio Browser 标签以英文为主；中文关键词额外映射到常见英文标签/语言名。
    private val keywordAliases = listOf(
        "粤语" to "cantonese",
        "广东话" to "cantonese",
        "普通话" to "mandarin",
        "华语" to "chinese",
        "中文" to "chinese",
        "新闻" to "news",
        "谈话" to "talk",
        "脱口秀" to "talk",
        "爵士" to "jazz",
        "古典" to "classical",
        "流行" to "pop",
        "摇滚" to "rock",
        "电子" to "electronic",
        "音乐" to "music",
        "英语" to "english",
        "日语" to "japanese",
        "韩语" to "korean",
        "法语" to "french",
        "德语" to "german",
        "西班牙语" to "spanish",
        "香港" to "hong kong",
        "台湾" to "taiwan"
    )

    @Volatile
    private var workingServer: String? = null
    private val cache = mutableMapOf<String, CachedStations>()

    private data class CachedStations(
        val savedAt: Long,
        val stations: List<RadioStation>
    )

    private data class StationQuery(
        val name: String = "",
        val tag: String = "",
        val language: String = "",
        val countryCode: String = "",
        val state: String = "",
        val latitude: Double? = null,
        val longitude: Double? = null,
        val distanceKm: Int? = null,
        val order: String = "clickcount",
        val limit: Int = 40
    )

    // ✅ 关键词同时匹配电台名称与标签；结果按 stationuuid 去重。
    fun searchKeyword(keyword: String): List<RadioStation> {
        val clean = keyword.trim()
        if (clean.isEmpty()) return emptyList()
        val variants = keywordVariants(clean)
        val stations = mutableListOf<RadioStation>()
        for (variant in variants) {
            stations += query(StationQuery(name = variant, limit = 30))
            stations += query(StationQuery(tag = variant, limit = 40))
        }
        return stations.distinctBy { it.uuid }
            .sortedByDescending { it.clickCount }
    }

    // ✅ 收藏偏好优先搜索标签，再以名称作为兜底。
    fun searchPreference(term: String): List<RadioStation> {
        val clean = term.trim()
        if (clean.isEmpty()) return emptyList()
        val variants = keywordVariants(clean)
        val byTag = variants.flatMap { query(StationQuery(tag = it, limit = 60)) }
            .distinctBy { it.uuid }
        if (byTag.size >= 8) return byTag
        val byName = variants.flatMap { query(StationQuery(name = it, limit = 40)) }
        return (byTag + byName).distinctBy { it.uuid }
    }

    fun searchNearby(
        latitude: Double,
        longitude: Double,
        distanceKm: Int
    ): List<RadioStation> {
        return query(
            StationQuery(
                latitude = latitude,
                longitude = longitude,
                distanceKm = distanceKm,
                order = "clickcount",
                limit = 60
            )
        )
    }

    fun searchRegion(
        countryCode: String,
        state: String,
        language: String = "",
        limit: Int = 50
    ): List<RadioStation> {
        return query(
            StationQuery(
                countryCode = countryCode,
                state = state,
                language = language,
                limit = limit
            )
        )
    }

    fun searchCountry(
        countryCode: String,
        language: String = "",
        limit: Int = 60
    ): List<RadioStation> {
        return query(
            StationQuery(
                countryCode = countryCode,
                language = language,
                limit = limit
            )
        )
    }

    fun randomStations(keyword: String = ""): List<RadioStation> {
        val clean = keyword.trim()
        val results = if (clean.isEmpty()) {
            query(StationQuery(order = "random", limit = 60))
        } else {
            query(StationQuery(tag = clean, order = "random", limit = 60))
                .ifEmpty { query(StationQuery(name = clean, order = "random", limit = 60)) }
        }
        return results.shuffled()
    }

    private fun query(request: StationQuery): List<RadioStation> {
        val path = buildSearchPath(request)
        synchronized(cache) {
            cache[path]?.takeIf { System.currentTimeMillis() - it.savedAt < CACHE_TTL_MS }
                ?.let { return it.stations }
        }

        var lastError: Exception? = null
        for (baseUrl in serverCandidates()) {
            try {
                val array = requestJsonArray("$baseUrl$path")
                val stations = (0 until array.length())
                    .mapNotNull { index -> array.optJSONObject(index)?.toStation() }
                    .filter { it.streamUrl.startsWith("http://") || it.streamUrl.startsWith("https://") }
                    .distinctBy { it.uuid }
                workingServer = baseUrl
                synchronized(cache) {
                    cache[path] = CachedStations(System.currentTimeMillis(), stations)
                }
                return stations
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IOException(lastError?.message ?: "无法连接电台目录服务器")
    }

    private fun buildSearchPath(request: StationQuery): String {
        val params = linkedMapOf(
            "hidebroken" to "true",
            "order" to request.order,
            "reverse" to if (request.order == "random") "false" else "true",
            "limit" to request.limit.coerceIn(1, 100).toString()
        )
        if (request.name.isNotBlank()) params["name"] = request.name
        if (request.tag.isNotBlank()) params["tag"] = request.tag
        if (request.language.isNotBlank()) params["language"] = request.language
        if (request.countryCode.isNotBlank()) params["countrycode"] = request.countryCode
        if (request.state.isNotBlank()) {
            params["state"] = request.state
            params["stateExact"] = "true"
        }
        request.latitude?.let { params["geo_lat"] = it.toString() }
        request.longitude?.let { params["geo_long"] = it.toString() }
        request.distanceKm?.let { params["geo_distance"] = it.toString() }
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        return "/json/stations/search?$query"
    }

    private fun serverCandidates(): List<String> {
        workingServer?.let { return listOf(it) + fallbackServers.filterNot { fallback -> fallback == it } }
        val discovered = mutableListOf<String>()
        for (discoveryUrl in listOf(
            "https://all.api.radio-browser.info/json/servers",
            "https://de1.api.radio-browser.info/json/servers"
        )) {
            try {
                val array = requestJsonArray(discoveryUrl)
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val name = item.optString("name").trim().trimEnd('/')
                    if (name.isBlank()) continue
                    discovered += if (name.startsWith("http")) name else "https://$name"
                }
            } catch (_: Exception) {
                // 尝试下一个发现入口，最终仍可使用内置镜像回退。
            }
        }
        return (discovered + fallbackServers).distinct()
    }

    private fun requestJsonArray(urlString: String): JSONArray {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("电台服务器返回错误码 $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONArray(body)
        } finally {
            connection?.disconnect()
        }
    }

    private fun JSONObject.toStation(): RadioStation? {
        val name = optString("name").trim()
        val url = optString("url_resolved").trim().ifBlank {
            optString("url").trim()
        }
        if (name.isEmpty() || !url.startsWith("http")) return null
        // ✅ ssl_error 非 0 表示 SSL 检查失败，直接播放会得到证书/握手错误。
        if (optInt("ssl_error", 0) != 0) return null
        return RadioStation(
            uuid = optString("stationuuid").ifBlank { url },
            name = name,
            streamUrl = url,
            homepage = optString("homepage"),
            faviconUrl = optString("favicon"),
            tags = optString("tags"),
            country = optString("country"),
            countryCode = optString("countrycode").uppercase(Locale.ROOT),
            state = optString("state"),
            language = optString("language"),
            codec = optString("codec").uppercase(Locale.ROOT),
            bitrate = optInt("bitrate", 0),
            isHls = optInt("hls", 0) == 1,
            clickCount = optInt("clickcount", 0),
            geoLat = optDouble("geo_lat", 0.0),
            geoLong = optDouble("geo_long", 0.0)
        )
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun keywordVariants(keyword: String): List<String> {
        val aliases = keywordAliases
            .filter { (chinese, _) -> keyword.contains(chinese, ignoreCase = true) }
            .map { it.second }
        return (listOf(keyword) + aliases).distinct().take(4)
    }
}
