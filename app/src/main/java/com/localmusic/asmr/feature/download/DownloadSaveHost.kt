package com.localmusic.asmr.feature.download

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.localmusic.asmr.R
import com.localmusic.asmr.data.download.DownloadEngine
import com.localmusic.asmr.data.download.DownloadState

/**
 * 保存框的宿主：**挂在 `ShellScreen` 上，不挂在下载页里**（S7 计划 §5.6）。
 *
 * 五条实现约束，每条都对应一个会让任务卡死的洞（0.7.0 全踩过）：
 *
 * 1. **靠队列而不是"最新那个 PENDING_SAVE"**：两个任务同时下完时，用"第一个 PENDING_SAVE"当 key
 *    会让第二个永远等不到（第一个处理完时 key 没变，effect 不再触发）。
 * 2. **取消后不自动重弹**：取消会把状态改回 PENDING_SAVE，若还按状态驱动就会立刻再弹一次，无限循环。
 *    现在取消 = 从队列移除，要再存得由用户在下载页点「保存」。
 * 3. **`inFlightId` 必须 `rememberSaveable`**：转屏会重建组合，`remember` 一丢，
 *    `CreateDocument` 的回调回来时不知道是哪个任务，任务就永远停在「保存中」。
 * 4. **`markSaving` 只能由这里调**：下载页直接改状态会让宿主看不见请求，任务卡在 SAVING。
 * 5. **成功提示与角标刷新等 `SAVED` 真的出现**：`engine.save` 是异步写盘，
 *    在它启动时就报「已保存」，写失败了用户也已经看到成功。
 */
@Composable
fun DownloadSaveHost(engine: DownloadEngine, onSaved: () -> Unit) {
    val context = LocalContext.current
    val tasks by engine.tasks.collectAsState()
    val queue by engine.saveQueue.collectAsState()

    var inFlightId by rememberSaveable { mutableStateOf<String?>(null) }
    var awaitingResult by rememberSaveable { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val id = inFlightId
        inFlightId = null
        if (id == null) return@rememberLauncherForActivityResult
        if (uri == null) {
            engine.saveCancelled(id)
            Toast.makeText(context, R.string.download_toast_kept, Toast.LENGTH_SHORT).show()
        } else {
            engine.save(id, uri)
            awaitingResult = id
        }
    }

    // 串行弹框：一次只处理队首，处理完队列变化会再次进入
    LaunchedEffect(queue.firstOrNull(), inFlightId) {
        val id = queue.firstOrNull() ?: return@LaunchedEffect
        if (inFlightId != null) return@LaunchedEffect
        val task = engine.find(id) ?: return@LaunchedEffect
        inFlightId = id
        engine.markSaving(id)
        launcher.launch(task.plan.zipName)
    }

    // 写盘结果：等状态真的落地再提示，成功时才刷新角标
    LaunchedEffect(tasks, awaitingResult) {
        val id = awaitingResult ?: return@LaunchedEffect
        val task = tasks.firstOrNull { it.id == id } ?: return@LaunchedEffect
        when (task.state) {
            DownloadState.SAVED -> {
                Toast.makeText(context, R.string.download_toast_saved, Toast.LENGTH_SHORT).show()
                onSaved()
                awaitingResult = null
            }

            DownloadState.FAILED -> {
                Toast.makeText(context, R.string.error_save_failed, Toast.LENGTH_SHORT).show()
                awaitingResult = null
            }

            else -> Unit
        }
    }
}
