package ai.saniou.thread.feature.consent

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * First-run third-party disclosure.
 *
 * Shown only when [services] (the un-asked entries) is non-empty. Two properties are load
 * bearing:
 *
 * - **It blocks.** A disclosure behind a dismissible banner is decoration; this is a full
 *   surface over the workbench with exactly one way forward, so nothing leaves the device
 *   before the user has seen the list.
 * - **"稍后决定" is a real decline, not a dismissal.** Both buttons record an answer, so the
 *   page is not shown again on the next launch. A "later" that re-asks every start trains the
 *   user to click through it, which is the opposite of informed consent.
 *
 * The list is rendered from the catalog, so a service added in a later release appears here
 * automatically and only the new entries are listed.
 */
@Composable
fun ConsentGate(
    services: List<ThirdPartyService>,
    onAnswer: (consented: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown when this is a re-prompt after the catalog grew. */
    isFollowUp: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radii
    val window = ThreadTheme.window

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .semantics { contentDescription = "第三方服务说明" }
            .testTag("consent-gate"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (window.isPhone) window.width else 560.dp)
                .heightIn(max = window.height * 0.9f)
                .clip(RoundedCornerShape(radii.lg))
                .background(colors.surfaceRaised)
                .padding(horizontal = spacing.s6, vertical = spacing.s6),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text(
                text = if (isFollowUp) "新增了需要说明的第三方服务" else "关于第三方服务",
                style = typography.pageTitle,
                color = colors.ink,
            )
            Text(
                text = "下面这些服务不属于你添加的来源站本身，使用它们会把对应的请求发到第三方。" +
                    "你可以全部同意，也可以先不同意——不同意只影响这些功能，阅读和发帖仍可正常使用，" +
                    "之后可在「设置 - 网络 - 第三方服务」里随时更改。",
                style = typography.uiBody,
                color = colors.inkSecondary,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                services.forEachIndexed { index, service ->
                    if (index > 0) ThreadDivider()
                    ServiceRow(service)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3, Alignment.End),
            ) {
                ThreadButton(
                    onClick = { onAnswer(false) },
                    text = "稍后决定",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Regular,
                    modifier = Modifier.testTag("consent-decline"),
                )
                ThreadButton(
                    onClick = { onAnswer(true) },
                    text = "全部同意",
                    size = ThreadButtonSize.Regular,
                    modifier = Modifier.testTag("consent-accept"),
                )
            }
        }
    }
}

@Composable
private fun ServiceRow(service: ThirdPartyService) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Text(text = service.name, style = typography.rowTitle, color = colors.ink)
        Text(text = service.summary, style = typography.meta, color = colors.inkSecondary)
    }
}
