package com.example.podplayer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class RadioStationAdapter(
    private val onStationClick: (RadioStation) -> Unit,
    private val onStationLongClick: ((RadioStation) -> Unit)? = null
) : RecyclerView.Adapter<RadioStationAdapter.StationViewHolder>() {

    private val stations = mutableListOf<RadioStation>()

    fun submit(items: List<RadioStation>) {
        stations.clear()
        stations.addAll(items)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StationViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_radio_station, parent, false)
        return StationViewHolder(view)
    }

    override fun onBindViewHolder(holder: StationViewHolder, position: Int) {
        holder.bind(stations[position])
    }

    override fun getItemCount(): Int = stations.size

    inner class StationViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val name: TextView = itemView.findViewById(R.id.radioResultName)
        private val location: TextView = itemView.findViewById(R.id.radioResultLocation)
        private val keywords: TextView = itemView.findViewById(R.id.radioResultKeywords)

        fun bind(station: RadioStation) {
            name.text = station.name
            location.text = station.locationText
            keywords.text = station.keywordText
            itemView.setOnClickListener { onStationClick(station) }
            TextDisplayPolicy.installRowLongPressPreview(itemView) {
                val handler = onStationLongClick ?: return@installRowLongPressPreview false
                handler(station)
                true
            }
            // 喜爱电台弹窗中，长按必须优先执行“编辑/删除”。
            itemView.setTag(
                R.id.textDisplayPolicySkipLongClick,
                onStationLongClick != null
            )
        }
    }
}
