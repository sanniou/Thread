package ai.saniou.thread.feature.miniapp

import ai.saniou.thread.feature.shell.miniAppsCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 命令面板入口的可见性。
 *
 * 规则来自 brief 的第一条：一个什么都不做的控件比没有更糟。应用广场是来源自己的插件
 * 数据，所以入口必须跟着 `supportsMiniApps` 走 —— 没有广场的来源不该看到一个点开就报
 * "该来源没有应用广场"的命令。
 */
class MiniAppPaletteEntryTest {

    @Test
    fun aSourceWithoutTheCapabilityOffersNoEntry() {
        assertNull(miniAppsCommand(supported = false))
    }

    @Test
    fun aSourceWithTheCapabilityOffersThePlazaCommand() {
        val command = miniAppsCommand(supported = true)

        assertEquals("route:mini-apps", command?.id)
        assertEquals("应用广场", command?.label)
    }
}
