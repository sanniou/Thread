package ai.saniou.thread.domain.usecase.settings

import ai.saniou.thread.domain.usecase.support.FakeSettingsRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsUseCasesTest {
    @Test
    fun getReturnsStoredValueAndForwardsKey() = runTest {
        val repository = FakeSettingsRepository().apply { values["theme"] = "dark" }

        val result = GetSettingsUseCase(repository)<String>("theme")

        assertEquals("dark", result)
        assertEquals(listOf("theme"), repository.readKeys)
    }

    @Test
    fun getReturnsNullForMissingKey() = runTest {
        val repository = FakeSettingsRepository()

        assertNull(GetSettingsUseCase(repository)<Int>("missing"))
        assertEquals(listOf("missing"), repository.readKeys)
    }

    @Test
    fun saveStoresValueAndForwardsKey() = runTest {
        val repository = FakeSettingsRepository()

        SaveSettingsUseCase(repository)("fontScale", 1.25f)

        assertEquals(1.25f, repository.values["fontScale"])
        assertEquals(listOf("fontScale"), repository.savedKeys)
    }

    @Test
    fun saveNullClearsValue() = runTest {
        val repository = FakeSettingsRepository().apply { values["theme"] = "dark" }

        SaveSettingsUseCase(repository)("theme", null)

        assertTrue(repository.values.containsKey("theme"))
        assertNull(repository.values["theme"])
        assertEquals(listOf("theme"), repository.savedKeys)
    }
}
