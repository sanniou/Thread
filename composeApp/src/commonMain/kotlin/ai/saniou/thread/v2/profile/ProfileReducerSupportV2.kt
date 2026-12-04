package ai.saniou.thread.v2.profile

/** Discourse user-actions filter `5` is the replies/posts stream. */
internal const val PROFILE_REPLIES_FILTER = "5"

internal fun ProfileStateV2.withActionList(
    tab: ProfileTabV2,
    list: ProfileActionListV2,
): ProfileStateV2 = when (tab) {
    ProfileTabV2.Replies -> copy(replies = list)
    ProfileTabV2.Activity -> copy(activity = list)
    ProfileTabV2.Summary, ProfileTabV2.Topics -> this
}

internal fun ProfileStateV2.reduction(vararg effects: ProfileEffectV2): ProfileReductionV2 =
    ProfileReductionV2(this, effects.toList())

internal fun ProfileStateV2.reduction(effects: List<ProfileEffectV2>): ProfileReductionV2 =
    ProfileReductionV2(this, effects)
