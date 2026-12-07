package ai.saniou.thread.data.source.store

import ai.saniou.thread.data.source.discourse.discourseCapabilitiesFor
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 商城入口的第一道门：这个 source 到底是不是商城所属的论坛。
 *
 * 纯 host 规则，所以可以穷举恶意形状。为什么不是后缀匹配：`linux.do.evil.com` 与
 * `evil-linux.do` 都以 `linux.do` 结尾，但都不是那个站；为什么拒绝 `@`：
 * `https://linux.do@evil.com/` 的真实 host 是 `evil.com`。
 */
class StoreEndpointsTest {

    @Test
    fun theOwnForumIsRecognised() {
        assertTrue(isLinuxDoForumBase("https://linux.do/"))
        assertTrue(isLinuxDoForumBase("https://linux.do"))
        assertTrue(isLinuxDoForumBase("  HTTPS://LINUX.DO/  "))
        // 默认端口写在地址里也不算另一个站点。
        assertTrue(isLinuxDoForumBase("https://linux.do:443/"))
        assertTrue(isLinuxDoForumBase("http://linux.do:80/"))
    }

    @Test
    fun aLookalikeHostIsRejected() {
        assertFalse(isLinuxDoForumBase("https://linux.do.evil.com/"))
        assertFalse(isLinuxDoForumBase("https://evil-linux.do/"))
        assertFalse(isLinuxDoForumBase("https://sub.linux.do/"))
        // userinfo: 真实 host 才是 `@` 后面的部分。
        assertFalse(isLinuxDoForumBase("https://linux.do@evil.com/"))
        // 非默认端口：一个在 8443 上冒充的站点不是它。
        assertFalse(isLinuxDoForumBase("https://linux.do:8443/"))
    }

    @Test
    fun anotherForumOrAnEmptyUrlIsRejected() {
        assertFalse(isLinuxDoForumBase("https://idcflare.com/"))
        assertFalse(isLinuxDoForumBase("https://forum.example/"))
        assertFalse(isLinuxDoForumBase(""))
        assertFalse(isLinuxDoForumBase(null))
        assertFalse(isLinuxDoForumBase("linux.do"))
        assertFalse(isLinuxDoForumBase("ftp://linux.do/"))
    }

    /**
     * 能力位跟着实例走：商城只属于 linux.do，别的 Discourse 站点不声明能力，
     * 于是 conformance 也不要求它们注册连接器。
     */
    @Test
    fun onlyTheOwnForumAdvertisesTheStoreCapability() {
        assertTrue(discourseCapabilitiesFor("https://linux.do/").supportsStore)
        assertFalse(discourseCapabilitiesFor("https://forum.example/").supportsStore)
        assertFalse(discourseCapabilitiesFor(null).supportsStore)
        // 其余 Discourse 能力不受影响。
        assertTrue(discourseCapabilitiesFor("https://forum.example/").supportsSearch)
    }
}
