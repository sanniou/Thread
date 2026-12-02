package ai.saniou.thread

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.thread.app.AppPlatformServices
import ai.saniou.thread.app.AppShell
import ai.saniou.thread.app.AppShellServices
import ai.saniou.thread.app.AppShellState
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.operations.BuildProductCommandsUseCase
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.workspace.ValidateRestorableContentUseCase
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import org.kodein.di.bindProvider
import org.kodein.di.compose.withDI
import org.kodein.di.direct
import org.kodein.di.instance

// Mirrors ChannelPage.EMPTY_STATE_TAG (feature-forum internal seam).
private const val CHANNEL_EMPTY_STATE_TAG = "channel-empty-state"

/** Rendered shell coverage: the real navigation suite hosts the forum destination. */
@OptIn(ExperimentalTestApi::class)
class AppShellRenderedSmokeTest {

    @Test
    fun rendersTheWorkspaceNavigationAndTheForumDestination() = runComposeUiTest {
        val di = testAppDi {
            bindProvider<SourceRepository>(overrides = true) {
                PageTestSourceRepository(emptyList())
            }
        }
        val services = AppShellServices(
            platform = AppPlatformServices(
                attachmentPicker = null,
                appEntryController = AppEntryController(),
                shareService = null,
                userDataFileService = null,
                systemNotificationService = null,
                backgroundRefreshBridge = null,
            ),
            searchLocalContent = di.direct.instance<SearchLocalContentUseCase>(),
            validateRestorableContent = di.direct.instance<ValidateRestorableContentUseCase>(),
            buildProductCommands = di.direct.instance<BuildProductCommandsUseCase>(),
            executeProductAction = di.direct.instance<ExecuteProductActionUseCase>(),
            contentLinkRepository = di.direct.instance(),
        )
        setContent {
            withDI(di) {
                AppShell(
                    state = AppShellState(
                        session = WorkspaceSession(destination = WorkspaceDestination.FORUM),
                    ),
                    services = services,
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasTestTag(CHANNEL_EMPTY_STATE_TAG))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        onNodeWithTag(CHANNEL_EMPTY_STATE_TAG).assertIsDisplayed()
    }
}
