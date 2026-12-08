package ai.saniou.thread.ui.pages.account

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The chrome of the 登录 / 授权 board panel: backdrop, brand column, register link, the three
 * third-party circles and the success block. Split from [ThreadLoginPage] only to keep each
 * file small; every colour is a token and every string names a real capability (or its
 * absence) instead of a decoration.
 */

/**
 * The board's brand column: a 64dp accent tile with a white T, "Thread" in `display` and the
 * tagline, vertically centred in the left half of the page.
 */
@Composable
internal fun BrandPane(modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(ThreadTheme.radius.lg))
                .background(colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("T", style = typography.display.copy(color = colors.onAccent))
        }
        Box(Modifier.height(spacing.s16))
        BasicText("Thread", style = typography.display.copy(color = colors.ink))
        Box(Modifier.height(spacing.s4))
        BasicText(
            "连接热爱 · 分享观点",
            style = typography.body.copy(color = colors.inkSecondary),
        )
    }
}

/** 还没有账号？立即注册 →, pinned to the bottom-left corner of the board. */
@Composable
internal fun RegisterFooter(modifier: Modifier = Modifier, onRegister: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        BasicText("还没有账号？", style = typography.meta.copy(color = colors.inkSecondary))
        ThreadButton(
            text = "立即注册",
            onClick = onRegister,
            variant = ThreadButtonVariant.Link,
            size = ThreadButtonSize.Small,
            trailingIcon = {
                BasicText("→", style = typography.label.copy(color = colors.accent))
            },
        )
    }
}

/**
 * The board's hero: a sky-to-paper gradient with two mountain bands and a lake band, drawn
 * from token colours only. The board's photograph is not shipped as an asset, so this is the
 * honest equivalent of that backdrop.
 */
@Composable
internal fun LoginBackdrop() {
    val colors = ThreadTheme.colors
    val sky = lerp(colors.accent, colors.surface, 0.70f)
    val far = lerp(colors.accent, colors.surface, 0.46f)
    val near = lerp(colors.accent, colors.ink, 0.18f)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(sky, colors.accentSoft, colors.surface)))
        val w = size.width
        val h = size.height
        val farBand = Path().apply {
            moveTo(0f, h * 0.62f)
            lineTo(w * 0.18f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.60f)
            lineTo(w * 0.52f, h * 0.47f)
            lineTo(w * 0.72f, h * 0.59f)
            lineTo(w, h * 0.51f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(farBand, far.copy(alpha = 0.35f))
        val nearBand = Path().apply {
            moveTo(0f, h * 0.72f)
            lineTo(w * 0.22f, h * 0.61f)
            lineTo(w * 0.44f, h * 0.71f)
            lineTo(w * 0.66f, h * 0.60f)
            lineTo(w * 0.84f, h * 0.70f)
            lineTo(w, h * 0.64f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(nearBand, near.copy(alpha = 0.22f))
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, colors.surfaceRaised)),
            topLeft = Offset(0f, h * 0.70f),
            size = Size(w, h * 0.30f),
        )
    }
}

/** The third parties named on the board. None of them has a connector in this build. */
internal enum class Provider(val label: String) {
    GitHub("GitHub"),
    Google("Google"),
    Apple("Apple"),
}

/**
 * The three 40dp circles of the board. They are honest: no provider is wired, so a click
 * reports "尚未接入" and never opens a fake OAuth flow. The marks are token-coloured shapes;
 * Google's arcs use danger / warning / success / accent instead of hard-coded brand hex.
 */
@Composable
internal fun ProviderRow(onUnavailable: (String) -> Unit) {
    val colors = ThreadTheme.colors
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            ThreadTheme.spacing.s16,
            Alignment.CenterHorizontally,
        ),
    ) {
        Provider.entries.forEach { provider ->
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceRaised)
                    .border(1.dp, colors.hairline, CircleShape)
                    .semantics { contentDescription = "${provider.label} 登录（尚未接入）" }
                    .clickable(role = Role.Button) { onUnavailable(provider.label) },
                contentAlignment = Alignment.Center,
            ) {
                ProviderMark(provider)
            }
        }
    }
}

/** 18dp marks: a cat head, a four-arc G and an apple — shapes, never font glyphs. */
@Composable
private fun ProviderMark(provider: Provider) {
    val colors = ThreadTheme.colors
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension
        when (provider) {
            Provider.GitHub -> {
                drawCircle(colors.ink, u * 0.34f)
                drawCircle(colors.ink, u * 0.11f, Offset(u * 0.28f, u * 0.22f))
                drawCircle(colors.ink, u * 0.11f, Offset(u * 0.72f, u * 0.22f))
                drawCircle(colors.surfaceRaised, u * 0.13f, Offset(u * 0.5f, u * 0.62f))
            }

            Provider.Google -> {
                val box = u * 0.62f
                val tl = Offset((u - box) / 2f, (u - box) / 2f)
                val arcSize = Size(box, box)
                val stroke = Stroke(u * 0.16f)
                listOf(
                    colors.danger to 180f,
                    colors.warning to 270f,
                    colors.success to 45f,
                    colors.accent to 90f,
                ).forEach { (color, start) ->
                    drawArc(color, start, 80f, false, tl, arcSize, style = stroke)
                }
                drawLine(
                    colors.accent,
                    Offset(u * 0.5f, u * 0.5f),
                    Offset(u * 0.82f, u * 0.5f),
                    u * 0.16f,
                )
            }

            Provider.Apple -> {
                drawCircle(colors.ink, u * 0.26f, Offset(u * 0.40f, u * 0.62f))
                drawCircle(colors.ink, u * 0.26f, Offset(u * 0.62f, u * 0.62f))
                drawCircle(colors.surfaceRaised, u * 0.12f, Offset(u * 0.86f, u * 0.47f))
                drawOval(colors.ink, Offset(u * 0.50f, u * 0.10f), Size(u * 0.20f, u * 0.13f))
            }
        }
    }
}

/** 登录成功: the stored account, plus whether its credential was kept on this device. */
@Composable
internal fun LoginSuccess(
    account: Account,
    credentialKept: Boolean,
    onContinue: () -> Unit,
    onAgain: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("✓", style = typography.title.copy(color = colors.accent))
        }
        BasicText("登录成功", style = typography.title.copy(color = colors.ink))
        BasicText(
            account.alias?.takeIf { it.isNotBlank() }
                ?: account.uid?.takeIf { it.isNotBlank() }
                ?: account.id,
            style = typography.meta.copy(color = colors.inkMuted, textAlign = TextAlign.Center),
        )
        BasicText(
            if (credentialKept) {
                "凭据已保存在本机（${account.sourceId}）。"
            } else {
                "未勾选记住登录状态：凭据已从本机删除，下次需要重新登录。"
            },
            style = typography.meta.copy(color = colors.inkSecondary, textAlign = TextAlign.Center),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadButton(text = "继续", onClick = onContinue)
            ThreadButton(
                text = "再登录一个",
                onClick = onAgain,
                variant = ThreadButtonVariant.Secondary,
            )
        }
    }
}
