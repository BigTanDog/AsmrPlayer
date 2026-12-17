package com.localmusic.asmr.data.download

import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.TrackKind

/**
 * 一条待下载的远端文件。
 *
 * [entryPath] 是 **zip 内相对路径**（不含顶层作品目录、不含 zip 文件名），
 * 已经过 [ZipNames] 清洗并按需加了 `~2` 去重。
 */
data class DownloadSource(
    val url: String,
    val entryPath: String,
    /** 接口给的字节数；0 表示不知道（进度就只报文件数，不报百分比） */
    val sizeBytes: Long,
)

/**
 * 一个下载任务的完整清单（S7 计划 §2.2 的白名单）。
 *
 * 白名单是**用户 2026-11-04 裁定**的：只下"选中的那一组音频 + 与它们同名的字幕 + 全部图片 + 封面"，
 * 台本 `.txt`、PDF 一律不进（推翻 TDD §9.2 示例里的 `script/台本.txt`）。
 *
 * 字幕为什么按名字筛（2026-11-04 第二轮用户反馈）：同一作品常同时提供
 * `mp3/Track01…mp3` 与 `wav/Track01…wav.vtt`，还有 `無SE/Track01…wav.vtt`。
 * 只下 mp3 时把 wav 与无 SE 的字幕一起打包，解压出来是一堆永远配不上音的字幕——
 * 字幕的配对规则本来就是"同名"（TDD §10.1），所以下载也照同一条规则筛。
 */
data class DownloadPlan(
    /** 任务主键 `{workId}_{group}`：同作品不同格式各有各的临时目录，互不覆盖 */
    val taskId: String,
    /** zip 顶层文件夹名 */
    val dirName: String,
    val zipName: String,
    val sources: List<DownloadSource>,
    /** 主封面地址；取失败不阻断打包 */
    val coverUrl: String?,
    /** 下载页/面板里那张 52dp 缩略图（采样图，不参与打包） */
    val coverThumbUrl: String? = null,
    /** 所有**已知** size 之和 */
    val bytesTotal: Long,
    /** 每个文件都有 size 才为 true；false 时界面只显示"已下 n/m 个文件" */
    val sizesKnown: Boolean,
    val workId: Long,
    val title: String,
    val sourceId: String?,
    /** 按音频名筛掉的字幕条数；0 表示没筛（作品里没字幕，或退回全量） */
    val subtitlesSkipped: Int = 0,
) {
    val isEmpty: Boolean get() = sources.isEmpty()

    companion object {

        /**
         * 字幕配对的另一半名字：`Track01.mp3.vtt` → `Track01.mp3`。
         *
         * 只剥**一层**扩展名，是刻意的：`Track01.mp3.noSE.vtt` 剥完是 `Track01.mp3.noSE`，
         * 与音频名 `Track01.mp3` 不相等，于是自动被筛掉——正好符合"无关字幕不要"。
         */
        internal fun subtitleAudioName(title: String): String = title.substringBeforeLast('.', "")

        /**
         * 挑出与本次要下载的音频同名的字幕。
         *
         * @param primaryTitles 本次要下的音频/视频文件名
         * @param subtitles 全部字幕
         * @return 保留的字幕；一条都匹配不上时**退回全量**（见下）
         *
         * 为什么要退回全量：有些作品的字幕命名与音频名无关（例如只有 MP4、字幕单独命名），
         * 严格筛会得到"一条字幕都没有"，那比多下几条更糟。宁可多，不可空。
         */
        internal fun matchSubtitles(
            primaryTitles: Set<String>,
            subtitles: List<FlatTrack>,
        ): List<FlatTrack> {
            if (subtitles.isEmpty()) return emptyList()
            val names = primaryTitles.mapTo(HashSet()) { it.lowercase() }
            val matched = subtitles.filter { subtitleAudioName(it.title).lowercase() in names }
            return if (matched.isEmpty()) subtitles else matched
        }

        /**
         * 生成清单。
         *
         * 这里**不 import `DetailFormat`**（那是 feature 层）：格式组属于界面的选择，
         * 用 [includePrimary] 以谓词传入，data 层就不必知道自己被哪颗 chip 驱动。
         *
         * @param includePrimary 音频/视频是否属于"选中的那一组"（图片不看它，一律全量；
         *   字幕则看它与选中音频是否同名）
         * @param resolveUrl 取一条可下载地址；返回 null 表示这条取不到，跳过并计数
         */
        fun from(
            tracks: List<FlatTrack>,
            includePrimary: (FlatTrack) -> Boolean,
            workId: Long,
            sourceId: String?,
            title: String?,
            groupKey: String,
            coverUrl: String?,
            coverThumbUrl: String? = null,
            resolveUrl: (FlatTrack) -> String?,
        ): DownloadPlan {
            val primary = tracks.filter { track ->
                (track.kind == TrackKind.AUDIO || track.kind == TrackKind.VIDEO) && includePrimary(track)
            }
            val allSubtitles = tracks.filter { it.kind == TrackKind.SUBTITLE }
            val keptSubtitles = matchSubtitles(primary.mapTo(HashSet()) { it.title }, allSubtitles)
            val kept = keptSubtitles.toHashSet()

            val picked = tracks.filter { track ->
                when (track.kind) {
                    TrackKind.AUDIO, TrackKind.VIDEO -> includePrimary(track)
                    TrackKind.SUBTITLE -> track in kept
                    TrackKind.IMAGE -> true
                    // 台本 / pdf：白名单外，用户明确不要
                    TrackKind.OTHER -> false
                }
            }

            val used = HashSet<String>()
            val sources = picked.mapNotNull { track ->
                val url = resolveUrl(track) ?: return@mapNotNull null
                val path = ZipNames.unique(ZipNames.zipEntryPath(track.folderPath, track.title), used)
                DownloadSource(url = url, entryPath = path, sizeBytes = track.size.coerceAtLeast(0L))
            }

            val known = sources.filter { it.sizeBytes > 0L }
            // sourceId 可能是空串而不是 null（Gson 缺字段时是 null，接口给空串时是 ""），两种都要回退
            val idPart = sourceId?.takeIf { it.isNotBlank() } ?: "work$workId"
            val dirName = ZipNames.workDirName(idPart, title)
            return DownloadPlan(
                taskId = "${workId}_$groupKey",
                dirName = dirName,
                zipName = "$dirName.zip",
                sources = sources,
                coverUrl = coverUrl?.takeIf { it.isNotBlank() },
                coverThumbUrl = coverThumbUrl?.takeIf { it.isNotBlank() },
                bytesTotal = known.sumOf { it.sizeBytes },
                sizesKnown = sources.isNotEmpty() && known.size == sources.size,
                workId = workId,
                title = title.orEmpty(),
                sourceId = sourceId,
                subtitlesSkipped = allSubtitles.size - keptSubtitles.size,
            )
        }
    }
}
