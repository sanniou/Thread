package ai.saniou.thread.feature.profile

/** Discourse user-actions filter `5` is the replies/posts stream. */
internal const val PROFILE_REPLIES_FILTER = "5"

internal fun ProfileState.withActionList(
    tab: ProfileTab,
    list: ProfileActionList,
): ProfileState = when (tab) {
    ProfileTab.Replies -> copy(replies = list)
    ProfileTab.Activity -> copy(activity = list)
    ProfileTab.Summary, ProfileTab.Topics -> this
}

internal fun ProfileState.reduction(vararg effects: ProfileEffect): ProfileReduction =
    ProfileReduction(this, effects.toList())

internal fun ProfileState.reduction(effects: List<ProfileEffect>): ProfileReduction =
    ProfileReduction(this, effects)
