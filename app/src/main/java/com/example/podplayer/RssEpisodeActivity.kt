package com.example.podplayer

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

// ✅ 播客节目页（点击"添加RSS"弹窗中的 RSS 名称进入）：
// 1. 进入后按 RSS 地址联网拉取并解析订阅源（RssFeedParser，后台线程），展示节目列表
// 2. 点击任一节目 → 以该节目为起点提交播放队列并开始播放
//    （复用主界面 ExoPlayer 全链路：网络音频流直接播放，锁屏/通知栏控制、
//      倍速、音量放大等既有能力自动生效）
// 3. 底部"播放全部"把整个节目列表作为一个播放队列，从第一集开始顺序播放；
//    "打开播放界面"跳转主界面查看播放控制
// 4. 长按节目行可查看节目简介
class RssEpisodeActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RSS_NAME = "rss_name"
        const val EXTRA_RSS_URL = "rss_url"
    }

    private lateinit var recyclerView: RecyclerView
    private lateinit var loadingLayout: View
    private lateinit var loadingTextView: TextView
    private lateinit var errorLayout: View
    private lateinit var errorTextView: TextView
    private lateinit var playAllButton: Button

    private var rssUrl: String = ""
    private var rssName: String = ""
    private var feedAuthor: String = "播客"
    private val episodes = mutableListOf<PodcastEpisode>()
    private lateinit var episodeAdapter: EpisodeAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rss_episode)

        // ✅ 隐藏系统 ActionBar（页面自带顶部标题栏，避免双重标题栏）
        supportActionBar?.hide()

        rssName = intent.getStringExtra(EXTRA_RSS_NAME) ?: "播客"
        rssUrl = intent.getStringExtra(EXTRA_RSS_URL) ?: ""
        findViewById<TextView>(R.id.titleTextView).text = rssName

        recyclerView = findViewById(R.id.episodeRecyclerView)
        loadingLayout = findViewById(R.id.loadingLayout)
        loadingTextView = findViewById(R.id.loadingTextView)
        errorLayout = findViewById(R.id.errorLayout)
        errorTextView = findViewById(R.id.errorTextView)
        playAllButton = findViewById(R.id.playAllButton)

        episodeAdapter = EpisodeAdapter()
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = episodeAdapter

        findViewById<ImageButton>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.openPlayerButton).setOnClickListener { openPlayerUi() }
        // ✅ 播放全部：以整个节目列表为播放队列，从第一集开始顺序播放
        //    （playEpisode(0) 会把全部节目提交到 PlaybackQueue，播完一集自动衔接下一集）
        playAllButton.setOnClickListener { if (episodes.isNotEmpty()) playEpisode(0) }
        findViewById<Button>(R.id.retryButton).setOnClickListener { loadFeed() }

        // ✅ 播放器为进程级单例：幂等初始化，保证进程直接从本页冷启动时也能播放
        AudioPlayerManager.init(applicationContext)

        TextDisplayPolicy.applyToActivity(this)
        if (rssUrl.isEmpty()) {
            showLoadError("RSS 地址无效，请删除后重新添加")
        } else {
            loadFeed()
        }
    }

    // ---------- ✅ 联网拉取节目列表（后台线程 → 主线程更新界面） ----------
    private fun loadFeed() {
        showLoading()
        thread(name = "rss-fetch") {
            val feed = try {
                RssFeedParser.fetch(rssUrl)
            } catch (e: Exception) {
                runOnUiThread {
                    showLoadError("加载失败：${e.message ?: "网络异常"}")
                }
                return@thread
            }
            runOnUiThread {
                feedAuthor = feed.author
                episodes.clear()
                episodes.addAll(feed.episodes)
                episodeAdapter.notifyDataSetChanged()
                if (episodes.isEmpty()) {
                    showLoadError("该订阅源中没有找到可播放的音频节目")
                } else {
                    showContent()
                }
            }
        }
    }

    // ---------- ✅ 界面状态切换（加载中 / 内容 / 失败） ----------
    private fun showLoading() {
        loadingLayout.visibility = View.VISIBLE
        loadingTextView.text = "正在加载「$rssName」的节目…"
        errorLayout.visibility = View.GONE
        recyclerView.visibility = View.GONE
        playAllButton.isEnabled = false
    }

    private fun showContent() {
        loadingLayout.visibility = View.GONE
        errorLayout.visibility = View.GONE
        recyclerView.visibility = View.VISIBLE
        playAllButton.isEnabled = true
    }

    private fun showLoadError(message: String) {
        loadingLayout.visibility = View.GONE
        errorLayout.visibility = View.VISIBLE
        recyclerView.visibility = View.GONE
        errorTextView.text = message
        playAllButton.isEnabled = episodes.isNotEmpty()
    }

    // ---------- ✅ 播放 ----------
    // ✅ 播放指定节目：整季节目标记为播放队列（沿用全局播放顺序模式：顺序/单曲循环/乱序），
    //    ExoPlayer 直接播放网络音频流（Song.filePath = 音频 URL）；
    //    启动前台服务使锁屏/通知栏的播放控制生效
    private fun playEpisode(index: Int) {
        if (index !in episodes.indices) return
        val songs = episodes.mapIndexed { i, episode ->
            Song(
                id = i,
                title = episode.title,
                artist = feedAuthor,
                duration = episode.durationText.ifEmpty { "00:00" },
                durationMillis = episode.durationMillis,
                album = rssName,
                filePath = episode.audioUrl
            )
        }
        PlaybackQueue.submit(songs, index, PlaybackQueue.orderMode)
        AudioPlayerManager.play(songs[index])
        ensureNotificationPermission()
        PlaybackService.start(this)
        Toast.makeText(this, "开始播放《${songs[index].title}》", Toast.LENGTH_SHORT).show()
    }

    // ✅ 跳转主界面查看播放控制（CLEAR_TOP|SINGLE_TOP 复用返回栈中的 MainActivity，
    //    其 onResume 的 syncWithActivePlayback 会自动同步当前播放的节目；播放不中断）
    private fun openPlayerUi() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    // ✅ 长按节目行：查看节目简介
    private fun showEpisodeSummary(episode: PodcastEpisode) {
        if (episode.summary.isEmpty()) {
            Toast.makeText(this, "该节目暂无简介", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(episode.title)
            .setMessage(episode.summary)
            .setPositiveButton("关闭", null)
            .show()
    }

    // ✅ Android 13+ 通知权限：锁屏/通知栏播放控制通知需要用户授权
    //    （与 MainActivity/PlaylistDetailActivity 相同的模式）
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ---------- ✅ 节目列表适配器：行 = 节目标题 + 发布日期 · 时长 ----------
    // 点击行播放该集（从该集起进入队列）；长按行查看简介
    private inner class EpisodeAdapter : RecyclerView.Adapter<EpisodeAdapter.EpisodeViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EpisodeViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_rss_episode, parent, false)
            return EpisodeViewHolder(view)
        }

        override fun getItemCount() = episodes.size

        override fun onBindViewHolder(holder: EpisodeViewHolder, position: Int) {
            holder.bind(episodes[position])
        }

        inner class EpisodeViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val titleTextView: TextView = view.findViewById(R.id.episodeTitleTextView)
            private val infoTextView: TextView = view.findViewById(R.id.episodeInfoTextView)

            fun bind(episode: PodcastEpisode) {
                titleTextView.text = episode.title
                // ✅ 副标题 = 发布日期 · 时长（任一缺失时跳过对应字段）
                val info = listOf(episode.pubDateText, episode.durationText)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                infoTextView.text = info.ifEmpty { "发布日期未知" }
                itemView.setOnClickListener {
                    val position = bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION) playEpisode(position)
                }
                TextDisplayPolicy.installRowLongPressPreview(itemView) {
                    showEpisodeSummary(episode)
                    true
                }
            }
        }
    }
}
