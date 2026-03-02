package com.example.podplayer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

class SongAdapter(
    private val songs: MutableList<Song>,
    private val onSongClick: (Song) -> Unit,
    private val onSongMoreClick: (Song) -> Unit
) : RecyclerView.Adapter<SongAdapter.SongViewHolder>() {

    inner class SongViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val titleTextView: TextView = itemView.findViewById(R.id.songTitleItem)
        private val artistTextView: TextView = itemView.findViewById(R.id.songArtistItem)
        private val durationTextView: TextView = itemView.findViewById(R.id.songDurationItem)
        private val cardView: CardView = itemView.findViewById(R.id.songCardView)
        private val moreButton: ImageButton = itemView.findViewById(R.id.songMoreButton)

        fun bind(song: Song) {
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

            // 点击播放 - 简化版，确保正常工作
            itemView.setOnClickListener {
                onSongClick(song)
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