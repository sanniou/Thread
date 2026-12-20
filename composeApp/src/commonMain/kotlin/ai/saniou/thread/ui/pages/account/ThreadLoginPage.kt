package ai.saniou.thread.ui.pages.account

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.primitives.rememberThreadVisualState
import ai.saniou.coreui.design.primitives.threadFocusRing
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Everything the login page reads, all of it real:
 *
 * - [loginRepository] runs `login(sourceId, inputs)`; the account it returns is already the
 *   one the repository persisted, so this page never writes a credential itself.
 * - [accountRepository] backs the 记住登录状态 opt-out: unchecked deletes the stored row
 *   right after a successful login, so the next launch asks again.
 * - [connectorRegistry] decides which catalog sources actually declare a `LoginConnector`.
 * - [registrationUrlFor] must return the source's real sign-up page or null. Null is the
 *   default because the catalog exposes no registration endpoint, so the link explains the
 *   gap instead of guessing a URL; [onLoggedIn] lets the shell close the page.
 */
class ThreadLoginDependencies(
    val loginRepository: LoginRepository,
    val accountRepository: AccountRepository,
    val connectorRegistry: ConnectorRegistry,
    val sourceRepository: SourceRepository,
    var preferredSourceId: String? = null,
    val registrationUrlFor: (sourceId: String) -> String? = { null },
    val onLoggedIn: (Account) -> Unit = {},
)

private const val TAB_ACCOUNT = "account"
private const val TAB_SCAN = "scan"

/**
 * 登录 / 授权, following the board: soft landscape backdrop, brand block in the left half,
 * a 400dp card in the right half, the register link pinned bottom-left.
 *
 * The form is data-driven, never invented: the chips are the catalog sources that register
 * a [ai.saniou.thread.domain.source.LoginConnector], and the fields are that source's own
 * [LoginStrategy] fields (A岛 declares a cookie, Discourse a User API Key). Failures print
 * the exception's own message. 扫码登录 and the three third-party marks have no endpoint in
 * this build, so they answer "尚未接入" instead of pretending to work.
 */
@Composable
fun ThreadLoginPage(
    dependencies: ThreadLoginDependencies,
    modifier: Modifier = Modifier,
    /** Leaves the login surface without signing in; the shell passes its overlay dismiss. */
    onClose: () -> Unit = {},
    /**
     * Outbound-link opener supplied by the host (the workspace link policy). Null falls
     * back to the platform handler directly, which is what page-level tests use.
     */
    onOpenUri: ((String) -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    val catalog by remember(dependencies) {
        dependencies.sourceRepository.observeAvailableSources()
    }.collectAsState(initial = dependencies.sourceRepository.getAvailableSources())
    val loginSources = remember(catalog, dependencies) {
        catalog.filter { dependencies.connectorRegistry.login(it.id) != null }
    }
    var chosenSourceId by remember { mutableStateOf<String?>(null) }
    val sourceId = chosenSourceId?.takeIf { id -> loginSources.any { it.id == id } }
        ?: dependencies.preferredSourceId?.takeIf { id -> loginSources.any { it.id == id } }
        ?: loginSources.firstOrNull()?.id
    val source = loginSources.firstOrNull { it.id == sourceId }
    val strategy = source?.loginStrategy
    val fields = strategy.fields()

    val inputs = remember(sourceId) { mutableStateMapOf<String, String>() }
    var tab by remember { mutableStateOf(TAB_ACCOUNT) }
    var rememberMe by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var signedIn by remember { mutableStateOf<Account?>(null) }
    var credentialKept by remember { mutableStateOf(true) }
    var toast by remember { mutableStateOf<ThreadToastMessage?>(null) }
    var toastId by remember { mutableStateOf(0L) }

    fun notify(text: String) {
        toastId += 1
        toast = ThreadToastMessage(text, ThreadToastTone.Neutral, toastId)
    }

    val canSubmit = source != null && fields.isNotEmpty() && !submitting &&
        fields.all { !it.isRequired || !inputs[it.key].isNullOrBlank() }

    fun submit() {
        val target = source ?: return
        if (!canSubmit) return
        submitting = true
        errorMessage = null
        scope.launch {
            val result = runCatching {
                dependencies.loginRepository.login(target.id, inputs.toMap())
            }
            submitting = false
            result.fold(
                onSuccess = { account ->
                    credentialKept = rememberMe
                    if (!rememberMe) {
                        runCatching { dependencies.accountRepository.deleteAccount(account.id) }
                    }
                    signedIn = account
                    dependencies.onLoggedIn(account)
                },
                onFailure = { error ->
                    errorMessage = error.message ?: error::class.simpleName ?: "登录失败"
                },
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Below the two-pane breakpoint the 400dp card plus the brand pane cannot share a
        // row; the brand pane is dropped and the card takes the full width (capped at 400dp).
        val compact = maxWidth < 820.dp
        LoginBackdrop()
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) spacing.s16 else spacing.s48),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start,
        ) {
            if (!compact) BrandPane(Modifier.weight(1f).fillMaxHeight())
            Box(
                modifier = (if (compact) Modifier.widthIn(max = 400.dp).fillMaxWidth() else Modifier.width(400.dp))
                    .padding(top = spacing.s24, bottom = if (compact) 64.dp else spacing.s24)
                    .verticalScroll(rememberScrollState()),
            ) {
                LoginCard(signedIn, credentialKept, { signedIn = null }, { inputs.clear(); signedIn = null }) {
                    if (source == null) {
                        BasicText(
                            "没有可登录的来源：目录里还没有注册 LoginConnector 的站点。",
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                        return@LoginCard
                    }
                    ThreadSurface(
                        Modifier.fillMaxWidth(), ThreadSurfaceLevel.Sunken,
                        ThreadTheme.radius.md, showHairline = false, contentPadding = spacing.s2,
                    ) {
                        ThreadTabs(
                            items = listOf(
                                ThreadTabItem(TAB_ACCOUNT, "账号登录"),
                                ThreadTabItem(TAB_SCAN, "扫码登录"),
                            ),
                            selectedId = tab,
                            onSelect = { tab = it },
                        )
                    }
                    if (tab == TAB_SCAN) {
                        BasicText(
                            "扫码登录尚未接入：桌面端还没有二维码通道，请使用账号登录。",
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                        return@LoginCard
                    }
                    if (loginSources.size > 1) {
                        SourcePicker(loginSources, sourceId) { id ->
                            chosenSourceId = id
                            errorMessage = null
                        }
                    }
                    if (fields.isEmpty()) {
                        BasicText(
                            "${source.name} 使用网页登录（${strategy.label()}），这套版式还没有接入" +
                                "站点 WebView，因此这里不提供输入框。",
                            style = typography.body.copy(color = colors.inkSecondary),
                        )
                    }
                    fields.forEach { field ->
                        ThreadField(
                            inputs[field.key].orEmpty(),
                            { inputs[field.key] = it; errorMessage = null },
                            type = if (field.isMultiline) ThreadFieldType.Multiline else ThreadFieldType.SingleLine,
                            placeholder = field.label,
                            helper = field.hint.takeIf { it.isNotBlank() },
                            enabled = !submitting,
                            secret = field.isSecret,
                            fieldContentDescription = field.label,
                        )
                    }
                    RememberRow(
                        checked = rememberMe,
                        onCheckedChange = { rememberMe = it },
                        onForgot = { notify("重置密码需要在 ${source.name} 的网页完成，App 内没有该入口。") },
                    )
                    errorMessage?.let { message ->
                        BasicText(message, style = typography.meta.copy(color = colors.danger))
                    }
                    LoginSubmitButton(
                        if (submitting) "登录中…" else "登录",
                        enabled = canSubmit, loading = submitting, onClick = ::submit,
                    )
                    OrDivider()
                    ProviderRow(
                        onUnavailable = { provider ->
                            notify("$provider 登录尚未接入：当前只能使用站点自己的凭据登录。")
                        },
                    )
                }
            }
        }
        ThreadIconButton(
            contentDescription = "关闭登录",
            onClick = onClose,
            size = ThreadIconButtonSize.Small,
            variant = ThreadIconButtonVariant.Plain,
            modifier = Modifier.align(Alignment.TopEnd).padding(spacing.s12),
        ) {
            ThreadIcon(
                name = ThreadIconName.Close,
                size = ThreadLayout.iconSmall,
                tint = colors.inkSecondary,
            )
        }
        RegisterFooter(
            modifier = Modifier
                .align(if (compact) Alignment.BottomCenter else Alignment.BottomStart)
                .padding(if (compact) spacing.s12 else spacing.s32),
            onRegister = {
                val url = sourceId?.let { dependencies.registrationUrlFor(it) }
                if (url != null) {
                    if (onOpenUri != null) onOpenUri(url) else uriHandler.openUri(url)
                } else {
                    notify("注册需要在站点网页完成；当前来源没有提供注册地址。")
                }
            },
        )
        ThreadToast(message = toast, onDismiss = { toast = null })
    }
}

/**
 * The board's card: 400dp wide, `surfaceRaised`, 32dp padding, content in the board's order
 * (tabs, source chips, fields, remember row, submit, divider, providers).
 */
@Composable
private fun LoginCard(
    signedIn: Account?,
    credentialKept: Boolean,
    onContinue: () -> Unit,
    onAgain: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        level = ThreadSurfaceLevel.Raised,
        shapeRadius = ThreadTheme.radius.lg,
        contentPadding = ThreadTheme.spacing.s32,
    ) {
        val account = signedIn
        if (account != null) {
            LoginSuccess(account, credentialKept, onContinue, onAgain)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s16)) {
                content()
            }
        }
    }
}

/**
 * 记住登录状态 / 忘记密码?. The checkbox is honoured end-to-end: unchecked deletes the
 * credential the repository just stored, and 忘记密码 opens no fake reset form.
 */
@Composable
private fun RememberRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onForgot: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.clickable(role = Role.Checkbox) { onCheckedChange(!checked) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .background(if (checked) colors.accent else colors.surfaceRaised)
                    .border(
                        1.dp, if (checked) colors.accent else colors.hairline,
                        RoundedCornerShape(ThreadTheme.radius.sm),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    BasicText("✓", style = typography.label.copy(color = colors.onAccent))
                }
            }
            BasicText("记住登录状态", style = typography.body.copy(color = colors.ink))
        }
        Spacer(Modifier.weight(1f))
        ThreadButton(
            text = "忘记密码?",
            onClick = onForgot,
            variant = ThreadButtonVariant.Link,
            size = ThreadButtonSize.Small,
        )
    }
}

/**
 * The board's full-width blue submit. Local because `ThreadButton` sizes to its label and
 * has no fill-width variant; colours, height, radius and the idle/hover/disabled state all
 * come from tokens and from the primitive's own state resolver.
 */
@Composable
private fun LoginSubmitButton(
    label: String,
    enabled: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val state = rememberThreadVisualState(interaction, enabled, loading, null)
    val fill = when {
        !state.enabled -> colors.surfaceSunken
        state.pressed -> lerp(colors.accent, colors.ink, 0.16f)
        state.hovered -> lerp(colors.accent, colors.ink, 0.08f)
        else -> colors.accent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .hoverable(interaction, enabled = state.interactive)
            .clickable(interaction, null, state.interactive, role = Role.Button, onClick = onClick)
            .threadFocusRing(state.keyboardFocused, radii.md, colors.focusRing)
            .clip(RoundedCornerShape(radii.md))
            .background(fill)
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        BasicText(
            label,
            style = ThreadTheme.typography.bodyStrong.copy(
                color = if (state.enabled) colors.onAccent else colors.inkDisabled,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** 或使用第三方账号登录: two hairlines around the meta label, as on the board. */
@Composable
private fun OrDivider() {
    val colors = ThreadTheme.colors
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s12),
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(colors.hairline))
        BasicText(
            "或使用第三方账号登录",
            style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
        )
        Box(Modifier.weight(1f).height(1.dp).background(colors.hairline))
    }
}

/** Source chips: only sources that register a login connector are offered. */
@Composable
private fun SourcePicker(
    sources: List<Source>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sources.forEach { candidate ->
            ThreadChip(
                label = candidate.name,
                variant = ThreadChipVariant.Filter,
                selected = candidate.id == selectedId,
                onClick = { onSelect(candidate.id) },
            )
        }
    }
}

/** Field list of a strategy; a WebView strategy declares none, which is the truth. */
private fun LoginStrategy?.fields(): List<LoginField> = when (this) {
    is LoginStrategy.Manual -> this.fields
    is LoginStrategy.Api -> this.fields
    is LoginStrategy.WebView -> emptyList()
    null -> emptyList()
}

/** The strategy's own title, used only in the honest "no form" explanation. */
private fun LoginStrategy?.label(): String = when (this) {
    is LoginStrategy.Manual -> this.title
    is LoginStrategy.Api -> this.title
    is LoginStrategy.WebView -> "网页登录"
    null -> "未声明登录方式"
}
