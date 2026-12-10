package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationPreferencesPersistenceTest {

    @Test
    fun defaultsWhenNothingWasStored() = runBlocking {
        val repository = repository()

        val stored = repository.observe().first()

        assertEquals(NotificationPreferences.Default, stored)
        assertTrue(stored.isCategoryEnabled(NotificationPreferenceCategory.MENTION))
        assertEquals(NotificationDelivery.SYSTEM_NOTIFICATION, stored.delivery)
    }

    @Test
    fun togglesAndDeliveryRoundTripThroughSettings() = runBlocking {
        val repository = repository()
        val saved = NotificationPreferences(
            disabledCategories = setOf(
                NotificationPreferenceCategory.LIKE,
                NotificationPreferenceCategory.DIRECT_MESSAGE,
            ),
            delivery = NotificationDelivery.OFF,
        )

        repository.save(saved)

        assertEquals(saved, repository.observe().first())
        val reloaded = repository.observe().first()
        assertEquals(false, reloaded.isCategoryEnabled(NotificationPreferenceCategory.LIKE))
        assertEquals(true, reloaded.isCategoryEnabled(NotificationPreferenceCategory.REPLY))
        assertEquals(false, reloaded.allowsSystemNotification(NotificationPreferenceCategory.REPLY))
    }

    private fun repository(): NotificationPreferencesRepositoryImpl {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        return NotificationPreferencesRepositoryImpl(SettingsRepositoryImpl(createDatabase(driver)))
    }
}
