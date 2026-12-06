package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.paging.PageAnchor

/** Tab/section reducer part of [ProfileReducerV2]: tab switching, authored topics, the
 * action streams, load-more and retry. Extracted so no reducer file owns every section. */
internal object ProfileSectionReducerV2 {

    internal fun onSelectTab(state: ProfileStateV2, tab: ProfileTabV2): ProfileReductionV2 {
        if (state.activeTab == tab) return state.reduction()
        val next = state.copy(activeTab = tab)
        if (next.profile?.origin != ProfileOriginV2.Full) return next.reduction()
        return when (tab) {
            ProfileTabV2.Summary -> if (
                next.summaryPhase == ProfileSectionPhaseV2.Idle ||
                next.summaryPhase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    summaryPhase = ProfileSectionPhaseV2.Loading,
                    summaryError = null,
                ).reduction(ProfileEffectV2.LoadSummary(next.sourceId, next.userId))
            } else {
                next.reduction()
            }

            ProfileTabV2.Topics -> if (
                next.topics.phase == ProfileSectionPhaseV2.Idle ||
                next.topics.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    topics = next.topics.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTabV2.Replies -> if (
                next.replies.phase == ProfileSectionPhaseV2.Idle ||
                next.replies.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    replies = next.replies.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                        filter = PROFILE_REPLIES_FILTER,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTabV2.Replies,
                        filter = PROFILE_REPLIES_FILTER,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTabV2.Activity -> if (
                next.activity.phase == ProfileSectionPhaseV2.Idle ||
                next.activity.phase == ProfileSectionPhaseV2.Error
            ) {
                next.copy(
                    activity = next.activity.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTabV2.Activity,
                        filter = next.activity.filter,
                        anchor = PageAnchor.Start,
                        append = false,
                        slice = next.activity.slice,
                    ),
                )
            } else {
                next.reduction()
            }
        }
    }

    internal fun onSelectActivityFilter(
        state: ProfileStateV2,
        filter: ProfileActivityFilterV2,
    ): ProfileReductionV2 {
        // Chips are only real for a source that declared named filters; a relation-only
        // page and a plain activity source keep exactly one unfiltered list.
        if (!state.showsActivityFilters) return state.reduction()
        if (state.activeTab != ProfileTabV2.Activity) return state.reduction()
        // A chip the source cannot serve is not rendered, so a stray event for one is a no-op
        // instead of a request that would only ever fail.
        if (filter !in state.activityFilters) return state.reduction()
        if (filter.matches(state.activity)) return state.reduction()
        return state.copy(
            activity = ProfileActionListV2(
                phase = ProfileSectionPhaseV2.Loading,
                filter = filter.actionFilter,
                slice = filter.slice,
            ),
        ).reduction(
            ProfileEffectV2.LoadActions(
                sourceId = state.sourceId,
                userId = state.userId,
                tab = ProfileTabV2.Activity,
                filter = filter.actionFilter,
                anchor = PageAnchor.Start,
                append = false,
                slice = filter.slice,
            ),
        )
    }

    internal fun onTopicsLoaded(
        state: ProfileStateV2,
        event: ProfileEventV2.TopicsLoaded,
    ): ProfileReductionV2 {
        val next = if (event.append) {
            (state.topics.items + event.data.items).distinctBy { it.id }
        } else {
            event.data.items
        }
        return state.copy(
            topics = ProfileTopicListV2(
                items = next,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                nextToken = event.data.nextToken,
            ),
        ).reduction()
    }

    internal fun onTopicsFailed(
        state: ProfileStateV2,
        event: ProfileEventV2.TopicsFailed,
    ): ProfileReductionV2 {
        if (event.append && event.staleToken) {
            // A stale append token restarts from Start exactly once; the restart is a
            // non-append read, so a second stale answer is an ordinary failure.
            return state.copy(
                topics = ProfileTopicListV2(phase = ProfileSectionPhaseV2.Loading),
            ).reduction(
                ProfileEffectV2.LoadTopics(
                    sourceId = state.sourceId,
                    userId = state.userId,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        }
        val keepRows = event.append && state.topics.items.isNotEmpty()
        return state.copy(
            topics = state.topics.copy(
                items = if (event.append) state.topics.items else emptyList(),
                phase = if (keepRows) {
                    ProfileSectionPhaseV2.Ready
                } else {
                    ProfileSectionPhaseV2.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onActionsLoaded(
        state: ProfileStateV2,
        event: ProfileEventV2.ActionsLoaded,
    ): ProfileReductionV2 {
        val current = state.actionList(event.tab) ?: return state.reduction()
        // The user may have switched to another filter or slice while this page was in
        // flight; a late answer for the old read must not replace the new stream. Both
        // halves of the identity are compared because two plugin slices both carry a
        // `null` filter and would otherwise be indistinguishable.
        if (current.filter != event.filter || current.slice != event.slice) {
            return state.reduction()
        }
        val items = if (event.append) {
            (current.items + event.data.items).distinctBy { it.id }
        } else {
            event.data.items
        }
        return state.withActionList(
            event.tab,
            ProfileActionListV2(
                items = items,
                phase = ProfileSectionPhaseV2.Ready,
                error = null,
                nextToken = event.data.nextToken,
                filter = event.filter,
                slice = event.slice,
            ),
        ).reduction()
    }

    internal fun onActionsFailed(
        state: ProfileStateV2,
        event: ProfileEventV2.ActionsFailed,
    ): ProfileReductionV2 {
        val current = state.actionList(event.tab) ?: return state.reduction()
        if (current.filter != event.filter || current.slice != event.slice) {
            return state.reduction()
        }
        if (event.append && event.staleToken) {
            // Non-append restart: the token is replaced by Start, so this cannot loop.
            return state.withActionList(
                event.tab,
                current.copy(
                    items = emptyList(),
                    phase = ProfileSectionPhaseV2.Loading,
                    error = null,
                    nextToken = null,
                ),
            ).reduction(
                ProfileEffectV2.LoadActions(
                    sourceId = state.sourceId,
                    userId = state.userId,
                    tab = event.tab,
                    filter = event.filter,
                    anchor = PageAnchor.Start,
                    append = false,
                    slice = event.slice,
                ),
            )
        }
        val keepRows = event.append && current.items.isNotEmpty()
        return state.withActionList(
            event.tab,
            current.copy(
                items = if (event.append) current.items else emptyList(),
                phase = if (keepRows) {
                    ProfileSectionPhaseV2.Ready
                } else {
                    ProfileSectionPhaseV2.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onLoadMore(state: ProfileStateV2): ProfileReductionV2 {
        if (state.profile?.origin != ProfileOriginV2.Full) return state.reduction()
        return when (state.activeTab) {
            ProfileTabV2.Topics -> {
                val token = state.topics.nextToken ?: return state.reduction()
                if (state.topics.phase != ProfileSectionPhaseV2.Ready) return state.reduction()
                state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhaseV2.LoadingMore,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        anchor = PageAnchor.After(token),
                        append = true,
                    ),
                )
            }

            ProfileTabV2.Replies, ProfileTabV2.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                val token = list.nextToken ?: return state.reduction()
                if (list.phase != ProfileSectionPhaseV2.Ready) return state.reduction()
                state.withActionList(
                    state.activeTab,
                    list.copy(phase = ProfileSectionPhaseV2.LoadingMore, error = null),
                ).reduction(
                    ProfileEffectV2.LoadActions(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        tab = state.activeTab,
                        filter = list.filter,
                        anchor = PageAnchor.After(token),
                        append = true,
                        slice = list.slice,
                    ),
                )
            }

            ProfileTabV2.Summary -> state.reduction()
        }
    }

    internal fun onRetry(state: ProfileStateV2): ProfileReductionV2 {
        if (state.phase == ProfilePhaseV2.Error ||
            state.phase == ProfilePhaseV2.Empty ||
            state.phase == ProfilePhaseV2.Unsupported
        ) {
            // Unsupported is retried too: a runtime source registration can appear
            // after the first read, and the adapter is the authority on capability.
            return state.load()
        }
        if (state.profile?.origin != ProfileOriginV2.Full) return state.reduction()

        return when (state.activeTab) {
            ProfileTabV2.Summary -> if (state.summaryPhase == ProfileSectionPhaseV2.Error) {
                state.copy(
                    summaryPhase = ProfileSectionPhaseV2.Loading,
                    summaryError = null,
                ).reduction(ProfileEffectV2.LoadSummary(state.sourceId, state.userId))
            } else {
                state.reduction()
            }

            ProfileTabV2.Topics -> when {
                state.topics.phase == ProfileSectionPhaseV2.Error -> state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhaseV2.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffectV2.LoadTopics(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )

                state.topics.error != null && state.topics.items.isNotEmpty() ->
                    onLoadMore(state)

                else -> state.reduction()
            }

            ProfileTabV2.Replies, ProfileTabV2.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                when {
                    list.phase == ProfileSectionPhaseV2.Error -> state.withActionList(
                        state.activeTab,
                        list.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
                    ).reduction(
                        ProfileEffectV2.LoadActions(
                            sourceId = state.sourceId,
                            userId = state.userId,
                            tab = state.activeTab,
                            filter = list.filter,
                            anchor = PageAnchor.Start,
                            append = false,
                        ),
                    )

                    list.error != null && list.items.isNotEmpty() -> onLoadMore(state)
                    else -> state.reduction()
                }
            }
        }
    }

    internal fun onOpenTopic(state: ProfileStateV2, topicId: String): ProfileReductionV2 {
        if (topicId.isBlank()) return state.reduction()
        return state.reduction(ProfileEffectV2.OpenThread(state.sourceId, topicId))
    }
}

internal fun ProfileStateV2.beginActiveTabLoad(): ProfileReductionV2 {
    val profile = profile ?: return reduction()
    if (profile.origin != ProfileOriginV2.Full) return reduction()
    return when (activeTab) {
        ProfileTabV2.Summary -> copy(
            summaryPhase = ProfileSectionPhaseV2.Loading,
            summaryError = null,
        ).reduction(ProfileEffectV2.LoadSummary(sourceId, userId))

        ProfileTabV2.Topics -> copy(
            topics = topics.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
        ).reduction(
            ProfileEffectV2.LoadTopics(
                sourceId = sourceId,
                userId = userId,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )

        ProfileTabV2.Replies -> copy(
            replies = replies.copy(
                phase = ProfileSectionPhaseV2.Loading,
                error = null,
                filter = PROFILE_REPLIES_FILTER,
            ),
        ).reduction(
            ProfileEffectV2.LoadActions(
                sourceId = sourceId,
                userId = userId,
                tab = ProfileTabV2.Replies,
                filter = PROFILE_REPLIES_FILTER,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )

        ProfileTabV2.Activity -> copy(
            activity = activity.copy(phase = ProfileSectionPhaseV2.Loading, error = null),
        ).reduction(
            ProfileEffectV2.LoadActions(
                sourceId = sourceId,
                userId = userId,
                tab = ProfileTabV2.Activity,
                filter = activity.filter,
                anchor = PageAnchor.Start,
                append = false,
                slice = activity.slice,
            ),
        )
    }
}
