package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.activity.IdentityLoginKind
import ai.saniou.thread.domain.model.activity.IdentityValidity
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class IdentityRepositoryImplTest {
    @Test
    fun identityStatusCombinesSourceCapabilitiesAccountsAndPersistedValidity() = runBlocking {
        TestDb().use { db ->
            val accounts = AccountRepositoryImpl(db.database)
            val catalog = TestSourceCatalog(
                descriptors = listOf(
                    SourceDescriptor("nmb", SourceType.NMB, "NMB"),
                    SourceDescriptor("plain", SourceType.NMB, "Plain"),
                    SourceDescriptor("off", SourceType.NMB, "Off", enabled = false),
                ),
                sources = listOf(
                    TestSource(id = "nmb", name = "NMB", capabilitiesValue = SourceCapabilities(supportsLogin = true)),
                    TestSource(id = "plain", name = "Plain"),
                ),
            )
            val repository = IdentityRepositoryImpl(catalog, accounts, SettingsRepositoryImpl(db.database))

            val initial = repository.observe().first().associateBy { it.sourceId }
            assertEquals(IdentityValidity.ANONYMOUS, initial.getValue("nmb").validity)
            assertEquals(IdentityLoginKind.API, initial.getValue("nmb").loginKind)
            assertEquals(IdentityValidity.NOT_APPLICABLE, initial.getValue("plain").validity)
            assertEquals(IdentityLoginKind.NONE, initial.getValue("plain").loginKind)
            assertEquals(IdentityValidity.DISABLED, initial.getValue("off").validity)

            accounts.addAccount(
                Account(
                    id = "account-1",
                    sourceId = "nmb",
                    alias = "Alice",
                    value = "cookie",
                    uid = "uid-1",
                    avatar = "https://avatar.test/a.png",
                    extraData = null,
                    sort = 0,
                    isCurrent = false,
                    lastUsedAt = Instant.fromEpochMilliseconds(50),
                    createdAt = Instant.fromEpochMilliseconds(10),
                )
            )

            val authenticated = repository.observe().first().associateBy { it.sourceId }
            val nmb = authenticated.getValue("nmb")
            assertEquals(IdentityValidity.VALID, nmb.validity)
            assertEquals("account-1", nmb.accountId)
            assertEquals("Alice", nmb.accountAlias)
            assertEquals("https://avatar.test/a.png", nmb.accountAvatar)
            assertTrue(nmb.supportsLogin)

            repository.markExpired("nmb", "token=super-secret", detectedAtEpochMillis = 200)
            val expired = repository.observe().first().single { it.sourceId == "nmb" }
            assertEquals(IdentityValidity.EXPIRED, expired.validity)
            assertEquals(200L, expired.lastValidatedAtEpochMillis)
            assertFalse("super-secret" in expired.message.orEmpty())
            assertTrue("[REDACTED]" in expired.message.orEmpty())

            repository.markAuthenticated("nmb", validatedAtEpochMillis = 300)
            repository.markAuthenticated("plain", validatedAtEpochMillis = 400)
            val restored = repository.observe().first().associateBy { it.sourceId }
            assertEquals(IdentityValidity.VALID, restored.getValue("nmb").validity)
            assertEquals(300L, restored.getValue("nmb").lastValidatedAtEpochMillis)
            assertEquals(IdentityValidity.NOT_APPLICABLE, restored.getValue("plain").validity)

            repository.clear("nmb")
            val cleared = repository.observe().first().single { it.sourceId == "nmb" }
            assertEquals(IdentityValidity.VALID, cleared.validity, "account still exists after clearing marker")
            assertEquals(null, cleared.message)
        }
    }

    @Test
    fun expiredMarkerTakesPrecedenceOverAnExistingAccountUntilCleared() = runBlocking {
        TestDb().use { db ->
            val accounts = AccountRepositoryImpl(db.database)
            val repository = IdentityRepositoryImpl(
                TestSourceCatalog(
                    descriptors = listOf(SourceDescriptor("nmb", SourceType.NMB, "NMB")),
                    sources = listOf(TestSource(id = "nmb", capabilitiesValue = SourceCapabilities(supportsLogin = true))),
                ),
                accounts,
                SettingsRepositoryImpl(db.database),
            )
            accounts.addAccount(
                Account(
                    id = "a", sourceId = "nmb", alias = null, value = "cookie", uid = null,
                    avatar = null, extraData = null, sort = 0, isCurrent = false,
                    lastUsedAt = Instant.fromEpochMilliseconds(1), createdAt = Instant.fromEpochMilliseconds(1),
                )
            )
            repository.markExpired("nmb", null, 5)

            assertEquals(IdentityValidity.EXPIRED, repository.observe().first().single().validity)

            repository.clear("nmb")

            val restored = repository.observe().first().single()
            assertEquals(IdentityValidity.VALID, restored.validity)
            assertNotNull(restored.accountId)
            Unit
        }
    }

    @Test
    fun corruptPersistedIdentityPayloadIsIgnored() = runBlocking {
        TestDb().use { db ->
            val settings = SettingsRepositoryImpl(db.database)
            settings.saveValue("source_identity_status_v1", "not-json")
            val repository = IdentityRepositoryImpl(
                TestSourceCatalog(
                    descriptors = listOf(SourceDescriptor("nmb", SourceType.NMB, "NMB")),
                    sources = listOf(
                        TestSource(
                            id = "nmb",
                            capabilitiesValue = SourceCapabilities(supportsLogin = true),
                        )
                    ),
                ),
                NoopAccountRepository(),
                settings,
            )

            assertTrue(repository.observe().first().single().validity == IdentityValidity.ANONYMOUS)
        }
    }
}
