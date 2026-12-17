package com.localmusic.asmr.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 设置线路（PRD FR-O8 / R23）。
 *
 * 开源版不内置任何具体线路链接：首次打开是空输入框；只有格式校验通过（[onSave] 返回 true）
 * 才会保存并把第一条线路绑定为默认线路，此后 [canRestoreDefault] 为 true 才显示「恢复默认线路」。
 * 格式校验只在 `Mirrors.parseManual` 一处做（由 ViewModel 调用），这里只根据结果提示错误。
 */
@Composable
fun MirrorDialog(
    current: String,
    canRestoreDefault: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean,
    onRestoreDefault: () -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    var invalid by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.online_line_dialog_title), fontSize = 14.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    singleLine = true,
                    isError = invalid,
                    placeholder = { Text(stringResource(R.string.online_line_hint), fontSize = 12.sp) },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.online_line_invalid),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.5.sp,
                    )
                }
                if (canRestoreDefault) {
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = onRestoreDefault) {
                        Text(stringResource(R.string.online_line_clear), fontSize = 11.5.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // 保存成功由父级关闭弹窗；失败则留在弹窗里显示格式错误
                if (!onSave(text)) invalid = true
            }) {
                Text(stringResource(R.string.online_line_save), fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), fontSize = 12.sp)
            }
        },
    )
}
