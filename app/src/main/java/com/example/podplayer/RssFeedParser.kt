package com.example.podplayer

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// ✅ 播客单集数据模型（来自 RSS feed 的 <item>）：
// title 节目标题；audioUrl 音频流地址（enclosure，ExoPlayer 直接播放）；
// pubDateText 展示用发布日期；durationText 展示用时长；durationMillis 时长毫秒
// （feed 未提供时为 0，由播放器加载后实测）；summary 纯文本简介；
// publishedAtMillis 可排序的发布时间戳（无法解析时为 0）
data class PodcastEpisode(
    val title: String,
    val audioUrl: String,
    val pubDateText: String,
    val durationText: String,
    val durationMillis: Int,
    val summary: String,
    val publishedAtMillis: Long = 0L
)

// ✅ 播客频道数据模型（来自 RSS feed 的 <channel>）
data class PodcastFeed(
    val title: String,
    val author: String,
    val episodes: List<PodcastEpisode>
)

// ✅ RSS（播客订阅源）下载与解析器（零第三方依赖方案，全部使用 Android 内置组件）：
// 1. 网络：HttpURLConnection（自动跟随同协议重定向、透明 gzip）
// 2. 解析：XmlPullParser（RSS 2.0 + iTunes 播客扩展命名空间）
//    - 仅保留含音频 enclosure 的条目（type 含 audio 或扩展名匹配）；
//    - <media:content> 作为无 enclosure 时的兜底音频来源；
//    - fetch() 是阻塞操作（网络 + 解析），必须在后台线程调用。
object RssFeedParser {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val USER_AGENT = "PodPlayer/1.0 (Android)"

    // 下载并解析订阅源，返回播客频道与节目列表（阻塞，勿在主线程调用）
    fun fetch(feedUrl: String): PodcastFeed {
        val xml = download(feedUrl)
        return parse(xml)
    }

    // ---------- ✅ 下载 feed 原始文本 ----------
    private fun download(feedUrl: String): String {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                // ✅ RSS 必须优先读取源站最新内容，避免旧缓存让节目页停留在往期列表
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
                setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
                setRequestProperty("Pragma", "no-cache")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("服务器返回错误码 $code")
            }
            // ✅ 按响应 Content-Type 的字符集解码（未指定时回退 UTF-8），避免中文乱码
            val charsetName = connection.contentType
                ?.substringAfter("charset=", "")
                ?.substringBefore(';')
                ?.trim()
                ?.trim('"')
                ?.takeIf { it.isNotEmpty() } ?: "UTF-8"
            val cs = try {
                charset(charsetName)
            } catch (_: Exception) {
                Charsets.UTF_8
            }
            connection.inputStream.bufferedReader(cs).use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }

    // ---------- ✅ XmlPullParser 解析（RSS 2.0 + iTunes 扩展） ----------
    fun parse(xml: String): PodcastFeed {
        val parser = Xml.newPullParser()
        parser.apply {
            // ✅ 不启用命名空间处理：itunes:/media: 前缀保留在 name 里，统一剥离前缀比较
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(xml.reader())
        }

        var feedTitle = ""
        var feedAuthor = ""
        val episodes = mutableListOf<PodcastEpisode>()

        var insideItem = false
        var itemTitle = ""
        var itemPubDate = ""
        var itemDurationText = ""
        var itemSummary = ""
        var itemAudioUrl = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.substringAfterLast(':')
                    when {
                        name == "item" -> {
                            insideItem = true
                            itemTitle = ""
                            itemPubDate = ""
                            itemDurationText = ""
                            itemSummary = ""
                            itemAudioUrl = ""
                        }
                        insideItem -> when (name) {
                            "title" -> if (itemTitle.isEmpty()) itemTitle = parser.nextText().trim()
                            "pubDate" -> if (itemPubDate.isEmpty()) itemPubDate = parser.nextText().trim()
                            // ✅ itunes:duration：可能是秒数（"1234"）或 "mm:ss"/"h:mm:ss"
                            "duration" -> if (itemDurationText.isEmpty()) itemDurationText = parser.nextText().trim()
                            "summary", "description" ->
                                if (itemSummary.isEmpty()) itemSummary = parser.nextText().trim()
                            // ✅ enclosure / media:content：属性在标签上（常为自闭合），只读属性不 nextText
                            "enclosure", "content" -> {
                                val type = parser.getAttributeValue(null, "type") ?: ""
                                val url = parser.getAttributeValue(null, "url") ?: ""
                                if (itemAudioUrl.isEmpty() && url.isNotEmpty() && isAudioMedia(type, url)) {
                                    itemAudioUrl = url
                                }
                            }
                        }
                        else -> when (name) {
                            "title" -> if (feedTitle.isEmpty()) feedTitle = parser.nextText().trim()
                            // ✅ itunes:author / author（channel 级）剥前缀后统一命中
                            "author" -> if (feedAuthor.isEmpty()) feedAuthor = parser.nextText().trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (insideItem && parser.name.substringAfterLast(':') == "item") {
                        insideItem = false
                        // ✅ 只保留带音频地址的条目（纯文字推送等无音频的 item 跳过）
                        if (itemAudioUrl.isNotEmpty()) {
                            val millis = parseDuration(itemDurationText)
                            val publishedAt = parsePubDate(itemPubDate)
                            episodes.add(
                                PodcastEpisode(
                                    title = itemTitle.ifEmpty { "未知节目" },
                                    audioUrl = itemAudioUrl,
                                    pubDateText = publishedAt.displayText,
                                    durationText = if (itemDurationText.isEmpty()) "" else formatDuration(millis, itemDurationText),
                                    durationMillis = millis,
                                    summary = toPlainText(itemSummary),
                                    publishedAtMillis = publishedAt.millis
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return PodcastFeed(
            feedTitle,
            feedAuthor.ifEmpty { "播客" },
            sortNewestFirst(episodes)
        )
    }

    // ---------- ✅ 解析工具方法 ----------

    // ✅ 是否为可播放的音频媒体：enclosure type 以 audio 开头，或 URL 扩展名匹配常见音频格式；
    //    视频播客（type 以 video 开头）不收录（本项目为音频播放器）
    private fun isAudioMedia(type: String, url: String): Boolean {
        if (type.startsWith("audio", ignoreCase = true)) return true
        if (type.startsWith("video", ignoreCase = true)) return false
        val lower = url.substringBefore('?').lowercase(Locale.US)
        return listOf(".mp3", ".m4a", ".m4b", ".aac", ".ogg", ".oga", ".opus", ".wav", ".flac")
            .any { lower.endsWith(it) }
    }

    // ✅ 解析 itunes:duration 文本为毫秒："1234"（秒）/ "mm:ss" / "h:mm:ss"；无法解析返回 0
    private fun parseDuration(text: String): Int {
        val clean = text.trim()
        if (clean.isEmpty()) return 0
        if (clean.contains(':')) {
            val parts = clean.split(':').map { it.trim().toLongOrNull() ?: 0L }
            val millis = when (parts.size) {
                3 -> parts[0] * 3_600_000L + parts[1] * 60_000L + parts[2] * 1_000L
                2 -> parts[0] * 60_000L + parts[1] * 1_000L
                else -> 0L
            }
            return millis.toInt()
        }
        val seconds = clean.toLongOrNull() ?: return 0
        return (seconds * 1_000L).toInt()
    }

    // ✅ 时长展示格式：统一转成 "mm:ss" / "h:mm:ss"（无法解析时原样展示）
    private fun formatDuration(millis: Int, original: String): String {
        if (millis <= 0) return original
        val totalSeconds = millis / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private data class ParsedPubDate(
        val displayText: String,
        val millis: Long
    )

    // ✅ 发布日期解析：兼容 RFC 822（Mon, 15 Jun 2020 08:00:00 +0800）与 ISO 8601 等
    //    常见格式；时间戳用于按最新优先排序，解析失败时保留原文字展示
    private fun parsePubDate(raw: String): ParsedPubDate {
        val clean = raw.trim()
        if (clean.isEmpty()) return ParsedPubDate("", 0L)
        for (pattern in listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",  // RFC 822 数字时区
            "EEE, dd MMM yyyy HH:mm:ss z",  // RFC 822 时区名（GMT）
            "EEE, dd MMM yyyy HH:mm Z",
            "EEE, dd MMM yyyy HH:mm z",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",    // ISO 8601 带毫秒与时区
            "yyyy-MM-dd'T'HH:mm:ssX",       // ISO 8601 带时区
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", // ISO 8601 UTC（旧格式）
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",        // ISO 8601 无时区
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    // 未携带时区的 ISO/RFC 文本按 UTC 解释；带 Z 的格式也显式按 UTC
                    if (pattern.endsWith("'Z'") || !pattern.contains("X") && !pattern.contains(" Z") &&
                        !pattern.contains(" z ") && !pattern.startsWith("EEE")
                    ) {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                }
                val date = format.parse(clean) ?: continue
                return ParsedPubDate(
                    displayText = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date),
                    millis = date.time
                )
            } catch (_: Exception) {
                // 尝试下一个格式
            }
        }
        return ParsedPubDate(clean.take(32), 0L)
    }

    // ✅ 页面固定按最新一期优先展示：
    //    有发布时间的条目从新到旧；无发布时间的条目保持订阅源原顺序并排在末尾。
    //    sortedWith 为稳定排序，相同发布时间不会打乱源站顺序。
    private fun sortNewestFirst(episodes: List<PodcastEpisode>): List<PodcastEpisode> {
        if (episodes.size < 2) return episodes
        return episodes.sortedWith(
            compareByDescending<PodcastEpisode> { it.publishedAtMillis > 0L }
                .thenByDescending { it.publishedAtMillis }
        )
    }

    // ✅ 简介去 HTML 标签与多余空白，截断为展示摘要（最长 200 字符）
    private fun toPlainText(html: String): String {
        return html
            .replace(Regex("(?is)<(br|p)[^>]*>"), " ")
            .replace(Regex("<[^>]*>"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(200)
    }
}
