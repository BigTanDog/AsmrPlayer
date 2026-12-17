package com.localmusic.asmr.data.download

/**
 * zip 内部路径与文件名的清洗（S7 计划 §5.4）。
 *
 * 三条来自真实坑的规则：
 *
 * 1. **按"路径段"处理，不按全路径**。全路径统一截断会把同目录的两个长名截成同一个 entry，
 *    解压时直接覆盖。
 * 2. **按 UTF-8 字节限长，不按字符**。120 个日文字符 = 360 字节，超过 ext4/f2fs 的单段 255 字节上限；
 *    `ZipOutputStream` 不会报错，**解压时才失败**。
 * 3. **先摘扩展名再截主体**。否则 `.mp3.vtt` 会被截掉，解压出来是个没有类型的文件。
 *
 * 全是纯函数，没有 Android 依赖，可单测。
 */
object ZipNames {

    /** 单个路径段的字节上限。ext4/f2fs 是 255，留余量给 `~2` 后缀与编码差异。 */
    const val MAX_SEGMENT_BYTES = 180

    /** 最多把几段当扩展名（`.mp3.vtt` / `.tar.gz` 两层够用）。 */
    private const val MAX_EXT_SEGMENTS = 2

    /** 扩展名单段最长字符数；超过就不当扩展名（避免把 `タイトル` 尾巴当后缀切掉）。 */
    private const val MAX_EXT_CHARS = 5

    /** TDD §9.5 的非法字符，替换成全角对应字而不是一律下划线——日文作品名里全角很常见，读起来更自然。 */
    private val ILLEGAL = mapOf(
        '/' to '／',
        '\\' to '＼',
        ':' to '：',
        '*' to '＊',
        '?' to '？',
        '"' to '＂',
        '<' to '＜',
        '>' to '＞',
        '|' to '｜',
    )

    /** Windows 保留名：解压到 Windows 上会失败，前缀加下划线绕开。 */
    private val WINDOWS_RESERVED: Set<String> = buildSet {
        addAll(listOf("CON", "PRN", "AUX", "NUL"))
        (1..9).forEach {
            add("COM$it")
            add("LPT$it")
        }
    }

    /**
     * 清洗一个**文件**名（保留扩展名）。
     *
     * `01_導入.mp3.vtt` → 原样；超长时只截 `01_導入.mp3` 这部分，`.vtt` 一定留着。
     */
    fun sanitizeFile(raw: String): String {
        val replaced = replaceIllegal(raw)
        val (base, ext) = splitExtension(replaced)
        val extBytes = ext.toByteArray(Charsets.UTF_8).size
        val room = (MAX_SEGMENT_BYTES - extBytes).coerceAtLeast(MIN_BASE_BYTES)
        return finish(truncateToBytes(base, room)) + ext
    }

    /**
     * 清洗一个**目录**名（不拆扩展名）。
     *
     * 目录名里的点没有语义，硬拆会把 `RJ123_タイトル ver1.0` 拆成 `... ver1` + `.0`。
     */
    fun sanitizeDir(raw: String): String = finish(truncateToBytes(replaceIllegal(raw), MAX_SEGMENT_BYTES))

    /**
     * 顶层作品目录：`{sourceId}_{title}`。
     *
     * `sourceId` 为空时退回 `work{id}`（`WorkDto.source_id` 可空，见 `WorksResponse.kt:41`），
     * 不能让整个作品目录变成 `null_标题`。
     */
    fun workDirName(idPart: String, title: String?): String {
        val cleanedId = sanitizeDir(idPart).ifBlank { "work" }
        // 先判空再清洗：sanitizeDir("") 会兜底成 "file"，直接拼会得到 `RJ123_file`
        val cleanedTitle = title?.takeIf { it.isNotBlank() }?.let { sanitizeDir(it) }.orEmpty()
        return if (cleanedTitle.isBlank()) cleanedId else "${cleanedId}_$cleanedTitle"
    }

    /** zip 内相对路径：接口给的目录结构原样保留（字幕靠同目录同名配对，不能拍平）。 */
    fun zipEntryPath(folderPath: String, name: String): String {
        val dirs = folderPath.split('/')
            .filter { it.isNotBlank() }
            .map { sanitizeDir(it) }
        return (dirs + sanitizeFile(name)).joinToString("/")
    }

    /**
     * 同一目录内重名时追加 `~2`、`~3`。
     *
     * 触发场景很实在：日文长名截断后前 180 字节经常一样。
     * [used] 由调用方在**同一作品内**维护（大小写不敏感，Windows 与 Android 都可能不区分）。
     */
    fun unique(entryPath: String, used: MutableSet<String>): String {
        if (used.add(entryPath.lowercase())) return entryPath
        val slash = entryPath.lastIndexOf('/')
        val dir = if (slash >= 0) entryPath.substring(0, slash + 1) else ""
        val (base, ext) = splitExtension(entryPath.substring(slash + 1))
        var n = 2
        while (true) {
            val candidate = "$dir$base~$n$ext"
            if (used.add(candidate.lowercase())) return candidate
            n++
        }
    }

    // ---------------- 内部 ----------------

    /** 截断后至少留几个字符，防止扩展名太长把主体挤成空 */
    private const val MIN_BASE_BYTES = 24

    private fun replaceIllegal(raw: String): String = buildString(raw.length) {
        raw.forEach { ch ->
            when {
                ILLEGAL.containsKey(ch) -> append(ILLEGAL.getValue(ch))
                ch.code < 0x20 -> append('_')
                else -> append(ch)
            }
        }
    }

    /** 去首尾空格与点、空名兜底、Windows 保留名加前缀 */
    private fun finish(text: String): String {
        val trimmed = text.trim().trimEnd('.', ' ')
        val base = trimmed.ifBlank { "file" }
        return if (base.uppercase() in WINDOWS_RESERVED) "_$base" else base
    }

    /**
     * 拆出扩展名。只认"从末尾数、每段都是 ASCII 字母数字、且不超过 5 个字符"的 1–2 段。
     *
     * 这样 `01_導入.mp3.vtt` 拆成 `01_導入` + `.mp3.vtt`，而 `タイトル ver1.0` 不会被误拆。
     */
    private fun splitExtension(raw: String): Pair<String, String> {
        val parts = raw.split('.')
        if (parts.size < 2) return raw to ""
        var i = parts.lastIndex
        var taken = 0
        val ext = StringBuilder()
        while (i >= 1 && taken < MAX_EXT_SEGMENTS) {
            val seg = parts[i]
            val asciiAlnum = seg.isNotEmpty() &&
                seg.length <= MAX_EXT_CHARS &&
                seg.all { it.code < 128 && it.isLetterOrDigit() }
            if (!asciiAlnum) break
            ext.insert(0, "." + seg)
            taken++
            i--
        }
        if (taken == 0) return raw to ""
        return parts.subList(0, i + 1).joinToString(".") to ext.toString()
    }

    /** 按 UTF-8 字节截断，按 code point 累加，绝不切断多字节序列（否则出现乱码方块）。 */
    private fun truncateToBytes(text: String, maxBytes: Int): String {
        if (maxBytes <= 0) return ""
        if (text.toByteArray(Charsets.UTF_8).size <= maxBytes) return text
        val out = StringBuilder(text.length)
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            val width = when {
                cp < 0x80 -> 1
                cp < 0x800 -> 2
                cp < 0x10000 -> 3
                else -> 4
            }
            if (bytes + width > maxBytes) break
            out.appendCodePoint(cp)
            bytes += width
            index += Character.charCount(cp)
        }
        return out.toString()
    }
}
