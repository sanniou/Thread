package ai.saniou.thread.v2.settings

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.AppearanceRepositoryImpl
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.v2.wiring.DomainSettingsDependenciesV2
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The experimental unlock and both flags are raw Boolean rows, not page state, and
 * the production port owns the read/write pair.
 *
 * The raw-row assertions name the exact keys the store decodes on restart; renaming
 * a key fails here instead of silently resetting the section.
 */
class SettingsExperimentalPersistenceTest {

    private fun database(): Pair<Database, Database> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        return createDatabase(driver) to createDatabase(driver)
    }

    private fun dependencies(repository: SettingsRepositoryImpl): DomainSettingsDependenciesV2 =
        DomainSettingsDependenciesV2(
            appearanceRepository = AppearanceRepositoryImpl(repository),
            sourceRepository = Sources,
            settingsRepository = repository,
        )

    @Test
    fun absentRowsReadAsTheDefaults() = runBlocking {
        val (writer, _) = database()
        val repository = SettingsRepositoryImpl(writer)

        assertEquals(
            SettingsExperimentalPreferencesV2(),
            dependencies(repository).loadExperimentalPreferences().getOrThrow(),
        )
    }

    @Test
    fun unlockAndBothFlagsAreStoredAsBooleanRows() = runBlocking {
        val (writer, reader) = database()
        val repository = SettingsRepositoryImpl(writer)
        val written = SettingsExperimentalPreferencesV2(
            unlocked = true,
            forceSplitIndex = true,
            verboseFeedback = false,
        )

        dependencies(repository).saveExperimentalPreferences(written).getOrThrow()

        assertEquals(
            "true",
            reader.keyValueQueries
                .getKeyValue(SettingsExperimentalPreferencesV2.UNLOCKED_KEY)
                .executeAsOne()
                .content,
        )
        assertEquals(
            "true",
            reader.keyValueQueries
                .getKeyValue(SettingsExperimentalPreferencesV2.FORCE_SPLIT_KEY)
                .executeAsOne()
                .content,
        )
        assertEquals(
            "false",
            reader.keyValueQueries
                .getKeyValue(SettingsExperimentalPreferencesV2.VERBOSE_FEEDBACK_KEY)
                .executeAsOne()
                .content,
        )

        // Reading goes through the same production port the store calls on launch.
        assertEquals(written, dependencies(repository).loadExperimentalPreferences().getOrThrow())
        assertEquals(true, repository.getValue<Boolean>(SettingsExperimentalPreferencesV2.UNLOCKED_KEY))
    }

    @Test
    fun aMissingSliceReportsNotWiredInsteadOfAFakeSuccess() = runBlocking {
        val (writer, _) = database()
        // No SettingsRepository: the port must say so rather than pretend to save.
        val port = DomainSettingsDependenciesV2(
            appearanceRepository = AppearanceRepositoryImpl(SettingsRepositoryImpl(writer)),
            sourceRepository = Sources,
        )
        val failure = port.saveExperimentalPreferences(
            SettingsExperimentalPreferencesV2(unlocked = true),
        ).exceptionOrNull()
        assertTrue(failure != null)
        assertTrue(port.loadExperimentalPreferences().isFailure)
    }

    private object Sources : SourceRepository {
        override suspend fun getAggregatedFeed(
            page: Int,
            sourceIds: Set<String>?,
        ): Result<AggregatedFeedPage> = Result.failure(IllegalStateException("not used"))

        override fun getAvailableSources(): List<Source> = emptyList()

        override fun observeAvailableSources(): Flow<List<Source>> = emptyFlow()

        override fun getSource(sourceId: String): Source? = null
    }
}
