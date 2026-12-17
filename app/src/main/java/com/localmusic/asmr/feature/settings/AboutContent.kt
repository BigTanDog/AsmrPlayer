package com.localmusic.asmr.feature.settings

/**
 * 「关于」里能点开的三页（R12）。
 *
 * 顺序就是弹窗里从上到下的顺序：作者说 → 检测更新 → 免责声明。
 * 抽成枚举是为了让 [AboutDialogs] 只有一个 `when` 分支，加一页只改两处。
 */
enum class AboutPage { AUTHOR, UPDATE, DISCLAIMER }

/**
 * 关于页用到的常量。
 *
 * [REPO_URL] 是**唯一**的项目主页地址：设置页的「检测更新」直接把它丢给浏览器，
 * 不做任何联网检查（用户 2026-11-07 明确要求不要自动检查更新）。
 * 仓库改名或换账号时只改这一处，另需同步 README 与 `docs/HANDOVER.md`。
 */
object AboutContent {
    const val REPO_URL: String = "https://github.com/BigTanDog/AsmrPlayer"
}
