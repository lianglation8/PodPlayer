package com.example.podplayer

import android.content.Context

// ✅ 应用设置（SharedPreferences 持久化，应用私有 XML 文件）：
// 目前包含"文件选择页扫描的音频格式"配置（原硬编码在 FilePickerActivity 中），
// 后续新增设置项统一在此扩展
object AppSettings {

    private const val PREFS_NAME = "app_settings"
    private const val KEY_SUPPORTED_FORMATS = "supported_audio_formats"
    private const val KEY_TITLE_WRAP_ENABLED = "title_wrap_enabled"

    // 全部可配置的音频格式（设置页勾选项）
    // 说明：ExoPlayer 通过平台解码器原生支持 mp3/m4a/aac/flac/ogg/wav；
    // wma 受 Android 平台限制无法解码（默认仍勾选以保持原有行为，
    // 播放时会给出"格式不支持"提示；用户可在设置页取消勾选以隐藏此类文件）
    val ALL_FORMATS = listOf("mp3", "wma", "aac", "flac", "m4a", "ogg", "wav")

    // 兜底默认值：全部格式（与配置功能上线前 FilePickerActivity 的硬编码行为一致）
    private val DEFAULT_FORMATS = ALL_FORMATS.toSet()

    // 读取已保存的支持格式；未配置过或全不选时回退默认值，避免文件选择页永远为空
    fun getSupportedFormats(context: Context): Set<String> {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_SUPPORTED_FORMATS, null) ?: return DEFAULT_FORMATS
        val valid = saved.filter { it in ALL_FORMATS }.toSet()
        return if (valid.isEmpty()) DEFAULT_FORMATS else valid
    }

    // 保存支持格式（过滤非法值；全不选时保存默认值）
    fun setSupportedFormats(context: Context, formats: Set<String>) {
        val valid = formats.filter { it in ALL_FORMATS }.toSet()
        val final = if (valid.isEmpty()) DEFAULT_FORMATS else valid
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_SUPPORTED_FORMATS, final)
            .apply()
    }

    // ✅ 标题换行：默认开启。关闭后所有展示型 TextView 单行显示，
    //    超长内容以“…”省略，长按已省略文本可弹窗查看全文。
    fun isTitleWrapEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_TITLE_WRAP_ENABLED, true)

    fun setTitleWrapEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TITLE_WRAP_ENABLED, enabled)
            .apply()
    }
}
