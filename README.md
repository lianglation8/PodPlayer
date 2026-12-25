# PodPlayer

PodPlayer 是一个面向 Android 的音频播放器，支持本地音乐、播放列表、RSS 播客以及网络电台播放。应用使用 ExoPlayer 作为播放内核，并提供后台播放、锁屏控制、播放速度调节、音量增强和播放历史等功能。
本软件以中老年老花客户为对象，字体偏大，删繁就简，不重界面，只在乎功能和性能。今后也不计划改善页面的视觉效果，除非能够提升性能。

当前版本：`v1.3.0`

## 功能

### 本地音乐

- 从手机存储中添加音频文件
- 显示歌曲名称、艺术家、时长、格式和文件信息
- 支持滑动删除和文件失效检测
- 支持顺序播放、单曲循环和随机播放
- 恢复上次播放列表和播放位置

### 播放列表

- 创建和管理多个播放列表
- 向播放列表添加或移除本地音乐
- 从播放列表直接开始播放
- 持久化保存播放列表数据

### RSS 播客

- 添加、编辑和删除 RSS 订阅
- 解析 RSS 2.0 与常见 iTunes 播客扩展
- 按发布时间从新到旧显示播客节目
- 显示节目发布日期、时长和简介
- 直接播放节目中的网络音频
- 将整季播客作为一个播放队列

### 网站作品

- 解析 MVBOX 作品空间地址
- 浏览翻唱、原创和伴奏作品并分页加载
- 显示作品空间的作品总数
- 收藏常用网站，支持长按编辑和删除
- 收藏作品空间地址并快速载入作品列表

### 网络电台

- 使用 [Radio Browser](https://www.radio-browser.info/) 搜索网络电台
- 按名称、标签、语言和中文关键词搜索
- 显示国家、地区、标签、语言、编码格式和码率
- 支持 MP3、AAC、HLS 等常见网络音频格式
- 收藏喜爱的电台，收藏数据保存在本地 JSON 文件中
- 通过“喜爱电台”菜单快速选择并播放收藏
- 切换到附近电台时优先选择同地区、距离更近的电台
- 返回上一次收听过的电台
- 根据收藏电台的语言和标签偏好进行随机搜索

### 播放控制

- 后台持续播放
- 通知栏、锁屏和耳机媒体按键控制
- 播放速度调节
- 应用内音量控制和音量增强
- 显示当前播放队列
- 网络直播播放时自动隐藏无效的进度和跳转控制

## 环境要求

- Android Studio
- JDK 17 或更高版本
- Android SDK 35
- 最低运行版本：Android 5.0（API 21）
- 目标版本：Android 15（API 35）

项目使用 Gradle Wrapper，不需要单独安装 Gradle。

## 构建

在 Linux 或 macOS 上：

```bash
./gradlew assembleDebug
```

在 Windows 上：

```powershell
.\gradlew.bat assembleDebug
```

生成的调试 APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

首次打开项目时，Android Studio 会自动生成包含本机 SDK 路径的 `local.properties`。该文件不应提交到 Git。

## 使用说明

1. 点击音乐列表下方的“添加音乐”按钮导入本地音频。
2. 点击顶部“音乐”标签查看当前音乐列表。
3. 点击顶部“电台”标签进入网络电台页面。
4. 在电台搜索框输入名称或关键词，例如“粤语”“Jazz”“新闻”。
5. 点击搜索结果开始播放，点击爱心图标收藏当前电台。
6. 点击底部“+”按钮，选择“喜爱电台”可以直接播放收藏。
7. 在“+”菜单中选择“添加RSS”，可以保存并浏览播客订阅。
8. 在“+”菜单中选择“添加列表”，可以创建和管理播放列表。
9. 点击顶部“网站”标签，可以输入 MVBOX 作品空间地址并解析作品。
10. 在“+”菜单中选择“设置”，可以调整“标题换行”等选项。

## 项目结构

```text
PodPlayer/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/podplayer/
│       │   └── res/
│       └── test/
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── resource/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradlew
└── gradlew.bat
```

主要模块：

- `MainActivity`：主播放界面、音乐列表和网络电台界面
- `AudioPlayerManager`：进程级 ExoPlayer 播放管理
- `PlaybackService`：前台播放服务、通知栏和锁屏媒体控制
- `PlaybackQueue`：共享播放队列和播放顺序
- `PlaylistManager`：播放列表持久化
- `RssFeedParser`：RSS 下载与解析
- `RssManager`：RSS 订阅管理
- `RadioBrowserApi`：Radio Browser 搜索与电台数据解析
- `RadioStorage`：电台收藏、当前电台和收听历史存储

## 网络请求与数据存储

应用需要网络权限，以完成以下操作：

- 获取用户配置的 RSS 地址
- 调用 Radio Browser 搜索电台
- 播放播客和网络电台音频流

应用不需要注册账号，也不会上传本地音乐文件。

主要在本地保存以下信息：

- 播放列表
- RSS 订阅地址
- 上次播放状态
- 电台收藏
- 当前电台和最近收听历史

## 权限说明

- `INTERNET`：访问 RSS、电台目录和网络音频流
- `ACCESS_NETWORK_STATE`：区分本机断网与电台服务器无法连接
- `READ_MEDIA_AUDIO`：读取设备音频文件
- `READ_EXTERNAL_STORAGE`：Android 12 及以下读取设备音频
- `FOREGROUND_SERVICE`：后台播放
- `FOREGROUND_SERVICE_MEDIA_PLAYBACK`：媒体类型前台服务
- `POST_NOTIFICATIONS`：显示播放控制通知
- `WAKE_LOCK`：锁屏播放时保持播放器运行

## 已知限制

- 网络电台是否可播放取决于电台服务器状态。
- 部分网络电台使用明文 HTTP，应用已允许相关媒体连接。
- Radio Browser 的标签以英文为主，部分中文关键词通过内置映射搜索。
- 网络电台音频内容由其提供方负责，本项目仅提供播放能力。
- WMA 文件不在 Android 平台原生解码器支持范围内。
- 设备上被删除或移动的本地音乐需要重新添加。

## 第三方服务

- [Radio Browser](https://www.radio-browser.info/)：公开网络电台目录
- RSS 地址由用户自行添加

## 版本

当前版本：`v1.3.0`

构建版本号：`3`

## 联系方式

作者：[LationLiang](mailto:CZxingji666@outlook.com)

## 许可证

本项目采用 [MIT License](LICENSE)。

Copyright (c) 2026 LationLiang
