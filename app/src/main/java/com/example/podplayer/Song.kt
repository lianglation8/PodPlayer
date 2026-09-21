package com.example.podplayer

data class Song(
    val id: Int,
    val title: String,
    val artist: String,
    val duration: String,
    val durationMillis: Int,
    val album: String = "未知专辑",
    val releaseYear: String = "未知年份",
    val format: String = "MP3",
    val bitrate: String = "128kbps",
    val fileSize: String = "0MB",
    val filePath: String? = null, 
    val isPlaying: Boolean = false
)