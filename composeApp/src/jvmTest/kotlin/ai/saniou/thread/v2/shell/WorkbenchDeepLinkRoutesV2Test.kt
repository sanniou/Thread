package ai.saniou.thread.v2.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The routes added in 1.19: channel, topic-hub, user, search, compose and the
 * in-app browser. Each one either parses to a real route with the right arguments
 * or reports *why* it cannot — never a guessed id.
 */
class WorkbenchDeepLinkRoutesV2Test {

    private fun navigate(url: String): WorkbenchEntryIntentV2.Navigate =
        assertIs<WorkbenchEntryIntentV2.Navigate>(WorkbenchDeepLinkV2.parse(url))

    @Test
    fun aChannelLinkNeedsBothASourceAndAChannel() {
        val channel = navigate("thread://channel/tieba/42")
        assertEquals(WorkbenchDestination.Channels, channel.destination)
        assertEquals(WorkbenchRoutes.Channel, channel.route.name)
        assertEquals("tieba", channel.route.arguments["source"])
        assertEquals("42", channel.route.arguments["channel"])
        assertEquals("tieba", channel.sourceId)
    }

    @Test
    fun aChannelLinkMissingAnIdIsReportedInsteadOfGuessed() {
        assertIs<WorkbenchEntryIntentV2.Unsupported>(WorkbenchDeepLinkV2.parse("thread://channel/tieba"))
        assertIs<WorkbenchEntryIntentV2.Unsupported>(WorkbenchDeepLinkV2.parse("thread://channel"))
    }

    @Test
    fun aTopicHubLinkCarriesSourceAndTopic() {
        val hub = navigate("thread://topic-hub/nmb/7")
        assertEquals(WorkbenchRoutes.TopicHub, hub.route.name)
        assertEquals("nmb", hub.route.arguments["source"])
        assertEquals("7", hub.route.arguments["topic"])
        assertIs<WorkbenchEntryIntentV2.Unsupported>(WorkbenchDeepLinkV2.parse("thread://topic-hub/nmb"))
    }

    @Test
    fun aUserLinkCarriesSourceAndUserId() {
        val user = navigate("thread://user/tieba/99")
        assertEquals(WorkbenchRoutes.User, user.route.name)
        assertEquals("tieba", user.route.arguments["source"])
        assertEquals("99", user.route.arguments["user"])
        assertIs<WorkbenchEntryIntentV2.Unsupported>(WorkbenchDeepLinkV2.parse("thread://user/tieba"))
    }

    @Test
    fun aSearchLinkTakesItsQueryFromTheQueryStringSoSlashesSurvive() {
        val search = navigate("thread://search?q=a%2Fb%20c")
        assertEquals(WorkbenchRoutes.Search, search.route.name)
        assertEquals("a/b c", search.route.arguments["q"])
    }

    @Test
    fun aSearchLinkWithoutAQueryOpensTheEmptySearchSurface() {
        val search = navigate("thread://search")
        assertEquals(WorkbenchRoutes.Search, search.route.name)
        assertNull(search.route.arguments["q"])
    }

    @Test
    fun aComposeLinkOptionallyPreselectsAChannel() {
        val plain = navigate("thread://compose")
        assertEquals(WorkbenchRoutes.Compose, plain.route.name)
        assertNull(plain.route.arguments["channel"])

        val channel = navigate("thread://compose/12")
        assertEquals("12", channel.route.arguments["channel"])
    }

    @Test
    fun aBrowserLinkNeedsAValidHttpAddress() {
        val browser = assertIs<WorkbenchEntryIntentV2.OpenInBrowser>(
            WorkbenchDeepLinkV2.parse("thread://browser?url=https%3A%2F%2Fforum.example%2Ft%2F1"),
        )
        assertEquals("https://forum.example/t/1", browser.url)
    }

    @Test
    fun aBrowserLinkWithANonHttpAddressIsReported() {
        // A browser link must never smuggle in a javascript:/file: URL.
        listOf(
            "thread://browser?url=javascript%3Aalert(1)",
            "thread://browser?url=file%3A%2F%2F%2Fetc%2Fpasswd",
            "thread://browser",
            "thread://browser?url=",
        ).forEach { url ->
            assertIs<WorkbenchEntryIntentV2.Unsupported>(
                WorkbenchDeepLinkV2.parse(url),
                "$url must be refused",
            )
        }
    }

    @Test
    fun anOrdinaryHttpLinkStillResolvesThroughTheRepositoryNotTheBrowserRoute() {
        // The distinction that matters: only `thread://browser?url=` opens the
        // in-app browser directly. A plain https link is content resolution.
        val intent = WorkbenchDeepLinkV2.parse("https://forum.example/t/1")
        assertIs<WorkbenchEntryIntentV2.Resolve>(intent)
    }

    @Test
    fun theBrowserRouteRoundTripsThroughTheNavCodec() {
        val route = WorkbenchRoutes.browser("https://forum.example/t/1")
        val encoded = WorkbenchNavCodecV2.encode(
            WorkbenchNavState().let { state ->
                state.withStack(
                    WorkbenchDestination.Home,
                    listOf(WorkbenchRoutes.root(WorkbenchDestination.Home), route),
                )
            },
        )
        val restored = WorkbenchNavCodecV2.decode(encoded)
        assertEquals(route.key, restored.topRoute.key)
        assertEquals("https://forum.example/t/1", restored.topRoute.arguments[WorkbenchRoutes.URL_ARG])
    }

    @Test
    fun aCorruptedBrowserRouteIsNotRestored() {
        // A persisted `javascript:` address must not come back as a live page: the
        // codec drops the entry, so the stack stops at the destination root.
        val encoded = """{"version":1,"destination":"home","stacks":{"home":[
            {"name":"home"},{"name":"browser","arguments":{"url":"javascript:alert(1)"}}]}}"""
        val restored = WorkbenchNavCodecV2.decode(encoded)
        assertEquals(WorkbenchRoutes.Home, restored.topRoute.name)
    }
}
