package ai.saniou.thread.feature.app

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchStrings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The session gate on the entry bus.
 *
 * The controller is a buffered channel, so "not ready yet" must *delay* entries,
 * not drop them: a launch argument that arrives before the account store finished
 * loading has to be applied once the session is known.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchEntryHostTest {

    @Test
    fun anEntryArrivingBeforeTheSessionIsReadyIsHeldAndAppliedAfterwards() =
        runComposeUiTest {
            val controller = AppEntryController()
            val actions = mutableListOf<WorkbenchAction>()
            var ready by mutableStateOf(false)

            setContent {
                WorkbenchEntryHost(
                    controller = controller,
                    contentLinks = UnresolvableContentLinks,
                    strings = WorkbenchStrings.Default,
                    sessionReady = ready,
                    onDispatch = { actions += it },
                    onOpenExternal = {},
                    onUnsupported = {},
                )
            }
            waitForIdle()

            controller.open("thread://inbox")
            waitForIdle()
            assertTrue(actions.isEmpty(), "an entry must not be applied before the session is ready")

            ready = true
            waitForIdle()

            assertEquals(1, actions.size, "$actions")
            val link = actions.single() as WorkbenchAction.DeepLink
            assertEquals(WorkbenchRoutes.root(WorkbenchDestination.Inbox).key, link.route.key)
            assertEquals(WorkbenchDestination.Inbox, link.destination)
            assertTrue(link.replaceStack)
        }

    @Test
    fun anEntryIsAppliedExactlyOnceEvenAfterTheGateFlipsBackAndForth() =
        runComposeUiTest {
            val controller = AppEntryController()
            val actions = mutableListOf<WorkbenchAction>()
            var ready by mutableStateOf(true)

            setContent {
                WorkbenchEntryHost(
                    controller = controller,
                    contentLinks = UnresolvableContentLinks,
                    strings = WorkbenchStrings.Default,
                    sessionReady = ready,
                    onDispatch = { actions += it },
                    onOpenExternal = {},
                    onUnsupported = {},
                )
            }
            waitForIdle()

            controller.open("thread://library")
            waitForIdle()
            ready = false
            waitForIdle()
            ready = true
            waitForIdle()

            assertEquals(1, actions.size, "the same entry must not be replayed: $actions")
        }

    @Test
    fun aBrowserEntryOpensTheBrowserRoute() = runComposeUiTest {
        val controller = AppEntryController()
        val actions = mutableListOf<WorkbenchAction>()

        setContent {
            WorkbenchEntryHost(
                controller = controller,
                contentLinks = UnresolvableContentLinks,
                strings = WorkbenchStrings.Default,
                sessionReady = true,
                onDispatch = { actions += it },
                onOpenExternal = {},
                onUnsupported = {},
            )
        }
        waitForIdle()

        controller.open("thread://browser?url=https%3A%2F%2Fforum.example%2Ft%2F1")
        waitForIdle()

        val route = (actions.single() as WorkbenchAction.OpenRoute).route
        assertEquals(WorkbenchRoutes.Browser, route.name)
        assertEquals("https://forum.example/t/1", route.arguments[WorkbenchRoutes.URL_ARG])
    }

    @Test
    fun anUnsupportedEntryReportsItsReasonInsteadOfSilentlyDoingNothing() = runComposeUiTest {
        val controller = AppEntryController()
        val messages = mutableListOf<String>()

        setContent {
            WorkbenchEntryHost(
                controller = controller,
                contentLinks = UnresolvableContentLinks,
                strings = WorkbenchStrings.Default,
                sessionReady = true,
                onDispatch = {},
                onOpenExternal = {},
                onUnsupported = { messages += it },
            )
        }
        waitForIdle()

        controller.open("thread://channel/tieba")
        waitForIdle()

        assertEquals(1, messages.size)
        assertTrue(messages.single().contains(WorkbenchStrings.Default.entryUnsupported))
    }

    @Test
    fun anExternalLinkGoesToThePolicyPortNotStraightToTheOs() = runComposeUiTest {
        val controller = AppEntryController()
        val external = mutableListOf<String>()

        setContent {
            WorkbenchEntryHost(
                controller = controller,
                contentLinks = UnresolvableContentLinks,
                strings = WorkbenchStrings.Default,
                sessionReady = true,
                onDispatch = {},
                onOpenExternal = { external += it },
                onUnsupported = {},
            )
        }
        waitForIdle()

        controller.open("https://example.com/unrelated")
        waitForIdle()

        assertEquals(listOf("https://example.com/unrelated"), external)
    }
}

/** Resolves nothing: every http(s) URL is external, which is the branch under test. */
private object UnresolvableContentLinks : ContentLinkRepository {
    override suspend fun resolveUrl(url: String): LinkResolution = LinkResolution.External(url)

    override suspend fun resolveReference(
        reference: ai.saniou.thread.domain.model.content.ContentReference,
    ): LinkResolution = LinkResolution.External("https://example.com/")
}
