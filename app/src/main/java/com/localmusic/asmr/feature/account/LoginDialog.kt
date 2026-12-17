package com.localmusic.asmr.feature.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 登录弹窗（PRD FR-A1）。
 *
 * 三个刻意的地方：
 * 1. **账号/密码只用 `remember` 存在这里**，转屏即丢——密码不该活过这次输入；
 * 2. 控件下方那行小字是 PRD 要求明示的：「使用你在 asmr.one 的账号登录，凭据仅保存在本机」；
 * 3. 登录中禁用按钮，避免连点发两次请求（接口还有 2QPS 限流，重复点会排队）。
 */
@Composable
internal fun LoginDialog(
    loggingIn: Boolean,
    errorRes: Int?,
    onSubmit: (name: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 账号名转屏后保留（重敲一遍没有理由）；**密码用 remember，转屏即清空**
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!loggingIn) onDismiss() },
        title = { Text(stringResource(R.string.account_login_title), fontSize = 14.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.account_name), fontSize = 12.sp) },
                    singleLine = true,
                    enabled = !loggingIn,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.account_password), fontSize = 12.sp) },
                    singleLine = true,
                    enabled = !loggingIn,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.account_login_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(name, password) },
                enabled = !loggingIn,
            ) {
                Text(stringResource(R.string.account_login_action), fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loggingIn) {
                Text(stringResource(R.string.account_cancel), fontSize = 12.sp)
            }
        },
    )
}
