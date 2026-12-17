package com.localmusic.asmr.feature.player

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.playback.sleepCountdown
import kotlinx.coroutines.flow.collect

/** 预设档位（R13：去掉 90 分钟，长时长走「自定义」） */
internal val SLEEP_OPTIONS = listOf(15, 30, 45, 60)

/** 自定义分钟数的有效范围（用户 2026-11-09 定：1–600） */
internal val SLEEP_CUSTOM_RANGE = 1..600

/** 600 是三位数，输入框再多就没意义了 */
private const val CUSTOM_MAX_DIGITS = 3

/**
 * 睡眠定时弹窗（PRD FR-P7）。
 *
 * R13 修复：倒计时原来用 `SystemClock.elapsedRealtime()` 在组合期算一次，
 * 它不是一个 state，弹窗开着不动就永远不重组、秒数冻住。现在由 [sleepCountdown]
 * 每秒推一次剩余值；`activeUntil` 变了（新开定时 / 取消 / 到点清零）会重启收集。
 * 回归用例见 `SleepCountdownTest`。
 */
@Composable
internal fun SleepTimerDialog(
    activeUntil: Long?,
    afterCurrent: Boolean,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    onAfterCurrent: () -> Unit,
) {
    var remaining by remember(activeUntil) {
        mutableStateOf(activeUntil?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) })
    }
    LaunchedEffect(activeUntil) {
        sleepCountdown(activeUntil).collect { remaining = it }
    }

    var customOpen by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf("") }
    val customMinutes = customText.toIntOrNull()?.takeIf { it in SLEEP_CUSTOM_RANGE }

    // 修复前这里是 `val anyActive = remaining != null; afterCurrent`，分号把后半句
    // 变成了独立表达式，只开「播完当前曲停止」时看不到「关闭定时」。
    val anyActive = remaining != null || afterCurrent

    // 设计稿 .dlg：圆角 24、容器 #2A2420、行高 44、取消右对齐且用强调色。
    // 不用 AlertDialog：它的默认 28dp 圆角与 24dp 行高和设计稿对不上，塞进去只会"像"而不"是"。
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF2A2420))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.player_sleep_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            )

            remaining?.let {
                SleepStatusText(stringResource(R.string.player_sleep_active, fmtDuration(it)))
            }
            if (afterCurrent) {
                SleepStatusText(stringResource(R.string.player_sleep_after_current_active))
            }

            SLEEP_OPTIONS.forEach { minutes ->
                SleepRow(
                    text = stringResource(R.string.player_sleep_minutes, minutes),
                    onClick = { onPick(minutes) },
                )
            }

            // R13：自由填分钟数，填完点底部「确认」
            SleepRow(
                text = stringResource(R.string.player_sleep_custom),
                onClick = { customOpen = true },
            )
            if (customOpen) {
                CustomMinutesInput(
                    text = customText,
                    onTextChange = { customText = it.filter { c -> c.isDigit() }.take(CUSTOM_MAX_DIGITS) },
                )
                if (customText.isNotEmpty() && customMinutes == null) {
                    Text(
                        text = stringResource(R.string.player_sleep_custom_invalid),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp),
                    )
                }
            }

            // 已经有定时在跑：给一行「关闭定时」（传 0），否则用户只能等它自己到点
            if (anyActive) {
                SleepRow(
                    text = stringResource(R.string.player_sleep_off),
                    onClick = { onPick(0) },
                )
            }
            // PRD FR-P7 的第二种模式：不按时间，播完当前这首就停
            SleepRow(
                text = stringResource(R.string.player_sleep_after_current),
                onClick = onAfterCurrent,
                topDivider = true,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (customOpen) {
                    val enabled = customMinutes != null
                    Text(
                        text = stringResource(R.string.player_confirm),
                        color = if (enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled) { customMinutes?.let(onPick) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.player_cancel),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** 自定义分钟数输入行：数字键盘、最多 3 位、右侧单位「分钟」 */
@Composable
private fun CustomMinutesInput(text: String, onTextChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_sleep_custom_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            text = stringResource(R.string.player_sleep_custom_unit),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
        )
    }
}

/** 弹窗内的一行（设计稿 .dlg .or：44dp 高、14sp、第二级字色） */
@Composable
private fun SleepRow(text: String, onClick: () -> Unit, topDivider: Boolean = false) {
    if (topDivider) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
    }
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 14.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
}

@Composable
private fun SleepStatusText(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
    )
}
