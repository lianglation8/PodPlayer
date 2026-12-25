package com.example.podplayer

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

// ✅ “网站”页作品列表适配器（与 RadioStationAdapter 同一模式）：
//    行 = 作品名 + 专辑 · 播放次数；当前正在播放的作品标题显示为蓝色。
class WebTrackAdapter(
    private val onTrackClick: (MvboxTrack) -> Unit,
    private val onTrackLongClick: (MvboxTrack) -> Unit
) : RecyclerView.Adapter<WebTrackAdapter.TrackViewHolder>() {

    private val tracks = mutableListOf<MvboxTrack>()
    private var playingMediaUrl: String? = null

    fun submit(items: List<MvboxTrack>, playingMediaUrl: String? = null) {
        tracks.clear()
        tracks.addAll(items)
        this.playingMediaUrl = playingMediaUrl
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_web_track, parent, false)
        return TrackViewHolder(view)
    }

    override fun onBindViewHolder(holder: TrackViewHolder, position: Int) {
        holder.bind(tracks[position])
    }

    override fun getItemCount(): Int = tracks.size

    inner class TrackViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.webTrackTitle)
        private val subtitle: TextView = itemView.findViewById(R.id.webTrackSubtitle)

        fun bind(track: MvboxTrack) {
            title.text = track.songName
            subtitle.text = track.subtitle
            val playing = track.mediaUrl == playingMediaUrl
            title.setTextColor(Color.parseColor(if (playing) "#1976D2" else "#333333"))
            itemView.setOnClickListener { onTrackClick(track) }
            TextDisplayPolicy.installRowLongPressPreview(itemView) {
                onTrackLongClick(track)
                true
            }
        }
    }
}
