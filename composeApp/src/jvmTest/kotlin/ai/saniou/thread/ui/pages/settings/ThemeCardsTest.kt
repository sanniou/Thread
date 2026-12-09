package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Settings ▸ 外观: four theme cards, each previewing the palette it actually selects.
 *
 * The art is generated from the theme tokens, so the assertion is not "a photo rendered"
 * but "the card is multi-colour and each card's pixels differ from its neighbours" — a
 * gradient placeholder that ignored the palette would fail that.
 */
@OptIn(ExperimentalTestApi::class)
class ThemeCardsTest {

    @Test
    fun fourCardsPaintDistinctTokenDerivedArt() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = settingsDependencies(FakeAppearance()))
            }
        }
        waitForIdle()

        listOf("跟随系统", "浅色", "深色", "山海").forEach { label ->
            onNodeWithText(label).assertExists()
        }

        val system = paletteOf(ThreadThemeMode.Paper, secondary = ThreadThemeMode.Graphite)
        val light = paletteOf(ThreadThemeMode.Paper)
        val dark = paletteOf(ThreadThemeMode.Graphite)
        val aurora = paletteOf(ThreadThemeMode.Aurora)
        listOf(system, light, dark, aurora).forEach { colors ->
            assertTrue(colors.size > 8, "theme art is nearly flat: $colors")
        }
        assertTrue(light != dark, "浅色 and 深色 previews must not paint the same colours")
        assertTrue(dark != aurora, "深色 and 山海 previews must not paint the same colours")
    }

    @Test
    fun clickingACardWritesTheMatchingThemeMode() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val appearance = FakeAppearance()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = settingsDependencies(appearance))
            }
        }
        waitForIdle()

        onNodeWithText("深色").performClick()
        waitForIdle()
        assertEquals(ThemeMode.DARK, appearance.state.value.themeMode)

        onNodeWithText("山海").performClick()
        waitForIdle()
        assertEquals(ThemeMode.AMOLED, appearance.state.value.themeMode)
    }

    /** The distinct ARGB values of one preview card, sampled through the real Canvas. */
    private fun paletteOf(primary: ThreadThemeMode, secondary: ThreadThemeMode? = null): Set<Int> {
        val colors = mutableSetOf<Int>()
        runDesktopComposeUiTest(width = 160, height = 100) {
            setContent {
                ThreadTheme(mode = primary, reducedMotion = true) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().testTag("art"),
                    ) {
                        ThemePreviewArt(
                            primary = primary,
                            secondary = secondary,
                            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            waitForIdle()
            val pixels = onNodeWithTag("art").captureToImage().toPixelMap()
            for (y in 0 until pixels.height step 3) {
                for (x in 0 until pixels.width step 3) colors += pixels[x, y].toArgb()
            }
        }
        return colors
    }

    private fun settingsDependencies(appearance: AppearanceRepository) = ThreadSettingsDependencies(
        appearanceRepository = appearance,
        settingsRepository = NoopSettings(),
        accountRepository = NoopAccounts(),
    )

    private class FakeAppearance : AppearanceRepository {
        val state = MutableStateFlow(AppearancePreferences())
        override fun observe(): Flow<AppearancePreferences> = state
        override suspend fun save(preferences: AppearancePreferences) {
            state.value = preferences
        }

        override suspend fun reset() {
            state.value = AppearancePreferences()
        }
    }

    private class NoopSettings : SettingsRepository {
        override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) = Unit
        override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? = null
        override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> =
            flowOf(null)
    }

    private class NoopAccounts : AccountRepository {
        override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
        override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
        override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
        override suspend fun addAccount(account: Account) = Unit
        override suspend fun updateAccount(account: Account) = Unit
        override suspend fun deleteAccount(id: String) = Unit
        override suspend fun switchAccount(sourceId: String, id: String) = Unit
    }
}
