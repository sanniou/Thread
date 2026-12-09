package ai.saniou.thread.feature.social

/**
 * Pure reducer for the "管理社交来源" sheet.
 *
 * The reducer owns the local form/confirmation state and decides which real
 * repository call to request; it never assumes that a save, toggle or removal
 * succeeded. Only the matching `*Succeeded` event clears the pending state.
 */
object SocialSourcesReducer {

    fun reduce(
        state: SocialSourcesState,
        event: SocialSourcesEvent,
    ): SocialSourcesReduction = when (event) {
        SocialSourcesEvent.Retry -> state.copy(
            loading = true,
            loadError = null,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffect.Load)

        SocialSourcesEvent.StartAdd -> state.copy(
            form = SocialSourceForm(),
            formError = null,
            notice = null,
            actionError = null,
            pendingRemovalId = null,
        ).reduction()

        is SocialSourcesEvent.StartEdit -> {
            val account = state.account(event.id)
            if (account == null) {
                state.reduction()
            } else {
                state.copy(
                    form = SocialSourceForm.forAccount(account),
                    formError = null,
                    notice = null,
                    actionError = null,
                    pendingRemovalId = null,
                ).reduction()
            }
        }

        is SocialSourcesEvent.DisplayNameChanged -> state.editForm {
            it.copy(displayName = event.value)
        }

        is SocialSourcesEvent.BaseUrlChanged -> state.editForm {
            it.copy(baseUrl = event.value)
        }

        is SocialSourcesEvent.AccessTokenChanged -> state.editForm {
            it.copy(accessToken = event.value)
        }

        SocialSourcesEvent.CancelForm -> {
            if (state.saving) {
                state.reduction()
            } else {
                state.copy(form = null, formError = null).reduction()
            }
        }

        SocialSourcesEvent.Save -> onSave(state)

        is SocialSourcesEvent.Toggle -> onToggle(state, event.id, event.enabled)

        is SocialSourcesEvent.RequestRemove -> {
            if (state.account(event.id) == null || state.removingId != null) {
                state.reduction()
            } else {
                state.copy(
                    pendingRemovalId = event.id,
                    actionError = null,
                    notice = null,
                ).reduction()
            }
        }

        SocialSourcesEvent.CancelRemove -> state.copy(pendingRemovalId = null).reduction()

        is SocialSourcesEvent.ConfirmRemove -> onConfirmRemove(state, event.id)

        SocialSourcesEvent.DismissNotice -> state.copy(
            notice = null,
            actionError = null,
        ).reduction()

        is SocialSourcesEvent.Loaded -> state.copy(
            accounts = event.accounts.sortedBy { it.name },
            loading = false,
            loadError = null,
        ).reduction()

        is SocialSourcesEvent.LoadFailed -> state.copy(
            loading = false,
            loadError = event.message.ifBlank { "加载社交来源失败" },
        ).reduction()

        is SocialSourcesEvent.SaveSucceeded -> {
            val accounts = (state.accounts.filterNot { it.id == event.account.id } + event.account)
                .sortedBy { it.name }
            state.copy(
                accounts = accounts,
                form = null,
                saving = false,
                formError = null,
                notice = "已保存「${event.account.name}」",
                actionError = null,
            ).reduction()
        }

        is SocialSourcesEvent.SaveFailed -> state.copy(
            saving = false,
            formError = event.message.ifBlank { "保存社交来源失败" },
        ).reduction()

        is SocialSourcesEvent.ToggleSucceeded -> {
            val name = state.account(event.id)?.name ?: event.id
            state.copy(
                accounts = state.accounts.map {
                    if (it.id == event.id) it.copy(enabled = event.enabled) else it
                },
                togglingIds = state.togglingIds - event.id,
                notice = if (event.enabled) "已启用「$name」" else "已停用「$name」",
                actionError = null,
            ).reduction()
        }

        is SocialSourcesEvent.ToggleFailed -> state.copy(
            togglingIds = state.togglingIds - event.id,
            actionError = event.message.ifBlank { "切换社交来源状态失败" },
        ).reduction()

        is SocialSourcesEvent.RemoveSucceeded -> {
            val name = state.account(event.id)?.name ?: event.id
            state.copy(
                accounts = state.accounts.filterNot { it.id == event.id },
                removingId = null,
                pendingRemovalId = state.pendingRemovalId?.takeUnless { it == event.id },
                form = state.form?.takeUnless { it.id == event.id },
                notice = "已删除「$name」",
                actionError = null,
            ).reduction()
        }

        is SocialSourcesEvent.RemoveFailed -> state.copy(
            removingId = null,
            actionError = event.message.ifBlank { "删除社交来源失败" },
        ).reduction()
    }

    private fun onSave(state: SocialSourcesState): SocialSourcesReduction {
        val form = state.form ?: return state.reduction()
        if (state.saving) return state.reduction()
        if (!state.canSave) {
            return state.copy(formError = missingFieldsMessage(form)).reduction()
        }
        return state.copy(
            saving = true,
            formError = null,
            notice = null,
            actionError = null,
        ).reduction(
            SocialSourcesEffect.Save(
                SocialSourceDraft(
                    id = form.id,
                    displayName = form.displayName,
                    baseUrl = form.baseUrl,
                    accessToken = form.accessToken,
                ),
            ),
        )
    }

    private fun onToggle(
        state: SocialSourcesState,
        id: String,
        enabled: Boolean,
    ): SocialSourcesReduction {
        val account = state.account(id) ?: return state.reduction()
        if (account.enabled == enabled || id in state.togglingIds) return state.reduction()
        return state.copy(
            togglingIds = state.togglingIds + id,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffect.SetEnabled(id, enabled))
    }

    private fun onConfirmRemove(
        state: SocialSourcesState,
        id: String,
    ): SocialSourcesReduction {
        if (state.account(id) == null || state.removingId != null) return state.reduction()
        return state.copy(
            pendingRemovalId = null,
            removingId = id,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffect.Remove(id))
    }

    private fun SocialSourcesState.editForm(
        transform: (SocialSourceForm) -> SocialSourceForm,
    ): SocialSourcesReduction {
        val form = form ?: return reduction()
        return copy(form = transform(form), formError = null).reduction()
    }

    private fun missingFieldsMessage(form: SocialSourceForm): String = when {
        form.displayName.isBlank() -> "请填写来源名称"
        form.baseUrl.isBlank() -> "请填写服务器地址"
        form.isNew && form.accessToken.isBlank() -> "新来源需要访问令牌"
        else -> "请检查来源信息"
    }
}
