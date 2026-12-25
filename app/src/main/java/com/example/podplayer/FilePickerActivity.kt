package com.example.podplayer

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

// ✅ 音乐文件选择页面：
// 1. 通过 MediaStore 扫描设备中的音乐文件（扫描的格式在主界面"设置"弹窗中配置，见 AppSettings）
// 2. 按文件夹分组浏览：先显示文件夹列表，点击进入后以列表显示该文件夹的音乐文件
// 3. 文件名右侧有勾选框可多选；底部"全选 / 确定"按钮把选中的文件返回主界面加入播放队列
class FilePickerActivity : AppCompatActivity() {

    companion object {
        // 返回给 MainActivity 的结果 Key：选中的音乐文件 URI 字符串列表
        const val RESULT_EXTRA_URIS = "selected_music_uris"
    }

    // 一条音乐文件的记录
    private data class MusicFile(val uri: Uri, val name: String, val folder: String)

    private lateinit var titleTextView: TextView
    private lateinit var emptyTextView: TextView
    private lateinit var backButton: ImageButton
    private lateinit var recyclerView: RecyclerView
    private lateinit var selectAllButton: Button
    private lateinit var confirmButton: Button

    // 所有音乐文件按文件夹分组：key = 文件夹绝对路径，value = 该文件夹下的音乐文件
    private val musicByFolder = LinkedHashMap<String, MutableList<MusicFile>>()

    // 当前浏览的文件夹；null = 显示文件夹列表，非 null = 显示该文件夹下的音乐文件
    private var currentFolder: String? = null

    // 已勾选的音乐文件（跨文件夹累计，返回上层不清空）
    private val selectedUris = LinkedHashSet<Uri>()

    private val folderAdapter = FolderAdapter()
    private val fileAdapter = MusicFileAdapter()

    // 音频读取权限请求（API 33+ 用 READ_MEDIA_AUDIO，低版本用 READ_EXTERNAL_STORAGE）
    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                loadMusicFiles()
            } else {
                Toast.makeText(this, "需要音频访问权限才能浏览音乐文件", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_picker)

        // ✅ 顶部系统标题栏与播放页（MainActivity）同款样式：
        //    #009966 深绿背景 + 亮黄"PodPlayer"居中 + 左侧 Logo，
        //    替代默认主题的蓝/紫色标题栏与应用名"音乐播放器"
        setupAppTitleBar()

        titleTextView = findViewById(R.id.titleTextView)
        emptyTextView = findViewById(R.id.emptyTextView)
        backButton = findViewById(R.id.backButton)
        recyclerView = findViewById(R.id.fileRecyclerView)
        selectAllButton = findViewById(R.id.selectAllButton)
        confirmButton = findViewById(R.id.confirmButton)

        recyclerView.layoutManager = LinearLayoutManager(this)

        backButton.setOnClickListener {
            if (currentFolder != null) {
                showFolderList()
            } else {
                finish()
            }
        }
        selectAllButton.setOnClickListener { selectAllInCurrentFolder() }
        confirmButton.setOnClickListener { confirmSelection() }

        TextDisplayPolicy.applyToActivity(this)
        if (hasAudioPermission()) {
            loadMusicFiles()
        } else {
            requestAudioPermission()
        }
    }

    // ✅ 系统返回键：在文件夹内先返回文件夹列表，再退出页面
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentFolder != null) {
            showFolderList()
        } else {
            super.onBackPressed()
        }
    }

    // ---------- 权限 ----------

    private fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_AUDIO
        else
            Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, audioPermission()) ==
                PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermission() {
        requestPermissionLauncher.launch(audioPermission())
    }

    // ---------- 数据加载 ----------

    // ✅ 扫描 MediaStore 中所有音频，按扩展名过滤后按文件夹分组
    private fun loadMusicFiles() {
        musicByFolder.clear()

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA
        )

        try {
            contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataCol) ?: continue
                    // ✅ 只保留设置中勾选的音频格式（AppSettings 持久化配置）
                    val extension = path.substringAfterLast('.', "").lowercase()
                    if (extension !in AppSettings.getSupportedFormats(this)) continue

                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: path.substringAfterLast('/')
                    val folder = path.substringBeforeLast('/')
                    val uri = ContentUris.withAppendedId(collection, id)

                    musicByFolder.getOrPut(folder) { mutableListOf() }
                        .add(MusicFile(uri, name, folder))
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "扫描音乐文件失败", Toast.LENGTH_SHORT).show()
        }

        // 文件夹按名称排序，文件夹内文件按文件名排序
        val sorted = LinkedHashMap<String, MutableList<MusicFile>>()
        musicByFolder.keys.sorted().forEach { folder ->
            sorted[folder] = musicByFolder[folder]!!
                .sortedBy { it.name.lowercase() }
                .toMutableList()
        }
        musicByFolder.clear()
        musicByFolder.putAll(sorted)

        showFolderList()
    }

    // ---------- 页面切换 ----------

    // ✅ 显示文件夹列表（列表层级）
    private fun showFolderList() {
        currentFolder = null
        titleTextView.text = "选择音乐文件夹"
        backButton.visibility = View.GONE
        selectAllButton.isEnabled = true
        recyclerView.adapter = folderAdapter

        val folders = musicByFolder.map { (folder, files) -> folder to files.size }
            .sortedBy { it.first }
        folderAdapter.submit(folders)
        emptyTextView.visibility = if (folders.isEmpty()) View.VISIBLE else View.GONE
        updateConfirmButton()
    }

    // ✅ 显示某个文件夹下的音乐文件（文件层级，带勾选框）
    private fun openFolder(folder: String) {
        currentFolder = folder
        titleTextView.text = folder.substringAfterLast('/')
        backButton.visibility = View.VISIBLE
        recyclerView.adapter = fileAdapter

        val files = musicByFolder[folder] ?: emptyList()
        fileAdapter.submit(files)
        emptyTextView.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        updateConfirmButton()
    }

    // ---------- 操作 ----------

    // ✅ 全选：
    //    文件夹列表层级（currentFolder == null）= 选中所有文件夹内的全部音乐文件；
    //    文件层级 = 选中当前文件夹内的全部音乐文件
    private fun selectAllInCurrentFolder() {
        val folder = currentFolder
        if (folder == null) {
            // ✅ 文件夹列表层级：一键选中全部文件夹里的所有音乐文件（此前按钮在该层级被禁用）
            musicByFolder.values.forEach { files ->
                files.forEach { selectedUris.add(it.uri) }
            }
            updateConfirmButton()
            Toast.makeText(this, "已全选 ${selectedUris.size} 首音乐", Toast.LENGTH_SHORT).show()
        } else {
            // ✅ 文件层级：选中当前文件夹内的全部音乐文件
            musicByFolder[folder]?.forEach { selectedUris.add(it.uri) }
            fileAdapter.notifyDataSetChanged()
            updateConfirmButton()
            Toast.makeText(this, "已全选 ${selectedUris.size} 首音乐", Toast.LENGTH_SHORT).show()
        }
    }

    // ✅ 确定：把所有选中的音乐文件返回给主界面加入播放队列
    private fun confirmSelection() {
        if (selectedUris.isEmpty()) {
            Toast.makeText(this, "请先勾选音乐文件", Toast.LENGTH_SHORT).show()
            return
        }
        val result = Intent()
        result.putStringArrayListExtra(
            RESULT_EXTRA_URIS,
            ArrayList(selectedUris.map { it.toString() })
        )
        setResult(RESULT_OK, result)
        finish()
    }

    private fun updateConfirmButton() {
        confirmButton.text = if (selectedUris.isEmpty()) "确定" else "确定(${selectedUris.size})"
    }

    // ---------- 列表适配器 ----------

    // 文件夹列表适配器
    private inner class FolderAdapter : RecyclerView.Adapter<FolderAdapter.ViewHolder>() {

        private val folders = mutableListOf<Pair<String, Int>>() // (文件夹路径, 音乐数量)

        fun submit(list: List<Pair<String, Int>>) {
            folders.clear()
            folders.addAll(list)
            notifyDataSetChanged()
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val nameTextView: TextView = view.findViewById(R.id.folderNameTextView)
            val countTextView: TextView = view.findViewById(R.id.folderCountTextView)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_folder, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount() = folders.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val (folder, count) = folders[position]
            holder.nameTextView.text = folder.substringAfterLast('/')
            holder.countTextView.text = "$count 首音乐"
            holder.itemView.setOnClickListener { openFolder(folder) }
            TextDisplayPolicy.installRowLongPressPreview(holder.itemView)
        }
    }

    // 音乐文件列表适配器（文件名 + 勾选框，支持多选）
    private inner class MusicFileAdapter : RecyclerView.Adapter<MusicFileAdapter.ViewHolder>() {

        private val files = mutableListOf<MusicFile>()

        fun submit(list: List<MusicFile>) {
            files.clear()
            files.addAll(list)
            notifyDataSetChanged()
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val nameTextView: TextView = view.findViewById(R.id.fileNameTextView)
            val checkBox: CheckBox = view.findViewById(R.id.fileCheckBox)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_music_file, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount() = files.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val file = files[position]
            holder.nameTextView.text = file.name

            // 先移除旧监听再设置选中状态，避免复选框复用时状态错乱
            holder.checkBox.setOnCheckedChangeListener(null)
            holder.checkBox.isChecked = file.uri in selectedUris
            holder.checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) selectedUris.add(file.uri) else selectedUris.remove(file.uri)
                updateConfirmButton()
            }
            // 点击整行切换勾选状态
            holder.itemView.setOnClickListener { holder.checkBox.toggle() }
            TextDisplayPolicy.installRowLongPressPreview(holder.itemView)
        }
    }
}
