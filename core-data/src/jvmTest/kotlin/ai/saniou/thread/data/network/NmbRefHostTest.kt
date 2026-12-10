package ai.saniou.thread.data.network

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The ref-host setting is independent: a blank value keeps the host the client always used,
 * a pinned value only changes reference HTML fetches, and the route stays a real query URL.
 */
class NmbRefHostTest {

    @Test
    fun aBlankSettingKeepsTheDefaultHost() {
        assertEquals(NMB_REF_DEFAULT_HOST, nmbRefBaseOrDefault(null))
        assertEquals(NMB_REF_DEFAULT_HOST, nmbRefBaseOrDefault("   "))
    }

    @Test
    fun aPinnedHostIsTrimmedAndKeepsNoTrailingSlash() {
        assertEquals("https://ref-pin.test", nmbRefBaseOrDefault(" https://ref-pin.test/ "))
    }
}
