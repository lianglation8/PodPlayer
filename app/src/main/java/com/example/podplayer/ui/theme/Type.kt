package com.example.podplayer.ui.theme

import android.graphics.Typeface
import android.text.TextPaint

// 简单的文本样式配置
object TextStyles {
    val defaultTextSize = 16f
    val defaultTextColor = android.graphics.Color.BLACK

    fun getDefaultTextPaint(): TextPaint {
        return TextPaint().apply {
            textSize = defaultTextSize
            color = defaultTextColor
            typeface = Typeface.DEFAULT
        }
    }
}