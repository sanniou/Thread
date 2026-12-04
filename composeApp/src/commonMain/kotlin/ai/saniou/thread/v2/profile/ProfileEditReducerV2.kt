package ai.saniou.thread.v2.profile

/** Self-profile edit sheet part of [ProfileReducerV2]. */
internal object ProfileEditReducerV2 {

    internal fun onOpenEditProfile(state: ProfileStateV2): ProfileReductionV2 {
        val profile = state.profile ?: return state.reduction()
        if (!profile.canEditProfile || state.edit != null) return state.reduction()
        return state.copy(
            edit = ProfileEditDraftV2(
                nickname = profile.displayName.ifBlank {
                    profile.username.ifBlank { state.userId }
                },
                intro = profile.bio.orEmpty(),
            ),
            avatarError = null,
        ).reduction()
    }

    internal fun onCloseEditProfile(state: ProfileStateV2): ProfileReductionV2 {
        // A save in flight owns the draft: closing would lose the fields that the
        // success event needs to update the header with.
        if (state.edit?.saving == true) return state.reduction()
        return state.copy(edit = null).reduction()
    }

    internal fun onSubmitProfileEdit(state: ProfileStateV2): ProfileReductionV2 {
        val draft = state.edit ?: return state.reduction()
        if (!state.canEditProfile || draft.saving) return state.reduction()
        val validation = validateProfileEditV2(
            nickname = draft.nickname,
            intro = draft.intro,
            birthdayLabel = draft.birthdayLabel,
        )
        if (!validation.isValid) {
            return state.copy(edit = draft.copy(showValidation = true, error = null)).reduction()
        }
        return state.copy(
            edit = draft.copy(saving = true, error = null, showValidation = true),
        ).reduction(
            ProfileEffectV2.SaveProfile(
                sourceId = state.sourceId,
                userId = state.userId,
                nickname = draft.nickname.trim(),
                intro = draft.intro.trim(),
                sex = draft.sex.coerceIn(0, 2),
                birthdayTimeSec = parseBirthdayEpochSecondsV2(draft.birthdayLabel),
            ),
        )
    }

    internal fun onProfileEditSucceeded(
        state: ProfileStateV2,
        message: String?,
    ): ProfileReductionV2 {
        val draft = state.edit ?: return state.reduction()
        val nickname = draft.nickname.trim()
        val intro = draft.intro.trim().ifBlank { null }
        return state.copy(
            edit = null,
            profile = state.profile?.copy(
                displayName = nickname,
                bio = intro,
            ),
            bannerMessage = message?.takeIf { it.isNotBlank() } ?: "资料已更新",
        ).reduction()
    }

    internal fun onUploadAvatar(state: ProfileStateV2): ProfileReductionV2 {
        if (!state.canEditProfile || state.avatarUploading) return state.reduction()
        return state.copy(
            avatarUploading = true,
            avatarError = null,
        ).reduction(ProfileEffectV2.UploadAvatar(state.sourceId, state.userId))
    }

    internal fun onAvatarUploadSucceeded(
        state: ProfileStateV2,
        url: String?,
    ): ProfileReductionV2 {
        val newUrl = url?.takeIf { it.isNotBlank() }
        // A null URL is a cancelled picker or a connector that returned no link:
        // stay silent and never fabricate a new avatar.
        return state.copy(
            avatarUploading = false,
            avatarError = null,
            profile = if (newUrl != null) state.profile?.copy(avatarUrl = newUrl) else state.profile,
            bannerMessage = if (newUrl != null) "头像已更新" else state.bannerMessage,
        ).reduction()
    }
}

internal fun ProfileStateV2.editField(
    transform: ProfileEditDraftV2.() -> ProfileEditDraftV2,
): ProfileReductionV2 {
    val draft = edit ?: return reduction()
    return copy(edit = draft.transform()).reduction()
}
