package com.example.podplayer.ui.theme

import android.app.Activity
import android.graphics.Color
import android.os.Build


// 简单的主题配置类
object ThemeHelper {
    fun applyTheme(activity: Activity) {
        // 设置状态栏颜色
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            activity.window.statusBarColor = Color.parseColor("#6200EE")
        }
    }
}