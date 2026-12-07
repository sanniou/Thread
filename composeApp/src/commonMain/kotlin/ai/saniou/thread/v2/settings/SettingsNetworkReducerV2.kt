package ai.saniou.thread.v2.settings

/**
 * Reducer for the network slice of Settings.
 *
 * Mirrors [SettingsReducerV2]'s contract on its own revision counter:
 * - discrete controls (provider, CDN toggle) save immediately and roll back on failure;
 * - free-text controls (custom DoH URL, CDN base) only change a draft and require an
 *   explicit commit, so a half-typed URL never reaches the repository;
 * - a newer edit wins: results for older revisions, and diagnostics for older test
 *   tokens, are dropped instead of overwriting current state.
 *
 * Every branch keeps `state.network.loaded` honest: nothing is saved or tested before
 * the persisted values have been read once, otherwise the first save would overwrite
 * keys with defaults the user never chose.
 */
internal object SettingsNetworkReducerV2 {

    fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        when (event) {
            SettingsEventV2.NetworkRequested -> onRequested(state)
            is SettingsEventV2.NetworkLoaded -> onLoaded(state, event.settings)
            is SettingsEventV2.NetworkLoadFailed -> onLoadFailed(state, event.message)
            is SettingsEventV2.DohProviderSelected -> onProviderSelected(state, event.provider)
            is SettingsEventV2.DohCustomUrlChanged -> onCustomUrlChanged(state, event.value)
            SettingsEventV2.DohCustomUrlCommitted -> onCustomUrlCommitted(state)
            is SettingsEventV2.ImageCdnToggled -> onCdnToggled(state, event.enabled)
            is SettingsEventV2.ImageCdnBaseChanged -> onCdnBaseChanged(state, event.value)
            SettingsEventV2.ImageCdnBaseCommitted -> onCdnBaseCommitted(state)
            is SettingsEventV2.ProxyTypeSelected -> onProxyTypeSelected(state, event.type)
            is SettingsEventV2.ProxyHostChanged -> onProxyHostChanged(state, event.value)
            is SettingsEventV2.ProxyPortChanged -> onProxyPortChanged(state, event.value)
            is SettingsEventV2.ProxyUsernameChanged -> onProxyUsernameChanged(state, event.value)
            is SettingsEventV2.ProxyPasswordChanged -> onProxyPasswordChanged(state, event.value)
            SettingsEventV2.ProxyCommitted -> onProxyCommitted(state)
            SettingsEventV2.ProxyTestRequested -> onProxyTestRequested(state)
            is SettingsEventV2.ProxyTestSucceeded ->
                onProxyTestSucceeded(state, event.token, event.result)
            is SettingsEventV2.ProxyTestFailed -> onProxyTestFailed(state, event.token, event.message)
            is SettingsEventV2.ConnectTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(timeoutConnectMillis = event.millis),
            )
            is SettingsEventV2.RequestTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(timeoutRequestMillis = event.millis),
            )
            is SettingsEventV2.SourceTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(
                    sourceTimeoutMillis = state.network.settings.sourceTimeoutMillis +
                        (event.sourceId to event.millis),
                ),
            )
            is SettingsEventV2.RateConcurrencySelected -> onRateLimitChanged(
                state,
                state.network.settings.copy(rateConcurrency = event.value),
            )
            is SettingsEventV2.RateWindowSelected -> onRateLimitChanged(
                state,
                state.network.settings.copy(rateWindowRequests = event.value),
            )
            is SettingsEventV2.EngineHealthChanged ->
                withNetwork(state) { it.copy(engineHealth = event.snapshot) }
            SettingsEventV2.TestDohRequested -> onTestRequested(state)
            is SettingsEventV2.TestDohSucceeded -> onTestSucceeded(state, event.token, event.result)
            is SettingsEventV2.TestDohFailed -> onTestFailed(state, event.token, event.message)
            is SettingsEventV2.NetworkSaveSucceeded ->
                onSaveSucceeded(state, event.revision, event.saved)

            is SettingsEventV2.NetworkSaveFailed -> onSaveFailed(state, event.revision, event.message)
            SettingsEventV2.DismissNetworkFeedback -> withNetwork(state) { it.copy(feedback = null) }
            // Not a network event; the caller only routes network events here.
            else -> state.reduction()
        }

    private fun onRequested(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        if (network.loaded || network.loading) return state.reduction()
        return withNetwork(state, SettingsEffectV2.LoadNetwork) { it.copy(loading = true) }
    }

    private fun onLoaded(
        state: SettingsStateV2,
        saved: NetworkSettingsV2,
    ): SettingsReductionV2 {
        val network = state.network
        // A save in flight already applied a newer optimistic value; the repository
        // emission is the old one, so only the loading flags may change.
        if (network.saving) {
            return withNetwork(state) { it.copy(loading = false, loaded = true) }
        }
        val firstLoad = !network.loaded
        return withNetwork(state) {
            it.copy(
                settings = saved,
                lastSaved = saved,
                // On first load the drafts are empty by construction, so "dirty"
                // is meaningless until the persisted value is adopted.
                customUrlDraft = if (firstLoad || !it.customUrlDirty) saved.customUrl else it.customUrlDraft,
                cdnBaseDraft = if (firstLoad || !it.cdnBaseDirty) saved.imageCdnBase else it.cdnBaseDraft,
                proxyHostDraft = if (firstLoad || !it.proxyHostDirty) saved.proxyHost else it.proxyHostDraft,
                proxyPortDraft = if (firstLoad || !it.proxyPortDirty) {
                    saved.proxyPort.takeIf { port -> port > 0 }?.toString().orEmpty()
                } else {
                    it.proxyPortDraft
                },
                proxyUsernameDraft = if (firstLoad || !it.proxyCredentialsDirty) {
                    saved.proxyUsername
                } else {
                    it.proxyUsernameDraft
                },
                proxyPasswordDraft = if (firstLoad || !it.proxyCredentialsDirty) {
                    saved.proxyPassword
                } else {
                    it.proxyPasswordDraft
                },
                loading = false,
                loaded = true,
                loadError = null,
            )
        }
    }

    private fun onLoadFailed(state: SettingsStateV2, message: String): SettingsReductionV2 =
        // Stay `loaded = false`: with no persisted values on screen, a save would
        // write defaults the user never chose. The section shows a retry instead.
        withNetwork(state) {
            it.copy(loading = false, loaded = false, loadError = message)
        }

    private fun onProviderSelected(
        state: SettingsStateV2,
        provider: NetworkDohProviderV2,
    ): SettingsReductionV2 {
        val network = state.network
        if (provider == network.settings.provider) return state.reduction()
        return save(
            state,
            network.settings.copy(provider = provider),
            // A result from the previous endpoint says nothing about the new one.
            resetTest = true,
        )
    }

    private fun onCustomUrlChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) {
            it.copy(customUrlDraft = value, testPhase = DohTestPhaseV2.Idle, feedback = null)
        }

    private fun onCustomUrlCommitted(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        if (network.settings.provider != NetworkDohProviderV2.Custom) return state.reduction()
        network.customUrlError?.let { error ->
            return withNetwork(state) { it.copy(feedback = SettingsFeedbackV2.Failed(error)) }
        }
        if (!network.customUrlDirty || !network.loaded) return state.reduction()
        return save(state, network.settings.copy(customUrl = network.customUrlDraft.trim()))
    }

    private fun onCdnToggled(state: SettingsStateV2, enabled: Boolean): SettingsReductionV2 {
        val network = state.network
        if (enabled == network.settings.imageCdnEnabled) return state.reduction()
        return save(state, network.settings.copy(imageCdnEnabled = enabled))
    }

    private fun onCdnBaseChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) { it.copy(cdnBaseDraft = value, feedback = null) }

    private fun onCdnBaseCommitted(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        network.cdnBaseError?.let { error ->
            return withNetwork(state) { it.copy(feedback = SettingsFeedbackV2.Failed(error)) }
        }
        if (!network.cdnBaseDirty || !network.loaded) return state.reduction()
        return save(state, network.settings.copy(imageCdnBase = network.cdnBaseDraft.trim()))
    }

    private fun onProxyTypeSelected(
        state: SettingsStateV2,
        type: NetworkProxyTypeV2,
    ): SettingsReductionV2 {
        val network = state.network
        if (type == network.settings.proxyType) return state.reduction()
        // Turning the proxy off keeps host/port persisted so re-enabling restores them;
        // the engine stops reading them the moment the type is Off.
        return save(state, network.settings.copy(proxyType = type))
    }

    private fun onProxyHostChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) {
            it.copy(proxyHostDraft = value, proxyTestPhase = ProxyTestPhaseV2.Idle, feedback = null)
        }

    private fun onProxyUsernameChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) {
            it.copy(
                proxyUsernameDraft = value.filterNot(Char::isWhitespace),
                proxyTestPhase = ProxyTestPhaseV2.Idle,
                feedback = null,
            )
        }

    private fun onProxyPasswordChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) {
            it.copy(
                proxyPasswordDraft = value,
                proxyTestPhase = ProxyTestPhaseV2.Idle,
                feedback = null,
            )
        }

    private fun onProxyPortChanged(state: SettingsStateV2, value: String): SettingsReductionV2 =
        withNetwork(state) {
            // Digits only: the field cannot produce a value that fails as "not a number".
            it.copy(
                proxyPortDraft = value.filter(Char::isDigit).take(5),
                proxyTestPhase = ProxyTestPhaseV2.Idle,
                feedback = null,
            )
        }

    private fun onProxyCommitted(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        if (!network.settings.proxyType.isEnabled) return state.reduction()
        val error = network.proxyHostError ?: network.proxyPortError
        if (error != null) {
            return withNetwork(state) { it.copy(feedback = SettingsFeedbackV2.Failed(error)) }
        }
        if (!network.proxyDirty || !network.loaded) return state.reduction()
        val port = network.proxyPortDraft.trim().toIntOrNull() ?: return state.reduction()
        return save(
            state,
            network.settings.copy(
                proxyHost = network.proxyHostDraft.trim(),
                proxyPort = port,
                proxyUsername = network.proxyUsernameDraft.trim(),
                proxyPassword = network.proxyPasswordDraft,
            ),
        )
    }

    /**
     * The test uses the values currently typed, not the persisted ones, so a user can verify
     * a proxy before saving it. A half-filled proxy fails immediately with the same message
     * the field already shows.
     */
    private fun onProxyTestRequested(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        if (!network.loaded) return state.reduction()
        if (network.proxyTestPhase == ProxyTestPhaseV2.Running) return state.reduction()
        val proxy = network.proxyCandidate
            ?: return withNetwork(state) {
                it.copy(
                    proxyTestPhase = ProxyTestPhaseV2.Failure(
                        network.proxyHostError ?: network.proxyPortError ?: "先填写可用的代理地址",
                    ),
                )
            }
        val token = network.proxyTestToken + 1
        return SettingsReductionV2(
            state.copy(
                network = network.copy(
                    proxyTestToken = token,
                    proxyTestPhase = ProxyTestPhaseV2.Running,
                    feedback = null,
                ),
            ),
            listOf(SettingsEffectV2.TestProxy(proxy, token)),
        )
    }

    private fun onProxyTestSucceeded(
        state: SettingsStateV2,
        token: Long,
        result: ProxyTestResultV2,
    ): SettingsReductionV2 {
        if (token != state.network.proxyTestToken) return state.reduction()
        return withNetwork(state) { it.copy(proxyTestPhase = ProxyTestPhaseV2.Success(result)) }
    }

    private fun onProxyTestFailed(
        state: SettingsStateV2,
        token: Long,
        message: String,
    ): SettingsReductionV2 {
        if (token != state.network.proxyTestToken) return state.reduction()
        return withNetwork(state) { it.copy(proxyTestPhase = ProxyTestPhaseV2.Failure(message)) }
    }

    /** Timeouts and rate limits are plain persisted values: optimistic save with rollback. */
    private fun onTimeoutsChanged(
        state: SettingsStateV2,
        next: NetworkSettingsV2,
    ): SettingsReductionV2 = save(state, next)

    private fun onRateLimitChanged(
        state: SettingsStateV2,
        next: NetworkSettingsV2,
    ): SettingsReductionV2 = save(state, next)

    private fun onTestRequested(state: SettingsStateV2): SettingsReductionV2 {
        val network = state.network
        if (!network.loaded) return state.reduction()
        if (network.testPhase == DohTestPhaseV2.Running) return state.reduction()
        val endpoint = network.testEndpoint
        if (endpoint == null) {
            val message = network.customUrlError ?: "先选择一个 DoH 服务再测试"
            return withNetwork(state) {
                it.copy(testPhase = DohTestPhaseV2.Failure(message), feedback = null)
            }
        }
        val token = network.testToken + 1
        val customUrl = if (network.provider == NetworkDohProviderV2.Custom) endpoint else ""
        return SettingsReductionV2(
            state.copy(
                network = network.copy(
                    testToken = token,
                    testPhase = DohTestPhaseV2.Running,
                    feedback = null,
                ),
            ),
            listOf(SettingsEffectV2.TestDoh(network.provider, customUrl, token)),
        )
    }

    private fun onTestSucceeded(
        state: SettingsStateV2,
        token: Long,
        result: DohTestResult,
    ): SettingsReductionV2 {
        if (token != state.network.testToken) return state.reduction()
        return withNetwork(state) { it.copy(testPhase = DohTestPhaseV2.Success(result)) }
    }

    private fun onTestFailed(
        state: SettingsStateV2,
        token: Long,
        message: String,
    ): SettingsReductionV2 {
        if (token != state.network.testToken) return state.reduction()
        return withNetwork(state) { it.copy(testPhase = DohTestPhaseV2.Failure(message)) }
    }

    private fun onSaveSucceeded(
        state: SettingsStateV2,
        revision: Long,
        saved: NetworkSettingsV2,
    ): SettingsReductionV2 {
        val latest = revision == state.network.revision
        return withNetwork(state) {
            it.copy(
                // A stale success still persisted something: remember it as the
                // rollback floor, but keep the newer optimistic value on screen.
                settings = if (latest) saved else it.settings,
                lastSaved = saved,
                saving = if (latest) false else it.saving,
                feedback = if (latest) SettingsFeedbackV2.Saved else it.feedback,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsStateV2,
        revision: Long,
        message: String?,
    ): SettingsReductionV2 {
        if (revision != state.network.revision) return state.reduction()
        return withNetwork(state) {
            it.copy(
                settings = it.lastSaved,
                saving = false,
                feedback = SettingsFeedbackV2.Failed(
                    message ?: "网络设置未保存，已恢复上一次的值",
                ),
            )
        }
    }

    /** Shared optimistic-save path; the edge slice reuses it so there is one write contract. */
    internal fun save(
        state: SettingsStateV2,
        next: NetworkSettingsV2,
        resetTest: Boolean = false,
    ): SettingsReductionV2 {
        val network = state.network
        if (!network.loaded || next == network.settings) return state.reduction()
        val revision = network.revision + 1
        return SettingsReductionV2(
            state.copy(
                network = network.copy(
                    settings = next,
                    revision = revision,
                    saving = true,
                    feedback = null,
                    testPhase = if (resetTest) DohTestPhaseV2.Idle else network.testPhase,
                ),
            ),
            listOf(SettingsEffectV2.SaveNetwork(next, revision)),
        )
    }

    private fun withNetwork(
        state: SettingsStateV2,
        vararg effects: SettingsEffectV2,
        update: (NetworkStateV2) -> NetworkStateV2,
    ): SettingsReductionV2 {
        val next = update(state.network)
        val nextState = if (next == state.network) state else state.copy(network = next)
        return SettingsReductionV2(nextState, effects.toList())
    }
}
