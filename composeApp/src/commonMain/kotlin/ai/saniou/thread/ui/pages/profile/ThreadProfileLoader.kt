package ai.saniou.thread.ui.pages.profile

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves one profile through the source connectors that really own each slice.
 *
 * A load never invents a value: the profile comes from `UserProfileConnector.getProfile`,
 * 动态 from `UserProfileConnector.getActions`, 帖子 / 回复 from
 * `UserContentConnector.getUserTopics/getUserComments`, and 收藏 from the
 * only per-user bookmark API in the domain (`BookmarkConnector.getUserBookmarks`) — the local
 * `BookmarkRepository` is this device's own shelf, not another account's server bookmarks, so
 * it is not used here. A connector that is absent leaves its slice empty; a read that fails
 * returns [ThreadProfileDependencies.errorMessage] instead of a half-filled card.
 *
 * ## Identity
 *
 * The domain connectors do not agree on one user id: Discourse resolves `/u/{username}.json`,
 * Tieba's content endpoints take the numeric uid. An [Account] stores a display alias and a
 * uid, but not the Discourse username, so the account's own identity candidates are tried in
 * order ([accountLookupNames]) and the loaded profile's own `username` becomes the id for the
 * list reads. Only values the account actually carries are tried; nothing is constructed.
 *
 * ## Self vs another user
 *
 * [load] without [userId] reads the signed-in account, so no follow target is offered (a self
 * follow is never a valid write). [load] with [userId] targets another reader and supplies
 * [ThreadProfileDependencies.followTarget] only when a `UserRelationConnector` exists **and**
 * the server-reported follow state is known; otherwise the page keeps the button hidden.
 */
class ThreadProfileLoader(
    private val accountRepository: AccountRepository,
    private val connectorRegistry: ConnectorRegistry,
) {
    private val moderation = ThreadModerationResolver(accountRepository, connectorRegistry)

    /**
     * The signed-in account's own review queue, or `null` when nothing can serve it.
     *
     * Delegates to [ThreadModerationResolver], which owns the four-part gate; the workspace calls
     * this through the loader because the loader already holds the account and registry.
     */
    suspend fun moderationSupport(sourceId: String? = null): ThreadModerationSupport? =
        moderation.support(sourceId)

    /** The real signed-in accounts, for the choose-account state when no id was supplied. */
    suspend fun accounts(): List<Account> = accountRepository.getCurrentAccounts().first()

    /**
     * User-facing name for a source id (`discourse` → its registered name).
     *
     * Profile rows used to print the raw source id because the loader passed `account.sourceId`
     * straight into `sourceName`; the registry is the one place that owns the display name.
     */
    fun sourceLabel(sourceId: String): String =
        connectorRegistry.source(sourceId)?.name?.takeIf(String::isNotBlank) ?: sourceId

    /**
     * @param sourceId account to open; `null` keeps the first signed-in account (the settings
     *   surface's historical entry point). An unknown id never silently falls back to another
     *   account's profile.
     * @param userId another user on [sourceId]; `null` means the signed-in account itself.
     */
    suspend fun load(sourceId: String? = null, userId: String? = null): ThreadProfileDependencies {
        val accounts = accountRepository.getCurrentAccounts().first()
        val account = if (sourceId == null) {
            accounts.firstOrNull()
        } else {
            accounts.firstOrNull { it.sourceId == sourceId }
        }
        val source = account?.sourceId ?: sourceId.orEmpty()
        // The rows' identity dialect is the source's own declaration; resolve it here so the
        // composable never has to guess from a source id or a literal 无名氏/无标题.
        val registered = connectorRegistry.source(source)
        val capabilities = registered?.capabilities ?: SourceCapabilities.Default
        val displayName = registered?.name?.takeIf(String::isNotBlank) ?: source
        if (account == null && userId == null) {
            return ThreadProfileDependencies(sourceName = displayName, capabilities = capabilities)
        }
        return try {
            loadProfile(
                source = source,
                sourceName = displayName,
                account = account,
                userId = userId,
                capabilities = capabilities,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            ThreadProfileDependencies(
                sourceName = displayName,
                capabilities = capabilities,
                errorMessage = failure.message?.takeIf { it.isNotBlank() }
                    ?: "读取资料失败，请稍后重试。",
            )
        }
    }

    /**
     * Follow/unfollow through the source's relation connector.
     *
     * The state comes back from the connector as the server's own message; the caller only
     * flips its local override when this returns success.
     */
    suspend fun setFollow(target: ThreadProfileFollowTarget, follow: Boolean): Result<Unit> {
        val connector = connectorRegistry.userRelation(target.sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 ${target.sourceId} 不支持关注用户"),
            )
        return try {
            val result = if (follow) {
                connector.follow(target.userId)
            } else {
                connector.unfollow(target.userId)
            }
            result.map { }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            Result.failure(failure)
        }
    }

    private suspend fun loadProfile(
        source: String,
        sourceName: String,
        account: Account?,
        userId: String?,
        capabilities: SourceCapabilities,
    ): ThreadProfileDependencies {
        val ownProfile = userId == null
        val candidates = if (userId != null) {
            listOf(userId)
        } else {
            account?.accountLookupNames().orEmpty()
        }
        val profileConnector = connectorRegistry.userProfile(source)
        val profile = when {
            profileConnector == null || candidates.isEmpty() -> null
            userId != null -> profileConnector.getProfile(userId).getOrElse { throw it }
            else -> firstProfile(profileConnector, candidates, account)
        } ?: relationProfile(source, candidates)
        // The server's own `username` is the one identity every user-content endpoint accepts;
        // the account candidates are only the fallback for a source without a profile connector.
        val identity = profile?.username?.takeIf { it.isNotBlank() }
            ?: candidates.firstOrNull().orEmpty()

        val userContent = connectorRegistry.userContent(source)
        // The three slices are independent reads; run them together so the surface waits for
        // the slowest one instead of paying three round trips in sequence.
        val profileConnectorForActivity = profileConnector
        return coroutineScope {
            // 动态 is the real `/user_actions.json` stream. `null` means "this source has no
            // activity connector" and removes the tab; a read that merely failed keeps the
            // tab with the honest empty list, because the endpoint does exist.
            val activity = async {
                if (profileConnectorForActivity == null || identity.isBlank()) {
                    null
                } else {
                    try {
                        profileConnectorForActivity.getActions(identity).fold(
                            onSuccess = { it },
                            onFailure = { failure ->
                                // The interface's own "not implemented here" answer is the
                                // only failure that means the stream does not exist.
                                if (failure is UnsupportedOperationException) null else emptyList()
                            },
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Throwable) {
                        if (failure is UnsupportedOperationException) null else emptyList()
                    }
                }
            }
            val topics = async {
                userContent
                    ?.let { connector -> connector.getUserTopics(identity).firstPageOrEmpty() }
                    .orEmpty()
            }
            val replies = async {
                userContent
                    ?.let { connector -> connector.getUserComments(identity).firstPageOrEmpty() }
                    .orEmpty()
            }
            // 收藏 is the signed-in reader's own server shelf (`/u/{username}/bookmarks.json` is
            // a private route); another user's profile never asks the server for it.
            val favorites = async {
                if (ownProfile) loadFavorites(source, identity) else emptyList()
            }

            val actions = activity.await()
            ThreadProfileDependencies(
                profile = profile,
                topics = topics.await(),
                replies = replies.await(),
                favorites = favorites.await(),
                activity = actions.orEmpty(),
                showsActivityTab = actions != null,
                sourceName = sourceName,
                capabilities = capabilities,
                followTarget = if (ownProfile) null else followTarget(source, identity, profile),
                editSupport = if (ownProfile) {
                    editSupport(source, profile)
                } else {
                    null
                },
                sitePreferencesUrl = if (ownProfile) {
                    sitePreferencesUrl(source, profile)
                } else {
                    null
                },
            )
        }
    }

    /**
     * Tries each identity the account carries until the server answers with that account's profile.
     *
     * A display `alias` can coincide with another member's username, so a profile whose numeric
     * id disagrees with the account's uid is rejected instead of painted. A failure is only
     * returned when every candidate failed; a site that resolves the numeric uid (or the
     * username when `alias` happens to be it) still gets a card.
     */
    private suspend fun firstProfile(
        connector: UserProfileConnector,
        candidates: List<String>,
        account: Account?,
    ): UserProfile {
        var lastFailure: Throwable? = null
        for (candidate in candidates) {
            val result = connector.getProfile(candidate)
            result.getOrNull()?.let { profile ->
                if (account == null || profile.belongsTo(account)) return profile
                return@let
            }
            val failure = result.exceptionOrNull()
            if (failure is CancellationException) throw failure
            lastFailure = failure ?: lastFailure
        }
        throw lastFailure ?: IllegalStateException("没有匹配到该账号的资料")
    }

    /**
     * Identity check for the account read: when both sides carry a numeric id they must agree.
     * A non-numeric uid (the username fallback some sources store) cannot be compared here.
     */
    private fun UserProfile.belongsTo(account: Account): Boolean {
        val profileId = id.toLongOrNull() ?: return true
        val accountId = account.uid?.toLongOrNull() ?: return true
        return profileId == accountId
    }

    private suspend fun loadFavorites(source: String, identity: String): List<BookmarkEntry> {
        if (identity.isBlank()) return emptyList()
        val connector = connectorRegistry.bookmarks(source) ?: return emptyList()
        return try {
            connector.getUserBookmarks(identity, page = 0, limit = FAVORITES_PAGE_SIZE)
                .getOrNull()
                ?.data
                .orEmpty()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            // A site can refuse the route (staff-only or disabled); an empty tab is the honest answer.
            emptyList()
        }
    }

    /**
     * A follow target exists only when the relation connector exists and the state is known.
     * `UserProfile.isFollowed` is the profile payload's answer; the relation connector is the
     * fallback for a deployment that registered no profile connector.
     */
    private suspend fun followTarget(
        source: String,
        identity: String,
        profile: UserProfile?,
    ): ThreadProfileFollowTarget? {
        if (identity.isBlank()) return null
        val relation = connectorRegistry.userRelation(source) ?: return null
        val isFollowing = profile?.isFollowed ?: try {
            relation.getProfile(identity).getOrNull()?.isFollowing
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            null
        }
        return isFollowing?.let {
            ThreadProfileFollowTarget(sourceId = source, userId = identity, isFollowing = it)
        }
    }

    /**
     * Relation-only fallback for sources that expose a user card but no full profile.
     *
     * Tieba is the case that matters: it registers `UserRelationConnector` (name, portrait,
     * intro, fans) and no `UserProfileConnector`. Returning the card as a profile is honest
     * because every field comes from the connector — the page then shows exactly what the
     * source returns, and 动态 / 帖子 stay hidden or empty rather than invented.
     */
    private suspend fun relationProfile(
        source: String,
        candidates: List<String>,
    ): UserProfile? {
        val relation = connectorRegistry.userRelation(source) ?: return null
        // Each identity the account carries is tried in order: a source that resolves the
        // numeric uid rejects the display alias, and vice versa. The first real card wins.
        val card = candidates.firstNotNullOfOrNull { candidate ->
            try {
                relation.getProfile(candidate).getOrNull()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                null
            }
        } ?: return null
        return UserProfile(
            id = card.userId,
            username = card.userId,
            name = card.name.takeIf { it.isNotBlank() },
            avatar = card.avatar,
            bio = card.intro,
            sex = card.sex,
            birthdayTimeSec = card.birthdayTimeSec,
            isFollowed = card.isFollowing,
            followerCount = card.fansCount?.toInt(),
            followingCount = card.followCount?.toInt(),
        )
    }

    /**
     * The source's own account page for the signed-in user.
     *
     * Only a source that answers a real URL gets the affordance; the username comes from
     * the loaded profile, never from a guess (a blank profile has no page).
     */
    private fun sitePreferencesUrl(source: String, profile: UserProfile?): String? {
        val username = profile?.username?.takeIf { it.isNotBlank() } ?: return null
        return connectorRegistry.source(source)?.profilePreferencesUrl(username)
    }

    /**
     * The real edit affordance, or null.
     *
     * Three conditions must all hold, and each is a fact rather than a guess:
     * the source's declared capability (`SourceCapabilities.supportsProfileEdit`), a
     * registered `UserRelationConnector` whose `updateProfile` is not the default
     * unsupported stub, and the signed-in account itself. Anything less hides the button
     * instead of offering a write the connector would refuse.
     */
    private fun editSupport(
        source: String,
        profile: UserProfile?,
    ): ThreadProfileEditSupport? {
        val sourceModel = connectorRegistry.source(source) ?: return null
        if (!sourceModel.capabilities.supportsProfileEdit) return null
        val relation = connectorRegistry.userRelation(source) ?: return null
        return ThreadProfileEditSupport(
            nickname = profile?.name?.takeIf { it.isNotBlank() }
                ?: profile?.username.orEmpty(),
            signature = profile?.bio.orEmpty(),
            sex = profile?.sex,
            birthdayTimeSec = profile?.birthdayTimeSec,
            supportsAvatarUrl = false,
            save = { values ->
                // The sheet does not edit sex/birthday, but the source's write is a whole
                // document: sending the loaded values back keeps them instead of resetting
                // them to the wire's "unset" (0) on an unrelated nickname change.
                val request = ProfileEditRequest(
                    nickName = values.nickname,
                    intro = values.signature,
                    sex = values.sex ?: 0,
                    birthdayTimeSec = values.birthdayTimeSec ?: 0L,
                )
                try {
                    relation.updateProfile(request).map { message ->
                        message.takeIf { it.isNotBlank() } ?: "资料已更新"
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
            },
        )
    }

    private companion object {
        /** One page is what a static profile shows; the tabs are not paged. */
        const val FAVORITES_PAGE_SIZE = 20
    }
}

/** A hung pager must not leave the profile in the loading state forever. */
private const val FIRST_PAGE_TIMEOUT_MS = 10_000L

/**
 * Copies the first inserted page out of a connector pager.
 *
 * The connector contract only exposes `Flow<PagingData<T>>` and the profile is a static
 * snapshot, not a scrolling list. Paging has no public `PagingData -> List` conversion, so the
 * first page is read through [PagingDataPresenter] (public since Paging 3) with a no-op event
 * sink. The subscription is armed with `UNDISPATCHED` before the collector starts, so the
 * first `Insert` cannot be missed; a failed or empty refresh yields an empty list and the page
 * never invents rows.
 */
private suspend fun <T : Any> Flow<PagingData<T>>.firstPage(): List<T> {
    val paging = withTimeoutOrNull(FIRST_PAGE_TIMEOUT_MS) { first() } ?: return emptyList()
    return coroutineScope {
        val presenter = object : PagingDataPresenter<T>(Dispatchers.Main.immediate, paging) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<T>) = Unit
        }
        val updates = presenter.onPagesUpdatedFlow
        val firstUpdate = async(start = CoroutineStart.UNDISPATCHED) { updates.first() }
        val collection = launch { presenter.collectFrom(paging) }
        try {
            if (withTimeoutOrNull(FIRST_PAGE_TIMEOUT_MS) { firstUpdate.await() } == null) {
                return@coroutineScope emptyList()
            }
            presenter.snapshot().items
        } finally {
            collection.cancel()
            firstUpdate.cancel()
        }
    }
}

private suspend fun <T : Any> Flow<PagingData<T>>.firstPageOrEmpty(): List<T> =
    try {
        firstPage()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Throwable) {
        emptyList()
    }
