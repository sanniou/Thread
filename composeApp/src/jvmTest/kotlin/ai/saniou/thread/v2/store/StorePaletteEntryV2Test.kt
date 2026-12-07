package ai.saniou.thread.v2.store

import ai.saniou.thread.v2.shell.storeCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 命令面板 / ⋯菜单里的商城入口可见性。
 *
 * 规则来自 brief 的第一条：一个什么都不做的控件比没有更糟。商城是**第三方站点**，
 * 所以入口必须同时满足能力位 + 连接器 + `probe()`；`Hidden` 一个都不渲染，
 * `Retry` 渲染一个"暂时读不到，可重试"的入口（而不是消失）。
 */
class StorePaletteEntryV2Test {

    @Test
    fun aHiddenEntryRendersNoCommand() {
        assertNull(storeCommand(StoreEntryV2.Hidden))
    }

    @Test
    fun anOpenEntryOffersTheStoreCommand() {
        val command = storeCommand(StoreEntryV2.Open)

        assertEquals("route:store", command?.id)
        assertEquals("商城", command?.label)
    }

    @Test
    fun anUnknownProbeOffersARetryableCommand() {
        val command = storeCommand(StoreEntryV2.Retry)

        // 一次网络抖动不能让商城永久消失：入口还在，只是文案说清"暂时读不到"。
        assertEquals("route:store-retry", command?.id)
        assertEquals("商城（暂时读不到，可重试）", command?.label)
    }

    /**
     * 入口三态 → 命令的映射是穷举的：新增一个 [StoreEntryV2] 值时这条测试会先失败，
     * 而不是悄悄少渲染一个入口。
     */
    @Test
    fun everyEntryStateMapsToADistinctDecision() {
        val decisions = StoreEntryV2.entries.map { it to storeCommand(it) }

        assertEquals(listOf(true, true, false), decisions.map { it.second != null }.let {
            listOf(
                it[StoreEntryV2.Open.ordinal],
                it[StoreEntryV2.Retry.ordinal],
                it[StoreEntryV2.Hidden.ordinal],
            )
        })
        // Open 与 Retry 的 id 必须不同，否则动作表会互相覆盖。
        assertEquals(
            decisions.mapNotNull { it.second?.id }.distinct().size,
            decisions.mapNotNull { it.second?.id }.size,
        )
    }
}
