package com.example.podplayer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

class SongAdapter(
    private val songs: MutableList<Song>,
    private val onSongClick: (Song) -> Unit,
    private val onSongMoreClick: (Song) -> Unit
) : RecyclerView.Adapter<SongAdapter.SongViewHolder>() {

    // ---------- ✅ 多选模式（长按歌曲进入，右侧显示勾选框） ----------
    // 是否允许进入多选：仅播放列表详情页启用（主界面保持默认关闭，行为不变）
    var selectionEnabled: Boolean = false
    // 当前是否处于多选模式
    var selectionMode: Boolean = false
        private set
    // 已勾选歌曲的 filePath 集合（filePath 是列表内歌曲的唯一标识，移除时据此批量匹配）
    val selectedFilePaths = LinkedHashSet<String>()

    // 进入多选模式并勾选第一首（长按触发）
    fun enterSelectionMode(firstSelected: Song) {
        if (!selectionEnabled || selectionMode) return
        selectionMode = true
        selectedFilePaths.clear()
        firstSelected.filePath?.let { selectedFilePaths.add(it) }
        notifyDataSetChanged()
    }

    // 退出多选模式并清空勾选（移除完成 / 全部取消勾选时调用）
    fun exitSelectionMode() {
        if (!selectionMode) return
        selectionMode = false
        selectedFilePaths.clear()
        notifyDataSetChanged()
    }

    inner class SongViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val titleTextView: TextView = itemView.findViewById(R.id.songTitleItem)
        private val artistTextView: TextView = itemView.findViewById(R.id.songArtistItem)
        private val durationTextView: TextView = itemView.findViewById(R.id.songDurationItem)
        private val cardView: CardView = itemView.findViewById(R.id.songCardView)
        private val moreButton: ImageButton = itemView.findViewById(R.id.songMoreButton)
        private val selectCheckBox: CheckBox = itemView.findViewById(R.id.songSelectCheckBox)

        fun bind(song: Song) {
            // ✅ 文件已不存在（后台体检标记）的歌曲：标题附加提示并整行置灰。
            //    与"正在播放"高亮互斥：文件失效的歌曲不可能处于播放中，失效样式优先。
            if (song.fileMissing) {
                titleTextView.text = "${song.title}（文件已不存在）"
                artistTextView.text = song.artist
                durationTextView.text = song.duration
                cardView.setCardBackgroundColor(0xFFF5F5F5.toInt())
                titleTextView.setTextColor(0xFF9E9E9E.toInt())
            } else {
                titleTextView.text = song.title
                artistTextView.text = song.artist
                durationTextView.text = song.duration

                // 高亮当前播放的歌曲
                if (song.isPlaying) {
                    cardView.setCardBackgroundColor(0xFFE3F2FD.toInt())
                    titleTextView.setTextColor(0xFF1976D2.toInt())
                } else {
                    cardView.setCardBackgroundColor(0xFFFFFFFF.toInt())
                    titleTextView.setTextColor(0xFF333333.toInt())
                }
            }

            // ✅ 多选模式：右侧显示勾选框，勾选状态与 selectedFilePaths 同步。
            //    先移除旧监听再设置选中状态，避免复用 item 时状态错乱（与 FilePickerActivity 一致）
            selectCheckBox.visibility = if (selectionMode) View.VISIBLE else View.GONE
            selectCheckBox.setOnCheckedChangeListener(null)
            selectCheckBox.isChecked = song.filePath != null && song.filePath in selectedFilePaths
            selectCheckBox.setOnCheckedChangeListener { _, isChecked ->
                val key = song.filePath
                if (key != null) {
                    if (isChecked) selectedFilePaths.add(key) else selectedFilePaths.remove(key)
                }
                if (selectedFilePaths.isEmpty()) {
                    // 取消全部勾选后自动退出多选模式
                    exitSelectionMode()
                } else {
                    notifyDataSetChanged()
                }
            }

            // 点击整行：多选模式下切换该行勾选，普通模式下播放
            itemView.setOnClickListener {
                if (selectionMode) {
                    selectCheckBox.toggle()
                } else {
                    onSongClick(song)
                }
            }

            // ✅ 长按先显示被省略的文本；否则执行原有行长按动作（多选等）。
            TextDisplayPolicy.installRowLongPressPreview(itemView) {
                if (selectionEnabled && !selectionMode) {
                    enterSelectionMode(song)
                    true
                } else {
                    false
                }
            }

            // 更多选项点击
            moreButton.setOnClickListener {
                onSongMoreClick(song)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SongViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_song, parent, false)
        return SongViewHolder(view)
    }

    override fun onBindViewHolder(holder: SongViewHolder, position: Int) {
        holder.bind(songs[position])
    }

    override fun getItemCount(): Int = songs.size

    fun removeItem(position: Int) {
        if (position in 0 until songs.size) {
            songs.removeAt(position)
            notifyItemRemoved(position)
            notifyItemRangeChanged(position, songs.size - position)
        }
    }
    
    fun getItem(position: Int): Song {
        return songs[position]
    }
}
