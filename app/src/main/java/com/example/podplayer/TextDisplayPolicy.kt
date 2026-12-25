package com.example.podplayer

import android.app.Activity
import android.app.Dialog
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import android.widget.ToggleButton
import android.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import java.util.WeakHashMap

// ✅ 全局文本显示策略：
//    - 开启“标题换行”时保持布局原始行数；
//    - 关闭时所有展示型 TextView 单行并省略，长按被省略的文本可弹窗查看全文；
//    - 自动跟踪 RecyclerView 后加入的列表项，适配器无需逐个包装。
object TextDisplayPolicy {
    private data class OriginalStyle(
        val maxLines: Int,
        val ellipsize: TextUtils.TruncateAt?
    )
    private data class RowLongClickFallback(val action: (View) -> Boolean)

    private val originalStyles = WeakHashMap<TextView, OriginalStyle>()

    fun applyToActivity(activity: Activity) {
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        applyToViewTree(content)
    }

    fun applyToDialog(dialog: Dialog) {
        dialog.window?.decorView?.let { applyToViewTree(it) }
    }

    fun applyToView(view: View) {
        val wrapEnabled = AppSettings.isTitleWrapEnabled(view.context)
        val textView = view as? TextView ?: return
        if (!isDisplayTextView(textView)) return
        if (wrapEnabled) restoreStyle(textView) else applySingleLine(textView)
    }

    fun applyToViewTree(root: View) {
        attachRecyclerViewPolicy(root)
        applyToView(root)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                applyToViewTree(root.getChildAt(index))
            }
        }
    }

    // ✅ 列表行统一接管长按：短按仍由原有行点击处理；长按先判断手指下是否有省略文本，
    //    有则弹全文，没有才执行行原有的长按动作（多选、详情、编辑/删除等）。
    fun installRowLongPressPreview(
        itemView: View,
        fallback: (View) -> Boolean = { false }
    ) {
        itemView.setTag(R.id.textDisplayPolicyRowFallback, RowLongClickFallback(fallback))
        if (itemView.getTag(R.id.textDisplayPolicyRowInstalled) == true) return
        itemView.setTag(R.id.textDisplayPolicyRowInstalled, true)

        var touchX = -1f
        var touchY = -1f
        itemView.setOnTouchListener { _, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN ||
                event.action == android.view.MotionEvent.ACTION_MOVE
            ) {
                touchX = event.x
                touchY = event.y
            }
            false
        }
        itemView.setOnLongClickListener { row ->
            val actionHasPriority =
                row.getTag(R.id.textDisplayPolicySkipLongClick) == true
            if (!actionHasPriority && !AppSettings.isTitleWrapEnabled(row.context)) {
                val truncated = findTruncatedTextView(row, touchX, touchY)
                if (truncated != null) {
                    showFullTextDialog(truncated)
                    return@setOnLongClickListener true
                }
            }
            val callback =
                row.getTag(R.id.textDisplayPolicyRowFallback) as? RowLongClickFallback
            callback?.action?.invoke(row) ?: false
        }
    }

    private fun attachRecyclerViewPolicy(view: View) {
        if (view !is RecyclerView) return
        if (view.getTag(R.id.textDisplayPolicyRecyclerView) == true) return
        view.setTag(R.id.textDisplayPolicyRecyclerView, true)
        view.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(child: View) {
                applyToViewTree(child)
            }

            override fun onChildViewDetachedFromWindow(child: View) = Unit
        })
    }

    private fun isDisplayTextView(view: TextView): Boolean {
        // 输入框、按钮和选择控件由自身设计控制；标题、标签、说明及列表文字统一应用策略。
        return view !is EditText &&
            view !is Button &&
            view !is CheckBox &&
            view !is RadioButton &&
            view !is ToggleButton &&
            view !is Switch
    }

    private fun applySingleLine(view: TextView) {
        if (view !in originalStyles) {
            originalStyles[view] = OriginalStyle(
                maxLines = view.maxLines,
                ellipsize = view.ellipsize
            )
        }
        view.maxLines = 1
        view.ellipsize = TextUtils.TruncateAt.END
        // 如果行本身可点击，把事件留给父行；全文长按由 installRowLongPressPreview 统一处理。
        if (!view.isClickable && findClickableAncestor(view) != null) {
            view.setOnLongClickListener(null)
            return
        }
        if (hasAncestorSkipLongClick(view)) {
            view.setOnLongClickListener(null)
            return
        }
        view.setOnLongClickListener { clicked ->
            val textView = clicked as TextView
            val isEllipsized = textView.layout?.let { layout ->
                (0 until layout.lineCount).any { line -> layout.getEllipsisCount(line) > 0 }
            } == true
            if (!isEllipsized) {
                // 未省略时把长按交给可点击的父布局，保留歌曲多选、作品详情等原有交互。
                var parent: android.view.ViewParent? = textView.parent
                while (parent is View) {
                    val currentParent = parent
                    if (currentParent.isLongClickable && currentParent.performLongClick()) {
                        return@setOnLongClickListener true
                    }
                    parent = (currentParent as View).getParent()
                }
                return@setOnLongClickListener false
            }
            AlertDialog.Builder(textView.context)
                .setTitle("歌曲名称")
                .setMessage(textView.text.toString())
                .setPositiveButton("关闭", null)
                .show()
            true
        }
    }

    private fun hasAncestorSkipLongClick(view: View): Boolean {
        var parent: android.view.ViewParent? = view.parent
        while (parent is View) {
            if (parent.getTag(R.id.textDisplayPolicySkipLongClick) == true) return true
            parent = parent.getParent()
        }
        return false
    }

    private fun restoreStyle(view: TextView) {
        val style = originalStyles.remove(view) ?: return
        view.maxLines = style.maxLines
        view.ellipsize = style.ellipsize
        view.setOnLongClickListener(null)
    }

    private fun findClickableAncestor(view: View): View? {
        var parent: android.view.ViewParent? = view.parent
        while (parent is View) {
            if (parent.isClickable) return parent
            parent = parent.getParent()
        }
        return null
    }

    private fun findTruncatedTextView(view: View, x: Float, y: Float): TextView? {
        if (x < 0f || y < 0f || x > view.width || y > view.height) return null
        if (view is ViewGroup) {
            for (index in view.childCount - 1 downTo 0) {
                val child = view.getChildAt(index)
                if (child.visibility != View.VISIBLE) continue
                findTruncatedTextView(
                    child,
                    x - child.left.toFloat(),
                    y - child.top.toFloat()
                )?.let { return it }
            }
        }
        if (view is TextView && isDisplayTextView(view) && isEllipsized(view)) {
            return view
        }
        return null
    }

    private fun isEllipsized(view: TextView): Boolean {
        return view.layout?.let { layout ->
            (0 until layout.lineCount).any { line -> layout.getEllipsisCount(line) > 0 }
        } == true
    }

    private fun showFullTextDialog(view: TextView) {
        AlertDialog.Builder(view.context)
            .setTitle("歌曲名称")
            .setMessage(view.text.toString())
            .setPositiveButton("关闭", null)
            .show()
    }
}
