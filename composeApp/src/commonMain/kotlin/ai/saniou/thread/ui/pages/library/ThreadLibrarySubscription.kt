package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.feature.wiring.displayAuthorName
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.launch

const val LIBRARY_SUBSCRIPTION_TAG: String = "thread-library-subscription"

/**
 * 书架 → 订阅: NMB's cloud `feed` set, read through [SubscriptionRepository].
 *
 * The set belongs to an active subscription id. A fresh install has none, so the section
 * asks for the id first and writes it through `addSubscriptionKey`; only then does it render
 * the paged feed. Rows open their real topic; the id is printed because "synced" without
 * naming where is not a useful claim.
 */
@Composable
internal fun SubscriptionLibrarySection(
    repository: SubscriptionRepository?,
    onOpen: ((Topic) -> Unit)?,
    /**
     * The source's own declarations for one row's source id.
     *
     * A feed row is an A岛 topic: its author is the hash, and 无名氏/无标题 are the payload's
     * blank-field sentinels, not content. Resolved at this boundary so the row never guesses
     * from a source id.
     */
    capabilitiesOf: (String) -> SourceCapabilities = { SourceCapabilities.Default },
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf<String?>(null) }
    var keyLoaded by remember { mutableStateOf(false) }
    var keyDraft by remember { mutableStateOf("") }
    var savingKey by remember { mutableStateOf(false) }
    var keyError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        key = runCatching { repository?.getActiveSubscriptionKey() }.getOrNull()
        keyLoaded = true
    }

    Column(modifier = modifier.fillMaxSize().testTag(LIBRARY_SUBSCRIPTION_TAG)) {
        if (repository == null) {
            ThreadEmpty(
                title = "当前来源没有云端订阅",
                message = "只有 NMB 的 feed 列表可以订阅；其他来源没有这个服务。",
            )
            return@Column
        }
        if (!keyLoaded) {
            ThreadSpinner()
            return@Column
        }
        val active = key
        if (active.isNullOrBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.s16),
                verticalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                BasicText(
                    text = "设置订阅 ID",
                    style = typography.bodyStrong.copy(color = colors.ink),
                )
                BasicText(
                    text = "订阅 ID 就是 NMB feed 列表的 UUID；不知道时先设一个自己的。",
                    style = typography.meta.copy(color = colors.inkSecondary),
                )
                ThreadField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it; keyError = null },
                    placeholder = "订阅 ID",
                    errorMessage = keyError,
                    modifier = Modifier.testTag("library-subscription-key-field"),
                )
                ThreadButton(
                    onClick = {
                        val target = keyDraft.trim()
                        if (target.isEmpty()) {
                            keyError = "订阅 ID 不能为空"
                            return@ThreadButton
                        }
                        savingKey = true
                        scope.launch {
                            runCatching { repository.addSubscriptionKey(target) }.fold(
                                onSuccess = { key = target },
                                onFailure = { keyError = it.message ?: "订阅 ID 未保存" },
                            )
                            savingKey = false
                        }
                    },
                    text = "保存订阅 ID",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = !savingKey,
                    modifier = Modifier.testTag("library-subscription-key-save"),
                )
            }
            return@Column
        }

        BasicText(
            text = "订阅 ID：$active",
            style = typography.meta.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s2)
                .testTag("library-subscription-key"),
        )
        val flow = remember(active, repository) { repository.getSubscriptionFeed(active) }
        val items = flow.collectAsLazyPagingItems()
        if (items.itemCount == 0 && items.loadState.refresh is androidx.paging.LoadState.NotLoading) {
            ThreadEmpty(
                title = "订阅列表是空的",
                message = "在帖子右上角点订阅，内容会出现在这里。",
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            items(items.itemCount) { index ->
                val topic = items[index] ?: return@items
                SubscriptionTopicRow(
                    topic = topic,
                    capabilities = capabilitiesOf(topic.sourceId),
                    onClick = onOpen?.let { open -> { open(topic) } },
                )
            }
            item {
                when {
                    items.loadState.append is androidx.paging.LoadState.Loading ||
                        items.loadState.refresh is androidx.paging.LoadState.Loading ->
                        ThreadSpinner()

                    else -> BasicText(
                        text = if (items.itemCount > 0) "没有更多了" else " ",
                        style = typography.meta.copy(color = colors.inkMuted),
                        modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s8),
                    )
                }
            }
        }
    }
}

/**
 * One subscription feed row: the topic's own title, then author · board · replies.
 *
 * [capabilities] is the source's declaration, not a string test: A岛's author identity is the
 * hash, and its 无名氏/无标题 payload sentinels map to absent, so a title-less topic shows one
 * plain body line (or no title line when the body is blank). No portrait is painted because
 * the source sends none; the row has no avatar slot to reserve.
 */
@Composable
internal fun SubscriptionTopicRow(
    topic: Topic,
    capabilities: SourceCapabilities,
    onClick: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val author = topic.author.displayAuthorName(capabilities)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, enabled = onClick != null) {
                onClick?.invoke()
            }
            .padding(horizontal = spacing.s16, vertical = spacing.s8)
            .testTag("library-subscription-row-${topic.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        listHeading(
            topic.title,
            topic.summary?.takeIf { it.isNotBlank() } ?: topic.content,
            capabilities,
        )?.let { heading ->
            BasicText(
                text = heading.text,
                style = typography.listTitle.copy(color = colors.ink),
                maxLines = 2,
            )
        }
        BasicText(
            text = buildList {
                if (author.isNotBlank()) add(author)
                if (topic.channelName.isNotBlank()) add(topic.channelName)
                add("${topic.commentCount} 回复")
            }.joinToString(" · "),
            style = typography.meta.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}
