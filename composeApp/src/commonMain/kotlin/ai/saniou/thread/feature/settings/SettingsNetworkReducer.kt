package ai.saniou.thread.feature.settings

/**
 * Reducer for the network slice of Settings.
 *
 * Mirrors [SettingsReducer]'s contract on its own revision counter:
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
internal object SettingsNetworkReducer {

    fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        when (event) {
            SettingsEvent.NetworkRequested -> onRequested(state)
            is SettingsEvent.NetworkLoaded -> onLoaded(state, event.settings)
            is SettingsEvent.NetworkLoadFailed -> onLoadFailed(state, event.message)
            is SettingsEvent.DohProviderSelected -> onProviderSelected(state, event.provider)
            is SettingsEvent.DohCustomUrlChanged -> onCustomUrlChanged(state, event.value)
            SettingsEvent.DohCustomUrlCommitted -> onCustomUrlCommitted(state)
            is SettingsEvent.ImageCdnToggled -> onCdnToggled(state, event.enabled)
            is SettingsEvent.ImageCdnBaseChanged -> onCdnBaseChanged(state, event.value)
            SettingsEvent.ImageCdnBaseCommitted -> onCdnBaseCommitted(state)
            is SettingsEvent.ProxyTypeSelected -> onProxyTypeSelected(state, event.type)
            is SettingsEvent.ProxyHostChanged -> onProxyHostChanged(state, event.value)
            is SettingsEvent.ProxyPortChanged -> onProxyPortChanged(state, event.value)
            is SettingsEvent.ProxyUsernameChanged -> onProxyUsernameChanged(state, event.value)
            is SettingsEvent.ProxyPasswordChanged -> onProxyPasswordChanged(state, event.value)
            SettingsEvent.ProxyCommitted -> onProxyCommitted(state)
            SettingsEvent.ProxyTestRequested -> onProxyTestRequested(state)
            is SettingsEvent.ProxyTestSucceeded ->
                onProxyTestSucceeded(state, event.token, event.result)
            is SettingsEvent.ProxyTestFailed -> onProxyTestFailed(state, event.token, event.message)
            is SettingsEvent.ConnectTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(timeoutConnectMillis = event.millis),
            )
            is SettingsEvent.RequestTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(timeoutRequestMillis = event.millis),
            )
            is SettingsEvent.SourceTimeoutSelected -> onTimeoutsChanged(
                state,
                state.network.settings.copy(
                    sourceTimeoutMillis = state.network.settings.sourceTimeoutMillis +
                        (event.sourceId to event.millis),
                ),
            )
            is SettingsEvent.RateConcurrencySelected -> onRateLimitChanged(
                state,
                state.network.settings.copy(rateConcurrency = event.value),
            )
            is SettingsEvent.RateWindowSelected -> onRateLimitChanged(
                state,
                state.network.settings.copy(rateWindowRequests = event.value),
            )
            is SettingsEvent.EngineHealthChanged ->
                withNetwork(state) { it.copy(engineHealth = event.snapshot) }
            SettingsEvent.TestDohRequested -> onTestRequested(state)
            is SettingsEvent.TestDohSucceeded -> onTestSucceeded(state, event.token, event.result)
            is SettingsEvent.TestDohFailed -> onTestFailed(state, event.token, event.message)
            is SettingsEvent.NetworkSaveSucceeded ->
                onSaveSucceeded(state, event.revision, event.saved)

            is SettingsEvent.NetworkSaveFailed -> onSaveFailed(state, event.revision, event.message)
            SettingsEvent.DismissNetworkFeedback -> withNetwork(state) { it.copy(feedback = null) }
            // Not a network event; the caller only routes network events here.
            else -> state.reduction()
        }

    private fun onRequested(state: SettingsState): SettingsReduction {
        val network = state.network
        if (network.loaded || network.loading) return state.reduction()
        return withNetwork(state, SettingsEffect.LoadNetwork) { it.copy(loading = true) }
    }

    private fun onLoaded(
        state: SettingsState,
        saved: NetworkSettings,
    ): SettingsReduction {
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

    private fun onLoadFailed(state: SettingsState, message: String): SettingsReduction =
        // Stay `loaded = false`: with no persisted values on screen, a save would
        // write defaults the user never chose. The section shows a retry instead.
        withNetwork(state) {
            it.copy(loading = false, loaded = false, loadError = message)
        }

    private fun onProviderSelected(
        state: SettingsState,
        provider: NetworkDohProvider,
    ): SettingsReduction {
        val network = state.network
        if (provider == network.settings.provider) return state.reduction()
        return save(
            state,
            network.settings.copy(provider = provider),
            // A result from the previous endpoint says nothing about the new one.
            resetTest = true,
        )
    }

    private fun onCustomUrlChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) {
            it.copy(customUrlDraft = value, testPhase = DohTestPhase.Idle, feedback = null)
        }

    private fun onCustomUrlCommitted(state: SettingsState): SettingsReduction {
        val network = state.network
        if (network.settings.provider != NetworkDohProvider.Custom) return state.reduction()
        network.customUrlError?.let { error ->
            return withNetwork(state) { it.copy(feedback = SettingsFeedback.Failed(error)) }
        }
        if (!network.customUrlDirty || !network.loaded) return state.reduction()
        return save(state, network.settings.copy(customUrl = network.customUrlDraft.trim()))
    }

    private fun onCdnToggled(state: SettingsState, enabled: Boolean): SettingsReduction {
        val network = state.network
        if (enabled == network.settings.imageCdnEnabled) return state.reduction()
        return save(state, network.settings.copy(imageCdnEnabled = enabled))
    }

    private fun onCdnBaseChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) { it.copy(cdnBaseDraft = value, feedback = null) }

    private fun onCdnBaseCommitted(state: SettingsState): SettingsReduction {
        val network = state.network
        network.cdnBaseError?.let { error ->
            return withNetwork(state) { it.copy(feedback = SettingsFeedback.Failed(error)) }
        }
        if (!network.cdnBaseDirty || !network.loaded) return state.reduction()
        return save(state, network.settings.copy(imageCdnBase = network.cdnBaseDraft.trim()))
    }

    private fun onProxyTypeSelected(
        state: SettingsState,
        type: NetworkProxyType,
    ): SettingsReduction {
        val network = state.network
        if (type == network.settings.proxyType) return state.reduction()
        // Turning the proxy off keeps host/port persisted so re-enabling restores them;
        // the engine stops reading them the moment the type is Off.
        return save(state, network.settings.copy(proxyType = type))
    }

    private fun onProxyHostChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) {
            it.copy(proxyHostDraft = value, proxyTestPhase = ProxyTestPhase.Idle, feedback = null)
        }

    private fun onProxyUsernameChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) {
            it.copy(
                proxyUsernameDraft = value.filterNot(Char::isWhitespace),
                proxyTestPhase = ProxyTestPhase.Idle,
                feedback = null,
            )
        }

    private fun onProxyPasswordChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) {
            it.copy(
                proxyPasswordDraft = value,
                proxyTestPhase = ProxyTestPhase.Idle,
                feedback = null,
            )
        }

    private fun onProxyPortChanged(state: SettingsState, value: String): SettingsReduction =
        withNetwork(state) {
            // Digits only: the field cannot produce a value that fails as "not a number".
            it.copy(
                proxyPortDraft = value.filter(Char::isDigit).take(5),
                proxyTestPhase = ProxyTestPhase.Idle,
                feedback = null,
            )
        }

    private fun onProxyCommitted(state: SettingsState): SettingsReduction {
        val network = state.network
        if (!network.settings.proxyType.isEnabled) return state.reduction()
        val error = network.proxyHostError ?: network.proxyPortError
        if (error != null) {
            return withNetwork(state) { it.copy(feedback = SettingsFeedback.Failed(error)) }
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
    private fun onProxyTestRequested(state: SettingsState): SettingsReduction {
        val network = state.network
        if (!network.loaded) return state.reduction()
        if (network.proxyTestPhase == ProxyTestPhase.Running) return state.reduction()
        val proxy = network.proxyCandidate
            ?: return withNetwork(state) {
                it.copy(
                    proxyTestPhase = ProxyTestPhase.Failure(
                        network.proxyHostError ?: network.proxyPortError ?: "先填写可用的代理地址",
                    ),
                )
            }
        val token = network.proxyTestToken + 1
        return SettingsReduction(
            state.copy(
                network = network.copy(
                    proxyTestToken = token,
                    proxyTestPhase = ProxyTestPhase.Running,
                    feedback = null,
                ),
            ),
            listOf(SettingsEffect.TestProxy(proxy, token)),
        )
    }

    private fun onProxyTestSucceeded(
        state: SettingsState,
        token: Long,
        result: ProxyTestResult,
    ): SettingsReduction {
        if (token != state.network.proxyTestToken) return state.reduction()
        return withNetwork(state) { it.copy(proxyTestPhase = ProxyTestPhase.Success(result)) }
    }

    private fun onProxyTestFailed(
        state: SettingsState,
        token: Long,
        message: String,
    ): SettingsReduction {
        if (token != state.network.proxyTestToken) return state.reduction()
        return withNetwork(state) { it.copy(proxyTestPhase = ProxyTestPhase.Failure(message)) }
    }

    /** Timeouts and rate limits are plain persisted values: optimistic save with rollback. */
    private fun onTimeoutsChanged(
        state: SettingsState,
        next: NetworkSettings,
    ): SettingsReduction = save(state, next)

    private fun onRateLimitChanged(
        state: SettingsState,
        next: NetworkSettings,
    ): SettingsReduction = save(state, next)

    private fun onTestRequested(state: SettingsState): SettingsReduction {
        val network = state.network
        if (!network.loaded) return state.reduction()
        if (network.testPhase == DohTestPhase.Running) return state.reduction()
        val endpoint = network.testEndpoint
        if (endpoint == null) {
            val message = network.customUrlError ?: "先选择一个 DoH 服务再测试"
            return withNetwork(state) {
                it.copy(testPhase = DohTestPhase.Failure(message), feedback = null)
            }
        }
        val token = network.testToken + 1
        val customUrl = if (network.provider == NetworkDohProvider.Custom) endpoint else ""
        return SettingsReduction(
            state.copy(
                network = network.copy(
                    testToken = token,
                    testPhase = DohTestPhase.Running,
                    feedback = null,
                ),
            ),
            listOf(SettingsEffect.TestDoh(network.provider, customUrl, token)),
        )
    }

    private fun onTestSucceeded(
        state: SettingsState,
        token: Long,
        result: DohTestResult,
    ): SettingsReduction {
        if (token != state.network.testToken) return state.reduction()
        return withNetwork(state) { it.copy(testPhase = DohTestPhase.Success(result)) }
    }

    private fun onTestFailed(
        state: SettingsState,
        token: Long,
        message: String,
    ): SettingsReduction {
        if (token != state.network.testToken) return state.reduction()
        return withNetwork(state) { it.copy(testPhase = DohTestPhase.Failure(message)) }
    }

    private fun onSaveSucceeded(
        state: SettingsState,
        revision: Long,
        saved: NetworkSettings,
    ): SettingsReduction {
        val latest = revision == state.network.revision
        return withNetwork(state) {
            it.copy(
                // A stale success still persisted something: remember it as the
                // rollback floor, but keep the newer optimistic value on screen.
                settings = if (latest) saved else it.settings,
                lastSaved = saved,
                saving = if (latest) false else it.saving,
                feedback = if (latest) SettingsFeedback.Saved else it.feedback,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsState,
        revision: Long,
        message: String?,
    ): SettingsReduction {
        if (revision != state.network.revision) return state.reduction()
        return withNetwork(state) {
            it.copy(
                settings = it.lastSaved,
                saving = false,
                feedback = SettingsFeedback.Failed(
                    message ?: "网络设置未保存，已恢复上一次的值",
                ),
            )
        }
    }

    /** Shared optimistic-save path; the edge slice reuses it so there is one write contract. */
    internal fun save(
        state: SettingsState,
        next: NetworkSettings,
        resetTest: Boolean = false,
    ): SettingsReduction {
        val network = state.network
        if (!network.loaded || next == network.settings) return state.reduction()
        val revision = network.revision + 1
        return SettingsReduction(
            state.copy(
                network = network.copy(
                    settings = next,
                    revision = revision,
                    saving = true,
                    feedback = null,
                    testPhase = if (resetTest) DohTestPhase.Idle else network.testPhase,
                ),
            ),
            listOf(SettingsEffect.SaveNetwork(next, revision)),
        )
    }

    private fun withNetwork(
        state: SettingsState,
        vararg effects: SettingsEffect,
        update: (NetworkState) -> NetworkState,
    ): SettingsReduction {
        val next = update(state.network)
        val nextState = if (next == state.network) state else state.copy(network = next)
        return SettingsReduction(nextState, effects.toList())
    }
}
