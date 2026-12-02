package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.Account
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AccountRepositoryImplTest {
    @Test
    fun firstAccountBecomesCurrentAndLaterAccountsAppendBySort() = runBlocking {
        TestDb().use { db ->
            val repository = AccountRepositoryImpl(db.database)

            repository.addAccount(account("a", "source-a", sort = 0))
            repository.addAccount(account("b", "source-a", sort = 0))
            repository.addAccount(account("c", "source-b", sort = 0, isCurrent = false))

            val sourceA = repository.getAccounts("source-a").first()
            assertEquals(listOf("a", "b"), sourceA.map(Account::id))
            assertEquals(listOf(0L, 1L), sourceA.map(Account::sort))
            assertTrue(sourceA.single { it.id == "a" }.isCurrent)
            assertEquals(
                listOf("a", "c"),
                repository.getCurrentAccounts().first().map(Account::id).sorted(),
                "only the first account of each source is promoted to current",
            )
            assertEquals("a", repository.getCurrentAccount("source-a").first()?.id)
            assertNull(repository.getCurrentAccount("missing").first())
        }
    }

    @Test
    fun explicitCurrentAccountClearsPreviousCurrentForTheSameSourceOnly() = runBlocking {
        TestDb().use { db ->
            val repository = AccountRepositoryImpl(db.database)
            repository.addAccount(account("a", "source-a"))
            repository.addAccount(account("other", "source-b"))

            repository.addAccount(account("b", "source-a", isCurrent = true))

            val sourceA = repository.getAccounts("source-a").first()
            assertEquals(listOf("a", "b"), sourceA.map(Account::id))
            assertEquals(listOf("b"), sourceA.filter(Account::isCurrent).map(Account::id))
            assertEquals("other", repository.getCurrentAccount("source-b").first()?.id)
        }
    }

    @Test
    fun switchAccountMovesCurrentFlagWithinSource() = runBlocking {
        TestDb().use { db ->
            val repository = AccountRepositoryImpl(db.database)
            repository.addAccount(account("a", "source-a"))
            repository.addAccount(account("b", "source-a"))
            repository.addAccount(account("c", "source-b"))

            repository.switchAccount("source-a", "b")

            assertEquals("b", repository.getCurrentAccount("source-a").first()?.id)
            assertEquals(
                listOf("b", "c"),
                repository.getCurrentAccounts().first().map(Account::id).sorted(),
            )

            repository.switchAccount("source-a", "a")
            assertEquals("a", repository.getCurrentAccount("source-a").first()?.id)
            assertEquals(1, repository.getCurrentAccounts().first().count { it.sourceId == "source-a" })
        }
    }

    @Test
    fun updatePersistsEditableFieldsAndDeleteRemovesAccount() = runBlocking {
        TestDb().use { db ->
            val repository = AccountRepositoryImpl(db.database)
            repository.addAccount(account("a", "source-a"))

            repository.updateAccount(
                account("a", "source-a", sort = 7).copy(
                    value = "new-value",
                    uid = "uid-9",
                    alias = "new-alias",
                    avatar = "https://avatar.test/new.png",
                    extraData = """{"tbs":"fresh"}""",
                    lastUsedAt = Instant.fromEpochMilliseconds(1234),
                )
            )

            val updated = repository.getAccounts("source-a").first().single()
            assertEquals("new-value", updated.value)
            assertEquals("uid-9", updated.uid)
            assertEquals("new-alias", updated.alias)
            assertEquals(7L, updated.sort)
            assertEquals(1234, updated.lastUsedAt.toEpochMilliseconds())

            repository.deleteAccount("a")
            assertEquals(emptyList(), repository.getAccounts("source-a").first())
            assertEquals(emptyList(), repository.getCurrentAccounts().first())
        }
    }

    private fun account(
        id: String,
        sourceId: String,
        sort: Long = 0,
        isCurrent: Boolean = false,
    ) = Account(
        id = id,
        sourceId = sourceId,
        alias = "alias-$id",
        value = "value-$id",
        uid = "uid-$id",
        avatar = null,
        extraData = null,
        sort = sort,
        isCurrent = isCurrent,
        lastUsedAt = Instant.fromEpochMilliseconds(10),
        createdAt = Instant.fromEpochMilliseconds(1),
    )
}
