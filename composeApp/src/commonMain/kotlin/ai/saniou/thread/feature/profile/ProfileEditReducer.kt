package ai.saniou.thread.feature.profile

/** Self-profile edit sheet part of [ProfileReducer]. */
internal object ProfileEditReducer {

    internal fun onOpenEditProfile(state: ProfileState): ProfileReduction {
        val profile = state.profile ?: return state.reduction()
        if (!profile.canEditProfile || state.edit != null) return state.reduction()
        return state.copy(
            edit = ProfileEditDraft(
                nickname = profile.displayName.ifBlank {
                    profile.username.ifBlank { state.userId }
                },
                intro = profile.bio.orEmpty(),
            ),
            avatarError = null,
        ).reduction()
    }

    internal fun onCloseEditProfile(state: ProfileState): ProfileReduction {
        // A save in flight owns the draft: closing would lose the fields that the
        // success event needs to update the header with.
        if (state.edit?.saving == true) return state.reduction()
        return state.copy(edit = null).reduction()
    }

    internal fun onSubmitProfileEdit(state: ProfileState): ProfileReduction {
        val draft = state.edit ?: return state.reduction()
        if (!state.canEditProfile || draft.saving) return state.reduction()
        val validation = validateProfileEdit(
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
            ProfileEffect.SaveProfile(
                sourceId = state.sourceId,
                userId = state.userId,
                nickname = draft.nickname.trim(),
                intro = draft.intro.trim(),
                sex = draft.sex.coerceIn(0, 2),
                birthdayTimeSec = parseBirthdayEpochSeconds(draft.birthdayLabel),
            ),
        )
    }

    internal fun onProfileEditSucceeded(
        state: ProfileState,
        message: String?,
    ): ProfileReduction {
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

    internal fun onUploadAvatar(state: ProfileState): ProfileReduction {
        if (!state.canEditProfile || state.avatarUploading) return state.reduction()
        return state.copy(
            avatarUploading = true,
            avatarError = null,
        ).reduction(ProfileEffect.UploadAvatar(state.sourceId, state.userId))
    }

    internal fun onAvatarUploadSucceeded(
        state: ProfileState,
        url: String?,
    ): ProfileReduction {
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

internal fun ProfileState.editField(
    transform: ProfileEditDraft.() -> ProfileEditDraft,
): ProfileReduction {
    val draft = edit ?: return reduction()
    return copy(edit = draft.transform()).reduction()
}
