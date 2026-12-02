package com.example.podplayer

import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.ActionBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

// ✅ 应用统一标题栏（系统 ActionBar 定制），MainActivity（播放页）与
//    FilePickerActivity（添加音乐页）共用同一实现，保证两个页面样式完全一致：
//    - 背景 @color/title_bar_background（#009966 深绿）
//    - 居中文字 "PodPlayer"（@color/title_bar_text 亮黄 #FFFF66，加粗 20sp），左侧固定应用 Logo
//    （ActionBar 自带的标题/Logo 只能靠左，因此用纯代码构建的自定义视图实现居中；
//      不新增布局文件、不重置显示标志位组合，稳定性优先）
fun AppCompatActivity.setupAppTitleBar() {
    val density = resources.displayMetrics.density
    val titleBarView = FrameLayout(this).apply {
        // 铺满整条标题栏，"PodPlayer"才能相对标题栏整体居中
        layoutParams = ActionBar.LayoutParams(
            ActionBar.LayoutParams.MATCH_PARENT,
            ActionBar.LayoutParams.MATCH_PARENT
        )
    }
    val titleLogoView = ImageView(this).apply {
        setImageResource(R.drawable.ic_app_logo_titlebar)
        contentDescription = "PodPlayer"
        layoutParams = FrameLayout.LayoutParams(
            (30 * density).toInt(), (30 * density).toInt(),
            Gravity.START or Gravity.CENTER_VERTICAL
        ).apply { marginStart = (8 * density).toInt() }
    }
    val centerTitleTextView = TextView(this).apply {
        text = "PodPlayer"
        textSize = 20f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(this@setupAppTitleBar, R.color.title_bar_text))
        gravity = Gravity.CENTER
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
    }
    titleBarView.addView(titleLogoView)
    titleBarView.addView(centerTitleTextView)
    supportActionBar?.apply {
        // ✅ 标题栏背景 @color/title_bar_background（#009966）
        setBackgroundDrawable(
            ColorDrawable(
                ContextCompat.getColor(this@setupAppTitleBar, R.color.title_bar_background)
            )
        )
        // ✅ 关闭自带标题与 home 区（两者都只能靠左），改用上面的自定义视图：Logo 在左、标题居中
        setDisplayHomeAsUpEnabled(false)
        setDisplayShowHomeEnabled(false)
        setDisplayShowTitleEnabled(false)
        setDisplayShowCustomEnabled(true)
        setCustomView(titleBarView)
    }
}
