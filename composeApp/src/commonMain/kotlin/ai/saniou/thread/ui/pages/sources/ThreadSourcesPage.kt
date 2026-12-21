package ai.saniou.thread.ui.pages.sources

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * What the sources page reads.
 *
 * @param sourceRepository the real catalog (nothing is hard-coded, no placeholder rows).
 * @param accountRepository per-source `getCurrentAccount` decides 已连接 vs 未连接: the page
 *   shows a connection only when this device actually holds a current account for the source.
 * @param connectorRegistry `login(sourceId)` says whether the source can be signed into at
 *   all; a source without a connector is listed but never offered as connected.
 * @param onManageSource optional shell route (the account sheet); the page always expands its
 *   own read-only detail, so the button is never a dead end even when this is null.
 * @param onOpenLogin optional shell route to [ai.saniou.thread.ui.pages.account.ThreadLoginPage]
 *   for the add-source footer, which explains that sources arrive only by signing in.
 */
class ThreadSourcesDependencies(
    val sourceRepository: SourceRepository,
    val accountRepository: AccountRepository,
    val connectorRegistry: ConnectorRegistry,
    val onManageSource: ((sourceId: String) -> Unit)? = null,
    val onOpenLogin: (() -> Unit)? = null,
    /** Opens a real settings section; keys: `backup`, `offline`, `storage`. */
    val onOpenSettings: ((sectionKey: String) -> Unit)? = null,
)

/**
 * 数据源连接管理, laid out after the board: a soft canvas, one white card holding the real
 * catalog rows (tile, name, description, 已连接/未连接, 管理), the outlined add row and the
 * caption underneath.
 *
 * The left rail links 同步设置 / 离线缓存 / 冲突处理 to the real settings sections that own
 * those flows (backup/WebDAV, offline mode, restore conflicts); it is shown only when the
 * host supplies [ThreadSourcesDependencies.onOpenSettings].
 */
@Composable
fun ThreadSourcesPage(
    dependencies: ThreadSourcesDependencies,
    modifier: Modifier = Modifier,
    /** Leaves the sources surface; the shell passes its overlay dismiss. */
    onClose: () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val catalog by remember(dependencies) {
        dependencies.sourceRepository.observeAvailableSources()
    }.collectAsState(initial = dependencies.sourceRepository.getAvailableSources())
    var expandedSourceId by remember { mutableStateOf<String?>(null) }
    var addHintVisible by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        SourcesBackdrop()
        Row(modifier = Modifier.fillMaxSize()) {
            if (dependencies.onOpenSettings != null) {
                Column(
                    modifier = Modifier
                        .width(200.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = spacing.s16, top = spacing.s32),
                    verticalArrangement = Arrangement.spacedBy(spacing.s4),
                ) {
                    BasicText(
                        "同步设置",
                        style = typography.bodyStrong.copy(color = colors.ink),
                    )
                    BasicText(
                        "数据源同步与 WebDAV 备份由设置管理；打开后会落在对应分节。",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                    SettingsLinkRow("同步设置", "WebDAV 与恢复") {
                        dependencies.onOpenSettings?.invoke("backup")
                    }
                    SettingsLinkRow("离线缓存", "连接探测与离线可用") {
                        dependencies.onOpenSettings?.invoke("offline")
                    }
                    SettingsLinkRow("冲突处理", "恢复冲突与备份校验") {
                        dependencies.onOpenSettings?.invoke("backup")
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.s24, vertical = spacing.s32),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                ThreadSurface(
                    modifier = Modifier.fillMaxWidth(),
                    level = ThreadSurfaceLevel.Raised,
                    shapeRadius = ThreadTheme.radius.lg,
                    contentPadding = spacing.s24,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BasicText("数据源", style = typography.heading.copy(color = colors.ink))
                        Spacer(Modifier.weight(1f))
                        BasicText(
                            "${catalog.size} 个来源",
                            style = typography.meta.copy(color = colors.inkMuted),
                        )
                        Spacer(Modifier.width(spacing.s4))
                        ThreadIconButton(
                            contentDescription = "关闭数据源",
                            onClick = onClose,
                            size = ThreadIconButtonSize.Small,
                            variant = ThreadIconButtonVariant.Plain,
                        ) {
                            ThreadIcon(
                                name = ThreadIconName.Close,
                                size = ThreadLayout.iconSmall,
                                tint = colors.inkSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.s12))
                    if (catalog.isEmpty()) {
                        BasicText(
                            "目录里还没有任何来源。登录页也没有可登录的站点，因此这里不会出现占位行。",
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                    }
                    catalog.forEach { source ->
                        SourceRow(
                            source = source,
                            dependencies = dependencies,
                            expanded = expandedSourceId == source.id,
                            onManage = {
                                expandedSourceId =
                                    if (expandedSourceId == source.id) null else source.id
                                dependencies.onManageSource?.invoke(source.id)
                            },
                        )
                    }
                    Spacer(Modifier.height(spacing.s8))
                    AddSourceRow(onClick = {
                        addHintVisible = true
                        dependencies.onOpenLogin?.invoke()
                    })
                    if (addHintVisible) {
                        BasicText(
                            "添加数据源要先去「登录」页：用该站点自己的凭据登录成功后，来源才会被记入。",
                            style = typography.meta.copy(color = colors.inkMuted),
                            modifier = Modifier.padding(top = spacing.s8),
                        )
                    }
                }
                BasicText(
                    "支持多数据源，统一管理你的论坛内容",
                    style = typography.meta.copy(color = colors.inkMuted, textAlign = TextAlign.Center),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        }
    }
}

@Composable
private fun SettingsLinkRow(title: String, summary: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = spacing.s8, horizontal = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        BasicText(title, style = typography.bodyStrong.copy(color = colors.ink))
        BasicText(summary, style = typography.meta.copy(color = colors.inkMuted))
    }
}

/**
 * One real catalog source.
 *
 * The status is read from `AccountRepository.getCurrentAccount(sourceId)`: 已连接 means this
 * device holds a current account for this source, 未连接 means it does not. The tile shows the
 * source's first character tinted with an accent derived from its id, because the catalog
 * ships no logos.
 */
@Composable
private fun SourceRow(
    source: Source,
    dependencies: ThreadSourcesDependencies,
    expanded: Boolean,
    onManage: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val accountFlow = remember(source.id, dependencies) {
        dependencies.accountRepository.getCurrentAccount(source.id)
    }
    val account by accountFlow.collectAsState(initial = null)
    val canLogin = dependencies.connectorRegistry.login(source.id) != null
    val tileScheme = remember(source.id, colors.mode) {
        ThreadColorScheme.of(colors.mode, accentSeed(source.id))
    }

    Column {
        ThreadRow(
            title = source.name,
            modifier = Modifier.padding(vertical = spacing.s6),
            description = source.meta(),
            variant = ThreadRowVariant.Setting,
            leading = { SourceTile(source, tileScheme) },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s16),
                ) {
                    ConnectionStatus(account != null)
                    ThreadButton(
                        text = "管理",
                        onClick = onManage,
                        variant = ThreadButtonVariant.Link,
                        size = ThreadButtonSize.Medium,
                    )
                }
            },
        )
        if (expanded) {
            SourceDetail(
                source = source,
                account = account,
                canLogin = canLogin,
                modifier = Modifier.padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s12),
            )
        }
    }
}

/** 56dp tile: first character of the source name on an accent-derived soft plate. */
@Composable
private fun SourceTile(source: Source, scheme: ThreadColorScheme) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.panel))
            .background(scheme.accentSoft),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            source.name.take(1).uppercase(),
            style = ThreadTheme.typography.title.copy(color = scheme.accent),
        )
    }
}

/** 已连接 / 未连接, as a dot plus label; the dot carries the only colour change. */
@Composable
private fun ConnectionStatus(connected: Boolean) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        Box(
            Modifier.size(8.dp).clip(CircleShape)
                .background(if (connected) colors.success else colors.inkDisabled),
        )
        BasicText(
            if (connected) "已连接" else "未连接",
            style = typography.meta.copy(
                color = if (connected) colors.ink else colors.inkMuted,
            ),
        )
    }
}

/**
 * The read-only detail behind 管理: the source's own login strategy, the current account row
 * and the capabilities it really declares. It never offers switch/remove, because that is the
 * account sheet's job; it says so instead of faking a control.
 */
@Composable
private fun SourceDetail(
    source: Source,
    account: Account?,
    canLogin: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val capabilities = source.capabilities
    val chips = buildList {
        if (capabilities.supportsSearch) add("搜索")
        if (capabilities.supportsTopicCreation) add("发帖")
        if (capabilities.supportsReplies) add("回复")
        if (capabilities.hasSubComments) add("楼中楼")
        if (capabilities.hasPoll) add("投票")
        if (capabilities.supportsChannelSign) add("签到")
    }

    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        level = ThreadSurfaceLevel.Sunken,
        shapeRadius = ThreadTheme.radius.md,
        showHairline = false,
        contentPadding = spacing.s16,
    ) {
        BasicText(
            source.loginStrategy.kindLabel(),
            style = typography.bodyStrong.copy(color = colors.ink),
        )
        Spacer(Modifier.height(spacing.s4))
        BasicText(
            account?.let { "当前账号：${it.alias ?: it.uid ?: it.id}" }
                ?: if (canLogin) "当前账号：无（该来源声明了登录连接器，可直接在登录页登录）"
                else "当前账号：无（该来源没有登录连接器）",
            style = typography.meta.copy(color = colors.inkMuted),
        )
        if (chips.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s8))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.Start),
            ) {
                chips.forEach { label ->
                    ThreadChip(label = label, variant = ThreadChipVariant.Tag)
                }
            }
        }
        Spacer(Modifier.height(spacing.s8))
        BasicText(
            "切换与移除账号在账号面板完成；这里只读取真实的连接状态。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
    }
}

/**
 * The board's outlined add row: 52dp, `md` radius, accent label with a + glyph. It is local
 * because `ThreadButton` has no fill-width variant; colours come from tokens.
 */
@Composable
private fun AddSourceRow(onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val shape = RoundedCornerShape(ThreadTheme.radius.md)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(if (hovered) colors.accentSoft else colors.surfaceRaised)
            .border(1.dp, lerp(colors.accent, colors.surface, 0.55f), shape)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        BasicText("+", style = typography.heading.copy(color = colors.accent))
        Spacer(Modifier.width(ThreadTheme.spacing.s8))
        BasicText(
            "添加数据源",
            style = typography.bodyStrong.copy(color = colors.accent),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The board's canvas: a soft lavender gradient, token colours only. */
@Composable
private fun SourcesBackdrop() {
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(
                    lerp(colors.accent, colors.surface, 0.90f),
                    colors.surface,
                    lerp(colors.accent, colors.surface, 0.94f),
                ),
            ),
        ),
    )
}

/** Stable accent per source id: the same source keeps the same tile colour every launch. */
private fun accentSeed(sourceId: String): ThreadAccent {
    val seeds = ThreadAccent.entries
    return seeds[(sourceId.hashCode() and Int.MAX_VALUE) % seeds.size]
}

/** The one real second line the catalog can give: its site address, else its login kind. */
private fun Source.meta(): String =
    publicBaseUrl.takeIf { it.isNotBlank() } ?: loginStrategy.kindLabel()

/** The strategy's own wording, used in the detail panel. */
private fun ai.saniou.thread.domain.model.user.LoginStrategy.kindLabel(): String = when (this) {
    is ai.saniou.thread.domain.model.user.LoginStrategy.Manual -> "登录方式：${this.title}"
    is ai.saniou.thread.domain.model.user.LoginStrategy.Api -> "登录方式：${this.title}"
    is ai.saniou.thread.domain.model.user.LoginStrategy.WebView -> "登录方式：网页登录"
}
