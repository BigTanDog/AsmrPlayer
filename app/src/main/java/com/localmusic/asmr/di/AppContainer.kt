package com.localmusic.asmr.di

import android.content.Context
import com.localmusic.asmr.data.auth.AuthStore
import com.localmusic.asmr.data.auth.AuthTokenCodec
import com.localmusic.asmr.data.auth.KeystoreSecretBox
import com.localmusic.asmr.data.auth.SecretBox
import com.localmusic.asmr.data.download.DownloadEngine
import com.localmusic.asmr.data.download.DownloadIndex
import com.localmusic.asmr.data.download.FileFetcher
import com.localmusic.asmr.data.download.ImageSaver
import com.localmusic.asmr.data.download.SafSaver
import com.localmusic.asmr.data.download.ZipPacker
import com.localmusic.asmr.data.local.LocalLibraryRepository
import com.localmusic.asmr.data.progress.ProgressStore
import com.localmusic.asmr.core.lyric.LyricsCache
import com.localmusic.asmr.data.remote.Mirrors
import com.localmusic.asmr.data.remote.RemoteModule
import com.localmusic.asmr.data.remote.RemoteLyricsLoader
import com.localmusic.asmr.data.remote.StreamUrlResolver
import com.localmusic.asmr.data.remote.SubtitleFetcher
import com.localmusic.asmr.data.remote.TrackTree
import com.localmusic.asmr.data.settings.SettingsStore
import com.localmusic.asmr.playback.ArtworkStore
import com.localmusic.asmr.playback.PlaybackConnection
import com.localmusic.asmr.playback.QueueSnapshotStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 手写容器（AGENTS §1 明确不引入 Hilt/Koin）。
 *
 * 只放**跨页面共享、无状态或有会话级缓存**的对象；页面自己的状态归 ViewModel。
 *
 * **刻意没有 `applicationScope`**（S8 计划 §5.1）：它是"以后什么都往里塞"的口子。
 * 现阶段唯一需要后台作用域的是 `AuthStore`（拦截器要非挂起地清凭据），
 * 让它自己持有一个、构造可注入即可。
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settings: SettingsStore = SettingsStore(appContext)
    val localLibrary: LocalLibraryRepository = LocalLibraryRepository(appContext)
    val progressStore: ProgressStore = ProgressStore(appContext)

    /** 凭据加解密的唯一实现（AndroidKeyStore + AES/GCM）；单测用假的 SecretBox */
    private val secretBox: SecretBox = KeystoreSecretBox()

    /** 登录态：内存缓存 + 密文落盘，是 `Authorization` 的唯一来源 */
    val authStore: AuthStore = AuthStore(settings, AuthTokenCodec(secretBox))

    /** 网络层：全工程唯一的 OkHttpClient 装配点 */
    val remote: RemoteModule = RemoteModule(
        tokenProvider = authStore::currentToken,
        onAuthExpired = authStore::onAuthExpired,
    )

    /** 在线音频的三级候选链；base 跟随当前线路，未配置线路时为空串（第三级候选自动省略） */
    val streamResolver: StreamUrlResolver = StreamUrlResolver {
        remote.router.currentHost.value
    }

    /** 本地内嵌封面：解码一次落到 cache 目录，供播放页与通知栏共用 */
    val artworkStore: ArtworkStore = ArtworkStore(appContext)

    /** 当前曲目的歌词（内存一份） */
    val lyrics: LyricsCache = LyricsCache()

    val subtitleFetcher: SubtitleFetcher = SubtitleFetcher(remote.okHttpClient)

    /**
     * 在线歌词装载（R11）。两个入口共用：
     * ①详情页点播时整层预取；②重启后从队列快照恢复时按 workId 重取。
     * 以前这段逻辑长在 `DetailViewModel` 里，页面一没字幕就再也没人管了。
     */
    val remoteLyrics: RemoteLyricsLoader = RemoteLyricsLoader(
        resolver = streamResolver,
        lyrics = lyrics,
        fetchSubtitle = subtitleFetcher::fetch,
        fetchTracks = { id -> TrackTree.flatten(remote.api.tracks(id)) },
    )

    /**
     * 单文件下载核心：全工程**唯一**发 GET 并写盘的地方（S7）。
     * 多文件任务与单图保存共用它，Range/416/206 的判定在 `RangeDecision`。
     */
    val fileFetcher: FileFetcher = FileFetcher(remote.okHttpClient)

    /** SAF 写入：只写用户刚在系统对话框里点过的那个 uri，不申请任何存储权限 */
    val safSaver: SafSaver = SafSaver(appContext)

    /** 单张图片的下载与另存（长按动作条用） */
    val imageSaver: ImageSaver = ImageSaver(appContext, fileFetcher, safSaver)

    /**
     * 下载队列。作用域自带（容器刻意没有 applicationScope，见 S8 §5.1）：
     * 引擎的生死与页面无关，切 tab、进设置、开播放页都不中断。
     */
    val downloadEngine: DownloadEngine = DownloadEngine(
        fetcher = fileFetcher,
        packer = ZipPacker(),
        saver = safSaver,
        baseDir = java.io.File(appContext.filesDir, "downloads"),
    )

    /** 三态角标：扫两个授权根，5 秒 TTL，保存成功显式置脏 */
    val downloadIndex: DownloadIndex = DownloadIndex(appContext, settings)

    /** 队列快照：进程被杀后重开 App，靠它恢复上次的队列与位置（R4 反馈 #5） */
    val queueSnapshots: QueueSnapshotStore = QueueSnapshotStore(appContext)

    /**
     * 播放列表收藏的变更信号（R24）：只在内存里，不落盘。
     *
     * 详情页加入 / 移出播放列表成功后 +1，已存在的播放列表页与标签作品流据此刷新，
     * 保证「去播放列表能找到刚收藏的作品」；没有收藏变化时保持原本「关页再进不重取」。
     */
    private val _favoriteRevision = MutableStateFlow(0)
    val favoriteRevision: StateFlow<Int> = _favoriteRevision.asStateFlow()

    fun notifyFavoritesChanged() {
        _favoriteRevision.update { it + 1 }
    }

    /** 应用级播放连接：界面销毁后仍然有效，所以不放在 Activity/ViewModel 里 */
    val playback: PlaybackConnection =
        PlaybackConnection(appContext, progressStore, settings, queueSnapshots, remoteLyrics)

    /**
     * 仅用于「线路恢复」这一条应用级收集（不是通用 applicationScope，别往里塞别的）。
     *
     * R23：线路恢复的**单一写入方**——冷启动即从 DataStore 恢复，不依赖在线页 / 设置页是否打开过；
     * 旧版本只存了当前线路（MIRROR_OVERRIDE），这里补登记为默认线路，升级后线路不丢。
     */
    private val lineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        lineScope.launch {
            settings.mirrorOverride.collect { saved ->
                val line = Mirrors.normalizeManual(saved)
                if (line != null) settings.ensureMirrorDefault(line)
                remote.applyOverride(line)
            }
        }
    }
}
