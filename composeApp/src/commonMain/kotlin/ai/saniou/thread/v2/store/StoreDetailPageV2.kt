package ai.saniou.thread.v2.store

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPaneHeader
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

const val StoreDetailPageTagV2: String = "v2-store-product"

/**
 * 商品详情：图片、服务端原文价格、库存/销量/分类/类型/卖家、描述，以及
 * 「打开支付页」。
 *
 * 支付结论永远可见：地址不在 `credit.linux.do` 上时按钮**什么都不打开**并说明原因；
 * 服务端没有外链（`200 + success:false`）时显示它的原文；服务端明确说不可购买时
 * 根本不渲染按钮。
 */
@Composable
fun StoreDetailPageV2(
    state: StoreDetailStateV2,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onBuy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(StoreDetailPageTagV2),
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
                    StoreDetailPhaseV2.Loading -> Column(
                        modifier = Modifier.fillMaxSize().padding(spacing.s6),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ThreadSpinner(size = 22.dp)
                        Spacer(Modifier.height(spacing.s3))
                        Text(
                            text = "正在读取商品…",
                            style = ThreadThemeV2.typography.meta,
                            color = colors.inkMuted,
                        )
                    }

                    StoreDetailPhaseV2.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "该来源没有商城",
                        body = state.error ?: StoreUnsupportedReasonV2,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    StoreDetailPhaseV2.Error -> ThreadErrorState(
                        title = "读取商品失败",
                        message = state.error,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    StoreDetailPhaseV2.Ready -> StoreDetailContentV2(
                        state = state,
                        onBuy = onBuy,
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreDetailContentV2(
    state: StoreDetailStateV2,
    onBuy: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val detail = state.detail ?: return
    val product = detail.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s7),
    ) {
        val imageUrl = product.imageUrl
        if (!imageUrl.isNullOrBlank()) {
            item(key = "image") {
                ThreadImageV2(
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
                    style = ThreadThemeV2.typography.threadTitle,
                    color = colors.ink,
                )
                StorePriceTextV2(product = product, large = true)
                StoreDetailTagsV2(detail = detail)
            }
        }
        if (product.description.isNotBlank()) {
            item(key = "description") {
                Column(Modifier.fillMaxWidth().padding(horizontal = spacing.s5)) {
                    ThreadDivider()
                    Spacer(Modifier.height(spacing.s4))
                    ThreadRichBodyV2(
                        source = product.description,
                        style = ThreadThemeV2.typography.postBody,
                        color = colors.inkSecondary,
                    )
                    Spacer(Modifier.height(spacing.s4))
                }
            }
        }
        item(key = "purchase") {
            StorePurchaseSectionV2(state = state, detail = detail, onBuy = onBuy)
        }
    }
}

@Composable
private fun StoreDetailTagsV2(detail: StoreProductDetail) {
    val product = detail.summary
    val colors = ThreadThemeV2.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        val stock = product.stock
        if (stock != null && stock <= 0) {
            ThreadBadge(text = "缺货", tone = ThreadBadgeTone.Warn)
        }
        product.categoryName?.let { ThreadTag(text = it) }
        product.productType?.let { ThreadTag(text = productTypeLabelV2(it)) }
        product.sellerName?.let { ThreadTag(text = it) }
        product.soldLabel()?.let {
            Text(
                text = it,
                style = ThreadThemeV2.typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun StorePurchaseSectionV2(
    state: StoreDetailStateV2,
    detail: StoreProductDetail,
    onBuy: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val canPurchase = detail.canPurchase
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        when (canPurchase) {
            // 服务端明确说不可购买：不渲染一个点了只会失败的按钮。
            false -> Text(
                text = StoreCannotPurchaseReasonV2,
                style = ThreadThemeV2.typography.uiBody,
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
                        style = ThreadThemeV2.typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }
        }
        if (canPurchase != false) {
            Text(
                text = "支付页由商城提供，只在 https://credit.linux.do 上打开；" +
                    "本客户端不代为下单，价格与库存以商城为准。",
                style = ThreadThemeV2.typography.micro,
                color = colors.inkMuted,
            )
        }
        state.notice?.let { notice ->
            Text(
                text = notice,
                style = ThreadThemeV2.typography.uiBody,
                color = if (state.noticeIsError) colors.danger else colors.ok,
            )
        }
    }
}

/** 商品类型只翻译站点自己的枚举；未知值原样显示，不猜。 */
internal fun productTypeLabelV2(raw: String): String = when (raw.trim().lowercase()) {
    "cdk" -> "CDK 兑换"
    "normal" -> "实体/普通"
    "link" -> "外链"
    "store" -> "小店"
    else -> raw
}
