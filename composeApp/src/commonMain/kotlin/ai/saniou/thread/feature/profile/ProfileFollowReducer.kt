package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.paging.PageAnchor

/** Follower/following sheet part of [ProfileReducer]: one connector list, token paging. */
internal object ProfileFollowReducer {

    internal fun onOpenFollowList(
        state: ProfileState,
        kind: ProfileFollowKind,
    ): ProfileReduction {
        if (state.profile?.supportsFollowLists != true) return state.reduction()
        val current = state.followList
        if (current?.kind == kind) {
            if (current.phase != ProfileSectionPhase.Error) return state.reduction()
            // Retry the failed first page instead of reopening a blank sheet.
            return state.copy(
                followList = current.copy(
                    phase = ProfileSectionPhase.Loading,
                    error = null,
                ),
            ).reduction(
                ProfileEffect.LoadFollowList(
                    sourceId = state.sourceId,
                    userId = state.userId,
                    kind = kind,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        }
        return state.copy(
            followList = ProfileFollowList(
                kind = kind,
                phase = ProfileSectionPhase.Loading,
            ),
        ).reduction(
            ProfileEffect.LoadFollowList(
                sourceId = state.sourceId,
                userId = state.userId,
                kind = kind,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )
    }

    internal fun onFollowListLoaded(
        state: ProfileState,
        event: ProfileEvent.FollowListLoaded,
    ): ProfileReduction {
        val current = state.followList ?: return state.reduction()
        if (current.kind != event.kind) return state.reduction()
        val users = if (event.append) {
            (current.users + event.data.users).distinctBy { it.routeId }
        } else {
            event.data.users
        }
        return state.copy(
            followList = current.copy(
                users = users,
                phase = ProfileSectionPhase.Ready,
                error = null,
                nextToken = event.data.nextToken,
            ),
        ).reduction()
    }

    internal fun onFollowListFailed(
        state: ProfileState,
        event: ProfileEvent.FollowListFailed,
    ): ProfileReduction {
        val current = state.followList ?: return state.reduction()
        if (current.kind != event.kind) return state.reduction()
        // A stale anchor can only restart once: the restart is a non-append read, so a
        // second stale answer is an ordinary failure and cannot loop.
        if (event.append && event.staleToken) {
            return state.copy(
                followList = current.copy(
                    users = emptyList(),
                    phase = ProfileSectionPhase.Loading,
                    error = null,
                    nextToken = null,
                ),
            ).reduction(
                ProfileEffect.LoadFollowList(
                    sourceId = state.sourceId,
                    userId = state.userId,
                    kind = current.kind,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        }
        val keepRows = event.append && current.users.isNotEmpty()
        return state.copy(
            followList = current.copy(
                users = if (event.append) current.users else emptyList(),
                phase = if (keepRows) {
                    ProfileSectionPhase.Ready
                } else {
                    ProfileSectionPhase.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onLoadMoreFollowList(state: ProfileState): ProfileReduction {
        val current = state.followList ?: return state.reduction()
        val token = current.nextToken ?: return state.reduction()
        if (current.phase != ProfileSectionPhase.Ready) {
            return state.reduction()
        }
        return state.copy(
            followList = current.copy(
                phase = ProfileSectionPhase.LoadingMore,
                error = null,
            ),
        ).reduction(
            ProfileEffect.LoadFollowList(
                sourceId = state.sourceId,
                userId = state.userId,
                kind = current.kind,
                anchor = PageAnchor.After(token),
                append = true,
            ),
        )
    }

    internal fun onOpenFollowUser(
        state: ProfileState,
        userId: String,
    ): ProfileReduction {
        if (userId.isBlank()) return state.reduction()
        return state.copy(followList = null).reduction(
            ProfileEffect.OpenUser(state.sourceId, userId),
        )
    }
}
