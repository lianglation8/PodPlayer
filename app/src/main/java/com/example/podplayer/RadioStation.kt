package com.example.podplayer

import org.json.JSONObject
import java.util.Locale

// ✅ 网络电台模型：只保留播放与界面需要的 Radio Browser 字段。
//    streamUrl 优先使用 url_resolved（服务器给出的最终可播放地址）。
data class RadioStation(
    val uuid: String,
    val name: String,
    val streamUrl: String,
    val homepage: String = "",
    val faviconUrl: String = "",
    val tags: String = "",
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val language: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val isHls: Boolean = false,
    val clickCount: Int = 0,
    val geoLat: Double = 0.0,
    val geoLong: Double = 0.0
) {
    val locationText: String
        get() = listOf(country, state)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
            .ifBlank { countryCode.ifBlank { "地区未知" } }

    val keywordText: String
        get() = listOf(
            tags.ifBlank { "无标签" },
            language.ifBlank { "语言未知" },
            buildString {
                if (codec.isNotBlank()) append(codec)
                if (bitrate > 0) {
                    if (isNotEmpty()) append(' ')
                    append("${bitrate}kbps")
                }
                if (isHls) {
                    if (isNotEmpty()) append(" · ")
                    append("HLS 直播")
                }
            }.ifBlank { "网络直播" }
        ).joinToString(" · ")

    val playerSubtitle: String
        get() = listOf(locationText, language, tags)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")

    fun toJson(): JSONObject = JSONObject().apply {
        put("uuid", uuid)
        put("name", name)
        put("streamUrl", streamUrl)
        put("homepage", homepage)
        put("faviconUrl", faviconUrl)
        put("tags", tags)
        put("country", country)
        put("countryCode", countryCode)
        put("state", state)
        put("language", language)
        put("codec", codec)
        put("bitrate", bitrate)
        put("isHls", isHls)
        put("clickCount", clickCount)
        put("geoLat", geoLat)
        put("geoLong", geoLong)
    }

    companion object {
        fun fromJson(json: JSONObject): RadioStation? {
            val name = json.optString("name").trim()
            val streamUrl = json.optString("streamUrl").trim()
            if (name.isEmpty() || !streamUrl.startsWith("http")) return null
            return RadioStation(
                uuid = json.optString("uuid").ifBlank { streamUrl },
                name = name,
                streamUrl = streamUrl,
                homepage = json.optString("homepage"),
                faviconUrl = json.optString("faviconUrl"),
                tags = json.optString("tags"),
                country = json.optString("country"),
                countryCode = json.optString("countryCode"),
                state = json.optString("state"),
                language = json.optString("language"),
                codec = json.optString("codec").uppercase(Locale.US),
                bitrate = json.optInt("bitrate", 0),
                isHls = json.optBoolean("isHls", false),
                clickCount = json.optInt("clickCount", 0),
                geoLat = json.optDouble("geoLat", 0.0),
                geoLong = json.optDouble("geoLong", 0.0)
            )
        }
    }
}

data class RadioRuntimeState(
    val current: RadioStation? = null,
    val keyword: String = "",
    val history: List<RadioStation> = emptyList()
)
