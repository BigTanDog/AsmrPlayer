package com.localmusic.asmr.feature.download

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.localmusic.asmr.R
import com.localmusic.asmr.data.download.DownloadEngine
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.feature.detail.DetailViewModel

/**
 * 详情页的「下载到本机」面板宿主：把面板要的回调一次绑好（R19 从 `ShellScreen` 拆出）。
 *
 * 为什么单独一个文件：`ShellScreen.kt` 已顶到 `.githooks/pre-commit` 的单文件基线
 * （22,946 B），R19 再加两行就超；这块是"面板 + 入队的 Toast"整块逻辑，
 * 搬出来比在宿主里省字更清楚。壳子只保留"什么时候显示"。
 */
@Composable
internal fun DownloadPanelHost(
    work: WorkDto,
    viewModel: DetailViewModel,
    engine: DownloadEngine,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    DownloadPanel(
        title = work.title.orEmpty(),
        groups = viewModel.downloadableGroups(),
        initial = viewModel.defaultDownloadGroup(),
        planFor = { group -> viewModel.buildDownloadPlan(group) },
        // chip 上的条数必须传，否则 %1$d 会原样显示（R19 修的占位符 bug）
        countFor = viewModel::countOf,
        availableBytes = { engine.availableBytes() },
        onStart = { group ->
            onDismiss()
            val plan = viewModel.buildDownloadPlan(group)
            if (plan == null) {
                Toast.makeText(context, R.string.error_download_failed, Toast.LENGTH_SHORT).show()
            } else {
                val accepted = engine.enqueue(plan)
                Toast.makeText(
                    context,
                    if (accepted) R.string.download_toast_queued else R.string.download_toast_already,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        },
        onDismiss = onDismiss,
    )
}
