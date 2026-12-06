package ai.saniou.thread.v2.settings

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The clear-on-exit preference is a persisted row, not page state.
 *
 * This test writes through the real [SettingsRepositoryImpl] into an in-memory
 * SQLite database and inspects the raw `key_value` row, so a change to the key or the
 * stored encoding fails here instead of silently reading defaults at app start.
 */
class SettingsStoragePreferencesPersistenceTest {

    @Test
    fun preferenceIsStoredAsABooleanRowUnderTheAgreedKey() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val repository = SettingsRepositoryImpl(createDatabase(driver))

        repository.saveValue(StoragePreferencesV2.CLEAR_ON_EXIT_KEY, true)

        val stored = repository.getValue<Boolean>(StoragePreferencesV2.CLEAR_ON_EXIT_KEY)
        assertEquals(true, stored)

        // The raw row proves the encoding the desktop exit hook decodes.
        val raw = createDatabase(driver)
            .keyValueQueries
            .getKeyValue(StoragePreferencesV2.CLEAR_ON_EXIT_KEY)
            .executeAsOne()
            .content
        assertEquals("true", raw)
    }

    @Test
    fun absentKeyReadsAsTheDefaultNotAsAFailureOrTrue() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val repository = SettingsRepositoryImpl(createDatabase(driver))

        assertEquals(
            null,
            repository.getValue<Boolean>(StoragePreferencesV2.CLEAR_ON_EXIT_KEY),
        )
        assertEquals(false, StoragePreferencesV2().clearImageCacheOnExit)
    }
}
