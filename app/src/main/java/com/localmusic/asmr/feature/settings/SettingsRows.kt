package com.localmusic.asmr.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.ui.theme.GOLD
import com.localmusic.asmr.ui.theme.TEXT_3

/**
 * 设置页的「分组 + 行」两件套（按 `redesign-v4` 重写）。
 *
 * 设计稿的结构与之前那版**不一样**，不是换色能解决的：
 * 旧版每行是一张独立圆角卡、行与行之间留 6dp 空隙；设计稿是
 * **一个大圆角面板装多行、行间用 1dp 描边分隔**（`.panel` + `.srow`）。
 * 观感差别很大——旧版像"一堆按钮"，新版像"一个列表"。
 */

/** 面板圆角与行高（`.panel` 16px、`.srow` min-height 56px） */
private val PANEL_RADIUS = 16.dp

private val ROW_MIN_HEIGHT = 56.dp

private val ROW_H_PADDING = 14.dp

@Composable
internal fun SettingsSection(
    label: String,
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = TEXT_3,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
            if (!trailing.isNullOrBlank()) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = trailing,
                    color = TEXT_3,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(PANEL_RADIUS))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(PANEL_RADIUS)),
            content = content,
        )
    }
}

/** 行间的 1dp 分隔（`.srow` 的 border-bottom；最后一行不画，由调用方决定放哪） */
@Composable
internal fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = ROW_H_PADDING)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline),
    )
}

@Composable
internal fun SettingsRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    valueColor: Color? = null,
    /** null = 不是目录行；false = 预留金点位；true = 当前读取，亮金点 */
    active: Boolean? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .clickable(onClick = onClick)
            .padding(horizontal = ROW_H_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        active?.let { isActive ->
            Box(
                Modifier
                    .size(6.dp)
                    .background(if (isActive) GOLD else Color.Transparent, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = valueColor ?: TEXT_3,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .padding(horizontal = ROW_H_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = desc,
                color = TEXT_3,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onBackground,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = TEXT_3,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** 行下方的说明文字（设计稿 `.desc`：12sp / 第三级字色） */
@Composable
internal fun SettingsHint(text: String) {
    Text(
        text = text,
        color = TEXT_3,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
    )
}

@Composable
internal fun KeepAliveRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .clickable(onClick = onClick)
            .padding(horizontal = ROW_H_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_keepalive),
                color = GOLD,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.settings_keepalive_desc),
                color = TEXT_3,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}
