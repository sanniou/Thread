package ai.saniou.thread.v2.social

/**
 * Pure reducer for the "管理社交来源" sheet.
 *
 * The reducer owns the local form/confirmation state and decides which real
 * repository call to request; it never assumes that a save, toggle or removal
 * succeeded. Only the matching `*Succeeded` event clears the pending state.
 */
object SocialSourcesReducerV2 {

    fun reduce(
        state: SocialSourcesStateV2,
        event: SocialSourcesEventV2,
    ): SocialSourcesReductionV2 = when (event) {
        SocialSourcesEventV2.Retry -> state.copy(
            loading = true,
            loadError = null,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffectV2.Load)

        SocialSourcesEventV2.StartAdd -> state.copy(
            form = SocialSourceFormV2(),
            formError = null,
            notice = null,
            actionError = null,
            pendingRemovalId = null,
        ).reduction()

        is SocialSourcesEventV2.StartEdit -> {
            val account = state.account(event.id)
            if (account == null) {
                state.reduction()
            } else {
                state.copy(
                    form = SocialSourceFormV2.forAccount(account),
                    formError = null,
                    notice = null,
                    actionError = null,
                    pendingRemovalId = null,
                ).reduction()
            }
        }

        is SocialSourcesEventV2.DisplayNameChanged -> state.editForm {
            it.copy(displayName = event.value)
        }

        is SocialSourcesEventV2.BaseUrlChanged -> state.editForm {
            it.copy(baseUrl = event.value)
        }

        is SocialSourcesEventV2.AccessTokenChanged -> state.editForm {
            it.copy(accessToken = event.value)
        }

        SocialSourcesEventV2.CancelForm -> {
            if (state.saving) {
                state.reduction()
            } else {
                state.copy(form = null, formError = null).reduction()
            }
        }

        SocialSourcesEventV2.Save -> onSave(state)

        is SocialSourcesEventV2.Toggle -> onToggle(state, event.id, event.enabled)

        is SocialSourcesEventV2.RequestRemove -> {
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

        SocialSourcesEventV2.CancelRemove -> state.copy(pendingRemovalId = null).reduction()

        is SocialSourcesEventV2.ConfirmRemove -> onConfirmRemove(state, event.id)

        SocialSourcesEventV2.DismissNotice -> state.copy(
            notice = null,
            actionError = null,
        ).reduction()

        is SocialSourcesEventV2.Loaded -> state.copy(
            accounts = event.accounts.sortedBy { it.name },
            loading = false,
            loadError = null,
        ).reduction()

        is SocialSourcesEventV2.LoadFailed -> state.copy(
            loading = false,
            loadError = event.message.ifBlank { "加载社交来源失败" },
        ).reduction()

        is SocialSourcesEventV2.SaveSucceeded -> {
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

        is SocialSourcesEventV2.SaveFailed -> state.copy(
            saving = false,
            formError = event.message.ifBlank { "保存社交来源失败" },
        ).reduction()

        is SocialSourcesEventV2.ToggleSucceeded -> {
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

        is SocialSourcesEventV2.ToggleFailed -> state.copy(
            togglingIds = state.togglingIds - event.id,
            actionError = event.message.ifBlank { "切换社交来源状态失败" },
        ).reduction()

        is SocialSourcesEventV2.RemoveSucceeded -> {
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

        is SocialSourcesEventV2.RemoveFailed -> state.copy(
            removingId = null,
            actionError = event.message.ifBlank { "删除社交来源失败" },
        ).reduction()
    }

    private fun onSave(state: SocialSourcesStateV2): SocialSourcesReductionV2 {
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
            SocialSourcesEffectV2.Save(
                SocialSourceDraftV2(
                    id = form.id,
                    displayName = form.displayName,
                    baseUrl = form.baseUrl,
                    accessToken = form.accessToken,
                ),
            ),
        )
    }

    private fun onToggle(
        state: SocialSourcesStateV2,
        id: String,
        enabled: Boolean,
    ): SocialSourcesReductionV2 {
        val account = state.account(id) ?: return state.reduction()
        if (account.enabled == enabled || id in state.togglingIds) return state.reduction()
        return state.copy(
            togglingIds = state.togglingIds + id,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffectV2.SetEnabled(id, enabled))
    }

    private fun onConfirmRemove(
        state: SocialSourcesStateV2,
        id: String,
    ): SocialSourcesReductionV2 {
        if (state.account(id) == null || state.removingId != null) return state.reduction()
        return state.copy(
            pendingRemovalId = null,
            removingId = id,
            notice = null,
            actionError = null,
        ).reduction(SocialSourcesEffectV2.Remove(id))
    }

    private fun SocialSourcesStateV2.editForm(
        transform: (SocialSourceFormV2) -> SocialSourceFormV2,
    ): SocialSourcesReductionV2 {
        val form = form ?: return reduction()
        return copy(form = transform(form), formError = null).reduction()
    }

    private fun missingFieldsMessage(form: SocialSourceFormV2): String = when {
        form.displayName.isBlank() -> "请填写来源名称"
        form.baseUrl.isBlank() -> "请填写服务器地址"
        form.isNew && form.accessToken.isBlank() -> "新来源需要访问令牌"
        else -> "请检查来源信息"
    }
}
