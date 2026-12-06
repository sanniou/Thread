package ai.saniou.thread.v2.update

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdateDownload
import ai.saniou.thread.domain.model.update.UpdateRelease
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** UI state of one update check, owned by the Settings store. */
data class UpdateUiStateV2(
    val checking: Boolean = false,
    val result: UpdateCheckResult? = null,
    val downloading: UpdateDownload? = null,
    val downloadedPath: String? = null,
    val downloadError: String? = null,
    val installMessage: String? = null,
) {
    val release: UpdateRelease?
        get() = (result as? UpdateCheckResult.Available)?.release
}

/**
 * Update sheet: check result, release notes, and the download/install actions.
 *
 * The honest part is what the buttons say:
 *
 * - **下载** streams the package and shows real progress; **取消** cancels the transfer and
 *   deletes the partial file.
 * - **打开安装包** opens the downloaded file with the desktop's handler. The app cannot run a
 *   `dpkg`/`msi` install itself without elevation, so it does not pretend to: it hands the
 *   file to the OS and says so.
 * - **打开发布页** is offered whenever a release exists, because a build with no matching
 *   asset still has a page with the notes and links.
 *
 * Release notes render through `SelectionContainer` so the user can copy a line out; the
 * markdown itself is shown as text rather than half-rendered, because a broken inline renderer
 * on release notes is worse than plain text.
 */
@Composable
fun UpdateSheetV2(
    state: UpdateUiStateV2,
    currentVersion: String,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenPackage: (String) -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val radii = ThreadThemeV2.radii

    val result = state.result
    val release = state.release
    val title = when {
        state.checking -> "正在检查更新"
        result is UpdateCheckResult.Available -> "发现新版本 ${release?.version.orEmpty()}"
        result is UpdateCheckResult.UpToDate -> "已是最新版本"
        result is UpdateCheckResult.Failed -> "检查更新失败"
        else -> "检查更新"
    }
    ThreadSheetScaffold(
        title = title,
        subtitle = "当前版本 $currentVersion",
        onDismiss = onDismiss,
        actions = {
            when {
                state.downloading != null -> ThreadButton(
                    onClick = onCancelDownload,
                    text = "取消下载",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )

                state.downloadedPath != null -> ThreadButton(
                    onClick = { state.downloadedPath?.let(onOpenPackage) },
                    text = "打开安装包",
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("update-open-package"),
                )

                release != null -> ThreadButton(
                    onClick = onDownload,
                    text = "下载",
                    size = ThreadButtonSize.Compact,
                    enabled = release.downloadUrl != null,
                    modifier = Modifier.testTag("update-download"),
                )

                result !is UpdateCheckResult.UpToDate -> ThreadButton(
                    onClick = onCheck,
                    text = "重新检查",
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("update-recheck"),
                )
            }
            if (release != null) {
                ThreadButton(
                    onClick = { onOpenReleasePage(release.pageUrl) },
                    text = "打开发布页",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when (result) {
                is UpdateCheckResult.Failed -> Text(
                    text = result.message,
                    style = typography.uiBody,
                    color = colors.danger,
                )

                is UpdateCheckResult.UpToDate -> Text(
                    text = "当前没有更新的版本。",
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                )

                is UpdateCheckResult.Available -> {
                    if (release?.downloadUrl == null) {
                        // Say it before the button is pressed, not as an error afterwards.
                        Text(
                            text = "这个版本没有为当前平台提供安装包，请打开发布页手动下载。",
                            style = typography.meta,
                            color = colors.inkSecondary,
                        )
                    }
                    val notes = release?.notes.orEmpty()
                    if (notes.isNotBlank()) {
                        Text(text = "更新内容", style = typography.sectionTitle, color = colors.ink)
                        SelectionContainer {
                            Text(
                                text = notes,
                                style = typography.uiBody,
                                color = colors.inkSecondary,
                                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(
                                    rememberScrollState(),
                                ),
                            )
                        }
                    }
                }

                null -> Text(
                    text = if (state.checking) "正在读取发布信息…" else "点击“检查更新”读取最新版本。",
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                )
            }

            state.downloading?.let { progress ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    Text(
                        text = progress.fraction?.let { "正在下载 ${(it * 100).toInt()}%" }
                            ?: "正在下载…",
                        style = typography.meta,
                        color = colors.inkSecondary,
                    )
                    // A determinate bar only when the server reported a length: an indeterminate
                    // bar pretending to be 0% is the kind of fake progress this app refuses.
                    val fraction = progress.fraction
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(radii.full))
                            .background(colors.surfaceSunken)
                            .testTag("update-progress"),
                    ) {
                        if (fraction != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(6.dp)
                                    .background(colors.accent),
                            ) {}
                        }
                    }
                }
            }

            state.downloadError?.let {
                Text(text = it, style = typography.meta, color = colors.danger)
            }
            state.downloadedPath?.let { path ->
                Text(
                    text = state.installMessage ?: "已下载到 $path，打开后会交给系统安装。",
                    style = typography.meta,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}
