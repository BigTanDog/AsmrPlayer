package com.localmusic.asmr.feature.download

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.core.fmtSize
import com.localmusic.asmr.data.download.DownloadEngine
import com.localmusic.asmr.data.download.DownloadState
import com.localmusic.asmr.data.download.DownloadTask
import com.localmusic.asmr.ui.common.TransportIcon
import com.localmusic.asmr.ui.common.TransportKind
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.common.standaloneLayer

/**
 * 下载队列页（设计稿 `redesign-v4.html` 第 12 屏）。
 *
 * 照稿子的三条：
 * 1. **三态共用一个列表容器**，只用分组标签区分（正在下载 / 等待中 / 已完成），不各搞一套卡片；
 * 2. 进度条沿用 3px 细线（K7），不新增视觉语言；
 * 3. 完成态靠"灰标题 + 对勾"退后，不再多贴一个绿色标签。
 */
@Composable
fun DownloadScreen(
    engine: DownloadEngine,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val tasks by engine.tasks.collectAsState()

    val active = tasks.filter {
        it.state == DownloadState.DOWNLOADING || it.state == DownloadState.PACKING || it.state == DownloadState.SAVING
    }
    val waiting = tasks.filter {
        it.state == DownloadState.PENDING || it.state == DownloadState.PAUSED || it.state == DownloadState.PENDING_SAVE
    }
    val done = tasks.filter { it.state == DownloadState.SAVED || it.state == DownloadState.FAILED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .blockTouchesBelow()
            .standaloneLayer()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.download_page_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.download_page_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                modifier = Modifier.padding(start = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            if (done.isNotEmpty()) {
                IconButton(onClick = engine::clearFinished) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.download_action_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.download_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 40.dp),
                )
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (active.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.download_section_active, active.size)) }
                items(active, key = { it.id }) { task ->
                    Panel {
                        DownloadRow(task, engine)
                    }
                }
            }
            if (waiting.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.download_section_waiting, waiting.size)) }
                items(waiting, key = { it.id }) { task ->
                    Panel {
                        DownloadRow(task, engine)
                    }
                }
            }
            if (done.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.download_section_done, done.size)) }
                items(done, key = { it.id }) { task ->
                    Panel {
                        DownloadRow(task, engine)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** 文件清单最多列多少行（再多用户也不会在手机上逐条核对） */
private const val MAX_LISTED = 60

/** 分组标签：11sp / 600 / 字距 .09em（设计稿 `.slabel`） */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        letterSpacing = 0.99.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** 分组容器：圆角 16 + 1px 描边 + 内高光（设计稿 `.panel`） */
@Composable
private fun Panel(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
    ) {
        content()
    }
}

@Composable
private fun DownloadRow(task: DownloadTask, engine: DownloadEngine) {
    val finished = task.state == DownloadState.SAVED || task.state == DownloadState.FAILED
    Column {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = task.plan.coverThumbUrl
            if (thumb != null) {
                AsyncImage(
                    model = thumb,
                    contentDescription = task.plan.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(text = "▤", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = task.plan.title,
                color = if (finished) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                fontSize = 14.sp,
                lineHeight = 19.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { engine.toggleFiles(task.id) },
            )
            Spacer(Modifier.height(7.dp))
            if (task.state == DownloadState.DOWNLOADING || task.state == DownloadState.PAUSED) {
                LinearProgressIndicator(
                    progress = { (task.percent ?: 0) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0x24FFF6EB),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(7.dp))
            }
            Text(
                text = statusText(task),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))
        RowAction(task, engine)
    }
        // FR-DL4：文件清单。默认收起，点标题那行展开——950MB 作品有 40 条，直接铺开会占满屏
        if (task.showFiles) {
            FileList(task)
        }
    }
}

/** 清单最多列 [MAX_LISTED] 行：再多用户也不会在手机上逐条核对 */
@Composable
private fun FileList(task: DownloadTask) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 78.dp, end = 14.dp, bottom = 12.dp),
    ) {
        task.plan.sources.take(MAX_LISTED).forEach { source ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(
                    text = source.entryPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (source.sizeBytes > 0) fmtSize(source.sizeBytes) else "—",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                )
            }
        }
        if (task.plan.sources.size > MAX_LISTED) {
            Text(
                text = "…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun statusText(task: DownloadTask): String = when (task.state) {
    DownloadState.PENDING -> stringResource(R.string.download_state_pending)
    DownloadState.PAUSED -> stringResource(R.string.download_state_paused)
    DownloadState.PACKING -> stringResource(R.string.download_state_packing)
    DownloadState.PENDING_SAVE -> stringResource(R.string.download_state_pending_save)
    // 保存进度拿不到（FileSink 没有回调），别把"下载 100%"当成"保存 100%"来显示
    DownloadState.SAVING -> stringResource(R.string.download_state_saving_simple)
    DownloadState.SAVED -> fmtSize(task.plan.bytesTotal) + " · " + stringResource(R.string.download_state_saved)
    DownloadState.FAILED -> if (task.needsReSave) {
        stringResource(R.string.download_state_save_failed)
    } else stringResource(
        R.string.download_state_failed,
        stringResource(ErrorMessages.resOf(task.error ?: com.localmusic.asmr.core.error.ErrorCode.DOWNLOAD_FAILED)),
    )
    DownloadState.DOWNLOADING -> buildString {
        val percent = task.percent
        if (percent != null) {
            append("$percent%")
        } else {
            append(stringResource(R.string.download_files, task.filesDone, task.plan.sources.size))
        }
        if (task.bytesPerSecond > 0L) {
            append(" · ")
            append(stringResource(R.string.download_speed, fmtSize(task.bytesPerSecond)))
        }
        task.etaSeconds?.let { seconds ->
            if (seconds > 0) {
                append(" · ")
                append(stringResource(R.string.download_eta, fmtDuration(seconds * 1000)))
            }
        }
    }
}

/** 行尾动作：按状态给一个（或两个）44×44 命中区 */
@Composable
private fun RowAction(task: DownloadTask, engine: DownloadEngine) {
    when {
        // 保存失败：zip 还在，只需要重新选目标位置；点「继续」会白重下一遍
        task.needsReSave -> TextAction(stringResource(R.string.download_action_save)) {
            engine.requestSave(task.id)
        }

        else -> RowActionForState(task, engine)
    }
}

@Composable
private fun RowActionForState(task: DownloadTask, engine: DownloadEngine) {
    when (task.state) {
        DownloadState.DOWNLOADING -> {
            RowActionIcon(TransportKind.Pause, stringResource(R.string.download_action_pause)) {
                engine.pause(task.id)
            }
            RowActionIcon(Icons.Filled.Close, stringResource(R.string.download_action_cancel)) {
                engine.cancel(task.id)
            }
        }

        DownloadState.PAUSED, DownloadState.FAILED -> {
            RowActionIcon(TransportKind.Play, stringResource(R.string.download_action_resume)) {
                engine.resume(task.id)
            }
            RowActionIcon(Icons.Filled.Close, stringResource(R.string.download_action_cancel)) {
                engine.cancel(task.id)
            }
        }

        DownloadState.PENDING -> RowActionIcon(Icons.Filled.Close, stringResource(R.string.download_action_cancel)) {
            engine.cancel(task.id)
        }

        // 走 requestSave：直接把状态改成 SAVING 会让宿主看不见请求，任务永远卡在「保存中」
        DownloadState.PENDING_SAVE -> TextAction(stringResource(R.string.download_action_save)) {
            engine.requestSave(task.id)
        }

        DownloadState.SAVED -> {
            Box(
                modifier = Modifier.size(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.download_state_saved),
                    tint = com.localmusic.asmr.ui.common.BADGE_LOCAL,
                    modifier = Modifier.size(18.dp),
                )
            }
            RowActionIcon(Icons.Filled.Close, stringResource(R.string.download_action_remove)) {
                engine.remove(task.id)
            }
        }

        // 打包可以取消（engine.cancel 会连 .zip.part 一起删）；保存中是写盘，停了会留半个文件
        DownloadState.PACKING -> RowActionIcon(Icons.Filled.Close, stringResource(R.string.download_action_cancel)) {
            engine.cancel(task.id)
        }

        DownloadState.SAVING -> Unit
    }
}

@Composable
private fun RowActionIcon(kind: TransportKind, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        TransportIcon(kind = kind, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 15.dp)
    }
}

@Composable
private fun RowActionIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun TextAction(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(text = text, color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp)
    }
}
