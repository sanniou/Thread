package ai.saniou.thread.v2.store

import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.source.StoreProductSummary
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 一个商品的网格卡片。
 *
 * 图片是身份，缺失时用同尺寸的占位（而不是一张拉高的空行）；价格只放在副行，
 * 名称最多两行，整张卡是一个 44dp 以上的点击目标。
 */
@Composable
internal fun StoreProductCardV2(
    product: StoreProductSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSurface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        color = colors.surface,
        borderColor = colors.hairline,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .background(colors.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                val imageUrl = product.imageUrl
                if (imageUrl.isNullOrBlank()) {
                    Icon(
                        painter = rememberVectorPainter(Icons.Outlined.Storefront),
                        contentDescription = null,
                        tint = colors.inkMuted,
                        modifier = Modifier.size(28.dp),
                    )
                } else {
                    ThreadImageV2(
                        url = imageUrl,
                        contentDescription = product.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.s4),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Text(
                    text = product.name,
                    style = ThreadThemeV2.typography.rowTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                StorePriceTextV2(product = product)
                val meta = listOfNotNull(
                    product.stockLabel(),
                    product.soldLabel(),
                    product.categoryName,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta.joinToString(" · "),
                        style = ThreadThemeV2.typography.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 价格行：服务端字符串原文 + 商城自己的单位（LDC）+ 可选划线原价。
 *
 * 单位只在原文是纯数字时补上：如果服务端已经把单位写进字符串，就不再重复。
 * 这里没有任何解析成货币或汇率的步骤。
 */
@Composable
internal fun StorePriceTextV2(
    product: StoreProductSummary,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val colors = ThreadThemeV2.colors
    val mainStyle = if (large) {
        ThreadThemeV2.typography.sectionTitle
    } else {
        ThreadThemeV2.typography.rowTitle
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s1),
    ) {
        val label = product.priceLabel()
        if (label == null) {
            Text(
                text = "价格未提供",
                style = ThreadThemeV2.typography.meta,
                color = colors.inkMuted,
            )
        } else {
            Text(
                text = label,
                style = mainStyle,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (label.isBareNumber()) {
                Text(
                    text = "LDC",
                    style = ThreadThemeV2.typography.micro,
                    color = colors.accent,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            product.originalPriceLabel()?.let { original ->
                Text(
                    text = original,
                    style = ThreadThemeV2.typography.micro,
                    color = colors.inkMuted,
                    textDecoration = TextDecoration.LineThrough,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

/** `"99"` / `"99.00"` 之类；带单位或带文字的字符串不再补单位。 */
private fun String.isBareNumber(): Boolean =
    isNotEmpty() && all { it.isDigit() || it == '.' || it == ',' }
