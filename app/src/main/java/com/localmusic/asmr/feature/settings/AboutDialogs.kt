package com.localmusic.asmr.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.localmusic.asmr.R
import com.localmusic.asmr.ui.theme.TEXT_3

/**
 * 「关于」两件套（R12，用户 2026-11-07 要求）。
 *
 * 形态按设置页走：**一个圆角面板装几行、行间 1dp 描线**，而不是 Material 的
 * `AlertDialog`——后者会把三行挤成按钮，和设置页观感差一截。
 * 两页都能用右上角 ✕ 或系统返回键关掉（`Dialog` 的 `onDismissRequest` 就是返回键）。
 */

/** 弹窗卡片：面板底色 + 16dp 圆角 + 1dp 描边，与 `SettingsSection` 同一套配色 */
@Composable
private fun AboutCard(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                .padding(vertical = 6.dp),
            content = content,
        )
    }
}

/** 卡片顶栏：标题 + 右上角 ✕（✕ 与返回键等价） */
@Composable
private fun AboutHeader(title: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.about_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 行间 1dp 描线，与设置页同一位置（左侧留 18dp，不贴边） */
@Composable
private fun AboutDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline),
    )
}

/**
 * 三选一的入口弹窗。
 *
 * @param versionName 用来在标题下写一行「版本 x.y.z」，与设置页那行同源（都从 PackageManager 读）
 */
@Composable
fun AboutMenuDialog(
    versionName: String,
    onDismiss: () -> Unit,
    onOpen: (AboutPage) -> Unit,
) {
    AboutCard(onDismiss = onDismiss) {
        AboutHeader(
            title = stringResource(R.string.about_title),
            onDismiss = onDismiss,
        )
        Text(
            text = stringResource(R.string.settings_version, versionName),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
        )
        AboutRow(
            title = stringResource(R.string.about_author),
            desc = stringResource(R.string.about_author_desc),
            onClick = { onOpen(AboutPage.AUTHOR) },
        )
        AboutDivider()
        AboutRow(
            title = stringResource(R.string.about_update),
            desc = stringResource(R.string.about_update_desc),
            onClick = { onOpen(AboutPage.UPDATE) },
        )
        AboutDivider()
        AboutRow(
            title = stringResource(R.string.about_disclaimer),
            desc = stringResource(R.string.about_disclaimer_desc),
            onClick = { onOpen(AboutPage.DISCLAIMER) },
        )
    }
}

/** 标题 + 一行说明的行（比 `SettingsRow` 多一行说明，因此不共用） */
@Composable
private fun AboutRow(title: String, desc: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = desc,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
    }
}

/**
 * 具体某一页的内容弹窗。
 *
 * 免责声明很长，所以正文必须能滚（`heightIn(max=460.dp)` + `verticalScroll`），
 * 不能像普通 `AlertDialog` 那样由高度自己撑——撑不下时会被裁掉最后一条。
 */
@Composable
fun AboutContentDialog(page: AboutPage, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val title = when (page) {
        AboutPage.AUTHOR -> stringResource(R.string.about_author)
        AboutPage.UPDATE -> stringResource(R.string.about_update)
        AboutPage.DISCLAIMER -> stringResource(R.string.about_disclaimer)
    }

    AboutCard(onDismiss = onDismiss) {
        AboutHeader(title = title, onDismiss = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 16.dp),
        ) {
            when (page) {
                AboutPage.AUTHOR -> AboutBody(stringResource(R.string.about_author_body))
                AboutPage.DISCLAIMER -> AboutBody(stringResource(R.string.about_disclaimer_body))
                AboutPage.UPDATE -> UpdateBody(context)
            }
        }
    }
}

/** 正文排版：12.5sp / 21sp 行高，段落间距靠文案里的空行 */
@Composable
private fun AboutBody(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.5.sp,
        lineHeight = 21.sp,
    )
}

/**
 * 检测更新页：**只给一个可点的项目主页地址**。
 *
 * 刻意不做任何联网版本检查（用户 2026-11-07 明确要求）：
 * 一个自用播放器没必要为此多一个网络入口，也不用担心被"更新弹窗"打断。
 */
@Composable
private fun UpdateBody(context: Context) {
    val versionName = rememberVersionName(context)
    Text(
        text = stringResource(R.string.about_update_current, versionName),
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 13.sp,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.about_update_no_auto),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.5.sp,
        lineHeight = 21.sp,
    )
    Spacer(Modifier.height(14.dp))
    Text(
        text = stringResource(R.string.about_update_repo),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = AboutContent.REPO_URL,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { openInBrowser(context, AboutContent.REPO_URL) }
            .padding(vertical = 4.dp),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.about_update_tip),
        color = TEXT_3,
        fontSize = 11.sp,
        lineHeight = 17.sp,
    )
}

/** 版本号只读一次：设置页那行也是这么取的，两处同源（PackageManager） */
@Composable
private fun rememberVersionName(context: Context): String = remember {
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
}

/**
 * 丢给系统浏览器。
 *
 * 不用 `CustomTabsIntent`（要多引一个 androidx.browser 依赖），
 * 也**不吞**失败：没有浏览器时给一句提示，而不是点了没反应。
 */
private fun openInBrowser(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.about_no_browser, Toast.LENGTH_SHORT).show()
    }
}
