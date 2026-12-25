package com.example.podplayer

data class Song(
    val id: Int,
    val title: String,
    val artist: String,
    val duration: String,
    val durationMillis: Int,
    val album: String = "未知专辑",
    val releaseYear: String = "未知年份",
    val format: String = "MP3",
    val bitrate: String = "128kbps",
    val fileSize: String = "0MB",
    val filePath: String? = null, 
    val isPlaying: Boolean = false,
    // ✅ 文件体检标记：后台检查发现该歌曲的源文件已不存在（手机上被删除）时置为 true，
    //    列表据此置灰并标注"文件已不存在"，点击播放时直接拦截提示
    val fileMissing: Boolean = false,
    // ✅ 来源类型用于区分本地音乐、RSS 和持续直播流
    val sourceType: String = SOURCE_LOCAL,
    // 电台播放时携带完整电台信息，供播放界面、邻台搜索和历史回退使用
    val radioStation: RadioStation? = null,
    val radioKeyword: String = ""
) {
    val isLiveRadio: Boolean
        get() = sourceType == SOURCE_RADIO

    companion object {
        const val SOURCE_LOCAL = "local"
        const val SOURCE_RSS = "rss"
        const val SOURCE_RADIO = "radio"
        // ✅ “网站”页解析出的 MVBOX 作品：可逐首播放的普通网络音频（不是直播流）
        const val SOURCE_WEB = "web"
    }
}
