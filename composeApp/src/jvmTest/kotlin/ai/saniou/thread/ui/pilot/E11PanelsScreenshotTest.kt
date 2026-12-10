package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.library.ThreadLibraryPage
import ai.saniou.thread.ui.pages.library.ThreadLibraryTestTags
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * E11, panel group 3: the three settings panels that had no shot (通用 / 阅读 / 关于), the
 * shelf's two populated sections (阅读历史 rows, 草稿箱 drafts), and 山海 applied to the whole
 * workspace.
 *
 * The settings panels are stitched into one board with a deliberate 16px gutter: each is its
 * own window, and butting the plates together would read as one page that lost its header.
 * The library panels read the real stores — history rows carry loopback cover bytes, drafts
 * carry the composer's own autosaved payload — so a blank tile or an empty row would show.
 */
@OptIn(ExperimentalTestApi::class)
class E11PanelsScreenshotTest {

    @Test
    fun settingsGeneralReadingAbout() {
        val (general, canvas) = settingsPanel("通用", "e11-settings-general")
        val (reading, _) = settingsPanel("阅读", "e11-settings-reading")
        val (about, _) = settingsPanel("关于", "e11-settings-about")
        val board = stitchPanels(general, reading, about, gutterColor = canvas, panelGap = 16)
        assertTrue(board.height > general.height, "three panels must be stitched")
        writeE11Board(board, "design-settings-panels.png")
    }

    @Test
    fun libraryHistoryRows() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-history-root"),
                    ) {
                        ThreadLibraryPage(
                            dependencies = ai.saniou.thread.ui.pages.library.ThreadLibraryDependencies(
                                historyRepository = E11HistoryRepository(),
                                readLaterRepository = WorkspaceReadLaterRepository(),
                                postDraftRepository = WorkspaceDraftRepository(),
                                sourceLabel = { id -> if (id == "discourse") "Discourse" else null },
                                onOpen = {},
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadLibraryTestTags.Rail).assertExists()
            // Real rows, not the empty plate: a stored reply and four covered posts.
            onNodeWithText("一条回复记录").assertExists()
            onNodeWithText("有封面的帖子").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag("e11-history-root").captureToImage().toAwtImage()
        }
        val board = stitchPanels(image, gutterColor = gutter)
        writeE11Board(board, "design-library-history.png")
    }

    @Test
    fun libraryDrafts() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 620) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-drafts-root"),
                    ) {
                        ThreadLibraryPage(
                            dependencies = ai.saniou.thread.ui.pages.library.ThreadLibraryDependencies(
                                historyRepository = WorkspaceHistoryRepository(),
                                readLaterRepository = WorkspaceReadLaterRepository(),
                                postDraftRepository = E11DraftRepository(),
                                onResumeDraft = {},
                                onDeleteDraft = {},
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadLibraryTestTags.railRow("drafts")).performClick()
            waitForIdle()
            onNodeWithText("分享一个超棒的开源项目").assertExists()
            onNodeWithText("Arch Linux 一周体验").assertExists()
            // The unnamed draft falls back to its first body line, which is a real rule.
            onNodeWithText("回复：这套键盘布局我也在用，不过 esc 换到 caps lock 之后需要一点时间适应。")
                .assertExists()
            image = onNodeWithTag("e11-drafts-root").captureToImage().toAwtImage()
        }
        val board = stitchPanels(image, gutterColor = gutter)
        writeE11Board(board, "design-library-drafts.png")
    }

    @Test
    fun shanhaiThemeOnTheWorkspace() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1440, height = 1320) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Aurora, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-shanhai-root"),
                    ) {
                        WorkspaceTestHost(
                            channelDependencies = WorkspaceChannelDependencies(),
                            historyRepository = E11HistoryRepository(),
                            sourceRepository = E11SourceRepository(
                                recommended = e11RecommendedTopics(),
                            ),
                            mode = ThreadThemeMode.Aurora,
                            initialDestination = ThreadDestination.Home,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText("继续阅读").assertExists()
            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("未读").assertExists()
            onNodeWithText("快捷入口").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag("e11-shanhai-root").captureToImage().toAwtImage()
        }
        val board = stitchPanels(image, gutterColor = gutter)
        writeE11Board(board, "design-theme-shanhai.png")
    }

    private fun settingsPanel(section: String, tag: String): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 720) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag(tag),
                    ) {
                        ThreadSettingsPage(
                            dependencies = ThreadSettingsDependencies(
                                appearanceRepository = WorkspaceAppearanceRepository(),
                                settingsRepository = WorkspaceSettingsRepository(),
                                accountRepository = E11AccountRepository(accounts = emptyList()),
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            driveSettingsSection(section)
            waitForIdle()
            image = onNodeWithTag(tag).captureToImage().toAwtImage()
        }
        return image to gutter
    }

    private fun ComposeUiTest.driveSettingsSection(section: String) {
        // The nav row is the only exact match: panel titles carry a subtitle, not this label.
        onAllNodesWithText(section).onFirst().performClick()
    }
}
