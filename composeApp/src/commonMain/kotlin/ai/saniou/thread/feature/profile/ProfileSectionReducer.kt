package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.paging.PageAnchor

/** Tab/section reducer part of [ProfileReducer]: tab switching, authored topics, the
 * action streams, load-more and retry. Extracted so no reducer file owns every section. */
internal object ProfileSectionReducer {

    internal fun onSelectTab(state: ProfileState, tab: ProfileTab): ProfileReduction {
        if (state.activeTab == tab) return state.reduction()
        val next = state.copy(activeTab = tab)
        if (next.profile?.origin != ProfileOrigin.Full) return next.reduction()
        return when (tab) {
            ProfileTab.Summary -> if (
                next.summaryPhase == ProfileSectionPhase.Idle ||
                next.summaryPhase == ProfileSectionPhase.Error
            ) {
                next.copy(
                    summaryPhase = ProfileSectionPhase.Loading,
                    summaryError = null,
                ).reduction(ProfileEffect.LoadSummary(next.sourceId, next.userId))
            } else {
                next.reduction()
            }

            ProfileTab.Topics -> if (
                next.topics.phase == ProfileSectionPhase.Idle ||
                next.topics.phase == ProfileSectionPhase.Error
            ) {
                next.copy(
                    topics = next.topics.copy(
                        phase = ProfileSectionPhase.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffect.LoadTopics(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTab.Replies -> if (
                next.replies.phase == ProfileSectionPhase.Idle ||
                next.replies.phase == ProfileSectionPhase.Error
            ) {
                next.copy(
                    replies = next.replies.copy(
                        phase = ProfileSectionPhase.Loading,
                        error = null,
                        filter = PROFILE_REPLIES_FILTER,
                    ),
                ).reduction(
                    ProfileEffect.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTab.Replies,
                        filter = PROFILE_REPLIES_FILTER,
                        anchor = PageAnchor.Start,
                        append = false,
                    ),
                )
            } else {
                next.reduction()
            }

            ProfileTab.Activity -> if (
                next.activity.phase == ProfileSectionPhase.Idle ||
                next.activity.phase == ProfileSectionPhase.Error
            ) {
                next.copy(
                    activity = next.activity.copy(
                        phase = ProfileSectionPhase.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffect.LoadActions(
                        sourceId = next.sourceId,
                        userId = next.userId,
                        tab = ProfileTab.Activity,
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
        state: ProfileState,
        filter: ProfileActivityFilter,
    ): ProfileReduction {
        // Chips are only real for a source that declared named filters; a relation-only
        // page and a plain activity source keep exactly one unfiltered list.
        if (!state.showsActivityFilters) return state.reduction()
        if (state.activeTab != ProfileTab.Activity) return state.reduction()
        // A chip the source cannot serve is not rendered, so a stray event for one is a no-op
        // instead of a request that would only ever fail.
        if (filter !in state.activityFilters) return state.reduction()
        if (filter.matches(state.activity)) return state.reduction()
        return state.copy(
            activity = ProfileActionList(
                phase = ProfileSectionPhase.Loading,
                filter = filter.actionFilter,
                slice = filter.slice,
            ),
        ).reduction(
            ProfileEffect.LoadActions(
                sourceId = state.sourceId,
                userId = state.userId,
                tab = ProfileTab.Activity,
                filter = filter.actionFilter,
                anchor = PageAnchor.Start,
                append = false,
                slice = filter.slice,
            ),
        )
    }

    internal fun onTopicsLoaded(
        state: ProfileState,
        event: ProfileEvent.TopicsLoaded,
    ): ProfileReduction {
        val next = if (event.append) {
            (state.topics.items + event.data.items).distinctBy { it.id }
        } else {
            event.data.items
        }
        return state.copy(
            topics = ProfileTopicList(
                items = next,
                phase = ProfileSectionPhase.Ready,
                error = null,
                nextToken = event.data.nextToken,
            ),
        ).reduction()
    }

    internal fun onTopicsFailed(
        state: ProfileState,
        event: ProfileEvent.TopicsFailed,
    ): ProfileReduction {
        if (event.append && event.staleToken) {
            // A stale append token restarts from Start exactly once; the restart is a
            // non-append read, so a second stale answer is an ordinary failure.
            return state.copy(
                topics = ProfileTopicList(phase = ProfileSectionPhase.Loading),
            ).reduction(
                ProfileEffect.LoadTopics(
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
                    ProfileSectionPhase.Ready
                } else {
                    ProfileSectionPhase.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onActionsLoaded(
        state: ProfileState,
        event: ProfileEvent.ActionsLoaded,
    ): ProfileReduction {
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
            ProfileActionList(
                items = items,
                phase = ProfileSectionPhase.Ready,
                error = null,
                nextToken = event.data.nextToken,
                filter = event.filter,
                slice = event.slice,
            ),
        ).reduction()
    }

    internal fun onActionsFailed(
        state: ProfileState,
        event: ProfileEvent.ActionsFailed,
    ): ProfileReduction {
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
                    phase = ProfileSectionPhase.Loading,
                    error = null,
                    nextToken = null,
                ),
            ).reduction(
                ProfileEffect.LoadActions(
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
                    ProfileSectionPhase.Ready
                } else {
                    ProfileSectionPhase.Error
                },
                error = event.message,
            ),
        ).reduction()
    }

    internal fun onLoadMore(state: ProfileState): ProfileReduction {
        if (state.profile?.origin != ProfileOrigin.Full) return state.reduction()
        return when (state.activeTab) {
            ProfileTab.Topics -> {
                val token = state.topics.nextToken ?: return state.reduction()
                if (state.topics.phase != ProfileSectionPhase.Ready) return state.reduction()
                state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhase.LoadingMore,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffect.LoadTopics(
                        sourceId = state.sourceId,
                        userId = state.userId,
                        anchor = PageAnchor.After(token),
                        append = true,
                    ),
                )
            }

            ProfileTab.Replies, ProfileTab.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                val token = list.nextToken ?: return state.reduction()
                if (list.phase != ProfileSectionPhase.Ready) return state.reduction()
                state.withActionList(
                    state.activeTab,
                    list.copy(phase = ProfileSectionPhase.LoadingMore, error = null),
                ).reduction(
                    ProfileEffect.LoadActions(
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

            ProfileTab.Summary -> state.reduction()
        }
    }

    internal fun onRetry(state: ProfileState): ProfileReduction {
        if (state.phase == ProfilePhase.Error ||
            state.phase == ProfilePhase.Empty ||
            state.phase == ProfilePhase.Unsupported
        ) {
            // Unsupported is retried too: a runtime source registration can appear
            // after the first read, and the adapter is the authority on capability.
            return state.load()
        }
        if (state.profile?.origin != ProfileOrigin.Full) return state.reduction()

        return when (state.activeTab) {
            ProfileTab.Summary -> if (state.summaryPhase == ProfileSectionPhase.Error) {
                state.copy(
                    summaryPhase = ProfileSectionPhase.Loading,
                    summaryError = null,
                ).reduction(ProfileEffect.LoadSummary(state.sourceId, state.userId))
            } else {
                state.reduction()
            }

            ProfileTab.Topics -> when {
                state.topics.phase == ProfileSectionPhase.Error -> state.copy(
                    topics = state.topics.copy(
                        phase = ProfileSectionPhase.Loading,
                        error = null,
                    ),
                ).reduction(
                    ProfileEffect.LoadTopics(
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

            ProfileTab.Replies, ProfileTab.Activity -> {
                val list = state.actionList(state.activeTab) ?: return state.reduction()
                when {
                    list.phase == ProfileSectionPhase.Error -> state.withActionList(
                        state.activeTab,
                        list.copy(phase = ProfileSectionPhase.Loading, error = null),
                    ).reduction(
                        ProfileEffect.LoadActions(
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

    internal fun onOpenTopic(state: ProfileState, topicId: String): ProfileReduction {
        if (topicId.isBlank()) return state.reduction()
        return state.reduction(ProfileEffect.OpenThread(state.sourceId, topicId))
    }
}

internal fun ProfileState.beginActiveTabLoad(): ProfileReduction {
    val profile = profile ?: return reduction()
    if (profile.origin != ProfileOrigin.Full) return reduction()
    return when (activeTab) {
        ProfileTab.Summary -> copy(
            summaryPhase = ProfileSectionPhase.Loading,
            summaryError = null,
        ).reduction(ProfileEffect.LoadSummary(sourceId, userId))

        ProfileTab.Topics -> copy(
            topics = topics.copy(phase = ProfileSectionPhase.Loading, error = null),
        ).reduction(
            ProfileEffect.LoadTopics(
                sourceId = sourceId,
                userId = userId,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )

        ProfileTab.Replies -> copy(
            replies = replies.copy(
                phase = ProfileSectionPhase.Loading,
                error = null,
                filter = PROFILE_REPLIES_FILTER,
            ),
        ).reduction(
            ProfileEffect.LoadActions(
                sourceId = sourceId,
                userId = userId,
                tab = ProfileTab.Replies,
                filter = PROFILE_REPLIES_FILTER,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )

        ProfileTab.Activity -> copy(
            activity = activity.copy(phase = ProfileSectionPhase.Loading, error = null),
        ).reduction(
            ProfileEffect.LoadActions(
                sourceId = sourceId,
                userId = userId,
                tab = ProfileTab.Activity,
                filter = activity.filter,
                anchor = PageAnchor.Start,
                append = false,
                slice = activity.slice,
            ),
        )
    }
}
