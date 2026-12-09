package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.ThreadAccent
import ai.saniou.coreui.components.theme.ThreadFontFamily
import ai.saniou.coreui.components.theme.ThreadThemeStyleStore
import ai.saniou.coreui.components.theme.ThreadThemeStyle
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.AppearanceRepositoryImpl
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.wiring.DomainSettingsDependencies
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The font family and accent hue are persisted in the existing
 * `appearance_preferences_v1` row (no new key, no migration) and the production
 * port installs them into the theme channel on every emission.
 *
 * The raw JSON assertion pins the wire encoding: a renamed field or a dropped
 * non-default value fails here instead of silently reading the default at launch.
 */
class SettingsThemeStylePersistenceTest {

    @AfterTest
    fun resetThemeChannel() {
        ThreadThemeStyleStore.reset()
    }

    private fun databasePair(): Pair<Database, Database> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        return createDatabase(driver) to createDatabase(driver)
    }

    @Test
    fun fontAndAccentSurviveTheRoundTripInsideTheAppearanceRow() = runBlocking {
        val (writer, reader) = databasePair()
        val repository = SettingsRepositoryImpl(writer)
        val appearance = AppearanceRepositoryImpl(repository)

        appearance.save(
            AppearancePreferences(
                themeMode = ThemeMode.DARK,
                fontFamily = InterfaceFont.SERIF,
                accent = AccentScheme.TEAL,
            ),
        )

        val stored = appearance.observe().first()
        assertEquals(InterfaceFont.SERIF, stored.fontFamily)
        assertEquals(AccentScheme.TEAL, stored.accent)

        val raw = reader.keyValueQueries
            .getKeyValue(AppearancePreferences.SETTINGS_KEY)
            .executeAsOne()
            .content
        assertTrue(raw.contains("\"SERIF\""), "font family is missing from $raw")
        assertTrue(raw.contains("\"TEAL\""), "accent is missing from $raw")
    }

    @Test
    fun readingNavigationAndShortcutRowsSurviveTheSameAppearanceRow() = runBlocking {
        val (writer, reader) = databasePair()
        val repository = SettingsRepositoryImpl(writer)
        val appearance = AppearanceRepositoryImpl(repository)

        appearance.save(
            AppearancePreferences(
                navLayout = NavigationLayout.BOTTOM_BAR,
                navOrder = listOf("library", "home", "channels", "feed", "inbox"),
                showPostImages = false,
                showPostVideo = false,
                showLinkPreviews = false,
                postEmojiSize = PostEmojiSize.LARGE,
                panguSpacing = true,
                nestedTreeDefault = NestedTreeDefault.EXPANDED,
                nestedTreeAutoLoad = false,
                shortcutOverrides = mapOf("palette" to "none+Q", "destination#0" to "alt+Q"),
                windowOpacityPercent = 85,
            ),
        )

        val stored = appearance.observe().first()
        assertEquals(NavigationLayout.BOTTOM_BAR, stored.navLayout)
        assertEquals(listOf("library", "home", "channels", "feed", "inbox"), stored.navOrder)
        assertEquals(false, stored.showPostImages)
        assertEquals(PostEmojiSize.LARGE, stored.postEmojiSize)
        assertEquals(true, stored.panguSpacing)
        assertEquals(NestedTreeDefault.EXPANDED, stored.nestedTreeDefault)
        assertEquals(false, stored.nestedTreeAutoLoad)
        assertEquals(mapOf("palette" to "none+Q", "destination#0" to "alt+Q"), stored.shortcutOverrides)
        assertEquals(85, stored.windowOpacityPercent)

        val raw = reader.keyValueQueries
            .getKeyValue(AppearancePreferences.SETTINGS_KEY)
            .executeAsOne()
            .content
        for (token in listOf("BOTTOM_BAR", "LARGE", "EXPANDED", "panguSpacing", "none+Q", "destination#0")) {
            assertTrue(raw.contains(token), "$token is missing from $raw")
        }
    }

    @Test
    fun theProductionPortInstallsThePersistedStyleIntoTheThemeChannel() = runBlocking {
        val (writer, _) = databasePair()
        val appearance = AppearanceRepositoryImpl(SettingsRepositoryImpl(writer))
        appearance.save(
            AppearancePreferences(fontFamily = InterfaceFont.MONO, accent = AccentScheme.VIOLET),
        )

        val dependencies = DomainSettingsDependencies(
            appearanceRepository = appearance,
            sourceRepository = StubSourceRepository,
        )
        dependencies.observe().first()

        assertEquals(
            ThreadThemeStyle(accent = ThreadAccent.Violet, fontFamily = ThreadFontFamily.Mono),
            ThreadThemeStyleStore.state.value,
        )
    }

    @Test
    fun anUnsetRowInstallsTheStockStyle() = runBlocking {
        val (writer, _) = databasePair()
        val appearance = AppearanceRepositoryImpl(SettingsRepositoryImpl(writer))

        val dependencies = DomainSettingsDependencies(
            appearanceRepository = appearance,
            sourceRepository = StubSourceRepository,
        )
        dependencies.observe().first()

        assertEquals(ThreadThemeStyle.Default, ThreadThemeStyleStore.state.value)
        assertEquals(ThreadAccent.Default, ThreadThemeStyleStore.state.value.accent)
    }
}

/** The port only reads the enabled catalog; this test never exercises sources. */
private object StubSourceRepository : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(IllegalStateException("not used"))

    override fun getAvailableSources(): List<Source> = emptyList()

    override fun observeAvailableSources(): Flow<List<Source>> = emptyFlow()

    override fun getSource(sourceId: String): Source? = null
}
