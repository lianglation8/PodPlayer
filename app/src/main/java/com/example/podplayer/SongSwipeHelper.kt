package com.example.podplayer

import android.graphics.Canvas
import android.view.MotionEvent
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import android.view.View
import kotlin.math.abs

class SongSwipeHelper(
    private val onSwiped: (position: Int) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        onSwiped(viewHolder.adapterPosition)
    }

    override fun onChildDraw(
        canvas: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ) {
        if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
            val itemView = viewHolder.itemView
            val cardView = itemView.findViewById<View>(R.id.songCardView)
            val deleteOverlay = itemView.findViewById<View>(R.id.deleteOverlay)
            
            // 移动卡片
            cardView.translationX = dX
            
            // 显示删除覆盖层
            if (dX < 0) {
                deleteOverlay.visibility = View.VISIBLE
                deleteOverlay.alpha = abs(dX) / itemView.width.toFloat()
            } else {
                deleteOverlay.visibility = View.GONE
            }
        } else {
            super.onChildDraw(canvas, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
        }
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        val itemView = viewHolder.itemView
        val cardView = itemView.findViewById<View>(R.id.songCardView)
        val deleteOverlay = itemView.findViewById<View>(R.id.deleteOverlay)
        
        // 恢复原始状态
        cardView.translationX = 0f
        deleteOverlay.visibility = View.GONE
    }
}
