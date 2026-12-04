package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.paging.PageAnchor

/** Follower/following sheet part of [ProfileReducerV2]: one connector list, token paging. */
internal object ProfileFollowReducerV2 {

    internal fun onOpenFollowList(
        state: ProfileStateV2,
        kind: ProfileFollowKindV2,
    ): ProfileReductionV2 {
        if (state.profile?.supportsFollowLists != true) return state.reduction()
        val current = state.followList
        if (current?.kind == kind) {
            if (current.phase != ProfileSectionPhaseV2.Error) return state.reduction()
            // Retry the failed first page instead of reopening a blank sheet.
            return state.copy(
                followList = current.copy(
                    phase = ProfileSectionPhaseV2.Loading,
                    error = null,
                ),
            ).reduction(
                ProfileEffectV2.LoadFollowList(
                    sourceId = state.sourceId,
                    userId = state.userId,
                    kind = kind,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        }
        return state.copy(
            followList = ProfileFollowListV2(
                kind = kind,
                phase = ProfileSectionPhaseV2.Loading,
            ),
        ).reduction(
            ProfileEffectV2.LoadFollowList(
                sourceId = state.sourceId,
                userId = state.userId,
                kind = kind,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )
    }

    internal fun onFollowListLoaded(
        state: ProfileStateV2,
        event: ProfileEventV2.FollowListLoaded,
    ): ProfileReductionV2 {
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
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                nextToken = event.data.nextToken,
            ),
        ).reduction()
    }

    internal fun onFollowListFailed(
        state: ProfileStateV2,
        event: ProfileEventV2.FollowListFailed,
    ): ProfileReductionV2 {
        val current = state.followList ?: return state.reduction()
        if (current.kind != event.kind) return state.reduction()
        // A stale anchor can only restart once: the restart is a non-append read, so a
        // second stale answer is an ordinary failure and cannot loop.
        if (event.append && event.staleToken) {
            return state.copy(
                followList = current.copy(
                    users = emptyList(),
                    phase = ProfileSectionPhaseV2.Loading,
                    error = null,
                    nextToken = null,
                ),
            ).reduction(
                ProfileEffectV2.LoadFollowList(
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
                    ProfileSectionPhaseV2.Ready
                } else {
                    ProfileSectionPhaseV2.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onLoadMoreFollowList(state: ProfileStateV2): ProfileReductionV2 {
        val current = state.followList ?: return state.reduction()
        val token = current.nextToken ?: return state.reduction()
        if (current.phase != ProfileSectionPhaseV2.Ready) {
            return state.reduction()
        }
        return state.copy(
            followList = current.copy(
                phase = ProfileSectionPhaseV2.LoadingMore,
                error = null,
            ),
        ).reduction(
            ProfileEffectV2.LoadFollowList(
                sourceId = state.sourceId,
                userId = state.userId,
                kind = current.kind,
                anchor = PageAnchor.After(token),
                append = true,
            ),
        )
    }

    internal fun onOpenFollowUser(
        state: ProfileStateV2,
        userId: String,
    ): ProfileReductionV2 {
        if (userId.isBlank()) return state.reduction()
        return state.copy(followList = null).reduction(
            ProfileEffectV2.OpenUser(state.sourceId, userId),
        )
    }
}
