package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.repository.Source
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 扩展与插件：已注册连接器的能力清单。
 *
 * This is not a plugin store: the app has no installable third-party plugin directory, so the
 * panel only reports what each live [Source] declares. The nav entry is hidden entirely when
 * the host passes no `sources`, which is why there is no fake card to fill the gap.
 */
@Composable
internal fun ExtensionsPanel(sources: List<Source>) {
    PanelTitle("扩展与插件", "已注册来源连接器声明的能力")
    if (sources.isEmpty()) {
        EmptyHint("当前运行目录里还没有注册任何来源连接器。")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s12)) {
        sources.forEach { source -> SourceCapabilityCard(source) }
    }
    BasicText(
        "能力来自连接器声明；未列出的能力该来源不提供。Thread 没有第三方插件安装入口。",
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceCapabilityCard(source: Source) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val labels = sourceCapabilityLabels(source.capabilities)
    ThreadSurface(level = ThreadSurfaceLevel.Raised) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            ThreadAvatar(name = source.name, size = 36.dp)
            Column(modifier = Modifier.weight(1f)) {
                BasicText(source.name, style = typography.bodyStrong.copy(color = colors.ink))
                BasicText(
                    "${source.id} · ${labels.size} 项能力",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
        }
        Spacer(Modifier.height(spacing.s8))
        if (labels.isEmpty()) {
            BasicText(
                "该连接器未声明任何能力。",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                labels.forEach { label ->
                    ThreadChip(label = label, variant = ThreadChipVariant.Tag)
                }
            }
        }
    }
}

/** Real capability flags only; the order follows the product surfaces of the board. */
internal fun sourceCapabilityLabels(capabilities: SourceCapabilities): List<String> = buildList {
    if (capabilities.supportsLogin) add("账号登录")
    if (capabilities.supportsSearch) add("搜索")
    if (capabilities.supportsSearchSuggestions) add("搜索建议")
    if (capabilities.supportsTopicCreation) add("发帖")
    if (capabilities.supportsReplies) add("回复")
    if (capabilities.supportsAttachments) add("附件")
    if (capabilities.supportsMediaAttachments) add("音视频")
    if (capabilities.hasSubComments) add("楼中楼")
    if (capabilities.hasUpvote) add("点赞")
    if (capabilities.hasDownvote) add("点踩")
    if (capabilities.hasPoll) add("投票")
    if (capabilities.supportsReport) add("举报")
    if (capabilities.supportsNotifications) add("通知")
    if (capabilities.supportsServerBookmarks) add("服务端收藏")
    if (capabilities.supportsTopicTracking) add("话题追踪")
    if (capabilities.supportsUserProfile) add("用户主页")
    if (capabilities.supportsUserFollow) add("关注用户")
    if (capabilities.supportsPrivateMessages) add("私信")
    if (capabilities.supportsChat) add("聊天")
    if (capabilities.supportsChannelSign) add("签到")
    if (capabilities.supportsChannelFollow) add("订阅板块")
    if (capabilities.supportsForumRules) add("吧规")
}
