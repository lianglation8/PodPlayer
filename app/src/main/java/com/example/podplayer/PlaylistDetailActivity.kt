package com.example.podplayer

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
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
import kotlin.concurrent.thread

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

        // ✅ 复用主界面的 SongAdapter 行样式；点击歌曲提示回主界面播放，"更多"用于移除；
        //    启用多选：长按歌曲进入多选模式（右侧出现勾选框），配合三点菜单的"移除所选"批量移除
        songAdapter = SongAdapter(
            songs,
            onSongClick = {
                Toast.makeText(this, "请在主界面播放音乐", Toast.LENGTH_SHORT).show()
            },
            onSongMoreClick = { song -> confirmRemoveSong(song) }
        ).apply { selectionEnabled = true }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = songAdapter

        findViewById<ImageButton>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.addSongsButton).setOnClickListener {
            musicFilePickerLauncher.launch(Intent(this, FilePickerActivity::class.java))
        }
        // ✅ "播放列表"按钮：播放当前列表的全部歌曲
        findViewById<Button>(R.id.playAllButton).setOnClickListener { playAllSongs() }

        TextDisplayPolicy.applyToActivity(this)
        reload()
    }

    private fun reload() {
        val playlist = PlaylistManager.load(this).firstOrNull { it.id == playlistId }
        val uris = playlist?.songUris ?: emptyList()
        songs.clear()
        songs.addAll(uris.mapIndexed { index, uri -> buildSongFromUri(uri, index) })
        songAdapter.notifyDataSetChanged()
        emptyTextView.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
        // ✅ 列表渲染完成后，在后台核对文件是否仍存在（手机上手动删除文件后列表仍保留引用），
        //    存在失效文件时在列表中标记并提示用户
        recyclerView.post { startMissingFilesCheck() }
    }

    // ✅ 后台检查播放列表中的文件是否仍存在：
    //    检查为逐条 ContentProvider 查询（IO 操作），放到后台线程执行避免卡顿列表；
    //    完成后回 UI 线程给失效歌曲打上"文件已不存在"标记（列表置灰），并 Toast 提示数量。
    private fun startMissingFilesCheck() {
        val urisToCheck = songs.mapNotNull { it.filePath }
        if (urisToCheck.isEmpty()) return
        thread(name = "playlist-missing-check") {
            val missing = PlaylistManager.findMissingUris(this, urisToCheck)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                var marked = 0
                for (i in songs.indices) {
                    val uri = songs[i].filePath ?: continue
                    if (uri in missing && !songs[i].fileMissing) {
                        // copy 保留标题/艺术家/时长等已解析字段，仅追加失效标记
                        songs[i] = songs[i].copy(fileMissing = true)
                        marked++
                    }
                }
                if (marked > 0) {
                    songAdapter.notifyDataSetChanged()
                    Toast.makeText(
                        this,
                        "检测到 $marked 个文件已不存在，已在列表中标记",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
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
        // ✅ 播放前剔除文件已不存在的歌曲（后台检查已标记），避免播放到一半才提示出错
        val playableSongs = songs.filter { !it.fileMissing }
        val missingCount = songs.size - playableSongs.size
        if (playableSongs.isEmpty()) {
            Toast.makeText(this, "列表中的文件已全部不存在，无法播放", Toast.LENGTH_LONG).show()
            return
        }
        if (missingCount > 0) {
            Toast.makeText(this, "有 $missingCount 个文件已不存在，播放时已跳过", Toast.LENGTH_LONG).show()
        }
        PlaybackQueue.submit(playableSongs, 0, PlaybackQueue.orderMode)
        AudioPlayerManager.play(playableSongs[0])
        ensureNotificationPermission()
        PlaybackService.start(this)
        Toast.makeText(this, "开始播放「$playlistName」的全部 ${playableSongs.size} 首歌曲", Toast.LENGTH_SHORT).show()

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
            // ✅ 标题优先级：音频内嵌标题 → 文件真实名称（ContentProvider 查询）→ "未知标题"。
            //    不能直接回退到 uri.lastPathSegment：FilePickerActivity 存入列表的是 MediaStore URI
            //    （content://media/.../audio/media/12345），其最后一段是数字 ID 而非文件名，
            //    导致无内嵌标题的歌曲在列表中显示为一串数字。
            val metadataTitle = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val title = metadataTitle ?: resolveFallbackTitle(uri)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() } ?: "未知艺术家"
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
                title = resolveFallbackTitle(uri),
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

    // ✅ 查询 ContentProvider 中该 URI 对应的真实文件名（如 "周杰伦 - 晴天.mp3"）；
    //    查询失败或无名称时返回 null
    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && idx >= 0 && !cursor.isNull(idx)) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                }
        } catch (_: Exception) {
            null
        }
    }

    // ✅ 无内嵌标题时的回退标题：优先真实文件名（去扩展名）；
    //    lastPathSegment 是纯数字时（MediaStore 数字 ID，无显示意义）回退为"未知标题"
    private fun resolveFallbackTitle(uri: Uri): String {
        val displayName = queryDisplayName(uri)
        if (displayName != null) {
            return displayName.substringBeforeLast('.').ifBlank { displayName }
        }
        val lastSegment = uri.lastPathSegment
        if (lastSegment.isNullOrBlank() || lastSegment.matches(Regex("^\\d+$"))) {
            return "未知标题"
        }
        return lastSegment.substringBeforeLast('.').ifBlank { lastSegment }
    }

    // ✅ 三点按钮弹出的"移除歌曲"菜单：
    //    - "移除"：仅移除当前这首歌；
    //    - "移除所选(N)"：多选模式（长按歌曲进入）下勾选了歌曲时出现，批量移除所有勾选歌曲；
    //    - 两种移除均只移除列表引用，不删除源文件。
    private fun confirmRemoveSong(song: Song) {
        val index = songs.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
        if (index == -1) return
        val selectedCount = songAdapter.selectedFilePaths.size
        val builder = AlertDialog.Builder(this)
            .setTitle("移除歌曲")
            .setMessage("把《${song.title}》从该播放列表移除吗？")
            .setPositiveButton("移除") { _, _ ->
                PlaylistManager.removeSongAt(this, playlistId, index)
                songAdapter.exitSelectionMode()
                reload()
            }
            .setNegativeButton("取消", null)
        if (selectedCount > 0) {
            builder.setNeutralButton("移除所选($selectedCount)") { _, _ -> removeSelectedSongs() }
        }
        builder.show()
    }

    // ✅ 移除多选模式中勾选的全部歌曲：
    //    按 filePath 批量匹配（与存储的 URI 一致），只移除引用，不删除源文件；
    //    完成后退出多选模式并刷新列表
    private fun removeSelectedSongs() {
        val selected = songAdapter.selectedFilePaths.toSet()
        if (selected.isEmpty()) return
        val removed = PlaylistManager.removeSongsByUris(this, playlistId, selected)
        songAdapter.exitSelectionMode()
        reload()
        Toast.makeText(this, "已移除 $removed 首歌曲", Toast.LENGTH_SHORT).show()
    }

    private fun formatTime(milliseconds: Long): String {
        val minutes = (milliseconds / 1000) / 60
        val seconds = (milliseconds / 1000) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }
}
