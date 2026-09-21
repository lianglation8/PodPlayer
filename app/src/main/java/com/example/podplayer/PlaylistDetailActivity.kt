package com.example.podplayer

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

// ✅ 播放列表歌曲页面（点击 PlaylistActivity 中的列表名称进入）：
// 1. 进入即显示该播放列表已有的音乐文件（标题/艺术家/时长，元数据从文件动态解析）
// 2. 底部"添加歌曲"→ 复用 FilePickerActivity 多选音乐文件加入该列表（按 URI 去重）
// 3. 点击歌曲右侧"更多"按钮 → 可把该歌曲从列表移除
class PlaylistDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PLAYLIST_ID = "playlist_id"
        const val EXTRA_PLAYLIST_NAME = "playlist_name"
    }

    private var playlistId: Long = -1L
    private lateinit var emptyTextView: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var songAdapter: SongAdapter
    private val songs = mutableListOf<Song>()

    // ✅ 复用 FilePickerActivity 的多选结果：把勾选的音乐文件加入该播放列表
    private val musicFilePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val uriStrings =
                    result.data?.getStringArrayListExtra(FilePickerActivity.RESULT_EXTRA_URIS)
                if (!uriStrings.isNullOrEmpty()) {
                    val added = PlaylistManager.addSongsToPlaylist(this, playlistId, uriStrings)
                    Toast.makeText(this, "已添加 $added 首歌曲", Toast.LENGTH_SHORT).show()
                    reload()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playlist_detail)

        // ✅ 隐藏系统 ActionBar（页面自带顶部标题栏，避免双重标题栏）
        supportActionBar?.hide()

        playlistId = intent.getLongExtra(EXTRA_PLAYLIST_ID, -1L)
        val playlistName = intent.getStringExtra(EXTRA_PLAYLIST_NAME) ?: "播放列表"

        emptyTextView = findViewById(R.id.emptyTextView)
        recyclerView = findViewById(R.id.songRecyclerView)
        findViewById<TextView>(R.id.titleTextView).text = playlistName

        // ✅ 复用主界面的 SongAdapter 行样式；点击歌曲提示回主界面播放，"更多"用于移除
        songAdapter = SongAdapter(
            songs,
            onSongClick = {
                Toast.makeText(this, "请在主界面播放音乐", Toast.LENGTH_SHORT).show()
            },
            onSongMoreClick = { song -> confirmRemoveSong(song) }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = songAdapter

        findViewById<ImageButton>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.addSongsButton).setOnClickListener {
            musicFilePickerLauncher.launch(Intent(this, FilePickerActivity::class.java))
        }
        // ✅ "播放列表"按钮：播放当前列表的全部歌曲
        findViewById<Button>(R.id.playAllButton).setOnClickListener { playAllSongs() }

        reload()
    }

    private fun reload() {
        val playlist = PlaylistManager.load(this).firstOrNull { it.id == playlistId }
        val uris = playlist?.songUris ?: emptyList()
        songs.clear()
        songs.addAll(uris.mapIndexed { index, uri -> buildSongFromUri(uri, index) })
        songAdapter.notifyDataSetChanged()
        emptyTextView.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
    }

    // ✅ Android 13+ 通知权限（后台播放的锁屏/通知栏控制需要，与 MainActivity 保持一致）
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ✅ "播放列表"按钮：播放当前列表的全部歌曲。
    //    把整张列表提交为进程级 PlaybackQueue 队列快照（索引 0 = 第一首），
    //    沿用全局播放顺序模式（顺序/单曲循环/乱序），并启动前台服务使锁屏/通知栏控制生效。
    //    随后自动跳转到正在播放的主界面（MainActivity），
    //    由其 syncWithActivePlayback() 同步选中态、进度与顶部列表名 label。
    private fun playAllSongs() {
        if (songs.isEmpty()) {
            Toast.makeText(this, "列表为空，请先添加歌曲", Toast.LENGTH_SHORT).show()
            return
        }
        val playlistName = intent.getStringExtra(EXTRA_PLAYLIST_NAME) ?: "播放列表"
        PlaybackQueue.submit(songs.toList(), 0, PlaybackQueue.orderMode)
        AudioPlayerManager.play(songs[0])
        ensureNotificationPermission()
        PlaybackService.start(this)
        Toast.makeText(this, "开始播放「$playlistName」的全部 ${songs.size} 首歌曲", Toast.LENGTH_SHORT).show()

        // ✅ 跳转到正在播放的主界面：
        //    FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP 复用返回栈中已有的 MainActivity
        //    （触发其 onNewIntent → onResume），并清掉栈中的播放列表管理页与详情页。
        //    携带 EXTRA_PLAYLIST_ID：主界面收到后会清空原有歌曲列表并加载本播放列表，
        //    使主界面呈现的正是正在播放的这份列表；若 MainActivity 已被系统回收则重新创建，
        //    onCreate 中同样会处理该 Intent。
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_PLAYLIST_ID, playlistId)
        }
        startActivity(intent)
    }

    // 从 URI 解析歌曲信息（标题/艺术家/时长）；解析失败时回退为文件名
    private fun buildSongFromUri(uriString: String, index: Int): Song {
        val uri = Uri.parse(uriString)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: uri.lastPathSegment ?: "未知标题"
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: "未知艺术家"
            val durationMillis = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            Song(
                id = index,
                title = title,
                artist = artist,
                duration = formatTime(durationMillis),
                durationMillis = durationMillis.toInt(),
                filePath = uriString
            )
        } catch (_: Exception) {
            Song(
                id = index,
                title = uri.lastPathSegment ?: "未知标题",
                artist = "未知艺术家",
                duration = "00:00",
                durationMillis = 0,
                filePath = uriString
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    // ✅ 从播放列表移除歌曲（只移除引用，不删除源文件）
    private fun confirmRemoveSong(song: Song) {
        val index = songs.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
        if (index == -1) return
        AlertDialog.Builder(this)
            .setTitle("移除歌曲")
            .setMessage("把《${song.title}》从该播放列表移除吗？")
            .setPositiveButton("移除") { _, _ ->
                PlaylistManager.removeSongAt(this, playlistId, index)
                reload()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun formatTime(milliseconds: Long): String {
        val minutes = (milliseconds / 1000) / 60
        val seconds = (milliseconds / 1000) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }
}