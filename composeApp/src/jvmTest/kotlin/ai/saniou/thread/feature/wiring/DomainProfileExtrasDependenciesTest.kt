package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.user.PendingPost as DomainPendingPost
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.feature.profile.ProfileStatKey
import ai.saniou.thread.feature.profile.ProfileStatsPrefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Contract between the profile adapter and the three reads that are *not* part of the legacy
 * profile payload: follow/unfollow, plugin history slices and the owner's moderation queue, plus
 * the local stat preference.
 *
 * These live apart from `DomainProfileDependenciesTest` (which covers the profile/summary/topic
 * mapping) because each one is a capability gate: the page must not offer a surface whose
 * connector the source did not register.
 */
class DomainProfileExtrasDependenciesTest {

    private val nowMs = 2_000_000_000L

    @Test
    fun discourseFollowIsOfferedOnlyOnceTheRelationConnectorIsRegistered() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val source = profileTestSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities.Default.copy(
                supportsUserProfile = true,
                supportsUserFollow = true,
            ),
        )

        // Before: capability advertised by the payload, no connector → no affordance.
        val withoutWriter = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                userProfileConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )
        assertFalse(withoutWriter.load("discourse", "alice").getOrThrow().canFollow)
        assertTrue(withoutWriter.follow("discourse", "alice").isFailure)

        // After: the real writer is registered, so the button may appear and the call routes
        // to the relation connector instead of failing.
        val relation = ProfileTestUserRelationConnector(
            sourceId = "discourse",
            followResult = Result.success("已关注"),
        )
        val withWriter = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                userProfileConnectors = setOf(connector),
                userRelationConnectors = setOf(relation),
            ),
            nowMs = { nowMs },
        )
        assertTrue(withWriter.load("discourse", "alice").getOrThrow().canFollow)
        assertEquals("已关注", withWriter.follow("discourse", "alice").getOrThrow())
        assertEquals(listOf("alice"), relation.follows)
    }

    @Test
    fun activitySlicesRequireBothTheCapabilityAndItsConnector() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val bare = profileTestSource("discourse", "Discourse")
        val plain = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(bare)),
            registry = DefaultConnectorRegistry(
                sources = setOf(bare),
                userProfileConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )
        assertTrue(plain.load("discourse", "alice").getOrThrow().activitySlices.isEmpty())

        val withSlices = profileTestSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities.Default.copy(
                supportsUserProfile = true,
                supportsUserReactionHistory = true,
                supportsUserVoteHistory = true,
                supportsUserSolvedHistory = true,
            ),
        )
        val sliced = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(withSlices)),
            registry = DefaultConnectorRegistry(
                sources = setOf(withSlices),
                userProfileConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )

        assertEquals(
            listOf(
                UserHistorySlice.Reactions,
                UserHistorySlice.Votes,
                UserHistorySlice.Solved,
            ),
            sliced.load("discourse", "alice").getOrThrow().activitySlices,
            "given boosts stay out: no boost connector is registered here",
        )
    }

    @Test
    fun thePendingQueueIsOwnerOnlyAndFailsWhenTheSourceHasNoRoute() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            pending = Result.success(emptyList()),
        )
        val source = profileTestSource(
            "discourse",
            "Discourse",
            capabilities = SourceCapabilities.Default.copy(
                supportsUserProfile = true,
                supportsPendingPosts = true,
            ),
        )
        val self = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                userProfileConnectors = setOf(connector),
            ),
            accountRepository = ProfileTestAccountRepository(
                listOf(profileTestAccount("discourse", "alice")),
            ),
            nowMs = { nowMs },
        )

        val ownProfile = self.load("discourse", "alice").getOrThrow()
        assertTrue(ownProfile.isCurrentUser)
        assertTrue(ownProfile.canViewPendingPosts)
        assertTrue(self.pendingPosts("discourse", "alice").isSuccess)

        val otherProfile = self.load("discourse", "bob").getOrThrow()
        assertFalse(
            otherProfile.canViewPendingPosts,
            "the server refuses another user's queue, so the page must not offer it",
        )

        // Without the capability the read fails loudly instead of answering an empty list.
        val noCapability = profileTestSource("discourse", "Discourse")
        val strict = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(noCapability)),
            registry = DefaultConnectorRegistry(
                sources = setOf(noCapability),
                userProfileConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )
        assertTrue(strict.pendingPosts("discourse", "alice").isFailure)
    }

    @Test
    fun statPreferencesRoundTripThroughLocalSettings() = runTest {
        val settings = ProfileTestSettingsRepository()
        val source = profileTestSource("discourse", "Discourse")
        val dependencies = DomainProfileDependencies(
            sourceRepository = ProfileTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(sources = setOf(source)),
            settingsRepository = settings,
            nowMs = { nowMs },
        )

        // Nothing stored yet: the default set, not an empty card.
        assertEquals(ProfileStatsPrefs.Default, dependencies.loadStatsPrefs().getOrThrow())

        val hidden = ProfileStatsPrefs.Default
            .toggle(ProfileStatKey.LikesReceived)
            .toggle(ProfileStatKey.Bookmarks)
        dependencies.saveStatsPrefs(hidden).getOrThrow()

        assertEquals(hidden, dependencies.loadStatsPrefs().getOrThrow())
        assertTrue(
            ProfileStatKey.LikesReceived !in
                dependencies.loadStatsPrefs().getOrThrow().hero,
        )
    }


}
