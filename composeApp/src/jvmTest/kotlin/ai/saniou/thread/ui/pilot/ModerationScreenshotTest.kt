package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.profile.PendingPost
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant
import kotlinx.coroutines.flow.flowOf

/**
 * The E8d screenshot `design-moderation.png`: the real 举报与审核 section on the real settings
 * page, plus the same page for a source that cannot serve a queue.
 *
 * Both panels mount the production `ThreadSettingsPage`; only the moderation port is a fake, so
 * the section appears exactly as its gate allows. The rows carry the payload's own kind and
 * time, and the panel's own copy states that 撤回 is the only write the API has — there is no
 * 已处理 tab to photograph because no connector can fill one.
 */
private val E8D_EPOCH: Instant = Instant.fromEpochMilliseconds(1_700_000_000_000)

@OptIn(ExperimentalTestApi::class)
class ModerationScreenshotTest {

    @Test
    fun moderationQueueAndItsAbsence() {
        val (queue, queueGutter) = shootQueue()
        val (absent, _) = shootAbsent()
        // Trimmed to the painted content and stitched opaque: the raw capture carried ~450
        // transparent rows per panel, which read as dead gutters in the report.
        val combined = stitchPanels(queue, absent, gutterColor = queueGutter)
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-moderation.png"))
        assertTrue(combined.height > queue.height, "both panels must be stitched")
        combined.assertNoDefectBands("design-moderation.png")
    }

    private fun shootQueue(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 780) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e8d-moderation-root"),
                    ) {
                        ThreadSettingsPage(dependencies = settings(moderationSupport()))
                    }
                }
            }
            waitForIdle()
            onNodeWithText("举报与审核").performClick()
            waitForIdle()
            onNodeWithTag("thread-settings-moderation").assertExists()
            image = onNodeWithTag("e8d-moderation-root").captureToImage().toAwtImage()
        }
        return image to gutter
    }

    private fun shootAbsent(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 780) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e8d-moderation-absent"),
                    ) {
                        ThreadSettingsPage(dependencies = settings(null))
                    }
                }
            }
            waitForIdle()
            onNodeWithText("账号").assertExists()
            image = onNodeWithTag("e8d-moderation-absent").captureToImage().toAwtImage()
        }
        return image to gutter
    }

    private fun moderationSupport() = ThreadModerationSupport(
        sourceId = "discourse",
        username = "jichang.yu",
        staffLabel = "版主",
        load = { Result.success(E8D_ROWS) },
        withdraw = { Result.success(Unit) },
    )

    private fun settings(moderation: ThreadModerationSupport?) = ThreadSettingsDependencies(
        appearanceRepository = E8dAppearance,
        settingsRepository = E8dSettings,
        accountRepository = E8dAccounts,
        moderation = moderation,
    )

    private companion object {
        val E8D_ROWS = listOf(
            PendingPost(
                id = "7001",
                excerpt = "加群领福利，私聊我。广告与拉人内容，请勿轻信。",
                title = "违规内容：广告信息过多",
                topicId = null,
                timeLabel = "2 小时前",
            ),
            PendingPost(
                id = "7002",
                excerpt = "这段回复里包含未经允许的外部联系方式，等待审核。",
                title = "违规内容：人肉收集",
                topicId = "91",
                timeLabel = "1 天前",
            ),
        )
    }
}

private object E8dAppearance : AppearanceRepository {
    private val state = MutableStateFlow(AppearancePreferences())
    override fun observe(): Flow<AppearancePreferences> = state
    override suspend fun save(preferences: AppearancePreferences) {
        state.value = preferences
    }

    override suspend fun reset() {
        state.value = AppearancePreferences()
    }
}

private object E8dSettings : SettingsRepository {
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) = Unit
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? = null
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> =
        flowOf(null)
}

private object E8dAccounts : AccountRepository {
    private val account = Account(
        id = "discourse-jichang",
        sourceId = "discourse",
        alias = "jichang.yu",
        value = "jichang.yu",
        uid = "42",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = E8D_EPOCH,
        createdAt = E8D_EPOCH,
    )

    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(listOf(account))
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(listOf(account))
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(account)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
