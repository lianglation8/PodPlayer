package com.example.podplayer

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

// ✅ 播放列表管理页面（主界面"+"→"添加列表"进入）：
// 1. 所有播放列表按队列方式从上到下排列
// 2. 最后一行永远为空行，靠右的加号按钮用于新增播放列表（弹窗输入列表名称）
// 3. 点击已有播放列表名称 → 打开该列表的歌曲页面（PlaylistDetailActivity）
// 4. 长按播放列表名称 → 删除该播放列表（便于纠正误建的列表）
class PlaylistActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private val playlists = mutableListOf<Playlist>()
    private val adapter = PlaylistAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playlist)

        // ✅ 隐藏系统 ActionBar（页面自带顶部标题栏，避免双重标题栏）
        supportActionBar?.hide()

        recyclerView = findViewById(R.id.playlistRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        findViewById<ImageButton>(R.id.backButton).setOnClickListener { finish() }

        TextDisplayPolicy.applyToActivity(this)
        reload()
    }

    private fun reload() {
        playlists.clear()
        playlists.addAll(PlaylistManager.load(this))
        adapter.notifyDataSetChanged()
    }

    // ✅ 弹窗提示输入列表名称，确认后新增一行播放列表
    private fun showAddPlaylistDialog() {
        val input = EditText(this).apply {
            hint = "请输入列表名称"
            setSingleLine(true)
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("新增播放列表")
            .setView(container)
            .setPositiveButton("确定") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "列表名称不能为空", Toast.LENGTH_SHORT).show()
                } else {
                    PlaylistManager.addPlaylist(this, name)
                    reload()
                    Toast.makeText(this, "已创建播放列表「$name」", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ✅ 长按删除播放列表（列表内的歌曲引用一并删除）
    private fun showDeletePlaylistDialog(playlist: Playlist) {
        AlertDialog.Builder(this)
            .setTitle("删除播放列表")
            .setMessage("确定删除播放列表「${playlist.name}」吗？")
            .setPositiveButton("删除") { _, _ ->
                PlaylistManager.deletePlaylist(this, playlist.id)
                reload()
                Toast.makeText(this, "已删除「${playlist.name}」", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 列表适配器：普通行 = 播放列表名称；最后一行固定为空行 + 右侧加号 ----------
    private inner class PlaylistAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        // 两种行形态：0 = 已有播放列表名称行；1 = 末尾固定空行（含加号按钮）
        private val typePlaylist = 0
        private val typeAddRow = 1

        override fun getItemViewType(position: Int): Int =
            if (position == playlists.size) typeAddRow else typePlaylist

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_playlist, parent, false)
            return if (viewType == typePlaylist) PlaylistViewHolder(view) else AddRowViewHolder(view)
        }

        // ✅ 永远比实际列表多一行（末尾空行）
        override fun getItemCount() = playlists.size + 1

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is PlaylistViewHolder -> holder.bind(playlists[position])
                is AddRowViewHolder ->
                    holder.addImageButton.setOnClickListener { showAddPlaylistDialog() }
            }
        }

        // 播放列表名称行
        inner class PlaylistViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val nameTextView: TextView = view.findViewById(R.id.playlistNameTextView)

            init {
                view.findViewById<ImageButton>(R.id.addPlaylistImageButton).visibility = View.GONE
            }

            fun bind(playlist: Playlist) {
                nameTextView.text = playlist.name
                itemView.setOnClickListener {
                    val intent = Intent(this@PlaylistActivity, PlaylistDetailActivity::class.java)
                        .putExtra(PlaylistDetailActivity.EXTRA_PLAYLIST_ID, playlist.id)
                        .putExtra(PlaylistDetailActivity.EXTRA_PLAYLIST_NAME, playlist.name)
                    startActivity(intent)
                }
                TextDisplayPolicy.installRowLongPressPreview(itemView) {
                    showDeletePlaylistDialog(playlist)
                    true
                }
            }
        }

        // 末尾空行：名称设为 INVISIBLE（保留 weight 占位，让加号可靠地靠右显示）
        inner class AddRowViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val addImageButton: ImageButton = view.findViewById(R.id.addPlaylistImageButton)

            init {
                view.findViewById<TextView>(R.id.playlistNameTextView).visibility = View.INVISIBLE
            }
        }
    }
}
