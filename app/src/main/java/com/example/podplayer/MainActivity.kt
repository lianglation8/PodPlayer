package com.example.podplayer

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup  // ✅ 新增
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import kotlin.concurrent.thread
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.roundToInt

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
    private lateinit var seekBarLayout: LinearLayout
    private lateinit var currentTimeTextView: TextView
    private lateinit var totalTimeTextView: TextView
    private lateinit var speedOptionsLayout: LinearLayout
    private lateinit var actionButtonsLayout: LinearLayout
    private lateinit var songListRecyclerView: RecyclerView
    // 播放列表头部（顶部行，点击播放全部歌曲）；✅ 应用 Logo 已上移到系统标题栏（ActionBar 左侧）
    private lateinit var playlistHeaderLayout: FrameLayout
    private lateinit var songCountTextView: TextView
    // ✅ 顶部行左侧的列表名 label（代替原"全部播放"标题）：显示当前播放歌曲所属的播放列表名（不属于则显示「全部」）
    private lateinit var currentPlaylistLabelTextView: TextView
    private lateinit var radioTabTextView: TextView
    private lateinit var radioPanel: LinearLayout
    private lateinit var radioInfoContent: View
    private lateinit var radioGlobeImageView: ImageView
    private lateinit var radioResultsContainer: View
    private lateinit var radioResultsRecyclerView: RecyclerView
    private lateinit var radioSearchStatusTextView: TextView
    private lateinit var radioStationNameTextView: TextView
    private lateinit var radioLocationTextView: TextView
    private lateinit var radioTagsTextView: TextView
    private lateinit var radioConnectionStatusTextView: TextView
    private lateinit var radioFavoriteButton: ImageButton
    private lateinit var radioSearchEditText: EditText
    // ✅ 用户在 label 下拉菜单中显式选择的列表/RSS 名称：
    //    选择后 label 固定显示该名称，直到开始播放新歌曲（updateCurrentPlaylistLabel 按归属刷新时清除）
    //    或队列快照整体接管主界面列表（syncWithActivePlayback 的 replaceMainListWithActiveQueue 分支）时清除。
    //    防止 loadRssIntoMainList 异步加载完成后 syncWithActivePlayback 用"仍在播放的旧列表歌曲"
    //    的归属把 label 改回选择前的名字（表现为 label 显示 RSS 名一秒后又变回旧列表名）。
    private var explicitListLabel: String? = null


    private var isPlaying = false
    // ✅ 当前曲目是否已真正加载播放（区分"暂停中"与"启动时仅恢复选中尚未加载"）
    private var isSongPrepared = false
    private var currentSpeed = 1.0f
    // ✅ 当前音量百分比：0~100 为系统媒体音量百分比；>100 为系统满音量+软件放大（LoudnessEnhancer）
    private var currentVolume = 100
    private val handler = Handler()
    private var runnable: Runnable? = null
    private var currentSongIndex = -1
    // ✅ 播放顺序模式：0=顺序播放，1=重复播放（单曲循环），2=乱序播放
    private var playOrderMode = 0
    private var isRadioMode = false
    private var currentRadio: RadioStation? = null
    private var currentRadioKeyword: String = ""
    private val radioHistory = mutableListOf<RadioStation>()
    private var radioSearchGeneration = 0
    private var radioSearchRunnable: Runnable? = null
    private var radioHadConnected = false
    private var radioConnectionTimeoutRunnable: Runnable? = null
    private var radioInterruptionNotified = false
    private lateinit var radioStationAdapter: RadioStationAdapter
    // ✅ “网站”页面（MVBOX 作品空间解析）：与歌曲列表共用头部和播放器，只替换中间内容区域
    private lateinit var webTabTextView: TextView
    private lateinit var webPanel: LinearLayout
    private lateinit var webStatusTextView: TextView
    private lateinit var webTracksRecyclerView: RecyclerView
    private lateinit var webPageLabelTextView: TextView
    private lateinit var webPrevButton: Button
    private lateinit var webNextButton: Button
    private lateinit var webUrlEditText: EditText
    private lateinit var webFavoriteButton: ImageButton
    private lateinit var webParseButton: Button
    private lateinit var webTrackAdapter: WebTrackAdapter
    private var isWebMode = false
    private val webTracks = mutableListOf<MvboxTrack>()
    private var webSpaceUrl: MvboxWebService.SpaceUrl? = null
    private var webCurrentPage = 0
    private var webTotalPages = 0
    private var webTotalRecords = 0
    private var webLoading = false
    // ✅ 解析请求代次：连续点击解析/翻页或界面销毁后，丢弃过期的后台响应（与 radioSearchGeneration 同一模式）
    private var webParseGeneration = 0
    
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

        // ✅ 本界面内物理音量键固定调整媒体音量（与应用内音量控制作用于同一音量流）
        volumeControlStream = AudioManager.STREAM_MUSIC

        // ✅ 标题栏定制：#009966 深绿背景、亮黄"PodPlayer"居中显示，Logo 固定在左侧。
        //    与"添加音乐"页（FilePickerActivity）共用同一实现（见 AppTitleBar.kt），
        //    颜色集中在 colors.xml（title_bar_background / title_bar_text）定义。
        setupAppTitleBar()

        initializeViews()
        setupRecyclerView()
        setupRadioViews()
        setupWebViews()
        setupClickListeners()
        setupSeekBar()
        setupSpeedOptions()
        
        // 初始化音频播放器（进程级单例，重复调用安全）
        initializeAudioPlayer()
        // ✅ 不再内置测试歌曲：列表初始为空，由用户通过"+"→"添加音乐"自行添加
        updateSongCount()
        restoreRadioRuntimeState()
        showMusicMode()
        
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
        TextDisplayPolicy.applyToActivity(this)
    }

    // ✅ 回到前台时的同步逻辑：
    //    1) 从播放列表详情页按下"播放列表"按钮后会以 CLEAR_TOP|SINGLE_TOP 跳转回本界面
    //       （复用返回栈中的现有实例，不会走 onCreate），Intent 携带 playlist_id：
    //       清空主界面原有的歌曲列表并加载该播放列表的歌曲，再同步播放状态；
    //    2) 普通回前台（含从 RSS 节目页点"打开播放界面"或按返回键回到本界面）：
    //       同步进行中的播放——歌曲标题、列表高亮、进度条，以及顶部行左侧的列表名 label
    //       （属于某列表显示其名，否则「全部」）；主界面列表与播放队列脱节时
    //       （如在 RSS 节目页提交了整季 RSS 队列），会用队列快照整体刷新主界面列表；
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
        // ✅ 从播放列表详情页跳回的入口：label 交由 syncWithActivePlayback 按播放归属刷新，
        //    清除可能残留的"显式选择列表"标记
        explicitListLabel = null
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
        if (isRadioMode || isActiveRadioPlayback()) {
            stopPlaybackForModeSwitch()
        }
        showMusicMode()
        songList.clear()
        playlist.songUris.forEachIndexed { index, uriString ->
            val uri = Uri.parse(uriString)
            val song = buildSongFromUri(uri) ?: Song(
                id = index,
                // ✅ 兜底标题：优先 ContentProvider 查询真实文件名（去扩展名）；
                //    uri.lastPathSegment 对 MediaStore URI 是纯数字 ID（如 12345），
                //    无显示意义，需排除，避免列表里出现一串数字的歌曲名
                title = queryDisplayName(uri)?.substringBeforeLast('.')
                    ?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.takeIf { !it.matches(Regex("^\\d+$")) }
                    ?: "未知标题",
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

        // ✅ appendIfMissing=true：正在播放的歌曲不属于刚加载的列表时追加到尾部（保留本列表），
        //    避免被正在播放的队列快照整体覆盖
        syncWithActivePlayback(appendIfMissing = true)

        // ✅ 持久化队列快照：主界面列表=该播放列表的内容，下次完全退出后照此恢复
        persistQueueState()

        // ✅ 列表渲染完成后，在后台核对文件是否仍存在（手机上手动删除文件后列表仍保留引用），
        //    存在失效文件时在列表中标记并提示用户
        songListRecyclerView.post { startMissingFilesCheck() }
    }

    // ✅ 后台检查当前列表中的歌曲文件是否仍存在（加载播放列表后触发）：
    //    检查为逐条 ContentProvider 查询（IO 操作），放到后台线程执行避免卡顿列表；
    //    完成后回 UI 线程给失效歌曲打上"文件已不存在"标记（列表置灰），并 Toast 提示数量。
    private fun startMissingFilesCheck() {
        val urisToCheck = songList.mapNotNull { it.filePath }
        if (urisToCheck.isEmpty()) return
        thread(name = "main-missing-check") {
            val missing = PlaylistManager.findMissingUris(this, urisToCheck)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                var marked = 0
                for (i in songList.indices) {
                    val uri = songList[i].filePath ?: continue
                    if (uri in missing && !songList[i].fileMissing) {
                        // copy 保留标题/艺术家/时长等已解析字段，仅追加失效标记
                        songList[i] = songList[i].copy(fileMissing = true)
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
        seekBarLayout = findViewById(R.id.seekBarLayout)
        currentTimeTextView = findViewById(R.id.currentTimeTextView)
        totalTimeTextView = findViewById(R.id.totalTimeTextView)
        speedOptionsLayout = findViewById(R.id.speedOptionsLayout)
        actionButtonsLayout = findViewById(R.id.actionButtonsLayout)
        songListRecyclerView = findViewById(R.id.songListRecyclerView)
        playlistHeaderLayout = findViewById(R.id.playlistHeaderLayout)
        songCountTextView = findViewById(R.id.songCountTextView)
        currentPlaylistLabelTextView = findViewById(R.id.currentPlaylistLabelTextView)
        radioTabTextView = findViewById(R.id.radioTabTextView)
        radioPanel = findViewById(R.id.radioPanel)
        radioInfoContent = findViewById(R.id.radioInfoContent)
        radioGlobeImageView = findViewById(R.id.radioGlobeImageView)
        radioResultsContainer = findViewById(R.id.radioResultsContainer)
        radioResultsRecyclerView = findViewById(R.id.radioResultsRecyclerView)
        radioSearchStatusTextView = findViewById(R.id.radioSearchStatusTextView)
        radioStationNameTextView = findViewById(R.id.radioStationNameTextView)
        radioLocationTextView = findViewById(R.id.radioLocationTextView)
        radioTagsTextView = findViewById(R.id.radioTagsTextView)
        radioConnectionStatusTextView = findViewById(R.id.radioConnectionStatusTextView)
        radioFavoriteButton = findViewById(R.id.radioFavoriteButton)
        radioSearchEditText = findViewById(R.id.radioSearchEditText)
        webTabTextView = findViewById(R.id.webTabTextView)
        webPanel = findViewById(R.id.webPanel)
        webStatusTextView = findViewById(R.id.webStatusTextView)
        webTracksRecyclerView = findViewById(R.id.webTracksRecyclerView)
        webPageLabelTextView = findViewById(R.id.webPageLabelTextView)
        webPrevButton = findViewById(R.id.webPrevButton)
        webNextButton = findViewById(R.id.webNextButton)
        webUrlEditText = findViewById(R.id.webUrlEditText)
        webFavoriteButton = findViewById(R.id.webFavoriteButton)
        webParseButton = findViewById(R.id.webParseButton)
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

                    if (PlaybackQueue.currentSong?.isLiveRadio == true) {
                        if (isPlaying) {
                            markRadioConnected()
                        } else if (AudioPlayerManager.isBuffering()) {
                            handleRadioBuffering()
                        }
                        seekBarLayout.visibility = View.GONE
                        stopProgressPolling()
                        updatePlayPauseButton()
                        return@runOnUiThread
                    }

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
                runOnUiThread {
                    if (PlaybackQueue.currentSong?.isLiveRadio == true) {
                        showRadioConnectionProblem(
                            if (hasUsableNetwork()) {
                                "播放中断：本机网络正常，电台服务器关闭了音频流"
                            } else {
                                "播放中断：本机网络不可用或已断开"
                            }
                        )
                        isPlaying = false
                        isSongPrepared = false
                        updatePlayPauseButton()
                    }
                    // ✅ 本地歌曲/播客的自动切歌由 PlaybackService 处理。
                }
            }

            override fun onBufferingChanged(isBuffering: Boolean) {
                runOnUiThread {
                    if (PlaybackQueue.currentSong?.isLiveRadio != true) return@runOnUiThread
                    if (isBuffering) {
                        handleRadioBuffering()
                    } else if (AudioPlayerManager.isPlaying()) {
                        markRadioConnected()
                    }
                }
            }

            override fun onPlayerError(message: String) {
                runOnUiThread {
                    // ✅ 播放失败（文件损坏或格式不受支持，如 WMA）：明确提示并复位播放状态
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                    if (PlaybackQueue.currentSong?.isLiveRadio == true) {
                        val radioMessage = if (hasUsableNetwork()) {
                            "连接失败：$message"
                        } else {
                            "连接失败：本机网络不可用或已断开"
                        }
                        showRadioConnectionProblem(radioMessage, showToast = false)
                    }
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
        if (PlaybackQueue.currentSong?.isLiveRadio == true) return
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
    
    // ✅ 顶部行（列表名 label + 歌曲数量）的点击行为：
    //    点击左侧列表名 label → 弹出下拉列表选择播放列表；右侧歌曲数量仅作展示，不响应点击；
    //    原"点击整行播放全部歌曲"的功能已取消。
    private fun setupPlaylistHeaderClick() {
        currentPlaylistLabelTextView.setOnClickListener {
            if (isRadioMode || isActiveRadioPlayback()) {
                stopPlaybackForModeSwitch()
            }
            showMusicMode()
            showPlaylistPickerMenu()
        }
        radioTabTextView.setOnClickListener {
            if (!isRadioMode) {
                stopPlaybackForModeSwitch()
            }
            showRadioMode()
        }
        webTabTextView.setOnClickListener {
            if (!isWebMode) {
                stopPlaybackForModeSwitch()
            }
            showWebMode()
        }
    }

    private fun setupRadioViews() {
        radioStationAdapter = RadioStationAdapter(
            onStationClick = { station -> finishRadioSelection(station) }
        )
        radioResultsRecyclerView.layoutManager = LinearLayoutManager(this)
        radioResultsRecyclerView.adapter = radioStationAdapter

        radioFavoriteButton.setOnClickListener {
            val station = currentRadio ?: return@setOnClickListener
            val favorite = RadioFavoritesStore.toggle(this, station)
            updateRadioFavoriteIcon()
            Toast.makeText(
                this,
                if (favorite) "已收藏「${station.name}」" else "已取消收藏",
                Toast.LENGTH_SHORT
            ).show()
        }

        findViewById<ImageButton>(R.id.radioSearchButton).setOnClickListener {
            performRadioSearch(radioSearchEditText.text.toString())
        }
        radioSearchEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performRadioSearch(radioSearchEditText.text.toString())
                true
            } else {
                false
            }
        }
        radioSearchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                radioSearchRunnable?.let { handler.removeCallbacks(it) }
                val keyword = s?.toString()?.trim().orEmpty()
                if (keyword.isEmpty()) {
                    radioSearchGeneration++
                    hideRadioResults()
                    return
                }
                val delayed = Runnable { performRadioSearch(keyword) }
                radioSearchRunnable = delayed
                handler.postDelayed(delayed, 650)
            }
        })
    }

    private fun restoreRadioRuntimeState() {
        val state = RadioRuntimeStore.load(this)
        currentRadio = state.current
        currentRadioKeyword = state.keyword
        radioHistory.clear()
        radioHistory.addAll(state.history)
        renderCurrentRadio()
    }

    private fun saveRadioRuntimeState() {
        RadioRuntimeStore.save(
            this,
            RadioRuntimeState(
                current = currentRadio,
                keyword = currentRadioKeyword,
                history = radioHistory.takeLast(30)
            )
        )
    }

    // ============================== 网站（MVBOX 作品空间）==============================

    // ✅ 网站作品的 album 字段固定值：主列表/label 据此识别来源
    private val webAlbumLabel = "网站"

    // ✅ 网站页面空状态提示（含作品类型说明）
    private val webHintText: String
        get() = "输入 MVBOX 作品空间地址（如 space.mvbox.cn/12345/fc/）后点击「解析」，列出可播放的作品。\n" +
            "类型：fc 翻唱 · yc 原创 · bz 伴奏\n" +
            "☆ 收藏网址，长按 ☆ 查看已收藏的网站；长按作品可打开作品网页。"

    // ✅ 网站模式与歌曲列表共用头部和播放器，只替换中间内容区域；
    //    网站作品是普通网络音频（非直播流），播放器区域保持歌曲模式（进度条/倍速/快进快退可用）。
    private fun showWebMode() {
        isRadioMode = false
        isWebMode = true
        webTabTextView.isSelected = true
        radioTabTextView.isSelected = false
        currentPlaylistLabelTextView.isSelected = false
        currentPlaylistLabelTextView.text = "音乐"
        radioPanel.visibility = View.GONE
        webPanel.visibility = View.VISIBLE
        songListRecyclerView.visibility = View.GONE
        actionButtonsLayout.visibility = View.GONE
        songTitleTextView.visibility = View.VISIBLE
        seekBarLayout.visibility = if (isActiveRadioPlayback()) View.GONE else View.VISIBLE
        speedButton.isEnabled = true
        speedButton.alpha = 1f
        backwardButton.contentDescription = if (isActiveRadioPlayback()) "上一个听过的电台" else "快退"
        forwardButton.contentDescription = if (isActiveRadioPlayback()) "下一个附近电台" else "快进"
        updatePlayOrderButtonIcon()
        refreshWebPlayingHighlight()
        updateSongCount()
    }

    // ✅ 网站页面视图与交互：网址框 + ☆收藏 + 解析按钮；列表支持上一页/下一页分页；
    //    点击作品 → 当前页作品作为播放队列载入主列表并播放（与 RSS 节目页“点击节目即整季入队”一致）。
    private fun setupWebViews() {
        webTrackAdapter = WebTrackAdapter(
            onTrackClick = { track -> playWebTrack(track) },
            onTrackLongClick = { track -> showWebTrackDialog(track) }
        )
        webTracksRecyclerView.layoutManager = LinearLayoutManager(this)
        webTracksRecyclerView.adapter = webTrackAdapter
        webStatusTextView.text = webHintText
        renderWebPageLabel()

        webParseButton.setOnClickListener { parseWebUrl() }
        webUrlEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                parseWebUrl()
                true
            } else {
                false
            }
        }
        webPrevButton.setOnClickListener { parseWebPage(-1) }
        webNextButton.setOnClickListener { parseWebPage(1) }
        webFavoriteButton.setOnClickListener { toggleWebFavorite() }
        webFavoriteButton.setOnLongClickListener {
            showWebFavoritesDialog()
            true
        }
        webUrlEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateWebFavoriteIcon()
            }
        })

        // ✅ 回填上次输入的网址（只回填不自动解析，避免打开应用即联网）
        WebFavoritesStore.loadLastUrl(this).takeIf { it.isNotBlank() }?.let { lastUrl ->
            webUrlEditText.setText(lastUrl)
            webUrlEditText.setSelection(lastUrl.length)
        }
        updateWebFavoriteIcon()
    }

    // ✅ 解析网址框中的 MVBOX 作品空间地址并加载第 1 页
    private fun parseWebUrl() {
        if (webLoading) return
        val input = webUrlEditText.text.toString()
        val space = MvboxWebService.parseSpaceUrl(input)
        if (space == null) {
            webStatusTextView.text = "网址格式不正确：请输入 MVBOX 作品空间地址，例如 space.mvbox.cn/12345/fc/"
            Toast.makeText(this, "请输入 MVBOX 作品空间地址，例如 space.mvbox.cn/12345/fc/", Toast.LENGTH_LONG).show()
            return
        }
        // ✅ 地址框回填规范化地址（便于收藏识别与下次使用），并记住本次输入
        val canonical = MvboxWebService.canonicalUrl(input) ?: input.trim()
        if (canonical != input.trim()) {
            webUrlEditText.setText(canonical)
            webUrlEditText.setSelection(canonical.length)
        }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(webUrlEditText.windowToken, 0)
        webUrlEditText.clearFocus()
        WebFavoritesStore.saveLastUrl(this, canonical)
        webSpaceUrl = space
        loadWebPage(space, 1)
    }

    // ✅ 上一页/下一页：基于最近一次解析成功的作品空间翻页（step = -1 / +1）
    private fun parseWebPage(step: Int) {
        val space = webSpaceUrl
        if (space == null || webTotalPages <= 0) {
            Toast.makeText(this, "请先输入网址并点击「解析」", Toast.LENGTH_SHORT).show()
            return
        }
        val target = (webCurrentPage + step).coerceIn(1, webTotalPages)
        if (target == webCurrentPage) return
        loadWebPage(space, target)
    }

    // ✅ 后台线程请求指定页的作品列表；用 webParseGeneration 丢弃过期的响应
    //    （连续点击解析/翻页或界面销毁后到达的结果不再写入界面，与电台搜索同一模式）
    private fun loadWebPage(space: MvboxWebService.SpaceUrl, page: Int) {
        val generation = ++webParseGeneration
        if (page == 1) {
            webTotalRecords = 0
            updateSongCount()
        }
        setWebLoading(true)
        webStatusTextView.text = "正在解析第 $page 页的作品…"
        thread(name = "web-parse") {
            val result = runCatching { MvboxWebService.getPage(space.userId, space.opusType, page) }
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != webParseGeneration) return@runOnUiThread
                setWebLoading(false)
                result.onSuccess { loaded ->
                    webTracks.clear()
                    webTracks.addAll(loaded.tracks)
                    webCurrentPage = loaded.currentPage
                    webTotalPages = loaded.totalPages
                    webTotalRecords = loaded.totalRecords
                    refreshWebPlayingHighlight()
                    renderWebPageLabel()
                    updateSongCount()
                    webStatusTextView.text = if (loaded.tracks.isEmpty()) {
                        "第 ${loaded.currentPage} 页没有可播放的作品，试试上一页/下一页"
                    } else {
                        "第 ${loaded.currentPage} / ${loaded.totalPages} 页，点击作品即可播放"
                    }
                }.onFailure { error ->
                    webTracks.clear()
                    webCurrentPage = 0
                    webTotalPages = 0
                    webTotalRecords = 0
                    refreshWebPlayingHighlight()
                    renderWebPageLabel()
                    updateSongCount()
                    // ✅ 区分本机断网与 MVBOX 服务器异常，提示更明确
                    val reason = if (hasUsableNetwork()) error.message ?: "网络异常" else "本机网络不可用或已断开"
                    webStatusTextView.text = "解析失败：$reason"
                }
            }
        }
    }

    private fun setWebLoading(loading: Boolean) {
        webLoading = loading
        webParseButton.isEnabled = !loading
        webParseButton.text = if (loading) "解析中…" else "解析"
        renderWebPageLabel()
    }

    // ✅ 页码标签与翻页按钮可用状态（第 1 页禁用“上一页”，最后一页禁用“下一页”）
    private fun renderWebPageLabel() {
        webPageLabelTextView.text =
            if (webTotalPages > 0) "第 $webCurrentPage / $webTotalPages 页" else "第 - / - 页"
        webPrevButton.isEnabled = !webLoading && webCurrentPage > 1
        webNextButton.isEnabled = !webLoading && webCurrentPage in 1 until webTotalPages
    }
    // ✅ 点击作品：当前页的作品列表整体作为播放队列载入主列表，并从点击的作品开始播放
    //    （与 RSS 节目页一致：播完自动衔接下一首，锁屏/通知栏可切歌，队列快照照常持久化）
    private fun playWebTrack(track: MvboxTrack) {
        val index = webTracks.indexOfFirst { it.opusId == track.opusId && it.mediaUrl == track.mediaUrl }
        if (index == -1) return
        val songs = webTracks.mapIndexed { i, t -> buildWebSong(t, i) }
        songList.clear()
        songList.addAll(songs)
        songAdapter.notifyDataSetChanged()
        updateSongCount()
        playSong(index)
        refreshWebPlayingHighlight()
    }

    // ✅ 网站作品 → Song：filePath 为音频直链，sourceType = SOURCE_WEB（按普通网络音频播放，不是直播流）
    private fun buildWebSong(track: MvboxTrack, index: Int): Song = Song(
        id = index,
        title = track.songName,
        artist = track.albumName,
        duration = "00:00",
        durationMillis = 0,
        album = webAlbumLabel,
        format = "网络音频",
        bitrate = "未知",
        filePath = track.mediaUrl,
        sourceType = Song.SOURCE_WEB
    )

    // ✅ 列表中的“正在播放”高亮：按音频直链与当前队列中的网站作品匹配
    private fun refreshWebPlayingHighlight() {
        val playing = PlaybackQueue.currentSong
            ?.takeIf { it.sourceType == Song.SOURCE_WEB }
            ?.filePath
        webTrackAdapter.submit(webTracks.toList(), playing)
    }

    // ✅ 长按作品行：显示作品详情，可播放或用浏览器打开作品网页
    private fun showWebTrackDialog(track: MvboxTrack) {
        val visits = if (track.visitTotal > 0) "${track.visitTotal} 次" else "未知"
        val dialog = AlertDialog.Builder(this)
            .setTitle(track.songName)
            .setMessage("专辑：${track.albumName}\n播放次数：$visits\n网页：${track.pageUrl}")
            .setPositiveButton("播放") { _, _ -> playWebTrack(track) }
            .setNeutralButton("打开网页") { _, _ -> openWebPage(track.pageUrl) }
            .setNegativeButton("关闭", null)
            .create()
        dialog.show()
        TextDisplayPolicy.applyToDialog(dialog)
    }

    private fun showWebFavoriteLongPressMenu(
        url: String,
        hostDialog: AlertDialog
    ) {
        AlertDialog.Builder(this)
            .setTitle(url)
            .setItems(arrayOf("编辑", "删除")) { _, which ->
                when (which) {
                    0 -> showEditWebFavoriteDialog(url) {
                        hostDialog.dismiss()
                        showWebFavoritesDialog()
                    }
                    else -> showDeleteWebFavoriteDialog(url) {
                        hostDialog.dismiss()
                        showWebFavoritesDialog()
                    }
                }
            }
            .show()
    }

    private fun showEditWebFavoriteDialog(
        oldUrl: String,
        onDone: () -> Unit
    ) {
        val input = EditText(this).apply {
            hint = "请输入 MVBOX 作品空间地址"
            setSingleLine(true)
            setText(oldUrl)
            setSelection(text.length)
        }
        val container = LinearLayout(this).apply {
            val pad = dp(20)
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("编辑收藏网址")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                val canonical = MvboxWebService.canonicalUrl(input.text.toString())
                if (canonical == null) {
                    Toast.makeText(
                        this,
                        "网址格式不正确，请输入 MVBOX 作品空间地址",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setPositiveButton
                }
                WebFavoritesStore.update(this, oldUrl, canonical)
                if (webUrlEditText.text.toString().trim() == oldUrl) {
                    webUrlEditText.setText(canonical)
                    webUrlEditText.setSelection(canonical.length)
                    updateWebFavoriteIcon()
                }
                Toast.makeText(this, "已更新收藏网址", Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showDeleteWebFavoriteDialog(
        url: String,
        onDone: () -> Unit
    ) {
        AlertDialog.Builder(this)
            .setTitle("删除收藏网址")
            .setMessage("确定删除\n$url\n吗？")
            .setPositiveButton("删除") { _, _ ->
                WebFavoritesStore.remove(this, url)
                updateWebFavoriteIcon()
                Toast.makeText(this, "已删除收藏网址", Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openWebPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "没有可打开网页的应用", Toast.LENGTH_SHORT).show()
        }
    }

    // ✅ 收藏使用的键：规范化后的作品空间地址（输入不合法时返回 null，不允许收藏）
    private fun currentWebFavoriteKey(): String? =
        MvboxWebService.canonicalUrl(webUrlEditText.text.toString())

    private fun updateWebFavoriteIcon() {
        val favorite = currentWebFavoriteKey()?.let { WebFavoritesStore.isFavorite(this, it) } == true
        webFavoriteButton.setImageResource(if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        webFavoriteButton.contentDescription =
            if (favorite) "取消收藏此网站（长按查看已收藏的网站）" else "收藏此网站（长按查看已收藏的网站）"
    }

    private fun toggleWebFavorite() {
        val key = currentWebFavoriteKey()
        if (key == null) {
            Toast.makeText(this, "请先输入有效的 MVBOX 作品空间地址", Toast.LENGTH_SHORT).show()
            return
        }
        val favorite = WebFavoritesStore.toggle(this, key)
        updateWebFavoriteIcon()
        Toast.makeText(this, if (favorite) "已收藏该网站" else "已取消收藏", Toast.LENGTH_SHORT).show()
    }

    // ✅ 长按 ☆：列出已收藏的网站，点击即填入地址并解析第 1 页
    private fun showWebFavoritesDialog() {
        val favorites = WebFavoritesStore.load(this)
        if (favorites.isEmpty()) {
            Toast.makeText(this, "还没有收藏的网站：输入作品空间地址后点击 ☆ 收藏", Toast.LENGTH_SHORT).show()
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("已收藏的网站")
            .setItems(favorites.toTypedArray()) { _, which ->
                val url = favorites[which]
                stopPlaybackForModeSwitch()
                showWebMode()
                webUrlEditText.setText(url)
                webUrlEditText.setSelection(url.length)
                parseWebUrl()
            }
            .setNegativeButton("关闭", null)
            .create()
        dialog.show()
        dialog.listView?.setTag(R.id.textDisplayPolicySkipLongClick, true)
        TextDisplayPolicy.applyToDialog(dialog)
        dialog.listView?.setOnItemLongClickListener { _, _, position, _ ->
            val url = favorites.getOrNull(position) ?: return@setOnItemLongClickListener false
            showWebFavoriteLongPressMenu(url, dialog)
            true
        }
    }

    // ✅ 电台模式与歌曲列表共用头部和播放器，只替换中间内容区域。
    private fun showRadioMode() {
        isRadioMode = true
        radioTabTextView.isSelected = true
        isWebMode = false
        webTabTextView.isSelected = false
        webPanel.visibility = View.GONE
        currentPlaylistLabelTextView.isSelected = false
        currentPlaylistLabelTextView.text = "音乐"
        songListRecyclerView.visibility = View.GONE
        radioPanel.visibility = View.VISIBLE
        actionButtonsLayout.visibility = View.GONE
        radioResultsContainer.visibility = View.GONE
        radioInfoContent.visibility = View.VISIBLE
        songTitleTextView.visibility = View.GONE
        seekBarLayout.visibility = View.GONE
        speedButton.isEnabled = false
        speedButton.alpha = 0.35f
        speedOptionsLayout.visibility = View.GONE
        playOrderButton.setImageResource(R.drawable.ic_order_shuffle)
        playOrderButton.contentDescription = "随机搜索电台"
        backwardButton.contentDescription = "上一个听过的电台"
        forwardButton.contentDescription = "下一个附近电台"
        songCountTextView.text = if (isActiveRadioPlayback()) "直播" else "电台"
        renderCurrentRadio()
        if (currentRadio == null && !AudioPlayerManager.isPlaybackActive()) {
            songTitleTextView.text = "网络电台"
        }
    }

    private fun showMusicMode() {
        isRadioMode = false
        radioTabTextView.isSelected = false
        isWebMode = false
        webTabTextView.isSelected = false
        webPanel.visibility = View.GONE
        currentPlaylistLabelTextView.isSelected = true
        radioPanel.visibility = View.GONE
        songListRecyclerView.visibility = View.VISIBLE
        actionButtonsLayout.visibility = View.VISIBLE
        songTitleTextView.visibility = View.VISIBLE
        seekBarLayout.visibility =
            if (isActiveRadioPlayback()) View.GONE else View.VISIBLE
        speedButton.isEnabled = true
        speedButton.alpha = 1f
        backwardButton.contentDescription =
            if (isActiveRadioPlayback()) "上一个听过的电台" else "快退"
        forwardButton.contentDescription =
            if (isActiveRadioPlayback()) "下一个附近电台" else "快进"
        updatePlayOrderButtonIcon()
        updateSongCount()
    }

    // ✅ 顶部“音乐/电台”标签切换时立即中断当前音频并清理活动队列；
    //    本地音乐列表和已选中的电台信息仍保留，便于用户重新选择。
    private fun stopPlaybackForModeSwitch() {
        stopProgressPolling()
        audioPlayerManager.stop()
        PlaybackQueue.clear()
        PlaybackService.stopNow(this)
        resetRadioConnectionIndicator()
        isPlaying = false
        isSongPrepared = false
        currentSongIndex = -1

        var listChanged = false
        for (index in songList.indices) {
            if (songList[index].isPlaying) {
                songList[index] = songList[index].copy(isPlaying = false)
                listChanged = true
            }
        }
        if (listChanged) songAdapter.notifyDataSetChanged()

        seekBar.progress = 0
        currentTimeTextView.text = formatTime(0)
        totalTimeTextView.text = formatTime(0)
        songTitleTextView.text = "音乐播放器"
        updatePlayPauseButton()
        updateSongCount()
    }

    private fun isActiveRadioPlayback(): Boolean {
        return AudioPlayerManager.isPlaybackActive() &&
            PlaybackQueue.currentSong?.isLiveRadio == true
    }

    private fun renderCurrentRadio() {
        val station = currentRadio
        if (station == null) {
            radioStationNameTextView.text = "网络电台"
            radioLocationTextView.text = "输入关键词，搜索世界各地的网络电台"
            radioTagsTextView.text = "标签、语言、编码格式会显示在这里"
            radioFavoriteButton.isEnabled = false
            radioFavoriteButton.alpha = 0.35f
            radioFavoriteButton.setImageResource(R.drawable.ic_favorite_border)
            return
        }
        radioStationNameTextView.text = station.name
        radioLocationTextView.text = station.locationText
        val keywordLine = if (currentRadioKeyword.isBlank()) {
            station.keywordText
        } else {
            "$currentRadioKeyword · ${station.keywordText}"
        }
        radioTagsTextView.text = keywordLine
        radioFavoriteButton.isEnabled = true
        radioFavoriteButton.alpha = 1f
        updateRadioFavoriteIcon()
    }

    // ✅ 地球图标同时表示电台播放连接状态：正常为蓝色，连接失败为橙色。
    private fun updateRadioGlobeState(connected: Boolean) {
        radioGlobeImageView.imageTintList = ColorStateList.valueOf(
            Color.parseColor(if (connected) "#1976D2" else "#F57C00")
        )
        radioGlobeImageView.contentDescription =
            if (connected) "世界电台" else "电台连接失败"
    }

    private fun hasUsableNetwork(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        @Suppress("DEPRECATION")
        return manager.activeNetworkInfo?.isConnected == true
    }

    private fun cancelRadioConnectionTimeout() {
        radioConnectionTimeoutRunnable?.let { handler.removeCallbacks(it) }
        radioConnectionTimeoutRunnable = null
    }

    private fun scheduleRadioConnectionTimeout(
        delayMillis: Long,
        message: String
    ) {
        cancelRadioConnectionTimeout()
        val timeout = Runnable {
            radioConnectionTimeoutRunnable = null
            if (PlaybackQueue.currentSong?.isLiveRadio != true) return@Runnable
            val stillConnecting = AudioPlayerManager.isBuffering() &&
                !AudioPlayerManager.isPlaying()
            if (stillConnecting) {
                showRadioConnectionProblem(
                    if (hasUsableNetwork()) {
                        message
                    } else {
                        "连接失败：本机网络不可用或已断开"
                    }
                )
            }
        }
        radioConnectionTimeoutRunnable = timeout
        handler.postDelayed(timeout, delayMillis)
    }

    private fun showRadioConnectionStatus(
        message: String,
        textColor: String,
        backgroundColor: String
    ) {
        radioConnectionStatusTextView.text = message
        radioConnectionStatusTextView.setTextColor(Color.parseColor(textColor))
        radioConnectionStatusTextView.setBackgroundColor(Color.parseColor(backgroundColor))
        radioConnectionStatusTextView.visibility = View.VISIBLE
    }

    private fun beginRadioConnecting() {
        cancelRadioConnectionTimeout()
        radioHadConnected = false
        radioInterruptionNotified = false
        updateRadioGlobeState(connected = true)
        showRadioConnectionStatus(
            message = "正在连接电台……",
            textColor = "#555555",
            backgroundColor = "#ECEFF1"
        )
        scheduleRadioConnectionTimeout(
            delayMillis = 10_000L,
            message = "连接超时：网络不可用，或电台服务器没有响应"
        )
    }

    private fun handleRadioBuffering() {
        if (radioHadConnected) {
            showRadioConnectionStatus(
                message = "连接中断，正在重新连接……",
                textColor = "#555555",
                backgroundColor = "#ECEFF1"
            )
            if (radioConnectionTimeoutRunnable == null) {
                scheduleRadioConnectionTimeout(
                    delayMillis = 1_500L,
                    message = "播放中断：网络波动，或电台服务器关闭了音频流"
                )
            }
        } else if (radioConnectionTimeoutRunnable == null) {
            showRadioConnectionStatus(
                message = "正在连接电台……",
                textColor = "#555555",
                backgroundColor = "#ECEFF1"
            )
            scheduleRadioConnectionTimeout(
                delayMillis = 10_000L,
                message = "连接超时：网络不可用，或电台服务器没有响应"
            )
        }
    }

    private fun markRadioConnected() {
        cancelRadioConnectionTimeout()
        radioHadConnected = true
        radioInterruptionNotified = false
        updateRadioGlobeState(connected = true)
        radioConnectionStatusTextView.visibility = View.GONE
    }

    private fun showRadioConnectionProblem(
        message: String,
        showToast: Boolean = true
    ) {
        cancelRadioConnectionTimeout()
        updateRadioGlobeState(connected = false)
        showRadioConnectionStatus(
            message = message,
            textColor = "#D97706",
            backgroundColor = "#FFF3E0"
        )
        if (showToast && !radioInterruptionNotified) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
        radioInterruptionNotified = true
    }

    private fun resetRadioConnectionIndicator() {
        cancelRadioConnectionTimeout()
        radioHadConnected = false
        radioInterruptionNotified = false
        updateRadioGlobeState(connected = true)
        radioConnectionStatusTextView.visibility = View.GONE
    }

    private fun updateRadioFavoriteIcon() {
        val station = currentRadio ?: return
        val favorite = RadioFavoritesStore.isFavorite(this, station)
        radioFavoriteButton.setImageResource(
            if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        )
        radioFavoriteButton.contentDescription = if (favorite) "取消收藏" else "收藏电台"
    }

    private fun hideRadioResults() {
        radioResultsContainer.visibility = View.GONE
        radioInfoContent.visibility = View.VISIBLE
    }

    private fun finishRadioSelection(station: RadioStation) {
        hideRadioResults()
        radioInfoContent.visibility = View.VISIBLE
        (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(radioSearchEditText.windowToken, 0)
        playRadioStation(
            station = station,
            keyword = radioSearchEditText.text.toString().trim(),
            addCurrentToHistory = true
        )
    }

    private fun showRadioLoading(message: String) {
        radioInfoContent.visibility = View.GONE
        radioResultsContainer.visibility = View.VISIBLE
        radioSearchStatusTextView.text = message
        radioStationAdapter.submit(emptyList())
    }

    private fun performRadioSearch(rawKeyword: String) {
        val keyword = rawKeyword.trim()
        if (keyword.isEmpty()) {
            Toast.makeText(this, "请输入电台名称或关键词", Toast.LENGTH_SHORT).show()
            return
        }
        radioSearchRunnable?.let { handler.removeCallbacks(it) }
        val generation = ++radioSearchGeneration
        showRadioLoading("正在搜索「$keyword」…")
        thread(name = "radio-search") {
            val result = runCatching { RadioBrowserApi.searchKeyword(keyword) }
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != radioSearchGeneration) {
                    return@runOnUiThread
                }
                result.onSuccess { stations ->
                    radioStationAdapter.submit(stations)
                    radioSearchStatusTextView.text = if (stations.isEmpty()) {
                        "没有找到可用电台，请换一个关键词"
                    } else {
                        "找到 ${stations.size} 个电台，点击即可播放"
                    }
                }.onFailure { error ->
                    radioStationAdapter.submit(emptyList())
                    radioSearchStatusTextView.text =
                        "搜索失败：${error.message ?: "网络异常"}"
                }
            }
        }
    }

    private fun buildRadioSong(station: RadioStation, keyword: String): Song {
        return Song(
            id = station.uuid.hashCode(),
            title = station.name,
            artist = station.playerSubtitle,
            duration = "直播",
            durationMillis = 0,
            album = "网络电台",
            format = station.codec.ifBlank { if (station.isHls) "HLS" else "网络音频" },
            bitrate = if (station.bitrate > 0) "${station.bitrate}kbps" else "未知码率",
            filePath = station.streamUrl,
            sourceType = Song.SOURCE_RADIO,
            radioStation = station,
            radioKeyword = keyword
        )
    }

    // ✅ 电台使用独立的一首播放队列，不覆盖用户原来的本地歌曲列表。
    private fun playRadioStation(
        station: RadioStation,
        keyword: String,
        addCurrentToHistory: Boolean
    ) {
        if (addCurrentToHistory) {
            currentRadio?.takeIf { it.uuid != station.uuid }?.let { previous ->
                radioHistory.removeAll { it.uuid == previous.uuid }
                radioHistory.add(previous)
                while (radioHistory.size > 30) radioHistory.removeAt(0)
            }
        }
        currentRadio = station
        currentRadioKeyword = keyword
        saveRadioRuntimeState()

        stopProgressPolling()
        audioPlayerManager.stop()
        showRadioMode()
        hideRadioResults()
        renderCurrentRadio()

        val song = buildRadioSong(station, keyword)
        songTitleTextView.text = buildString {
            append(station.name)
            val subtitle = station.playerSubtitle
            if (subtitle.isNotBlank()) append("\n").append(subtitle)
        }
        songTitleTextView.maxLines = 3
        songTitleTextView.ellipsize = android.text.TextUtils.TruncateAt.END
        TextDisplayPolicy.applyToView(songTitleTextView)
        PlaybackQueue.submit(
            listOf(song),
            0,
            PlaybackQueue.ORDER_SEQUENTIAL
        )
        beginRadioConnecting()
        audioPlayerManager.setPlaybackSpeed(1.0f)
        audioPlayerManager.play(song)
        PlaybackService.start(this)
        ensureNotificationPermission()
        isSongPrepared = true
        isPlaying = true
        currentSongIndex = -1
        songCountTextView.text = "直播"
        updatePlayPauseButton()

        Toast.makeText(this, "正在播放「${station.name}」", Toast.LENGTH_SHORT).show()
    }

    private fun playPreviousRadio() {
        val previous = radioHistory.removeLastOrNull()
        if (previous == null) {
            Toast.makeText(this, "还没有上一个听过的电台", Toast.LENGTH_SHORT).show()
            return
        }
        playRadioStation(
            station = previous,
            keyword = currentRadioKeyword,
            addCurrentToHistory = false
        )
    }

    private fun playNearbyRadio() {
        val origin = currentRadio
        if (origin == null) {
            Toast.makeText(this, "请先选择并播放一个电台", Toast.LENGTH_SHORT).show()
            return
        }
        radioSearchGeneration++
        radioSearchRunnable?.let { handler.removeCallbacks(it) }
        showRadioLoading("正在寻找「${origin.locationText}」附近的电台…")
        thread(name = "radio-nearby") {
            val result = runCatching {
                val pool = mutableListOf<RadioStation>()
                val hasCoordinates = origin.geoLat != 0.0 || origin.geoLong != 0.0
                if (hasCoordinates) {
                    pool += RadioBrowserApi.searchNearby(origin.geoLat, origin.geoLong, 80)
                    if (pool.none { it.uuid != origin.uuid }) {
                        pool += RadioBrowserApi.searchNearby(origin.geoLat, origin.geoLong, 250)
                    }
                }
                if (origin.countryCode.isNotBlank() && origin.state.isNotBlank()) {
                    pool += RadioBrowserApi.searchRegion(
                        origin.countryCode,
                        origin.state,
                        origin.language
                    )
                }
                if (pool.none { it.uuid != origin.uuid } && origin.countryCode.isNotBlank()) {
                    pool += RadioBrowserApi.searchCountry(
                        origin.countryCode,
                        origin.language
                    )
                }
                if (pool.none { it.uuid != origin.uuid }) {
                    pool += findPreferenceStations(origin)
                }
                selectNearbyCandidate(origin, pool)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { next ->
                    if (next == null) {
                        hideRadioResults()
                        Toast.makeText(this, "附近暂时没有找到其他可用电台", Toast.LENGTH_LONG).show()
                    } else {
                        playRadioStation(
                            station = next,
                            keyword = currentRadioKeyword,
                            addCurrentToHistory = true
                        )
                    }
                }.onFailure { error ->
                    hideRadioResults()
                    Toast.makeText(
                        this,
                        "寻找附近电台失败：${error.message ?: "网络异常"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun playRandomRadio() {
        radioSearchGeneration++
        radioSearchRunnable?.let { handler.removeCallbacks(it) }
        showRadioLoading("正在根据收藏偏好随机搜索…")
        thread(name = "radio-random") {
            val result = runCatching {
                val terms = RadioFavoritesStore.preferenceTerms(this)
                val preferred = if (terms.isEmpty()) "" else pickWeightedTerm(terms)
                val preferredStations = if (preferred.isBlank()) {
                    emptyList()
                } else {
                    RadioBrowserApi.searchPreference(preferred)
                }
                val randomPreferred = preferredStations
                    .filterNot { it.uuid == currentRadio?.uuid }
                    .shuffled()
                    .firstOrNull()
                if (randomPreferred != null) return@runCatching randomPreferred to preferred

                val fallbackTerms = listOf(
                    "music", "jazz", "news", "talk", "classical",
                    "electronic", "pop", "world", "chinese", "cantonese"
                )
                var fallback: RadioStation? = null
                var usedTerm = preferred
                for (term in fallbackTerms.shuffled()) {
                    usedTerm = term
                    val candidates = RadioBrowserApi.randomStations(term)
                        .filterNot { it.uuid == currentRadio?.uuid }
                    if (candidates.isNotEmpty()) {
                        fallback = candidates.first()
                        break
                    }
                }
                fallback?.let { it to usedTerm }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { pair ->
                    if (pair == null) {
                        hideRadioResults()
                        Toast.makeText(this, "暂时没有找到可用电台", Toast.LENGTH_LONG).show()
                    } else {
                        playRadioStation(
                            station = pair.first,
                            keyword = pair.second,
                            addCurrentToHistory = true
                        )
                    }
                }.onFailure { error ->
                    hideRadioResults()
                    Toast.makeText(
                        this,
                        "随机搜索失败：${error.message ?: "网络异常"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun findPreferenceStations(origin: RadioStation): List<RadioStation> {
        val terms = RadioFavoritesStore.preferenceTerms(this)
        val choices = if (terms.isEmpty()) {
            listOf("music", "talk", "news")
        } else {
            terms.take(4).map { it.first }
        }
        val result = mutableListOf<RadioStation>()
        for (term in choices) {
            result += RadioBrowserApi.searchPreference(term)
                .filterNot { it.uuid == origin.uuid }
            if (result.isNotEmpty()) break
        }
        return result
    }

    private fun selectNearbyCandidate(
        origin: RadioStation,
        candidates: List<RadioStation>
    ): RadioStation? {
        val recentIds = radioHistory.takeLast(8).map { it.uuid }.toSet()
        return candidates
            .distinctBy { it.uuid }
            .filterNot { it.uuid == origin.uuid || it.uuid in recentIds }
            .sortedWith(
                compareBy<RadioStation> {
                    when {
                        origin.geoLat != 0.0 || origin.geoLong != 0.0 ->
                            distanceKm(origin.geoLat, origin.geoLong, it.geoLat, it.geoLong)
                        else -> if (it.state == origin.state) 0.0 else 1.0
                    }
                }.thenByDescending { it.clickCount }
            )
            .firstOrNull()
    }

    private fun pickWeightedTerm(terms: List<Pair<String, Int>>): String {
        if (terms.isEmpty()) return ""
        val total = terms.sumOf { it.second.coerceAtLeast(1) }
        var pick = (0 until total).random()
        for ((term, weight) in terms) {
            pick -= weight.coerceAtLeast(1)
            if (pick < 0) return term
        }
        return terms.first().first
    }

    private fun distanceKm(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        if (lat2 == 0.0 && lon2 == 0.0) return Double.MAX_VALUE
        val radius = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = (sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)).coerceIn(0.0, 1.0)
        return radius * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    // ✅ 点击列表名 label：弹出"播放列表 + RSS 订阅源"的下拉菜单（与"添加"菜单同款 PopupMenu，
    //    锚定在 label 下方弹出）：选择播放列表 → 立即把该列表加载为当前播放队列；
    //    选择 RSS 源 → 后台联网拉取节目列表后同样替换主界面列表。
    //    两者都仅替换主界面列表与持久化快照，不自动播放——之后点击下方播放按钮即开始播放
    //    （无进行中的播放时复位为从第一首起按当前播放顺序模式播放）。
    private fun showPlaylistPickerMenu() {
        val playlists = PlaylistManager.load(this)
        val rssSources = RssManager.load(this)
        if (playlists.isEmpty() && rssSources.isEmpty()) {
            Toast.makeText(this, "暂无播放列表，请先通过\"添加\"创建", Toast.LENGTH_SHORT).show()
            return
        }
        val popupMenu = PopupMenu(this, currentPlaylistLabelTextView)
        // ✅ groupId=1：播放列表（itemId 即其在列表中的下标）
        playlists.forEachIndexed { index, playlist ->
            popupMenu.menu.add(1, index, index, playlist.name)
        }
        // ✅ groupId=2：RSS 订阅源，排在播放列表之后（不同 groupId 之间自动显示分组分隔线；
        //    itemId = playlists.size + 下标，与播放列表项区分开）
        rssSources.forEachIndexed { index, source ->
            popupMenu.menu.add(2, playlists.size + index, playlists.size + index, source.name)
        }
        popupMenu.setOnMenuItemClickListener { item ->
            if (item.itemId < playlists.size) {
                val selected = playlists[item.itemId]
                loadPlaylistIntoMainList(selected.id)
                if (!AudioPlayerManager.isPlaybackActive()) {
                    // 无进行中的播放：复位为"选中第一首但尚未加载"，
                    // 此时点击播放按钮 → resumePlayback() → playSong(0) 从头按顺序播放
                    currentSongIndex = 0
                    isSongPrepared = false
                    updatePlayPauseButton()
                }
                // label 显示刚选择的列表名（开始播放后 updateCurrentPlaylistLabel 会按歌曲归属刷新）
                currentPlaylistLabelTextView.text = selected.name
                explicitListLabel = selected.name
                Toast.makeText(this, "已加载「${selected.name}」，点击播放按钮开始播放", Toast.LENGTH_SHORT).show()
            } else {
                val selected = rssSources.getOrNull(item.itemId - playlists.size)
                    ?: return@setOnMenuItemClickListener true
                // label 先显示 RSS 名称（联网拉取完成后主界面列表即被替换为该 RSS 的节目）；
                // ✅ 记录显式选择标记：拉取完成后的 syncWithActivePlayback 不会用
                //    仍在播放的旧列表歌曲归属把 label 改回选择前的名字
                currentPlaylistLabelTextView.text = selected.name
                explicitListLabel = selected.name
                loadRssIntoMainList(selected)
            }
            true
        }
        popupMenu.show()
    }

    // ✅ 从顶部 label 下拉菜单选择 RSS 源：后台线程联网拉取并解析节目列表
    //    （RssFeedParser.fetch 为阻塞操作，不能在主线程调用），完成后把该 RSS 的全部节目
    //    替换进主界面列表（Song 构造与 RSS 节目页 playEpisode 一致，album = RSS 名称，
    //    供 updateCurrentPlaylistLabel 按归属回显 RSS 名）；不自动播放，加载完成后持久化队列快照。
    //    正在播放中时队列快照仅做数据对齐（按 filePath 定位当前节目重提交），
    //    不触碰正在播放的播放器，播放进度不受影响。
    private fun loadRssIntoMainList(source: RssSource) {
        if (isRadioMode || isActiveRadioPlayback()) {
            stopPlaybackForModeSwitch()
        }
        showMusicMode()
        Toast.makeText(this, "正在加载「${source.name}」的节目…", Toast.LENGTH_SHORT).show()
        // ✅ 记录加载前的 label 文本：拉取失败时主界面列表保持原样，label 也还原为选择前的状态
        val previousLabel = currentPlaylistLabelTextView.text?.toString() ?: "音乐"
        thread(name = "main-rss-load") {
            val feed = try {
                RssFeedParser.fetch(source.url)
            } catch (e: Exception) {
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    // ✅ 拉取失败：清除显式选择标记并把 label 还原为选择前的文本
                    explicitListLabel = null
                    currentPlaylistLabelTextView.text = previousLabel
                    Toast.makeText(
                        this,
                        "加载「${source.name}」失败：${e.message ?: "网络异常"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@thread
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                songList.clear()
                feed.episodes.forEachIndexed { index, episode ->
                    songList.add(
                        Song(
                            id = index,
                            title = episode.title,
                            artist = feed.author,
                            duration = episode.durationText.ifEmpty { "00:00" },
                            durationMillis = episode.durationMillis,
                            album = source.name,
                            filePath = episode.audioUrl
                        )
                    )
                }
                songAdapter.notifyDataSetChanged()
                updateSongCount()
                if (AudioPlayerManager.isPlaybackActive()) {
                    // ✅ 有进行中的播放：正在播放的歌曲若属于该 RSS，按 filePath 对齐到重载后的
                    //    列表并整体重提交队列快照；appendIfMissing=true 保证不属于时仅追加到尾部，
                    //    刚加载的 RSS 列表不会被正在播放的其他队列快照覆盖
                    val current = PlaybackQueue.currentSong
                    if (current != null && !current.filePath.isNullOrEmpty()) {
                        val currentIndexInList = songList.indexOfFirst { it.filePath == current.filePath }
                        if (currentIndexInList != -1) {
                            currentSongIndex = currentIndexInList
                            PlaybackQueue.submit(songList.toList(), currentIndexInList, PlaybackQueue.orderMode)
                        }
                    }
                    syncWithActivePlayback(appendIfMissing = true)
                } else {
                    // 无进行中的播放：复位为"选中第一首但尚未加载"，
                    // 此时点击播放按钮 → resumePlayback() → playSong(0) 从第一集开始按顺序播放
                    currentSongIndex = 0
                    isSongPrepared = false
                    updatePlayPauseButton()
                }
                // ✅ 持久化队列快照：主界面列表=该 RSS 的节目，下次完全退出后照此恢复
                persistQueueState()
                if (songList.isEmpty()) {
                    Toast.makeText(this, "「${source.name}」中没有找到可播放的音频节目", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "已加载「${source.name}」，点击播放按钮开始播放", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun setupClickListeners() {
        playPauseButton.setOnClickListener {
            togglePlayPause()
        }
        
        backwardButton.setOnClickListener {
            if (isRadioMode || isActiveRadioPlayback()) {
                playPreviousRadio()
            } else {
                seekBackward()
            }
        }
        
        forwardButton.setOnClickListener {
            if (isRadioMode || isActiveRadioPlayback()) {
                playNearbyRadio()
            } else {
                seekForward()
            }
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
            if (isRadioMode) {
                radioSearchEditText.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(radioSearchEditText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            } else if (isWebMode) {
                // ✅ 网站模式：聚焦网址输入框
                webUrlEditText.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(webUrlEditText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            } else {
                Toast.makeText(this, "歌曲搜索功能开发中", Toast.LENGTH_SHORT).show()
            }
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

        // ✅ 加号按钮：弹出上拉菜单（添加RSS / 添加列表 / 添加音乐）
        addButton.setOnClickListener {
            showAddMenu()
        }

        // ✅ 播放顺序按钮：点击循环切换 顺序播放 → 重复播放 → 乱序播放
        playOrderButton.setOnClickListener {
            if (isRadioMode) playRandomRadio() else cyclePlayOrder()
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
        // ✅ 网站模式下点击作品播放：保持网站页面，不切回歌曲列表
        if (!isWebMode) showMusicMode()
        resetRadioConnectionIndicator()

        // ✅ 文件已不存在的歌曲：直接拦截并给出明确提示，
        //    而不是启动播放后再由 ExoPlayer 报"播放出错"
        if (songList[index].fileMissing) {
            Toast.makeText(
                this,
                "《${songList[index].title}》的文件已不存在，无法播放",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        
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
        songTitleTextView.maxLines = 2
        songTitleTextView.ellipsize = android.text.TextUtils.TruncateAt.END
        TextDisplayPolicy.applyToView(songTitleTextView)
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
        seekBarLayout.visibility = View.VISIBLE
        backwardButton.contentDescription = "快退"
        forwardButton.contentDescription = "快进"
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
        if (song.isLiveRadio) {
            song.radioStation?.let {
                currentRadio = it
                currentRadioKeyword = song.radioKeyword
            }
            showRadioMode()
            songTitleTextView.text = buildString {
                append(song.title)
                if (song.artist.isNotBlank()) append("\n").append(song.artist)
            }
            isSongPrepared = true
            isPlaying = AudioPlayerManager.isPlaying()
            when {
                isPlaying -> markRadioConnected()
                AudioPlayerManager.isBuffering() -> handleRadioBuffering()
                else -> updateRadioGlobeState(connected = true)
            }
            updatePlayPauseButton()
            return
        }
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
        if (isWebMode) refreshWebPlayingHighlight()

        isSongPrepared = true
        saveLastPlayedSong(song)
        // ✅ 锁屏/通知栏切歌后当前歌曲变化，同步持久化队列快照中的"当前歌曲"
        persistQueueState()
    }

    // ✅ 回到前台/界面重建时（如从 RSS 节目页返回、未被 configChanges 覆盖的配置变更），
    //    若后台播放仍在进行，直接把界面同步回当前播放状态（而不是重置为"未播放"）。
    //    appendIfMissing = true：当前播放歌曲不在主界面列表时追加到列表尾部
    //    （供 loadPlaylistIntoMainList / loadRssIntoMainList 等"显式加载列表"的场景使用，
    //      保留用户刚选择的列表，不被正在播放的队列覆盖）；
    //    默认 false：主界面列表与播放队列脱节时（如在 RSS 节目页点击节目/"播放全部"提交了
    //    整季 RSS 队列后返回主界面），用队列快照整体刷新主界面列表，完整展示当前正在
    //    播放的队列，而不是只把当前一首追加到旧列表尾部。
    //    返回 false 表示当前没有进行中的播放，走原恢复逻辑。
    private fun syncWithActivePlayback(appendIfMissing: Boolean = false): Boolean {
        if (!AudioPlayerManager.isPlaybackActive()) return false
        val song = PlaybackQueue.currentSong ?: return false
        if (song.isLiveRadio) {
            song.radioStation?.let { station ->
                currentRadio = station
                currentRadioKeyword = song.radioKeyword
                renderCurrentRadio()
            }
            showRadioMode()
            songTitleTextView.text = buildString {
                append(song.title)
                if (song.artist.isNotBlank()) append("\n").append(song.artist)
            }
            currentSongIndex = -1
            isPlaying = AudioPlayerManager.isPlaying()
            isSongPrepared = true
            when {
                isPlaying -> markRadioConnected()
                AudioPlayerManager.isBuffering() -> handleRadioBuffering()
                else -> updateRadioGlobeState(connected = true)
            }
            updatePlayPauseButton()
            return true
        }

        var index = songList.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
        if (index == -1) {
            if (appendIfMissing) {
                // ✅ 显式加载列表场景：把当前播放的一首歌追加到刚加载的列表尾部，
                //    保证其可见可控制（列表主体仍是用户刚选择的内容）
                songList.add(song)
                songAdapter.notifyItemInserted(songList.size - 1)
                updateSongCount()
                index = songList.size - 1
            } else {
                // ✅ 普通回前台/重建场景：主界面列表已与播放队列脱节，
                //    用队列快照整体刷新列表并重新定位当前歌曲；
                //    队列快照接管主界面列表后，label 改由当前播放歌曲归属决定（清除显式选择标记）
                explicitListLabel = null
                replaceMainListWithActiveQueue()
                index = songList.indexOfFirst { it.title == song.title && it.filePath == song.filePath }
                if (index == -1) index = 0
            }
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
        // ✅ 用户刚在 label 菜单显式选择了列表/RSS 时，label 保持显示所选名称
        //    （此刻仍在播放的可能只是旧列表的歌曲，不能按其归属把 label 改回去）；
        //    开始播放新歌曲后由 updateCurrentPlaylistLabel 按归属刷新并清除该标记
        if (explicitListLabel == null) {
            updateCurrentPlaylistLabel(song)
        }
        currentTimeTextView.text = formatTime(AudioPlayerManager.getCurrentPosition())
        totalTimeTextView.text = formatTime(totalMs)
        songListRecyclerView.scrollToPosition(index)
        if (isWebMode) refreshWebPlayingHighlight()

        isPlaying = AudioPlayerManager.isPlaying()
        isSongPrepared = true
        if (isPlaying) startProgressPolling()
        updatePlayPauseButton()
        return true
    }

    // ✅ 用当前活动的播放队列快照整体刷新主界面歌曲列表（列表与队列脱节时调用）：
    //    队列快照是"正在播放的队列"的权威镜像（含 RSS 节目页提交的整季 RSS 队列），
    //    整体替换保证主界面完整展示队列；随后由调用方完成高亮/标题/进度同步。
    private fun replaceMainListWithActiveQueue() {
        songList.clear()
        songList.addAll(PlaybackQueue.songs)
        songAdapter.notifyDataSetChanged()
        updateSongCount()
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
        if (isRadioMode) {
            val station = currentRadio
            if (station == null) {
                Toast.makeText(this, "请先搜索并选择一个电台", Toast.LENGTH_SHORT).show()
                return
            }
            if (!isSongPrepared || PlaybackQueue.currentSong?.radioStation?.uuid != station.uuid) {
                playRadioStation(station, currentRadioKeyword, addCurrentToHistory = false)
            } else {
                isPlaying = true
                audioPlayerManager.resume()
                updatePlayPauseButton()
            }
            return
        }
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

    // ✅ 音量控制弹窗：
    //    - 0~100% 段控制"系统媒体音量"（AudioManager STREAM_MUSIC，与物理音量键同一音量）；
    //    - 100% 以上（200%/300%）为软件放大：系统音量拉满 + LoudnessEnhancer 会话增益。
    //    修复：此前直接给 ExoPlayer 传 2.0f/3.0f，但 player.volume 仅支持 0.0~1.0，
    //    超出会被静默钳制回 1.0，表现为"调到 100% 后音量再也无法增大"。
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

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // 系统媒体音量最大刻度（常见为 15）；防护除零
        val maxStream = maxOf(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC))

        // 应用内百分比（0~100）↔ 系统音量刻度换算
        fun streamFromPercent(percent: Int): Int =
            (percent * maxStream / 100f).roundToInt().coerceIn(0, maxStream)

        fun refreshText(percent: Int) {
            volumeText.text = "音量: $percent%"
        }

        // ✅ 应用内统一入口：progress 0~300
        fun applyVolume(progress: Int) {
            val percent = progress.coerceIn(0, 300)
            currentVolume = percent
            if (percent <= 100) {
                // 按百分比设置系统媒体音量；拖回 ≤100% 时清除软件放大
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    streamFromPercent(percent),
                    0
                )
                audioPlayerManager.setBoostPercent(100)
                refreshText(percent)
            } else {
                // >100%：系统音量拉满 + 软件放大；设备不支持时回退 100%
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxStream, 0)
                if (audioPlayerManager.setBoostPercent(percent)) {
                    refreshText(percent)
                } else {
                    Toast.makeText(this, "当前设备不支持音量放大，已回退到 100%", Toast.LENGTH_SHORT).show()
                    currentVolume = 100
                    volumeSeekBar.progress = 100
                    refreshText(100)
                }
            }
        }

        // ✅ 打开弹窗时按"系统音量 + 当前放大倍数"恢复显示（与物理音量键状态保持一致）
        val systemPercent = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maxStream
        val boost = audioPlayerManager.currentBoostPercent
        val initial = if (boost > 100) boost else systemPercent
        currentVolume = initial
        volumeSeekBar.progress = initial
        refreshText(initial)
        if (boost > 100) {
            // 放大生效时系统音量应处于最大档，保证滑条值与实际音量状态一致
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxStream, 0)
        }

        volumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    applyVolume(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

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
        val titleWrapSwitch = view.findViewById<Switch>(R.id.settingsTitleWrapSwitch)
        titleWrapSwitch.isChecked = AppSettings.isTitleWrapEnabled(this)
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

        val dialog = AlertDialog.Builder(this)
            .setTitle("设置")
            .setView(view)
            .setPositiveButton("保存") { _, _ ->
                val selected = formatCheckBoxes.filterValues { it.isChecked }.keys
                AppSettings.setSupportedFormats(this, selected)
                AppSettings.setTitleWrapEnabled(this, titleWrapSwitch.isChecked)
                applyTitleWrapPolicy()
                Toast.makeText(
                    this,
                    "已保存：扫描 ${selected.sorted().joinToString(" / ")} 格式",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("取消", null)
            .create()
        dialog.show()
        TextDisplayPolicy.applyToDialog(dialog)
    }

    private fun applyTitleWrapPolicy() {
        TextDisplayPolicy.applyToActivity(this)
        songAdapter.notifyDataSetChanged()
        radioStationAdapter.notifyDataSetChanged()
        webTrackAdapter.notifyDataSetChanged()
    }
    
    // ✅ 弹出上拉菜单：喜爱电台 / 添加RSS / 添加列表 / 添加音乐
    private fun showAddMenu() {
        // gravity = TOP：让菜单在按钮上方弹出（上拉菜单）
        val popupMenu = PopupMenu(this, addButton, Gravity.TOP or Gravity.END)
        popupMenu.menu.add(0, MENU_FAVORITE_RADIO, 0, "喜爱电台")
        popupMenu.menu.add(0, MENU_FAVORITE_WEB, 1, "收藏网址")
        popupMenu.menu.add(0, MENU_ADD_RSS, 2, "添加RSS")
        popupMenu.menu.add(0, MENU_ADD_PLAYLIST, 3, "添加列表")
        popupMenu.menu.add(0, MENU_ADD_MUSIC, 4, "添加音乐")
        popupMenu.menu.add(0, MENU_SETTINGS, 5, "设置")
        popupMenu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_FAVORITE_RADIO ->
                    showFavoriteRadioDialog()
                MENU_FAVORITE_WEB ->
                    showWebFavoritesDialog()
                MENU_ADD_RSS ->
                    // ✅ 弹出 RSS 订阅弹窗（队列式多行 RSS 名称 + 末尾加号新增 RSS 地址）
                    showRssDialog()
                MENU_ADD_PLAYLIST ->
                    // ✅ 打开播放列表管理页面（队列式列表 + 末尾加号新增播放列表）
                    startActivity(Intent(this, PlaylistActivity::class.java))
                MENU_ADD_MUSIC ->
                    openMusicFilePicker()
                MENU_SETTINGS ->
                    showSettingsDialog()
            }
            true
        }
        popupMenu.show()
    }

    // ✅ “喜爱电台”弹窗：读取 radio_favorites.json，选择后直接切换到电台页并播放。
    private fun showFavoriteRadioDialog() {
        val favorites = RadioFavoritesStore.load(this)
        if (favorites.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("喜爱电台")
                .setMessage("还没有收藏电台。进入“电台”页面，搜索并播放电台后点击爱心即可收藏。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }

        val recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                minOf((resources.displayMetrics.heightPixels * 0.55f).toInt(), dp(420))
            )
        }
        lateinit var dialog: AlertDialog
        lateinit var adapter: RadioStationAdapter
        fun refreshFavorites() {
            val updated = RadioFavoritesStore.load(this)
            if (updated.isEmpty()) {
                dialog.dismiss()
                Toast.makeText(this, "喜爱电台已清空", Toast.LENGTH_SHORT).show()
            } else {
                adapter.submit(updated)
                dialog.setTitle("喜爱电台（${updated.size}）")
            }
        }
        adapter = RadioStationAdapter(
            onStationClick = { station ->
                dialog.dismiss()
                playRadioStation(
                    station = station,
                    keyword = "",
                    addCurrentToHistory = true
                )
            },
            onStationLongClick = { station ->
                showFavoriteRadioLongPressMenu(station) { refreshFavorites() }
            }
        )
        recyclerView.adapter = adapter
        adapter.submit(favorites)

        dialog = AlertDialog.Builder(this)
            .setTitle("喜爱电台（${favorites.size}）")
            .setView(recyclerView)
            .setNegativeButton("关闭", null)
            .create()
        dialog.show()
        TextDisplayPolicy.applyToDialog(dialog)
    }

    private fun showFavoriteRadioLongPressMenu(
        station: RadioStation,
        onDone: () -> Unit
    ) {
        AlertDialog.Builder(this)
            .setTitle(station.name)
            .setItems(arrayOf("编辑", "删除")) { _, which ->
                when (which) {
                    0 -> showEditFavoriteRadioDialog(station, onDone)
                    else -> showDeleteFavoriteRadioDialog(station, onDone)
                }
            }
            .show()
    }

    private fun showEditFavoriteRadioDialog(
        station: RadioStation,
        onDone: () -> Unit
    ) {
        val nameInput = EditText(this).apply {
            hint = "请输入电台名称"
            setSingleLine(true)
            setText(station.name)
        }
        val urlInput = EditText(this).apply {
            hint = "请输入电台流地址"
            setSingleLine(true)
            setText(station.streamUrl)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(20)
            setPadding(pad, pad / 2, pad, 0)
            addView(nameInput)
            addView(urlInput)
        }
        AlertDialog.Builder(this)
            .setTitle("编辑喜爱电台")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                val name = nameInput.text.toString().trim()
                val rawUrl = urlInput.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "电台名称不能为空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (rawUrl.isEmpty()) {
                    Toast.makeText(this, "电台流地址不能为空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val finalUrl =
                    if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                        rawUrl
                    } else {
                        "https://$rawUrl"
                    }
                val updated = station.copy(name = name, streamUrl = finalUrl)
                RadioFavoritesStore.update(this, updated)
                if (currentRadio?.uuid == updated.uuid) {
                    currentRadio = updated
                    saveRadioRuntimeState()
                    renderCurrentRadio()
                }
                Toast.makeText(this, "已更新「$name」", Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showDeleteFavoriteRadioDialog(
        station: RadioStation,
        onDone: () -> Unit
    ) {
        AlertDialog.Builder(this)
            .setTitle("删除喜爱电台")
            .setMessage("确定删除「${station.name}」吗？")
            .setPositiveButton("删除") { _, _ ->
                RadioFavoritesStore.remove(this, station.uuid)
                Toast.makeText(this, "已删除「${station.name}」", Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    // ✅ "添加RSS"弹窗（结构仿播放列表管理页）：
    // 1. 已保存的 RSS 源按添加顺序从上到下排列，每行显示 RSS 名称与地址（长按行弹出"编辑/删除"菜单）
    // 2. 最后一行固定为空行，靠右加号按钮点击后弹窗输入 RSS 名称与 RSS 地址完成新增
    private fun showRssDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_rss, null)
        val recyclerView = dialogView.findViewById<RecyclerView>(R.id.rssRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        // ✅ 先 create 拿到弹窗引用再 show：点击 RSS 源行跳转节目页前用它关闭弹窗
        val dialog = AlertDialog.Builder(this)
            .setTitle("RSS 订阅")
            .setView(dialogView)
            .setPositiveButton("关闭", null)
            .create()
        val rssAdapter = RssDialogAdapter(dialog)
        recyclerView.adapter = rssAdapter
        rssAdapter.refresh()
        dialog.show()
        TextDisplayPolicy.applyToDialog(dialog)
    }

    // ✅ 弹窗输入 RSS 名称与 RSS 地址，确认后保存并在 RSS 列表弹窗中刷新：
    // existing == null 为新增模式；existing != null 为编辑模式（预填原名称/地址，确认后按原 id 更新）
    private fun showAddRssEntryDialog(existing: RssSource? = null, onDone: () -> Unit) {
        val nameInput = EditText(this).apply {
            hint = "请输入RSS名称"
            setSingleLine(true)
            setText(existing?.name)
        }
        val urlInput = EditText(this).apply {
            hint = "请输入RSS地址"
            setSingleLine(true)
            setText(existing?.url)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(nameInput)
            addView(urlInput)
        }
        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "新增RSS订阅" else "编辑RSS订阅")
            .setView(container)
            .setPositiveButton("确定") { _, _ ->
                val name = nameInput.text.toString().trim()
                val url = urlInput.text.toString().trim()
                when {
                    name.isEmpty() ->
                        Toast.makeText(this, "RSS名称不能为空", Toast.LENGTH_SHORT).show()
                    url.isEmpty() ->
                        Toast.makeText(this, "RSS地址不能为空", Toast.LENGTH_SHORT).show()
                    else -> {
                        // ✅ 未带协议前缀时自动补全 https://（如 "example.com/rss" → "https://example.com/rss"）
                        val finalUrl = if (url.startsWith("http://") || url.startsWith("https://")) {
                            url
                        } else {
                            "https://$url"
                        }
                        if (existing == null) {
                            RssManager.addRss(this, name, finalUrl)
                            onDone()
                            Toast.makeText(this, "已添加RSS「$name」", Toast.LENGTH_SHORT).show()
                        } else {
                            RssManager.updateRss(this, existing.id, name, finalUrl)
                            onDone()
                            Toast.makeText(this, "已更新RSS「$name」", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ✅ 长按 RSS 行：弹出"编辑 / 删除"操作选择菜单
    //    - 编辑：打开 RSS 信息编辑弹窗（预填当前名称与地址，可改名或更换订阅地址）
    //    - 删除：打开原有的删除确认弹窗
    private fun showRssLongPressMenu(source: RssSource, onDone: () -> Unit) {
        val options = arrayOf("编辑", "删除")
        AlertDialog.Builder(this)
            .setTitle(source.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAddRssEntryDialog(existing = source, onDone = onDone)
                    else -> showDeleteRssDialog(source, onDone)
                }
            }
            .show()
    }

    // ✅ 删除确认弹窗（由长按菜单的"删除"项触发，与播放列表长按删除的交互一致）
    private fun showDeleteRssDialog(source: RssSource, onDeleted: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle("删除RSS订阅")
            .setMessage("确定删除RSS「${source.name}」吗？")
            .setPositiveButton("删除") { _, _ ->
                RssManager.deleteRss(this, source.id)
                onDeleted()
                Toast.makeText(this, "已删除「${source.name}」", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- RSS 弹窗适配器：普通行 = RSS 名称/地址；最后一行固定为空行 + 右侧加号 ----------
    private inner class RssDialogAdapter(
        // ✅ 宿主弹窗引用：点击 RSS 源行进入节目页前关闭弹窗（避免返回时弹窗残留遮挡）
        private val hostDialog: AlertDialog? = null
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        // 两种行形态：0 = 已保存 RSS 源行；1 = 末尾固定空行（含加号按钮）
        private val typeRss = 0
        private val typeAddRow = 1

        private val rssSources = mutableListOf<RssSource>()

        // ✅ 从 RssManager 重新加载 RSS 列表（新增/删除后调用）
        fun refresh() {
            rssSources.clear()
            rssSources.addAll(RssManager.load(this@MainActivity))
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int =
            if (position == rssSources.size) typeAddRow else typeRss

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_rss, parent, false)
            return if (viewType == typeRss) RssViewHolder(view) else AddRowViewHolder(view)
        }

        // ✅ 永远比实际列表多一行（末尾空行）
        override fun getItemCount() = rssSources.size + 1

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is RssViewHolder -> holder.bind(rssSources[position])
                is AddRowViewHolder ->
                    holder.addImageButton.setOnClickListener {
                        showAddRssEntryDialog { refresh() }
                    }
            }
        }

        // RSS 源行（显示名称 + 地址，长按弹出"编辑/删除"菜单）
        inner class RssViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val nameTextView: TextView = view.findViewById(R.id.rssNameTextView)
            private val urlTextView: TextView = view.findViewById(R.id.rssUrlTextView)

            init {
                view.findViewById<ImageButton>(R.id.addRssImageButton).visibility = View.GONE
            }

            fun bind(source: RssSource) {
                nameTextView.text = source.name
                urlTextView.text = source.url
                // ✅ 点击 RSS 源行：关闭弹窗并打开播客节目页（联网拉取节目列表，点击节目即播放）
                itemView.setOnClickListener {
                    hostDialog?.dismiss()
                    val intent = Intent(this@MainActivity, RssEpisodeActivity::class.java)
                        .putExtra(RssEpisodeActivity.EXTRA_RSS_NAME, source.name)
                        .putExtra(RssEpisodeActivity.EXTRA_RSS_URL, source.url)
                    startActivity(intent)
                }
                itemView.setOnLongClickListener {
                    showRssLongPressMenu(source) { refresh() }
                    true
                }
            }
        }

        // 末尾空行：文本区设为 INVISIBLE（保留占位，让加号可靠地靠右显示）
        inner class AddRowViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val addImageButton: ImageButton = view.findViewById(R.id.addRssImageButton)

            init {
                view.findViewById<LinearLayout>(R.id.rssTextContainer).visibility = View.INVISIBLE
            }
        }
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
    //    当前播放歌曲属于某个播放列表时显示该列表名（属于多个时取第一个）；
    //    不属于任何播放列表但属于某个 RSS 订阅（RSS 节目提交队列时 album = RSS 名称）时显示 RSS 名称；
    //    都不属于则显示「全部」
    private fun updateCurrentPlaylistLabel(song: Song?) {
        // ✅ 按歌曲归属刷新 label 即意味着已有实际播放接管，解除"显式选择列表"的 label 保护
        explicitListLabel = null
        if (song == null) {
            currentPlaylistLabelTextView.text = "音乐"
            return
        }
        // ✅ 网站作品（MVBOX 解析出的网络音频）载入主列表时，label 显示「网站」
        if (song.sourceType == Song.SOURCE_WEB) {
            currentPlaylistLabelTextView.text = webAlbumLabel
            return
        }
        val playlistName = PlaylistManager.load(this)
            .firstOrNull { playlist -> playlist.songUris.contains(song.filePath) }
            ?.name
        if (playlistName != null) {
            currentPlaylistLabelTextView.text = playlistName
            return
        }
        // ✅ RSS 节目的音频来源是网络流（http/https），本地歌曲为 content:// URI；
        //    仅对网络流节目按 RSS 名称（song.album）匹配回显，避免本地歌曲专辑名撞名误判
        val rssName = if (song.filePath?.startsWith("http") == true) {
            RssManager.load(this).firstOrNull { source -> source.name == song.album }?.name
        } else {
            null
        }
        currentPlaylistLabelTextView.text = rssName ?: "音乐"
    }

    private fun updateSongCount() {
        songCountTextView.text = when {
            isRadioMode -> if (AudioPlayerManager.isPlaybackActive()) "直播" else "电台"
            // ✅ 网站模式：接口返回的整个作品空间总数，而不是当前页的固定条数
            isWebMode -> if (webTotalRecords > 0) webTotalRecords.toString() else "网站"
            else -> "${songList.size} 首歌曲"
        }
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
        
        // ✅ 加号按钮上拉菜单的菜单项 id（添加RSS 排在最前）
        private const val MENU_ADD_RSS = 0
        private const val MENU_ADD_PLAYLIST = 1
        private const val MENU_ADD_MUSIC = 2
        private const val MENU_FAVORITE_RADIO = 3
        private const val MENU_FAVORITE_WEB = 4
        private const val MENU_SETTINGS = 5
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
        TextDisplayPolicy.applyToDialog(dialog)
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
                        if (isRadioMode || isActiveRadioPlayback()) {
                            stopPlaybackForModeSwitch()
                        }
                        showMusicMode()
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
            if (isRadioMode || isActiveRadioPlayback()) {
                stopPlaybackForModeSwitch()
            }
            showMusicMode()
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
    
    // ✅ 查询 ContentProvider 中该 URI 对应的真实文件名（如 "周杰伦 - 晴天.mp3"）；
    //    查询失败或无名称时返回 null（与 PlaylistDetailActivity 的同名逻辑保持一致）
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
        radioSearchRunnable?.let { handler.removeCallbacks(it) }
        cancelRadioConnectionTimeout()
        radioSearchGeneration++
        webParseGeneration++
        // ✅ 播放器为进程级单例：界面销毁时只注销监听，绝不 release
        //    （保证横竖屏切换 / 退到后台 / 锁屏时播放连续，锁屏界面仍可控制）
        audioPlayerManager.removePlaybackListener(uiPlayerListener)
        PlaybackQueue.onPositionChanged = null
    }
}
