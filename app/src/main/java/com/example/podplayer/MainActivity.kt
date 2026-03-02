package com.example.podplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper 
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    
    private lateinit var playPauseButton: ImageButton
    private lateinit var backwardButton: ImageButton
    private lateinit var forwardButton: ImageButton
    private lateinit var speedButton: ImageButton
    private lateinit var volumeButton: ImageButton
    private lateinit var addLocalSongButton: ImageButton
    private lateinit var searchButton: ImageButton
    private lateinit var sortButton: ImageButton
    private lateinit var moreOptionsButton: ImageButton
    private lateinit var songTitleTextView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var currentTimeTextView: TextView
    private lateinit var totalTimeTextView: TextView
    private lateinit var speedOptionsLayout: LinearLayout
    private lateinit var songListRecyclerView: RecyclerView
    
    private var isPlaying = false
    private var currentSpeed = 1.0f
    private var currentVolume = 100 // 当前音量百分比
    private val handler = Handler()
    private var runnable: Runnable? = null
    
    private lateinit var songAdapter: SongAdapter
    private lateinit var playlistHeaderLayout: LinearLayout
    private lateinit var playlistTitleTextView: TextView
    private lateinit var songCountTextView: TextView
    private val songList = mutableListOf<Song>()
    private var currentSongIndex = 0
    
    // 文件选择器
    private val filePickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                addSongFromUri(uri)
            }
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        // 初始化视图
        initializeViews()
        
        // 创建示例播放列表
        createSamplePlaylist()
        
        // 设置RecyclerView
        setupRecyclerView()
        
        // 设置播放器控制
        setupPlayerControls()
        
        // 设置操作按钮
        setupActionButtons()
        
        // 启动自动播放更新
        startAutoPlay()
    }
    
    private fun initializeViews() {
        playPauseButton = findViewById(R.id.playPauseButton)
        backwardButton = findViewById(R.id.backwardButton)
        forwardButton = findViewById(R.id.forwardButton)
        speedButton = findViewById(R.id.speedButton)
        volumeButton = findViewById(R.id.volumeButton)
        addLocalSongButton = findViewById(R.id.addLocalSongButton)
        searchButton = findViewById(R.id.searchButton)
        sortButton = findViewById(R.id.sortButton)
        moreOptionsButton = findViewById(R.id.moreOptionsButton)
        songTitleTextView = findViewById(R.id.songTitleTextView)
        seekBar = findViewById(R.id.seekBar)
        currentTimeTextView = findViewById(R.id.currentTimeTextView)
        totalTimeTextView = findViewById(R.id.totalTimeTextView)
        speedOptionsLayout = findViewById(R.id.speedOptionsLayout)
        songListRecyclerView = findViewById(R.id.songListRecyclerView)
        
        // 设置时间显示
        totalTimeTextView.text = "03:00"
        currentTimeTextView.text = "00:00"
        
        // 设置进度条最大值（3分钟）
        seekBar.max = 180000

        // 新增：播放列表标题区域
        playlistHeaderLayout = findViewById(R.id.playlistHeaderLayout)
        playlistTitleTextView = findViewById(R.id.playlistTitleTextView)
        songCountTextView = findViewById(R.id.songCountTextView)
        
        // 更新歌曲数量显示
        updateSongCount()
    }
    
    // 新增：更新歌曲数量显示
    private fun updateSongCount() {
        songCountTextView.text = "${songList.size} 首歌曲"
    }

    // ✅ 新增：设置播放列表标题点击事件
    private fun setupPlaylistHeaderClick() {
        playlistHeaderLayout.setOnClickListener {
            if (songList.isNotEmpty()) {
                // 从第一首开始播放全部歌曲
                playSong(0)
                Toast.makeText(this, "开始播放全部歌曲", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "播放列表为空", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ✅ 新增：播放全部歌曲功能
    private fun playAllSongs() {
        if (songList.isNotEmpty()) {
            // 重置当前播放索引
            currentSongIndex = 0
            
            // 清除所有歌曲的播放状态
            songList.forEachIndexed { index, song ->
                songList[index] = song.copy(isPlaying = false)
            }
            
            // 播放第一首
            playSong(0)
            
            // 滚动到顶部
            songListRecyclerView.scrollToPosition(0)
        }
    }

    private fun createSamplePlaylist() {
        songList.addAll(listOf(
            Song(1, "夜曲", "周杰伦", "03:46", 226000, "十一月的萧邦", "2005", "MP3", "320kbps", "8.5MB", true),
            Song(2, "青花瓷", "周杰伦", "03:57", 237000, "我很忙", "2007", "MP3", "320kbps", "9.1MB"),
            Song(3, "稻香", "周杰伦", "03:43", 223000, "魔杰座", "2008", "MP3", "320kbps", "8.3MB"),
            Song(4, "告白气球", "周杰伦", "03:35", 215000, "周杰伦的床边故事", "2016", "MP3", "320kbps", "8.0MB"),
            Song(5, "七里香", "周杰伦", "04:05", 245000, "七里香", "2004", "MP3", "320kbps", "9.8MB"),
            Song(6, "简单爱", "周杰伦", "04:30", 270000, "范特西", "2001", "MP3", "320kbps", "10.8MB"),
            Song(7, "晴天", "周杰伦", "04:29", 269000, "叶惠美", "2003", "MP3", "320kbps", "10.7MB"),
            Song(8, "彩虹", "周杰伦", "04:24", 264000, "我很忙", "2007", "MP3", "320kbps", "10.5MB")
        ))
        currentSongIndex = 0
        updateCurrentSong()
        updateSeekBarForCurrentSong()
    }
    
private fun setupRecyclerView() {
    songAdapter = SongAdapter(
        songList,
        { song ->
            val index = songList.indexOf(song)
            if (index != -1 && index < songList.size) {
                playSong(index)
            }
        },
        { song ->
            showSongDetailDialog(song)
        }
    )
    
    songListRecyclerView.apply {
        layoutManager = LinearLayoutManager(this@MainActivity)
        adapter = songAdapter
    }
    
    // 添加滑动删除功能
    val swipeHelper = SongSwipeHelper { position ->
        if (position >= 0 && position < songList.size) {
            val song = songAdapter.getItem(position)
            showDeleteConfirmationDialog(song, position)
        }
    }
    
    ItemTouchHelper(swipeHelper).attachToRecyclerView(songListRecyclerView)
    // ✅ 新增：设置播放列表标题点击事件
    setupPlaylistHeaderClick()
}

private fun showDeleteConfirmationDialog(song: Song, position: Int) {
    AlertDialog.Builder(this)
        .setTitle("删除歌曲")
        .setMessage("确定要从播放列表中删除 \"${song.title}\" 吗？\n\n注意：此操作只会从播放列表中移除，不会删除文件本身。")
        .setPositiveButton("删除") { _, _ ->
            // 检查是否是当前播放的歌曲
            val wasPlaying = song.isPlaying
            
            // 从播放列表中删除
            songAdapter.removeItem(position)
            
            // 修复当前歌曲索引
            if (position < currentSongIndex) {
                currentSongIndex--
            } else if (position == currentSongIndex) {
                // 如果删除的是当前播放的歌曲
                if (songList.isNotEmpty()) {
                    // 自动播放下一首，如果当前是最后一首则播放第一首
                    val nextPosition = if (position >= songList.size) 0 else position
                    if (nextPosition < songList.size) {
                        playSong(nextPosition)
                    }
                } else {
                    // 播放列表为空，重置播放器
                    resetPlayer()
                }
            }
            updateSongCount()
            Toast.makeText(this, "已从播放列表移除", Toast.LENGTH_SHORT).show()
        }
        .setNegativeButton("取消") { _, _ ->
            // 用户取消，恢复项目
            songAdapter.notifyItemChanged(position)
        }
        .setOnCancelListener {
            // 对话框被取消，恢复项目
            songAdapter.notifyItemChanged(position)
        }
        .show()
}

private fun resetPlayer() {
    isPlaying = false
    currentSongIndex = 0 // 重置索引
    playPauseButton.setImageResource(R.drawable.ic_play)
    songTitleTextView.text = "播放列表为空"
    seekBar.progress = 0
    currentTimeTextView.text = "00:00"
    totalTimeTextView.text = "00:00"
}

    
    private fun showSongDetailDialog(song: Song) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.song_detail_dialog, null)
        
        // 填充歌曲详情
        dialogView.findViewById<TextView>(R.id.detailTitle).text = song.title
        dialogView.findViewById<TextView>(R.id.detailArtist).text = song.artist
        dialogView.findViewById<TextView>(R.id.detailAlbum).text = song.album
        dialogView.findViewById<TextView>(R.id.detailReleaseYear).text = song.releaseYear
        dialogView.findViewById<TextView>(R.id.detailFormat).text = song.format
        dialogView.findViewById<TextView>(R.id.detailBitrate).text = song.bitrate
        dialogView.findViewById<TextView>(R.id.detailFileSize).text = song.fileSize
        dialogView.findViewById<TextView>(R.id.detailDuration).text = song.duration
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView as View)
            .create()
        
        dialogView.findViewById<Button>(R.id.closeButton).setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }
    
    private fun setupPlayerControls() {
        // 播放按钮点击事件
        playPauseButton.setOnClickListener {
            try {
                if (isPlaying) {
                    pauseMusic()
                } else {
                    playMusic()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        // 快退按钮点击事件
        backwardButton.setOnClickListener {
            try {
                seekToPreviousSong()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        // 快进按钮点击事件
        forwardButton.setOnClickListener {
            try {
                seekToNextSong()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        // 播放速度按钮点击事件
        speedButton.setOnClickListener {
            toggleSpeedOptions()
        }
        
        // 音量控制按钮点击事件（增强版PopupWindow）
        volumeButton.setOnClickListener {
            showEnhancedVolumeControlPopup()
        }
        
        // 进度条拖动事件
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                try {
                    currentTimeTextView.text = formatTime(progress)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        
        // 播放速度选项点击事件
        findViewById<TextView>(R.id.speed1x).setOnClickListener { setPlaybackSpeed(1.0f) }
        findViewById<TextView>(R.id.speed1_5x).setOnClickListener { setPlaybackSpeed(1.5f) }
        findViewById<TextView>(R.id.speed2x).setOnClickListener { setPlaybackSpeed(2.0f) }
        findViewById<TextView>(R.id.speed2_5x).setOnClickListener { setPlaybackSpeed(2.5f) }
        findViewById<TextView>(R.id.speed3x).setOnClickListener { setPlaybackSpeed(3.0f) }
    }
    
    // 增强版音量控制PopupWindow（支持0-300%）
    private fun showEnhancedVolumeControlPopup() {
        val popupView = layoutInflater.inflate(R.layout.volume_control_popup, null)
        val volumeSeekBar = popupView.findViewById<SeekBar>(R.id.volumeSeekBar)
        val volumeText = popupView.findViewById<TextView>(R.id.volumeText)
        val volume50Button = popupView.findViewById<Button>(R.id.volume50Button)
        val volume100Button = popupView.findViewById<Button>(R.id.volume100Button)
        val volume200Button = popupView.findViewById<Button>(R.id.volume200Button)
        val volume300Button = popupView.findViewById<Button>(R.id.volume300Button)
        
        // 设置当前音量
        volumeSeekBar.progress = currentVolume
        volumeText.text = "音量: $currentVolume%"
        
        // SeekBar拖动事件
        volumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                currentVolume = progress
                volumeText.text = "音量: $currentVolume%"
                applyVolume(currentVolume)
            }
            
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        
        // 快速设置按钮
        volume50Button.setOnClickListener {
            volumeSeekBar.progress = 50
            currentVolume = 50
        }
        
        volume100Button.setOnClickListener {
            volumeSeekBar.progress = 100
            currentVolume = 100
        }
        
        volume200Button.setOnClickListener {
            volumeSeekBar.progress = 200
            currentVolume = 200
        }
        
        volume300Button.setOnClickListener {
            volumeSeekBar.progress = 300
            currentVolume = 300
        }
        
        val popupWindow = PopupWindow(popupView, 
            LinearLayout.LayoutParams.WRAP_CONTENT, 
            LinearLayout.LayoutParams.WRAP_CONTENT, 
            true)
        
        popupWindow.setBackgroundDrawable(ColorDrawable(Color.WHITE))
        popupWindow.elevation = 12f
        popupWindow.animationStyle = android.R.style.Animation_Dialog
        
        // 显示在音量按钮上方，居中显示
        val location = IntArray(2)
        volumeButton.getLocationOnScreen(location)
        val x = location[0] + volumeButton.width / 2 - popupView.width / 2
        val y = location[1] - popupView.height - 20
        
        popupWindow.showAtLocation(volumeButton, Gravity.NO_GRAVITY, x, y)
    }
    
    private fun applyVolume(percentage: Int) {
        // 这里可以添加实际的音量控制逻辑
        // 例如：mediaPlayer.setVolume(percentage / 100f, percentage / 100f)
        
        val displayText = when {
            percentage == 0 -> "静音"
            percentage <= 100 -> "音量: $percentage%"
            percentage <= 150 -> "音量: $percentage% (增强)"
            percentage <= 200 -> "音量: $percentage% (高增益)"
            percentage <= 250 -> "音量: $percentage% (超高)"
            else -> "音量: $percentage% (极限)"
        }
        
        songTitleTextView.text = displayText
        
        // 根据音量级别改变颜色
        val color = when {
            percentage == 0 -> Color.GRAY
            percentage <= 100 -> Color.BLACK
            percentage <= 150 -> Color.parseColor("#FF9800")
            percentage <= 200 -> Color.parseColor("#FF5722")
            percentage <= 250 -> Color.parseColor("#F44336")
            else -> Color.parseColor("#D32F2F")
        }
        
        songTitleTextView.setTextColor(color)
        
        // 显示音量变化提示
        if (percentage > 200) {
            Toast.makeText(this, "⚠️ 高音量警告：可能损伤听力！", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun setupActionButtons() {
        // 添加本地歌曲按钮
        addLocalSongButton.setOnClickListener {
            openFilePicker()
        }
        
        // 搜索按钮（预留功能）
        searchButton.setOnClickListener {
            Toast.makeText(this, "搜索功能开发中...", Toast.LENGTH_SHORT).show()
        }
        
        // 排序按钮（预留功能）
        sortButton.setOnClickListener {
            showSortOptions()
        }
        
        // 更多选项按钮（预留功能）
        moreOptionsButton.setOnClickListener {
            showMoreOptions()
        }
    }
    
    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_TITLE, "选择音频文件")
        }
        filePickerLauncher.launch(intent)
    }
    
    private fun addSongFromUri(uri: Uri) {
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    
                    val fileName = if (nameIndex >= 0) cursor.getString(nameIndex) else "未知歌曲"
                    val fileSize = if (sizeIndex >= 0) cursor.getLong(sizeIndex) else 0L
                    
                    // 估算时长（假设平均比特率128kbps）
                    val estimatedDuration = estimateDurationFromFileSize(fileSize)
                    
                    // 提取歌曲名（移除扩展名）
                    val songTitle = fileName.substringBeforeLast(".")
                    
                    // 创建新歌曲
                    val newSong = Song(
                        id = System.currentTimeMillis().toInt(),
                        title = songTitle,
                        artist = "本地文件",
                        duration = formatTime(estimatedDuration),
                        durationMillis = estimatedDuration,
                        fileSize = formatFileSize(fileSize),
                        isPlaying = false
                    )
                    
                    // 添加到播放列表
                    songList.add(newSong)
                    songAdapter.notifyItemInserted(songList.size - 1)
                    
                    // 滚动到新添加的歌曲
                    songListRecyclerView.scrollToPosition(songList.size - 1)
                    updateSongCount()
                    Toast.makeText(this, "已添加: $songTitle", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "添加失败: ${e.message}", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }
    
    private fun estimateDurationFromFileSize(fileSize: Long): Int {
        // 假设128kbps比特率，估算时长（毫秒）
        // 128kbps = 16KB/s
        return if (fileSize > 0) {
            ((fileSize * 1000) / (16 * 1024)).toInt()
        } else {
            180000 // 默认3分钟
        }
    }
    
    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "${bytes}B"
            bytes < 1024 * 1024 -> "${bytes / 1024}KB"
            else -> "${bytes / (1024 * 1024)}MB"
        }
    }
    
    private fun updateSeekBarForCurrentSong() {
        if (currentSongIndex in songList.indices) {
            val currentSong = songList[currentSongIndex]
            seekBar.max = currentSong.durationMillis
            totalTimeTextView.text = currentSong.duration
            seekBar.progress = 0
            currentTimeTextView.text = "00:00"
        }
    }
    
    private fun showSortOptions() {
        val options = arrayOf("按名称排序", "按艺术家排序", "按时长排序", "按添加时间排序")
        AlertDialog.Builder(this)
            .setTitle("排序方式")
            .setItems(options) { _: android.content.DialogInterface, which: Int ->
                when (which) {
                    0 -> sortSongsByTitle()
                    1 -> sortSongsByArtist()
                    2 -> sortSongsByDuration()
                    3 -> sortSongsByAddTime()
                }
            }
            .show()
    }
    
    private fun showMoreOptions() {
        val options = arrayOf("清空播放列表", "导出播放列表", "导入播放列表", "设置")
        AlertDialog.Builder(this)
            .setTitle("更多选项")
            .setItems(options) { _: android.content.DialogInterface, which: Int ->
                when (which) {
                    0 -> clearPlaylist()
                    1 -> exportPlaylist()
                    2 -> importPlaylist()
                    3 -> showSettings()
                }
            }
            .show()
    }
    
    private fun sortSongsByTitle() {
        songList.sortBy { it.title }
        songAdapter.notifyDataSetChanged()
        Toast.makeText(this, "已按名称排序", Toast.LENGTH_SHORT).show()
    }
    
    private fun sortSongsByArtist() {
        songList.sortBy { it.artist }
        songAdapter.notifyDataSetChanged()
        Toast.makeText(this, "已按艺术家排序", Toast.LENGTH_SHORT).show()
    }
    
    private fun sortSongsByDuration() {
        songList.sortBy { it.durationMillis }
        songAdapter.notifyDataSetChanged()
        Toast.makeText(this, "已按时长排序", Toast.LENGTH_SHORT).show()
    }
    
    private fun sortSongsByAddTime() {
        songList.reverse()
        songAdapter.notifyDataSetChanged()
        Toast.makeText(this, "已按添加时间排序", Toast.LENGTH_SHORT).show()
    }
    
    private fun clearPlaylist() {
        AlertDialog.Builder(this)
            .setTitle("清空播放列表")
            .setMessage("确定要清空所有歌曲吗？")
            .setPositiveButton("确定") { _: android.content.DialogInterface, _ ->
                songList.clear()
                songAdapter.notifyDataSetChanged()
                resetPlayer()
                updateSongCount()
                Toast.makeText(this, "播放列表已清空", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }
    
    private fun exportPlaylist() {
        Toast.makeText(this, "导出功能开发中...", Toast.LENGTH_SHORT).show()
    }
    
    private fun importPlaylist() {
        Toast.makeText(this, "导入功能开发中...", Toast.LENGTH_SHORT).show()
    }
    
    private fun showSettings() {
        Toast.makeText(this, "设置功能开发中...", Toast.LENGTH_SHORT).show()
    }
    
    private fun playSong(index: Int) {
        if (index in songList.indices) {
            // 更新之前播放歌曲的状态
            if (currentSongIndex in songList.indices) {
                songList[currentSongIndex] = songList[currentSongIndex].copy(isPlaying = false)
            }
            
            // 更新当前播放歌曲
            currentSongIndex = index
            songList[index] = songList[index].copy(isPlaying = true)
            
            // 更新UI和进度条
            updateCurrentSong()
            updateSeekBarForCurrentSong()
            songAdapter.notifyDataSetChanged()
            
            // 滚动到当前歌曲
            songListRecyclerView.scrollToPosition(index)
            
            // 开始播放
            isPlaying = true
            playPauseButton.setImageResource(R.drawable.ic_pause)
        }
    }
    
    private fun seekToPreviousSong() {
        if (currentSongIndex > 0) {
            playSong(currentSongIndex - 1)
        } else {
            // 如果是第一首，跳到最后一首
            playSong(songList.size - 1)
        }
    }
    
    private fun seekToNextSong() {
        if (currentSongIndex < songList.size - 1) {
            playSong(currentSongIndex + 1)
        } else {
            // 如果是最后一首，跳到第一首
            playSong(0)
        }
    }
    
    private fun updateCurrentSong() {
        if (currentSongIndex in songList.indices) {
            val currentSong = songList[currentSongIndex]
            songTitleTextView.text = "${currentSong.title} - ${currentSong.artist}"
        }
    }
    
    private fun playMusic() {
        isPlaying = true
        playPauseButton.setImageResource(R.drawable.ic_pause)
        updateCurrentSong()
    }
    
    private fun pauseMusic() {
        isPlaying = false
        playPauseButton.setImageResource(R.drawable.ic_play)
    }
    
    private fun toggleSpeedOptions() {
        if (speedOptionsLayout.visibility == View.VISIBLE) {
            speedOptionsLayout.visibility = View.GONE
        } else {
            speedOptionsLayout.visibility = View.VISIBLE
        }
    }
    
    private fun setPlaybackSpeed(speed: Float) {
        currentSpeed = speed
        speedOptionsLayout.visibility = View.GONE
        songTitleTextView.text = "播放速度: ${speed}x"
    }
    
    private fun formatTime(milliseconds: Int): String {
        return try {
            val minutes = TimeUnit.MILLISECONDS.toMinutes(milliseconds.toLong())
            val seconds = TimeUnit.MILLISECONDS.toSeconds(milliseconds.toLong()) % 60
            String.format("%02d:%02d", minutes, seconds)
        } catch (e: Exception) {
            "00:00"
        }
    }
    
    private fun startAutoPlay() {
        runnable = object : Runnable {
            override fun run() {
                if (isPlaying) {
                    try {
                        val currentProgress = seekBar.progress
                        val step = (1000 * currentSpeed).toInt()
                        val newProgress = currentProgress + step
                        
                        if (newProgress <= seekBar.max) {
                            seekBar.progress = newProgress
                            currentTimeTextView.text = formatTime(newProgress)
                        } else {
                            // 当前歌曲播放结束，自动播放下一首
                            seekToNextSong()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                handler.postDelayed(this, 1000)
            }
        }
        runnable?.let { handler.post(it) }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        runnable?.let { handler.removeCallbacks(it) }
    }
}