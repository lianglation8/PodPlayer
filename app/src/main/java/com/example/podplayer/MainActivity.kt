package com.example.podplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup  // ✅ 新增
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.ActionBar
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper 
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity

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
    private lateinit var settingsButton: ImageButton
    private lateinit var addButton: ImageButton
    private lateinit var playOrderButton: ImageButton
    private lateinit var songTitleTextView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var currentTimeTextView: TextView
    private lateinit var totalTimeTextView: TextView
    private lateinit var speedOptionsLayout: LinearLayout
    private lateinit var songListRecyclerView: RecyclerView
    // 播放列表头部（顶部行，点击播放全部歌曲）；✅ 应用 Logo 已上移到系统标题栏（ActionBar 左侧）
    private lateinit var playlistHeaderLayout: FrameLayout
    private lateinit var songCountTextView: TextView
    // ✅ 顶部行左侧的列表名 label（代替原"全部播放"标题）：显示当前播放歌曲所属的播放列表名（不属于则显示「全部」）
    private lateinit var currentPlaylistLabelTextView: TextView

    private var isPlaying = false
    // ✅ 当前曲目是否已真正加载播放（区分"暂停中"与"启动时仅恢复选中尚未加载"）
    private var isSongPrepared = false
    private var currentSpeed = 1.0f
    private var currentVolume = 100 // 当前音量百分比
    private val handler = Handler()
    private var runnable: Runnable? = null
    private var currentSongIndex = -1
    // ✅ 播放顺序模式：0=顺序播放，1=重复播放（单曲循环），2=乱序播放
    private var playOrderMode = 0
    
    private lateinit var songAdapter: SongAdapter
    private val songList = mutableListOf<Song>()
    
    // ✅ 倍速选项视图引用（用于高亮当前选中的倍速）
    private val speedOptionViews = mutableMapOf<Float, TextView>()
    
    // ✅ 音频播放器管理器：进程级单例（AudioPlayerManager object）。
    //    保留同名属性，全部调用点无需修改；横竖屏切换/Activity 重建时播放不中断
    private val audioPlayerManager: AudioPlayerManager
        get() = AudioPlayerManager

    // ✅ 界面层播放器监听器（onCreate 注册，onDestroy 注销）
    private lateinit var uiPlayerListener: AudioPlayerManager.PlaybackListener
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // ✅ 标题栏定制：背景 RGB(180,225,180)；文字"PodPlayer"居中显示，Logo 固定在左侧。
        //    （ActionBar 自带的标题/Logo 只能靠左，因此用纯代码构建的自定义视图实现居中；
        //      不新增布局文件、不重置显示标志位组合，稳定性优先）
        val titleBarView = FrameLayout(this).apply {
            // 铺满整条标题栏，"PodPlayer"才能相对标题栏整体居中
            layoutParams = ActionBar.LayoutParams(
                ActionBar.LayoutParams.MATCH_PARENT,
                ActionBar.LayoutParams.MATCH_PARENT
            )
        }
        val titleLogoView = ImageView(this).apply {
            setImageResource(R.drawable.ic_app_logo_titlebar)
            contentDescription = "PodPlayer"
            val density = resources.displayMetrics.density
            layoutParams = FrameLayout.LayoutParams(
                (30 * density).toInt(), (30 * density).toInt(),
                Gravity.START or Gravity.CENTER_VERTICAL
            ).apply { marginStart = (8 * density).toInt() }
        }
        val centerTitleTextView = TextView(this).apply {
            text = "PodPlayer"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(135, 0, 20))
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        titleBarView.addView(titleLogoView)
        titleBarView.addView(centerTitleTextView)
        supportActionBar?.apply {
            // ✅ 标题栏背景 RGB(180,225,180)
            setBackgroundDrawable(ColorDrawable(Color.rgb(180, 225, 180)))
            // ✅ 关闭自带标题与 home 区（两者都只能靠左），改用上面的自定义视图：Logo 在左、标题居中
            setDisplayHomeAsUpEnabled(false)
            setDisplayShowHomeEnabled(false)
            setDisplayShowTitleEnabled(false)
            setDisplayShowCustomEnabled(true)
            setCustomView(titleBarView)
        }
        
        initializeViews()
        setupRecyclerView()
        setupClickListeners()
        setupSeekBar()
        setupSpeedOptions()
        
        // 初始化音频播放器（进程级单例，重复调用安全）
        initializeAudioPlayer()
        // ✅ 不再内置测试歌曲：列表初始为空，由用户通过"+"→"添加音乐"自行添加
        updateSongCount()
        
        // ✅ 播放队列回调：锁屏/通知栏切歌时由 PlaybackQueue 在主线程回调，同步本界面
        PlaybackQueue.onPositionChanged = { index -> onQueuePositionChanged(index) }
        
        // ✅ 若从播放列表详情页"播放列表"跳转而来（Intent 携带 playlist_id，
        //    主界面被系统回收后重建走 onCreate 的场景）：先清空并加载该播放列表的歌曲
        val playlistLoaded = handleLoadPlaylistIntent()

        // ✅ 若后台播放仍在进行（如 Activity 被系统重建），把界面同步回当前播放状态；
        //    否则先恢复上次退出前的完整播放列表（此前只恢复最后一首，其余歌曲在进程
        //    完全退出后全部丢失），再按原逻辑恢复上次播放的歌曲（仅选中，不自动播放）
        if (!syncWithActivePlayback()) {
            if (!playlistLoaded) {
                restorePersistedQueue()
            }
            restoreLastPlayedSong()
        }
        
        // ✅ 未播放状态下强制显示"播放"三角形图标（首次启动时正确显示播放键）
        updatePlayPauseButton()
    }

    // ✅ 回到前台时的同步逻辑：
    //    1) 从播放列表详情页按下"播放列表"按钮后会以 CLEAR_TOP|SINGLE_TOP 跳转回本界面
    //       （复用返回栈中的现有实例，不会走 onCreate），Intent 携带 playlist_id：
    //       清空主界面原有的歌曲列表并加载该播放列表的歌曲，再同步播放状态；
    //    2) 普通回前台：同步进行中的播放——歌曲标题、列表高亮、进度条，
    //       以及顶部行左侧的列表名 label（属于某列表显示其名，否则「全部」）。
    //       没有进行中的播放时 syncWithActivePlayback() 直接返回 false，不会改动界面。
    override fun onResume() {
        super.onResume()
        if (!handleLoadPlaylistIntent()) {
            syncWithActivePlayback()
        }
    }

    // ✅ 复用返回栈中已有实例时系统回调 onNewIntent：更新 intent，
    //    供 onResume 读取新携带的 playlist_id（否则 getIntent() 仍是旧 intent）
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    // ✅ 处理"加载播放列表"意图：Intent 携带 EXTRA_PLAYLIST_ID 时清空主界面歌曲列表
    //    并加载该播放列表的全部歌曲；处理后立即移除 extra，避免之后每次回到前台
    //    都重复清空/重载。返回是否执行了加载（执行时内部已做播放状态同步）。
    private fun handleLoadPlaylistIntent(): Boolean {
        val playlistId = intent.getLongExtra(PlaylistDetailActivity.EXTRA_PLAYLIST_ID, -1L)
        if (playlistId == -1L) return false
        intent.removeExtra(PlaylistDetailActivity.EXTRA_PLAYLIST_ID)
        loadPlaylistIntoMainList(playlistId)
        return true
    }

    // ✅ 清空主界面歌曲列表并加载指定播放列表的全部歌曲（替换而非追加）：
    //    与"添加音乐"一致用 buildSongFromUri 解析元数据；个别文件解析失败时
    //    回退为文件名占位，保证列表与播放队列快照数量一致。
    //    队列快照（PlaybackQueue）保持播放列表页提交的内容不动（正在播放中），
    //    加载完成后由 syncWithActivePlayback() 同步高亮/标题/进度/顶部列表名。
    private fun loadPlaylistIntoMainList(playlistId: Long) {
        val playlist = PlaylistManager.load(this).firstOrNull { it.id == playlistId } ?: return
        songList.clear()
        playlist.songUris.forEachIndexed { index, uriString ->
            val uri = Uri.parse(uriString)
            val song = buildSongFromUri(uri) ?: Song(
                id = index,
                title = uri.lastPathSegment ?: "未知标题",
                artist = "未知艺术家",
                duration = "00:00",
                durationMillis = 0,
                filePath = uriString
            )
            songList.add(song)
        }
        songAdapter.notifyDataSetChanged()
        updateSongCount()

        // ✅ 正在播放的歌曲先按 filePath 对齐到重载后的列表，并用列表中的实例刷新队列快照：
        //    主界面与播放列表页解析标题的方式不同（文件名 vs 音频内嵌元数据），若直接
        //    依赖 syncWithActivePlayback 的"标题+路径"匹配可能对不齐（会在列表尾部多出
        //    重复行且不高亮），因此这里按唯一路径对齐并整体重提交队列快照
        //    （仅更新数据镜像，不触碰正在播放的播放器，播放进度不受影响）。
        val current = PlaybackQueue.currentSong
        if (current != null && !current.filePath.isNullOrEmpty()) {
            val currentIndexInList = songList.indexOfFirst { it.filePath == current.filePath }
            if (currentIndexInList != -1) {
                PlaybackQueue.submit(songList.toList(), currentIndexInList, PlaybackQueue.orderMode)
            }
        }

        syncWithActivePlayback()

        // ✅ 持久化队列快照：主界面列表=该播放列表的内容，下次完全退出后照此恢复
        persistQueueState()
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
        settingsButton = findViewById(R.id.settingsButton)
        addButton = findViewById(R.id.addButton)
        playOrderButton = findViewById(R.id.playOrderButton)
        songTitleTextView = findViewById(R.id.songTitleTextView)
        seekBar = findViewById(R.id.seekBar)
        currentTimeTextView = findViewById(R.id.currentTimeTextView)
        totalTimeTextView = findViewById(R.id.totalTimeTextView)
        speedOptionsLayout = findViewById(R.id.speedOptionsLayout)
        songListRecyclerView = findViewById(R.id.songListRecyclerView)
        playlistHeaderLayout = findViewById(R.id.playlistHeaderLayout)
        songCountTextView = findViewById(R.id.songCountTextView)
        currentPlaylistLabelTextView = findViewById(R.id.currentPlaylistLabelTextView)
    }
    
    private fun initializeAudioPlayer() {
        // ✅ 进程级单例：重复调用安全；使用 applicationContext，不随 Activity 销毁
        AudioPlayerManager.init(applicationContext)
        setupAudioPlayerListener()
    }
    
    private fun setupAudioPlayerListener() {
        uiPlayerListener = object : AudioPlayerManager.PlaybackListener {
            override fun onProgressUpdate(position: Long, duration: Long) {
                runOnUiThread {
                    updateProgress(position, duration)
                }
            }
            
            override fun onPlaybackStateChanged(isPlaying: Boolean) {
                runOnUiThread {
                    this@MainActivity.isPlaying = isPlaying

                    // ✅ 播放器就绪后用真实时长刷新进度条上限与总时长显示
                    val duration = audioPlayerManager.getDuration()
                    if (duration > 0) {
                        seekBar.max = duration.toInt()
                        totalTimeTextView.text = formatTime(duration)
                    }

                    // ✅ 开始播放时启动真实进度轮询（时间戳随实际播放推进）
                    if (isPlaying) {
                        startProgressPolling()
                    }
                    updatePlayPauseButton()
                }
            }
            
            override fun onPlaybackCompleted() {
                // ✅ "播完自动切歌"已移至 PlaybackService（保证锁屏/后台时也按播放顺序继续），
                //    界面状态由随后的 onPlaybackStateChanged 自动刷新，这里无需处理
            }

            override fun onPlayerError(message: String) {
                runOnUiThread {
                    // ✅ 播放失败（文件损坏或格式不受支持，如 WMA）：明确提示并复位播放状态
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                    isPlaying = false
                    isSongPrepared = false
                    stopProgressPolling()
                    updatePlayPauseButton()
                }
            }
        }
        audioPlayerManager.addPlaybackListener(uiPlayerListener)
    }

    // ✅ 真实播放进度轮询：定期从 ExoPlayer 读取播放位置，刷新进度条与当前时间
    private fun startProgressPolling() {
        stopProgressPolling()
        val newRunnable = object : Runnable {
            override fun run() {
                if (isPlaying && isSongPrepared) {
                    val duration = audioPlayerManager.getDuration()
                    val position = audioPlayerManager.getCurrentPosition()
                    if (duration > 0) {
                        updateProgress(position, duration)
                    }
                    handler.postDelayed(this, 500)
                }
            }
        }
        runnable = newRunnable
        handler.post(newRunnable)
    }

    // ✅ 停止进度轮询
    private fun stopProgressPolling() {
        runnable?.let {
            handler.removeCallbacks(it)
        }
        runnable = null
    }
    
    private fun setupRecyclerView() {
        songAdapter = SongAdapter(
            songList,
            { song ->
                val index = songList.indexOf(song)
                if (index != -1) {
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
        
        // 设置播放列表标题点击事件
        setupPlaylistHeaderClick()
    }
    
    private fun setupPlaylistHeaderClick() {
        playlistHeaderLayout.setOnClickListener {
            if (songList.isNotEmpty()) {
                // 从第一首开始播放全部歌曲
                playAllSongs()
                Toast.makeText(this, "开始播放全部歌曲", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "播放列表为空", Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun setupClickListeners() {
        playPauseButton.setOnClickListener {
            togglePlayPause()
        }
        
        backwardButton.setOnClickListener {
            seekBackward()
        }
        
        forwardButton.setOnClickListener {
            seekForward()
        }
        
        speedButton.setOnClickListener {
            toggleSpeedOptions()
        }
        
        volumeButton.setOnClickListener {
            showVolumeControl()
        }
        
        addLocalSongButton.setOnClickListener {
            openFilePicker()
        }
        
        searchButton.setOnClickListener {
            // 搜索功能待实现
            Toast.makeText(this, "搜索功能开发中", Toast.LENGTH_SHORT).show()
        }
        
        sortButton.setOnClickListener {
            // 排序功能待实现
            Toast.makeText(this, "排序功能开发中", Toast.LENGTH_SHORT).show()
        }
        
        moreOptionsButton.setOnClickListener {
            showMoreOptions()
        }

        // ✅ 三点按钮：弹出设置页面（暂时空白，后续添加功能）
        settingsButton.setOnClickListener {
            showSettingsDialog()
        }

        // ✅ 加号按钮：弹出上拉菜单（添加列表 / 添加音乐）
        addButton.setOnClickListener {
            showAddMenu()
        }

        // ✅ 播放顺序按钮：点击循环切换 顺序播放 → 重复播放 → 乱序播放
        playOrderButton.setOnClickListener {
            cyclePlayOrder()
        }
    }
    
    private fun setupSeekBar() {
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    // 拖动中实时预览当前时间
                    currentTimeTextView.text = formatTime(progress.toLong())
                }
            }
            
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                seekBar?.let {
                    val targetPosition = it.progress.toLong()
                    audioPlayerManager.seekTo(targetPosition)
                    currentTimeTextView.text = formatTime(targetPosition)
                }
            }
        })
    }
    
    private fun setupSpeedOptions() {
        val speedOptions = mapOf(
            R.id.speed1x to 1.0f,
            R.id.speed1_5x to 1.5f,
            R.id.speed2x to 2.0f,
            R.id.speed2_5x to 2.5f,
            R.id.speed3x to 3.0f
        )
        
        speedOptions.forEach { (viewId, speed) ->
            val optionView = findViewById<TextView>(viewId)
            speedOptionViews[speed] = optionView
            optionView.setOnClickListener {
                setPlaybackSpeed(speed)
                speedOptionsLayout.visibility = View.GONE
            }
        }
        
        // ✅ 初始高亮默认倍速
        updateSpeedOptionHighlight()
    }
    
    private fun playSong(index: Int) {
        // ✅ 彻底清理之前的定时器
        runnable?.let { 
            handler.removeCallbacks(it) 
            runnable = null
        }
        
        if (index < 0 || index >= songList.size) return
        
        // 停止当前播放
        audioPlayerManager.stop()
        
        // 重置所有歌曲状态（兼容API 21+）
        val updatedList = songList.map { it.copy(isPlaying = false) }.toMutableList()
        songList.clear()
        songList.addAll(updatedList)
        
        // 设置当前歌曲
        currentSongIndex = index
        val song = songList[index]
        val updatedSong = song.copy(isPlaying = true)
        songList[index] = updatedSong
        
        // 更新UI
        songTitleTextView.text = "${song.title} - ${song.artist}"
        songAdapter.notifyDataSetChanged()
        updateCurrentPlaylistLabel(song)

        // 播放音频
        
        // 播放音频
        if (!song.filePath.isNullOrEmpty()) {
            // ✅ 统一交给播放器：MediaItem.fromUri 同时支持 http/https 网络流与 content:// 本地文件，
            //    并携带标题/艺术家元数据（供锁屏与通知栏显示）
            audioPlayerManager.setPlaybackSpeed(currentSpeed)
            audioPlayerManager.play(song)
        } else {
            // 无音频来源（不应出现）：提示后不播放
            Toast.makeText(this, "该歌曲没有可播放的音频文件", Toast.LENGTH_SHORT).show()
            return
        }
        
        // ✅ 把歌单快照/当前位置/播放顺序镜像到进程级 PlaybackQueue（供锁屏切歌使用），
        //    并启动前台服务：锁屏/通知栏可控制播放
        PlaybackQueue.submit(songList.toList(), index, playOrderMode)
        ensureNotificationPermission()
        PlaybackService.start(this)
        
        // ✅ 记录当前播放的歌曲（供下次启动时恢复选中），并标记已真正加载
        saveLastPlayedSong(song)
        // ✅ 持久化完整播放队列快照（供下次完全退出后恢复整个列表）
        persistQueueState()
        isSongPrepared = true
        
        isPlaying = true
        updatePlayPauseButton()

        // ✅ 启动真实进度轮询（进度/时间戳来自 ExoPlayer 实时位置）
        startProgressPolling()
    }
   
    // ✅ 锁屏/通知栏切歌后由 PlaybackQueue 回调（主线程）：把界面同步到新的当前歌曲
    private fun onQueuePositionChanged(index: Int) {
        val song = PlaybackQueue.songs.getOrNull(index) ?: return
        // 优先按 标题+路径 在当前列表中匹配（列表可能在后台被增删）
        var listIndex = songList.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
        if (listIndex == -1) {
            songList.add(song)
            songAdapter.notifyItemInserted(songList.size - 1)
            updateSongCount()
            listIndex = songList.size - 1
        }
        currentSongIndex = listIndex
        for (i in songList.indices) {
            songList[i] = songList[i].copy(isPlaying = i == listIndex)
        }
        songAdapter.notifyDataSetChanged()

        songTitleTextView.text = "${song.title} - ${song.artist}"
        val duration = AudioPlayerManager.getDuration()
        val totalMs = if (duration > 0) duration else song.durationMillis.toLong()
        seekBar.max = totalMs.toInt()
        seekBar.progress = 0
        currentTimeTextView.text = formatTime(0)
        totalTimeTextView.text = formatTime(totalMs)
        updateCurrentPlaylistLabel(song)
        songListRecyclerView.scrollToPosition(listIndex)

        isSongPrepared = true
        saveLastPlayedSong(song)
        // ✅ 锁屏/通知栏切歌后当前歌曲变化，同步持久化队列快照中的"当前歌曲"
        persistQueueState()
    }

    // ✅ Activity 被系统重建时（如未被 configChanges 覆盖的配置变更），若后台播放仍在进行，
    //    直接把界面同步回当前播放状态（而不是重置为"未播放"）。
    //    返回 false 表示当前没有进行中的播放，走原恢复逻辑。
    private fun syncWithActivePlayback(): Boolean {
        if (!AudioPlayerManager.isPlaybackActive()) return false
        val song = PlaybackQueue.currentSong ?: return false

        var index = songList.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
        if (index == -1) {
            songList.add(song)
            songAdapter.notifyItemInserted(songList.size - 1)
            updateSongCount()
            index = songList.size - 1
        }
        currentSongIndex = index
        for (i in songList.indices) {
            songList[i] = songList[i].copy(isPlaying = i == index)
        }
        songAdapter.notifyDataSetChanged()

        songTitleTextView.text = "${song.title} - ${song.artist}"
        val duration = AudioPlayerManager.getDuration()
        val totalMs = if (duration > 0) duration else song.durationMillis.toLong()
        seekBar.max = totalMs.toInt()
        updateCurrentPlaylistLabel(song)
        currentTimeTextView.text = formatTime(AudioPlayerManager.getCurrentPosition())
        totalTimeTextView.text = formatTime(totalMs)
        songListRecyclerView.scrollToPosition(index)

        isPlaying = AudioPlayerManager.isPlaying()
        isSongPrepared = true
        if (isPlaying) startProgressPolling()
        updatePlayPauseButton()
        return true
    }

    // ✅ Android 13+ 需要通知权限才能显示锁屏/通知栏的播放控制通知
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    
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
    
    private fun updateProgress(position: Long, duration: Long) {
        seekBar.progress = position.toInt()
        seekBar.max = duration.toInt()
        currentTimeTextView.text = formatTime(position)
        totalTimeTextView.text = formatTime(duration)
    }
    
    private fun togglePlayPause() {
        if (isPlaying) {
            pausePlayback()
        } else {
            resumePlayback()
        }
    }
    
    private fun pausePlayback() {
        isPlaying = false
        audioPlayerManager.pause()
        // ✅ 停止进度轮询
        stopProgressPolling()
        // ✅ 彻底清理定时器
        runnable?.let { 
            handler.removeCallbacks(it) 
            runnable = null
        }

        updatePlayPauseButton()
    }
    
    private fun resumePlayback() {
        if (currentSongIndex >= 0 && currentSongIndex < songList.size) {
            // ✅ 仅恢复选中但尚未真正加载（如启动时恢复的上次歌曲），从头播放该歌曲
            if (!isSongPrepared) {
                playSong(currentSongIndex)
                return
            }
            isPlaying = true
            // ✅ 统一由 ExoPlayer 从暂停位置继续播放（本地/网络音频均如此）
            audioPlayerManager.resume()
            startProgressPolling()
            updatePlayPauseButton()
        } else {
            // 如果没有歌曲在播放，播放第一首
            if (songList.isNotEmpty()) {
                playSong(0)
            }
        }
    }
    
    private fun seekBackward() {
        // ✅ 从 ExoPlayer 读取当前位置（未加载时退回进度条值），真实跳转
        val currentPosition = if (isSongPrepared) audioPlayerManager.getCurrentPosition() else seekBar.progress.toLong()
        val newPosition = maxOf(0, currentPosition - 10000) // 后退10秒
        audioPlayerManager.seekTo(newPosition)
        updateProgress(newPosition, maxOf(audioPlayerManager.getDuration(), newPosition))
    }
    
    private fun seekForward() {
        // ✅ 从 ExoPlayer 读取当前位置（未加载时退回进度条值），真实跳转
        val currentPosition = if (isSongPrepared) audioPlayerManager.getCurrentPosition() else seekBar.progress.toLong()
        val totalDuration = if (seekBar.max > 0) seekBar.max.toLong() else audioPlayerManager.getDuration()
        val newPosition = minOf(totalDuration, currentPosition + 10000) // 前进10秒
        audioPlayerManager.seekTo(newPosition)
        updateProgress(newPosition, maxOf(totalDuration, newPosition))
    }
    
    private fun updatePlayPauseButton() {
        playPauseButton.setImageResource(
            if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
    }
    
    private fun setPlaybackSpeed(speed: Float) {
        currentSpeed = speed
        audioPlayerManager.setPlaybackSpeed(speed) 
        // ✅ 更新倍速选项的高亮显示，让用户看到当前倍速
        updateSpeedOptionHighlight()
        // 注意：模拟播放的Runnable每个tick都会读取最新的currentSpeed，
        // 因此修改倍速会在下一次进度更新时立即生效；网络音频由ExoPlayer直接应用
        Toast.makeText(this, "播放速度: ${speed}x", Toast.LENGTH_SHORT).show()
    }
    
    // ✅ 高亮当前选中的倍速选项
    private fun updateSpeedOptionHighlight() {
        speedOptionViews.forEach { (speed, view) ->
            if (speed == currentSpeed) {
                view.setTextColor(0xFF1976D2.toInt())
                view.setTypeface(null, android.graphics.Typeface.BOLD)
            } else {
                view.setTextColor(0xFF333333.toInt())
                view.setTypeface(null, android.graphics.Typeface.NORMAL)
            }
        }
    }
    
    private fun toggleSpeedOptions() {
        speedOptionsLayout.visibility = if (speedOptionsLayout.visibility == View.VISIBLE) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    private fun showVolumeControl() {
        val popupView = LayoutInflater.from(this).inflate(R.layout.volume_control_popup, null)
        val popupWindow = PopupWindow(
            popupView,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )

        val volumeSeekBar = popupView.findViewById<SeekBar>(R.id.volumeSeekBar)
        val volumeText = popupView.findViewById<TextView>(R.id.volumeText)

        volumeSeekBar.progress = currentVolume
        volumeText.text = "音量: $currentVolume%"

        // ✅ 移除closeButton引用，使用外部点击关闭
        // popupView.setOnClickListener { popupWindow.dismiss() }

        volumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    currentVolume = progress
                    volumeText.text = "音量: $currentVolume%"
                    val volumeLevel = progress / 100f
                    audioPlayerManager.setVolume(volumeLevel)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // ✅ 设置音量按钮点击事件（使用现有的按钮）
        popupView.findViewById<Button>(R.id.volume50Button).setOnClickListener {
            volumeSeekBar.progress = 50
            currentVolume = 50
            volumeText.text = "音量: 50%"
            audioPlayerManager.setVolume(0.5f)
        }

        popupView.findViewById<Button>(R.id.volume100Button).setOnClickListener {
            volumeSeekBar.progress = 100
            currentVolume = 100
            volumeText.text = "音量: 100%"
            audioPlayerManager.setVolume(1.0f)
        }

        popupView.findViewById<Button>(R.id.volume200Button).setOnClickListener {
            volumeSeekBar.progress = 200
            currentVolume = 200
            volumeText.text = "音量: 200%"
            audioPlayerManager.setVolume(2.0f)
        }

        popupView.findViewById<Button>(R.id.volume300Button).setOnClickListener {
            volumeSeekBar.progress = 300
            currentVolume = 300
            volumeText.text = "音量: 300%"
            audioPlayerManager.setVolume(3.0f)
        }

        popupWindow.setBackgroundDrawable(ColorDrawable(Color.WHITE))

        // ✅ 预测量弹窗尺寸，用于计算显示位置
        popupView.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupWidth = popupView.measuredWidth
        val popupHeight = popupView.measuredHeight

        // ✅ 用窗口坐标精确定位：弹窗底边位于音量按钮上方20dp，水平方向与按钮居中对齐
        // （showAsDropDown 在部分设备上会被系统自动调整位置导致贴得太近，
        //   改用 getLocationInWindow + showAtLocation 手动定位，位置完全可控）
        val margin = (20 * resources.displayMetrics.density).toInt()
        val anchorLocation = IntArray(2)
        volumeButton.getLocationInWindow(anchorLocation)
        val x = anchorLocation[0] + (volumeButton.width - popupWidth) / 2
        val y = anchorLocation[1] - popupHeight - margin
        popupWindow.showAtLocation(volumeButton, Gravity.NO_GRAVITY, x, y)
    }
    
    private fun showMoreOptions() {
        val options = arrayOf("导出播放列表", "导入播放列表", "清空播放列表", "设置")
        AlertDialog.Builder(this)
            .setTitle("更多选项")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> exportPlaylist()
                    1 -> importPlaylist()
                    2 -> clearPlaylist()
                    // ✅ 接入真正的设置弹窗（此前误调了"开发中"stub，设置页永远打不开）
                    3 -> showSettingsDialog()
                }
            }
            .show()
    }
    
    private fun exportPlaylist() {
        Toast.makeText(this, "导出功能开发中", Toast.LENGTH_SHORT).show()
    }
    
    private fun importPlaylist() {
        Toast.makeText(this, "导入功能开发中", Toast.LENGTH_SHORT).show()
    }
    
    // ✅ 设置页面：配置文件选择页扫描的音频格式（SharedPreferences 持久化，见 AppSettings）
    private fun showSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_settings, null)
        val formatCheckBoxes = mapOf(
            "mp3" to view.findViewById<CheckBox>(R.id.formatCheckBoxMp3),
            "wma" to view.findViewById<CheckBox>(R.id.formatCheckBoxWma),
            "aac" to view.findViewById<CheckBox>(R.id.formatCheckBoxAac),
            "flac" to view.findViewById<CheckBox>(R.id.formatCheckBoxFlac),
            "m4a" to view.findViewById<CheckBox>(R.id.formatCheckBoxM4a),
            "ogg" to view.findViewById<CheckBox>(R.id.formatCheckBoxOgg),
            "wav" to view.findViewById<CheckBox>(R.id.formatCheckBoxWav)
        )

        // 回显已保存的格式配置
        val savedFormats = AppSettings.getSupportedFormats(this)
        formatCheckBoxes.forEach { (format, checkBox) ->
            checkBox.isChecked = format in savedFormats
        }

        AlertDialog.Builder(this)
            .setTitle("设置")
            .setView(view)
            .setPositiveButton("保存") { _, _ ->
                val selected = formatCheckBoxes.filterValues { it.isChecked }.keys
                AppSettings.setSupportedFormats(this, selected)
                Toast.makeText(
                    this,
                    "已保存：扫描 ${selected.sorted().joinToString(" / ")} 格式",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }
    
    // ✅ 弹出上拉菜单：添加列表（播放列表管理页）/ 添加音乐（文件选择页）
    private fun showAddMenu() {
        // gravity = TOP：让菜单在按钮上方弹出（上拉菜单）
        val popupMenu = PopupMenu(this, addButton, Gravity.TOP or Gravity.END)
        popupMenu.menu.add(0, MENU_ADD_PLAYLIST, 0, "添加列表")
        popupMenu.menu.add(0, MENU_ADD_MUSIC, 1, "添加音乐")
        popupMenu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_ADD_PLAYLIST ->
                    // ✅ 打开播放列表管理页面（队列式列表 + 末尾加号新增播放列表）
                    startActivity(Intent(this, PlaylistActivity::class.java))
                MENU_ADD_MUSIC ->
                    openMusicFilePicker()
            }
            true
        }
        popupMenu.show()
    }
    
    // ✅ 点击循环切换播放顺序模式并更新按钮图标：
    // 顺序播放（上下反向箭头）→ 重复播放（循环箭头中间加"1"）→ 乱序播放（交叉的两个箭头）
    // ✅ 播放顺序按钮图标随模式切换（与 playOrderMode 一一对应）
    private fun updatePlayOrderButtonIcon() {
        playOrderButton.setImageResource(
            when (playOrderMode) {
                1 -> R.drawable.ic_order_repeat_one
                2 -> R.drawable.ic_order_shuffle
                else -> R.drawable.ic_order_sequential
            }
        )
    }

    private fun cyclePlayOrder() {
        playOrderMode = (playOrderMode + 1) % 3
        updatePlayOrderButtonIcon()
        val modeName = when (playOrderMode) {
            1 -> "重复播放"
            2 -> "乱序播放"
            else -> "顺序播放"
        }
        // ✅ 同步到进程级播放队列：锁屏/通知栏切歌时按新模式工作
        PlaybackQueue.setOrderMode(playOrderMode)
        // ✅ 持久化播放顺序模式，完全退出后重启仍保持
        persistQueueState()
        Toast.makeText(this, "播放顺序：$modeName", Toast.LENGTH_SHORT).show()
    }
    
    private fun clearPlaylist() {
        if (songList.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("清空播放列表")
                .setMessage("确定要清空所有歌曲吗？")
                .setPositiveButton("确定") { _, _ ->
                    audioPlayerManager.stop()
                    songList.clear()
                    songAdapter.notifyDataSetChanged()
                    updateSongCount()
                    resetPlayerUI()
                    // ✅ 同步清空进程级播放队列，并停止锁屏/通知栏控制服务
                    PlaybackQueue.clear()
                    PlaybackService.stopNow(this)
                    // ✅ 同步清空持久化的队列快照与"上次播放"记录：
                    //    否则下次启动会把已清空的列表/歌曲又恢复出来
                    PlaybackStateStore.clear(this)
                    clearLastPlayedSong()
                    Toast.makeText(this, "播放列表已清空", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }
    
    private fun resetPlayerUI() {
        songTitleTextView.text = "歌曲标题 - 艺术家"
        seekBar.progress = 0
        currentTimeTextView.text = "00:00"
        totalTimeTextView.text = "00:00"
        isPlaying = false
        isSongPrepared = false
        currentSongIndex = -1
        updatePlayPauseButton()
    }
    
    private fun showDeleteConfirmationDialog(song: Song, position: Int) {
        AlertDialog.Builder(this)
            .setTitle("删除歌曲")
            .setMessage("确定要删除《${song.title}》吗？")
            .setPositiveButton("删除") { _, _ ->
                removeSong(position)
            }
            .setNegativeButton("取消", null)
            .show()
    }
    
    private fun removeSong(position: Int) {
        val wasPlaying = songList[position].isPlaying
        songAdapter.removeItem(position)
        updateSongCount()
        
        if (wasPlaying) {
            audioPlayerManager.stop()
            isPlaying = false
            updatePlayPauseButton()
            resetPlayerUI()
            // ✅ 删除的是正在播放的歌曲：一并清除"上次播放"记录，
            //    避免下次启动把它单独恢复回列表
            clearLastPlayedSong()
        }
        
        // 调整当前播放索引
        if (position < currentSongIndex) {
            currentSongIndex--
        } else if (position == currentSongIndex) {
            currentSongIndex = -1
        }

        // ✅ 同步进程级播放队列（锁屏切歌使用与界面一致的列表）
        PlaybackQueue.removeAt(position)
        // ✅ 持久化队列快照（删除歌曲后重启按新列表恢复）
        persistQueueState()
    }
    
    // ✅ 更新顶部行左侧的列表名 label（代替原"全部播放"标题）：
    //    当前播放歌曲属于某个播放列表时显示该列表名（属于多个时取第一个），不属于任何列表则显示「全部」
    private fun updateCurrentPlaylistLabel(song: Song?) {
        if (song == null) {
            currentPlaylistLabelTextView.text = "全部"
            return
        }
        val playlistName = PlaylistManager.load(this)
            .firstOrNull { playlist -> playlist.songUris.contains(song.filePath) }
            ?.name
        currentPlaylistLabelTextView.text = playlistName ?: "全部"
    }

    private fun updateSongCount() {
        val count = songList.size
        songCountTextView.text = "$count 首歌曲"
    }
    
    private fun formatTime(milliseconds: Long): String {
        val minutes = (milliseconds / 1000) / 60
        val seconds = (milliseconds / 1000) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }
    
    companion object {
        // ✅ 上次播放歌曲的持久化存储（SharedPreferences，应用私有 XML 文件）
        private const val PREFS_NAME = "player_state"
        private const val KEY_LAST_PLAYED_TITLE = "last_played_title"
        private const val KEY_LAST_PLAYED_URI = "last_played_uri"
        
        // ✅ 加号按钮上拉菜单的菜单项 id
        private const val MENU_ADD_PLAYLIST = 1
        private const val MENU_ADD_MUSIC = 2
    }
    
    private fun showSongDetailDialog(song: Song) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.song_detail_dialog, null)
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        // 填充歌曲详情
        dialogView.findViewById<TextView>(R.id.detailTitle).text = song.title
        dialogView.findViewById<TextView>(R.id.detailArtist).text = song.artist
        dialogView.findViewById<TextView>(R.id.detailAlbum).text = song.album
        dialogView.findViewById<TextView>(R.id.detailDuration).text = song.duration
        dialogView.findViewById<TextView>(R.id.detailReleaseYear).text = song.releaseYear
        dialogView.findViewById<TextView>(R.id.detailFormat).text = song.format
        dialogView.findViewById<TextView>(R.id.detailBitrate).text = song.bitrate
        dialogView.findViewById<TextView>(R.id.detailFileSize).text = song.fileSize
        
        dialogView.findViewById<Button>(R.id.closeButton).setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }
    
    // 文件选择器
    private val filePickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                addSongFromUri(uri)
            }
        }
    }
    
    // ✅ 打开音乐文件选择页面：浏览设备文件夹，勾选音乐文件后加入播放队列
    private fun openMusicFilePicker() {
        musicFilePickerLauncher.launch(Intent(this, FilePickerActivity::class.java))
    }

    // ✅ 音乐文件选择页面结果：把勾选的音乐文件逐个加入播放队列
    private val musicFilePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val uriStrings =
                    result.data?.getStringArrayListExtra(FilePickerActivity.RESULT_EXTRA_URIS)
                if (!uriStrings.isNullOrEmpty()) {
                    var addedCount = 0
                    for (uriString in uriStrings) {
                        val song = buildSongFromUri(Uri.parse(uriString))
                        if (song != null) {
                            songList.add(song)
                            songAdapter.notifyItemInserted(songList.size - 1)
                            addedCount++
                        }
                    }
                    if (addedCount > 0) {
                        updateSongCount()
                        // ✅ 同步进程级播放队列（新增歌曲后锁屏"下一首"能读到完整列表）
                        PlaybackQueue.syncSongs(songList.toList())
                        // ✅ 持久化队列快照（新增歌曲后重启仍能恢复完整列表）
                        persistQueueState()
                        Toast.makeText(this, "已添加 $addedCount 个音乐文件", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "无法读取所选音乐文件", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        filePickerLauncher.launch(intent)
    }
    
    private fun addSongFromUri(uri: Uri) {
        // ✅ 获取持久化读权限，保证应用重启后仍可访问该文件（用于恢复上次播放）
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: SecurityException) {
            // 部分文档提供器不支持持久化权限，忽略即可
        }
        
        val newSong = buildSongFromUri(uri)
        if (newSong != null) {
            songList.add(newSong)
            songAdapter.notifyItemInserted(songList.size - 1)
            updateSongCount()
            // ✅ 同步进程级播放队列（新增歌曲后锁屏"下一首"能读到完整列表）
            PlaybackQueue.syncSongs(songList.toList())
            // ✅ 持久化队列快照（新增歌曲后重启仍能恢复完整列表）
            persistQueueState()
            Toast.makeText(this, "已添加: ${newSong.title}", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "无法读取所选文件", Toast.LENGTH_SHORT).show()
        }
    }
    
    // 从 content URI 读取文件信息并构建 Song（文件不存在或无权限时返回 null）
    private fun buildSongFromUri(uri: Uri): Song? {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    
                    val fileName = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        cursor.getString(nameIndex)
                    } else {
                        "未知文件"
                    }
                    val fileSize = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        cursor.getLong(sizeIndex)
                    } else {
                        0L
                    }
                    
                    // ✅ 读取真实时长与格式（此前 durationMillis 恒为 0，导致进度条无上限、时间不走）
                    val durationMillis = queryDurationMillis(uri)
                    val extension = fileName.substringAfterLast('.', "").uppercase()
                    Song(
                        id = System.currentTimeMillis().toInt(),
                        title = fileName.substringBeforeLast('.'),
                        artist = "未知艺术家",
                        duration = if (durationMillis > 0) formatTime(durationMillis.toLong()) else "未知",
                        durationMillis = durationMillis,
                        album = "未知专辑",
                        releaseYear = "未知",
                        format = extension.ifEmpty { "未知格式" },
                        bitrate = "未知",
                        fileSize = formatFileSize(fileSize),
                        filePath = uri.toString(),
                        isPlaying = false
                    )
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }
    
    // ✅ 读取音频文件真实时长（毫秒）：优先 MediaStore 的 duration 列，失败时用 MediaMetadataRetriever 兜底
    private fun queryDurationMillis(uri: Uri): Int {
        // 1) MediaStore 音频 URI 自带 duration 列
        if (uri.authority == "media") {
            try {
                contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Audio.Media.DURATION),
                    null, null, null
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                    if (cursor.moveToFirst() && idx >= 0 && !cursor.isNull(idx)) {
                        val value = cursor.getInt(idx)
                        if (value > 0) return value
                    }
                }
            } catch (e: Exception) {
                // 忽略，走下方兜底
            }
        }

        // 2) MediaMetadataRetriever：对任意 content:// 文档 URI 均有效
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            duration?.toIntOrNull() ?: 0
        } catch (e: Exception) {
            0
        }
    }

    // ✅ 保存当前播放的歌曲信息（SharedPreferences 实现为应用私有 XML 文件）
    private fun saveLastPlayedSong(song: Song) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(KEY_LAST_PLAYED_TITLE, song.title)
            .putString(KEY_LAST_PLAYED_URI, song.filePath)
            .apply()
    }
    
    // ✅ 把主界面播放队列快照持久化到 PlaybackStateStore（列表增删/切歌/切播放顺序时调用）：
    //    保存全部歌曲 URI、当前播放歌曲 URI 与播放顺序模式，供应用完全退出后恢复整个列表
    private fun persistQueueState() {
        PlaybackStateStore.save(
            this,
            songList.mapNotNull { it.filePath },
            songList.getOrNull(currentSongIndex)?.filePath,
            playOrderMode
        )
    }

    // ✅ 启动时恢复上次退出前的完整播放列表（按持久化的 URI 逐个重建 Song）：
    //    单个文件重建失败（已被删除/权限失效）时跳过该文件，其余歌曲照常恢复；
    //    全部失败时列表为空，由 restoreLastPlayedSong 走原有"文件不存在"提示逻辑。
    //    同时恢复播放顺序模式并同步按钮图标。
    private fun restorePersistedQueue() {
        val uris = PlaybackStateStore.loadQueueUris(this)
        if (uris.isEmpty()) return
        playOrderMode = PlaybackStateStore.loadOrderMode(this)
        PlaybackQueue.setOrderMode(playOrderMode)
        updatePlayOrderButtonIcon()
        uris.forEach { uriString ->
            val uri = Uri.parse(uriString)
            val song = buildSongFromUri(uri)
            if (song != null) {
                songList.add(song)
            }
        }
        if (songList.isNotEmpty()) {
            songAdapter.notifyDataSetChanged()
            updateSongCount()
        }
    }

    // ✅ 清除"上次播放"记录（清空播放列表/删除正在播放的歌曲时调用），
    //    避免下次启动把已不存在的歌曲单独恢复回列表
    private fun clearLastPlayedSong() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .remove(KEY_LAST_PLAYED_TITLE)
            .remove(KEY_LAST_PLAYED_URI)
            .apply()
    }

    // ✅ 启动时恢复上次播放的歌曲：默认选中（不自动播放）。
    // 1. 优先在当前列表中查找（先按保存的 URI 精确匹配，再按标题兜底）；
    // 2. 列表中没有但保存了本地文件 URI：文件仍存在则自动重新加入列表；
    // 3. 都找不到（文件已被删除/移动）：弹窗提示并清除失效记录。
    // 注：完整列表由 restorePersistedQueue() 先行恢复，本方法只负责定位并选中上次播放的歌。
    private fun restoreLastPlayedSong() {
        if (currentSongIndex != -1) return
        
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val lastTitle = prefs.getString(KEY_LAST_PLAYED_TITLE, null) ?: return
        val lastUri = prefs.getString(KEY_LAST_PLAYED_URI, null)
        
        // 优先在当前列表中查找：先按保存的 URI 精确匹配（避免同名文件误匹配），再按标题兜底
        var index = if (!lastUri.isNullOrEmpty()) {
            songList.indexOfFirst { it.filePath == lastUri }
        } else {
            -1
        }
        if (index == -1) {
            index = songList.indexOfFirst { it.title == lastTitle }
        }
        
        // 列表中没有：尝试通过保存的 URI 重新加载本地文件
        if (index == -1 && !lastUri.isNullOrEmpty()) {
            val restoredSong = buildSongFromUri(Uri.parse(lastUri))
            if (restoredSong != null) {
                songList.add(restoredSong)
                songAdapter.notifyItemInserted(songList.size - 1)
                updateSongCount()
                index = songList.size - 1
                // ✅ 兼容旧版本升级场景：旧数据没有队列快照，追加后立即补持久化
                persistQueueState()
            }
        }
        
        if (index >= 0) {
            // 恢复选中状态（不自动播放，播放键保持"播放"三角形）
            for (i in songList.indices) {
                songList[i] = songList[i].copy(isPlaying = false)
            }
            songList[index] = songList[index].copy(isPlaying = true)
            songAdapter.notifyDataSetChanged()
            
            val song = songList[index]
            songTitleTextView.text = "${song.title} - ${song.artist}"
            currentTimeTextView.text = "00:00"
            totalTimeTextView.text = song.duration
            songListRecyclerView.scrollToPosition(index)
        } else {
            // 歌曲已不存在（如文件已被删除）：弹窗提示并清除失效记录
            AlertDialog.Builder(this)
                .setTitle("文件不存在")
                .setMessage("上次播放的《$lastTitle》已不存在，可能已被删除或移动。")
                .setPositiveButton("确定", null)
                .show()
            
            prefs.edit()
                .remove(KEY_LAST_PLAYED_TITLE)
                .remove(KEY_LAST_PLAYED_URI)
                .apply()
        }
    }
    
    private fun formatFileSize(size: Long): String {
        return when {
            size < 1024 * 1024 -> "${size / 1024}KB"
            else -> "${size / (1024 * 1024)}.${(size % (1024 * 1024)) / (1024 * 102)}MB"
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        runnable?.let { handler.removeCallbacks(it) }
        // ✅ 播放器为进程级单例：界面销毁时只注销监听，绝不 release
        //    （保证横竖屏切换 / 退到后台 / 锁屏时播放连续，锁屏界面仍可控制）
        audioPlayerManager.removePlaybackListener(uiPlayerListener)
        PlaybackQueue.onPositionChanged = null
    }
}