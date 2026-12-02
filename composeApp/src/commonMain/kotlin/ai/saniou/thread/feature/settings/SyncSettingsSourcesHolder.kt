package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.social.RemoveSocialSourceUseCase
import ai.saniou.thread.domain.usecase.social.SaveSocialSourceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Owns social source accounts: observing them, validating the inline form, saving, toggling
 * and deleting. Stable ids are derived from the base URL so re-saving the same server updates
 * the existing account instead of creating a duplicate.
 */
class SyncSettingsSourcesHolder(
    private val store: SyncSettingsStore,
    private val observeSocialSources: ObserveSocialSourcesUseCase,
    private val saveSocialSource: SaveSocialSourceUseCase,
    private val removeSocialSource: RemoveSocialSourceUseCase,
    private val texts: SyncSettingsTextResolver,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<SyncSettingsUiState> = store.state

    init {
        scope.launch {
            observeSocialSources().collect { sources ->
                dispatch(SyncSettingsAction.SocialSourcesLoaded(sources))
            }
        }
    }

    fun saveSource(name: String, baseUrl: String, accessToken: String) {
        val normalizedBaseUrl = baseUrl.trim().trimEnd('/')
        val trimmedName = name.trim()
        val sources = state.value.socialSources
        val existing = sources.firstOrNull { it.baseUrl.trimEnd('/') == normalizedBaseUrl }
        val baseId = normalizedBaseUrl.substringAfter("://").substringBefore('/')
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(48)
            .ifBlank { "social" }
        val sourceId = existing?.id ?: buildString {
            append(baseId)
            if (sources.any { it.id == baseId }) {
                append('-')
                append(Clock.System.now().toEpochMilliseconds().toString().takeLast(6))
            }
        }.let { if (it.length == 1) "$it-social" else it }
        scope.launch {
            if (trimmedName.isBlank() || accessToken.isBlank() ||
                !(normalizedBaseUrl.startsWith("https://") ||
                    normalizedBaseUrl.startsWith("http://"))
            ) {
                dispatch(
                    SyncSettingsAction.MessageChanged(
                        texts.resolve(SyncSettingsText.SocialSourceInvalid),
                    ),
                )
                return@launch
            }
            runCatching {
                saveSocialSource(
                    SocialSourceDescriptor(sourceId, trimmedName, normalizedBaseUrl, enabled = true),
                    accessToken,
                )
            }.onSuccess {
                dispatch(
                    SyncSettingsAction.MessageChanged(
                        texts.resolve(SyncSettingsText.SocialSourceSaved),
                    ),
                )
            }.onFailure { error -> showFailure(error) }
        }
    }

    fun toggleSource(source: SocialSourceDescriptor) {
        scope.launch {
            runCatching { saveSocialSource(source.copy(enabled = !source.enabled)) }
                .onFailure { error -> showFailure(error) }
        }
    }

    fun deleteSource(id: String) {
        scope.launch {
            runCatching { removeSocialSource(id) }
                .onSuccess {
                    dispatch(
                        SyncSettingsAction.MessageChanged(
                            texts.resolve(SyncSettingsText.SocialSourceRemoved),
                        ),
                    )
                }
                .onFailure { error -> showFailure(error) }
        }
    }

    private suspend fun showFailure(error: Throwable) {
        dispatch(
            SyncSettingsAction.MessageChanged(
                error.message ?: texts.resolve(SyncSettingsText.ActionFailed),
            ),
        )
    }

    private fun dispatch(action: SyncSettingsAction) = store.dispatch(action)
}
