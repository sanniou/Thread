package ai.saniou.thread.feature.channels

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 分享 forum: the canonical board URL and the port that hands it to the platform.
 *
 * The URL rules are asserted per source *family*, because the two families address a board
 * differently and a Tieba `kw` must never be pasted onto a Discourse host (or the reverse).
 */
class ChannelShareTest {

    private val tiebaSource = ChannelSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
    )
    private val tiebaChannels = listOf(
        ChannelItem(id = "42", name = "孙吧", groupId = "g", groupName = "关注", topicCount = 3),
    )
    private val discourseSource = ChannelSource(
        id = "linuxdo",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        publicBaseUrl = "https://linux.do/",
    )
    private val discourseChannels = listOf(
        ChannelItem(
            id = "12",
            name = "开发调优",
            groupId = "g",
            groupName = "Discourse",
            slug = "dev",
            topicCount = 8,
        ),
    )

    private fun tiebaState() = ChannelState(
        sources = listOf(tiebaSource),
        selectedSourceId = "tieba",
        groups = tiebaChannels.toChannelGroups(),
        selectedChannelId = "42",
    )

    private fun discourseState() = ChannelState(
        sources = listOf(discourseSource),
        selectedSourceId = "linuxdo",
        groups = discourseChannels.toChannelGroups(),
        selectedChannelId = "12",
    )

    // ---- URL derivation -------------------------------------------------------------------

    @Test
    fun tiebaAddressesABoardByItsForumName() {
        assertEquals(
            "https://tieba.baidu.com/f?kw=%E5%AD%99%E5%90%A7",
            channelShareUrl(
                family = ThreadSourceV2.Tieba,
                channelId = "42",
                channelName = "孙吧",
                slug = null,
                publicBaseUrl = "",
            ),
        )
    }

    @Test
    fun tiebaEncodesReservedCharactersInTheForumName() {
        assertEquals(
            "https://tieba.baidu.com/f?kw=a%20b%2Fc%3Fd%26e",
            channelShareUrl(
                family = ThreadSourceV2.Tieba,
                channelId = "1",
                channelName = "a b/c?d&e",
                slug = null,
                publicBaseUrl = "",
            ),
        )
    }

    @Test
    fun discourseAddressesACategoryByItsDeclaredSlugAndBase() {
        assertEquals(
            "https://linux.do/c/dev/12",
            channelShareUrl(
                family = ThreadSourceV2.Discourse,
                channelId = "12",
                channelName = "开发调优",
                slug = "dev",
                publicBaseUrl = "https://linux.do/",
            ),
        )
    }

    @Test
    fun aDiscourseBoardWithATiebaLookingNameStillUsesTheCategoryPath() {
        val url = channelShareUrl(
            family = ThreadSourceV2.Discourse,
            channelId = "12",
            channelName = "孙吧",
            slug = "dev",
            publicBaseUrl = "https://linux.do",
        )
        assertEquals("https://linux.do/c/dev/12", url)
        assertTrue("kw=" !in url.orEmpty())
    }

    @Test
    fun aBoardWithoutTheDeclaredPiecesHasNoUrl() {
        // Discourse needs the declared base and slug; a missing piece is “no link”, not a guess.
        assertNull(
            channelShareUrl(
                family = ThreadSourceV2.Discourse,
                channelId = "12",
                channelName = "开发调优",
                slug = null,
                publicBaseUrl = "https://linux.do",
            ),
        )
        assertNull(
            channelShareUrl(
                family = ThreadSourceV2.Discourse,
                channelId = "12",
                channelName = "开发调优",
                slug = "dev",
                publicBaseUrl = " ",
            ),
        )
        // Tieba needs the forum name.
        assertNull(
            channelShareUrl(
                family = ThreadSourceV2.Tieba,
                channelId = "42",
                channelName = " ",
                slug = null,
                publicBaseUrl = "",
            ),
        )
        // A source that declares no public web root has no board URL at all.
        assertNull(
            channelShareUrl(
                family = ThreadSourceV2.Nmbxd,
                channelId = "2",
                channelName = "技术版",
                slug = "tech",
                publicBaseUrl = "https://nmb.test",
            ),
        )
    }

    @Test
    fun theStateDerivesTheSelectedBoardsShareUrlFromItsSource() {
        assertEquals(
            "https://tieba.baidu.com/f?kw=%E5%AD%99%E5%90%A7",
            tiebaState().selectedChannelShareUrl,
        )
        assertEquals("https://linux.do/c/dev/12", discourseState().selectedChannelShareUrl)
        assertNull(
            ChannelState(
                sources = listOf(tiebaSource.copy(accent = ThreadSourceV2.Nmbxd)),
                selectedSourceId = "tieba",
                groups = tiebaChannels.toChannelGroups(),
                selectedChannelId = "42",
            ).selectedChannelShareUrl,
        )
    }

    // ---- reducer --------------------------------------------------------------------------

    @Test
    fun sharingTheSelectedBoardEmitsItsCanonicalLink() {
        val reduction = ChannelReducer.reduce(
            tiebaState(),
            ChannelEvent.ShareChannel("42"),
        )

        assertEquals(
            listOf<ChannelEffect>(
                ChannelEffect.ShareChannel(
                    title = "孙吧",
                    link = "https://tieba.baidu.com/f?kw=%E5%AD%99%E5%90%A7",
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun aBoardTheSourceCannotAddressNeverReachesTheSharePort() {
        val reduction = ChannelReducer.reduce(
            ChannelState(
                sources = listOf(tiebaSource.copy(accent = ThreadSourceV2.Nmbxd)),
                selectedSourceId = "tieba",
                groups = tiebaChannels.toChannelGroups(),
                selectedChannelId = "42",
            ),
            ChannelEvent.ShareChannel("42"),
        )

        assertEquals(emptyList(), reduction.effects)
    }

    // ---- store: the refusal is rendered ---------------------------------------------------

    @Test
    fun theStoreReportsWhatThePlatformAnswered() = runTest {
        val dependencies = FakeChannelDependencies(
            channels = tiebaChannels,
            topicPages = emptyMap(),
            source = tiebaSource,
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("42"))
        advanceUntilIdle()

        store.dispatch(ChannelEvent.ShareChannel("42"))
        advanceUntilIdle()
        assertEquals(
            listOf(
                "孙吧" to "https://tieba.baidu.com/f?kw=%E5%AD%99%E5%90%A7",
            ),
            dependencies.shares,
        )
        assertEquals("已分享", store.state.value.bannerMessage)

        dependencies.shareResult =
            Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        store.dispatch(ChannelEvent.ShareChannel("42"))
        advanceUntilIdle()
        assertEquals(
            "分享失败：当前宿主没有接入分享",
            store.state.value.bannerMessage,
        )
        store.stop()
    }
}
