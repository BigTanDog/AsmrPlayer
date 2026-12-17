package com.localmusic.asmr.feature.local

/**
 * 本地封面要查哪几层目录，**从近到远**。
 *
 * [crumbCount] 是面包屑的层数（第 0 层是 SAF 根，比如「电脑的文件」）。
 * 返回的是目录下标，**不含 0**：根目录里的图不属于任何作品。
 *
 * 为什么不能只查一层：R2 反馈 #1 —— 之前固定取 getOrNull(1)，那是「一级目录」
 * （根/ASMR 这一层）。ASMR 目录里恰好有图，于是 ASMR 下**所有作品都拿到同一张封面**，
 * 换作品也不变；ASMR2 目录没有图才算正常。正确的是**作品根 = 最后一层**。
 *
 * 为什么还要往上回退：根/ASMR/作品/特典 这种多一层的情况，
 * 特典目录里往往没有图（很多作品只有作品根一张），回退一层就能拿到。
 * 最多回退两层，再多就不是同一个作品了（根/ASMR/作品 是常见深度）。
 */
internal fun artworkCandidates(crumbCount: Int): List<Int> =
    (crumbCount - 1 downTo 1).take(3).toList()
