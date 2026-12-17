package com.localmusic.asmr.feature.detail

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.remote.WorkField
import com.localmusic.asmr.data.remote.WorkInfo
import com.localmusic.asmr.data.remote.dto.WorkDto

/**
 * 完整信息弹窗（PRD FR-D8）：每行可单独复制，也能一键复制全部。
 *
 * 文案全部走 `stringResource`：字段标签是用户可见的，不能写在 `WorkInfo` 里（TDD §11.9）。
 */
@Composable
fun WorkInfoDialog(work: WorkDto, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val lines = WorkInfo.lines(work)

    fun label(field: WorkField): String = context.getString(fieldLabel(field))

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, R.string.detail_copied, Toast.LENGTH_SHORT).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_copy_all), fontSize = 14.sp) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.detail_copy_line_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                )
                Spacer(Modifier.height(8.dp))
                lines.forEach { line ->
                    InfoRow(
                        labelText = label(line.field),
                        value = line.value,
                        onClick = { copy(WorkInfo.formatLine(line, ::label)) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { copy(WorkInfo.format(work, ::label)) }) {
                Text(stringResource(R.string.detail_copy_all_action), fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), fontSize = 12.sp)
            }
        },
    )
}

@Composable
private fun InfoRow(labelText: String, value: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = labelText,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
    }
}

private fun fieldLabel(field: WorkField): Int = when (field) {
    WorkField.TITLE -> R.string.field_title
    WorkField.CIRCLE -> R.string.field_circle
    WorkField.VAS -> R.string.field_vas
    WorkField.RJ -> R.string.field_rj
    WorkField.RATE -> R.string.field_rate
    WorkField.REVIEWS -> R.string.field_reviews
    WorkField.DOWNLOADS -> R.string.field_downloads
    WorkField.RELEASE -> R.string.field_release
    WorkField.DURATION -> R.string.field_duration
    WorkField.TAGS -> R.string.field_tags
    WorkField.LINK -> R.string.field_link
}
