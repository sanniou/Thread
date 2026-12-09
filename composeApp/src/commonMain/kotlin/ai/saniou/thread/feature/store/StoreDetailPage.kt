package ai.saniou.thread.feature.store

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.source.StoreProductDetail
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val StoreDetailPageTag: String = "thread-store-product"

/**
 * 商品详情：图片、服务端原文价格、库存/销量/分类/类型/卖家、描述，以及
 * 「打开支付页」。
 *
 * 支付结论永远可见：地址不在 `credit.linux.do` 上时按钮**什么都不打开**并说明原因；
 * 服务端没有外链（`200 + success:false`）时显示它的原文；服务端明确说不可购买时
 * 根本不渲染按钮。
 */
@Composable
fun StoreDetailPage(
    state: StoreDetailState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onBuy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(StoreDetailPageTag),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadPaneHeader(
                title = state.detail?.summary?.name ?: "商品",
                onBack = onBack,
                backContentDescription = "返回",
                showDivider = true,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.phase) {
                    StoreDetailPhase.Loading -> Column(
                        modifier = Modifier.fillMaxSize().padding(spacing.s6),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ThreadSpinner(size = 22.dp)
                        Spacer(Modifier.height(spacing.s3))
                        Text(
                            text = "正在读取商品…",
                            style = ThreadTheme.typography.meta,
                            color = colors.inkMuted,
                        )
                    }

                    StoreDetailPhase.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReason.NoContent,
                        title = "该来源没有商城",
                        body = state.error ?: StoreUnsupportedReason,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    StoreDetailPhase.Error -> ThreadErrorState(
                        title = "读取商品失败",
                        message = state.error,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    StoreDetailPhase.Ready -> StoreDetailContent(
                        state = state,
                        onBuy = onBuy,
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreDetailContent(
    state: StoreDetailState,
    onBuy: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val detail = state.detail ?: return
    val product = detail.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s7),
    ) {
        val imageUrl = product.imageUrl
        if (!imageUrl.isNullOrBlank()) {
            item(key = "image") {
                ThreadImage(
                    url = imageUrl,
                    contentDescription = product.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .background(colors.surfaceSunken),
                )
            }
        }
        item(key = "header") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Text(
                    text = product.name,
                    style = ThreadTheme.typography.threadTitle,
                    color = colors.ink,
                )
                StorePriceText(product = product, large = true)
                StoreDetailTags(detail = detail)
            }
        }
        if (product.description.isNotBlank()) {
            item(key = "description") {
                Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s5)) {
                    ThreadDivider()
                    Spacer(Modifier.height(spacing.s4))
                    ThreadRichBody(
                        source = product.description,
                        style = ThreadTheme.typography.postBody,
                        color = colors.inkSecondary,
                    )
                    Spacer(Modifier.height(spacing.s4))
                }
            }
        }
        item(key = "purchase") {
            StorePurchaseSection(state = state, detail = detail, onBuy = onBuy)
        }
    }
}

@Composable
private fun StoreDetailTags(detail: StoreProductDetail) {
    val product = detail.summary
    val colors = ThreadTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        val stock = product.stock
        if (stock != null && stock <= 0) {
            ThreadBadge(text = "缺货", tone = ThreadBadgeTone.Warn)
        }
        product.categoryName?.let { ThreadTag(text = it) }
        product.productType?.let { ThreadTag(text = productTypeLabel(it)) }
        product.sellerName?.let { ThreadTag(text = it) }
        product.soldLabel()?.let {
            Text(
                text = it,
                style = ThreadTheme.typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun StorePurchaseSection(
    state: StoreDetailState,
    detail: StoreProductDetail,
    onBuy: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val canPurchase = detail.canPurchase
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        when (canPurchase) {
            // 服务端明确说不可购买：不渲染一个点了只会失败的按钮。
            false -> Text(
                text = StoreCannotPurchaseReason,
                style = ThreadTheme.typography.uiBody,
                color = colors.warn,
            )

            true, null -> {
                ThreadButton(
                    onClick = onBuy,
                    text = "打开支付页",
                    enabled = !state.buying,
                    loading = state.buying,
                    size = ThreadButtonSize.Large,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (canPurchase == null) {
                    Text(
                        text = "服务端没有报告能否购买；这个按钮只打开它给的支付页。",
                        style = ThreadTheme.typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }
        }
        if (canPurchase != false) {
            Text(
                text = "支付页由商城提供，只在 https://credit.linux.do 上打开；" +
                    "本客户端不代为下单，价格与库存以商城为准。",
                style = ThreadTheme.typography.micro,
                color = colors.inkMuted,
            )
        }
        state.notice?.let { notice ->
            Text(
                text = notice,
                style = ThreadTheme.typography.uiBody,
                color = if (state.noticeIsError) colors.danger else colors.ok,
            )
        }
    }
}

/** 商品类型只翻译站点自己的枚举；未知值原样显示，不猜。 */
internal fun productTypeLabel(raw: String): String = when (raw.trim().lowercase()) {
    "cdk" -> "CDK 兑换"
    "normal" -> "实体/普通"
    "link" -> "外链"
    "store" -> "小店"
    else -> raw
}
