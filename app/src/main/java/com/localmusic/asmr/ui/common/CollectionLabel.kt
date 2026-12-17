package com.localmusic.asmr.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.localmusic.asmr.R
import com.localmusic.asmr.data.remote.ReviewFilter

/**
 * 收藏两档的显示名（PRD FR-A4）。设置页那一行与收藏页标题共用一份，
 * 别在两处各写一个 `when`——改了文案只改一处。
 */
@Composable
internal fun collectionLabel(filter: ReviewFilter): String = when (filter) {
    ReviewFilter.PROGRESS -> stringResource(R.string.personal_progress)
    ReviewFilter.REVIEWED -> stringResource(R.string.personal_reviewed)
}
