package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.collection.SmartCollectionGroup
import ai.saniou.thread.domain.model.collection.SmartCollectionRules
import ai.saniou.thread.domain.model.collection.SmartCollectionSort
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SmartCollectionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Owns appearance preferences and smart collections: observing them, persisting changes and
 * validating the "new collection" form.
 */
class SyncSettingsAppearanceHolder(
    private val store: SyncSettingsStore,
    private val appearanceRepository: AppearanceRepository,
    private val smartCollectionRepository: SmartCollectionRepository,
    private val texts: SyncSettingsTextResolver,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<SyncSettingsUiState> = store.state

    init {
        scope.launch {
            appearanceRepository.observe().collect { appearance ->
                dispatch(SyncSettingsAction.AppearanceLoaded(appearance))
            }
        }
        scope.launch {
            smartCollectionRepository.observeCollections().collect { collections ->
                dispatch(SyncSettingsAction.SmartCollectionsLoaded(collections))
            }
        }
    }

    fun changeAppearance(value: AppearancePreferences) {
        scope.launch { appearanceRepository.save(value) }
    }

    fun resetAppearance() {
        scope.launch { appearanceRepository.reset() }
    }

    /**
     * A collection needs a name and at least one rule: a query, unread-only or bookmarked-only.
     * The failure message is resolved by the composition root, never by the holder.
     */
    fun saveSmartCollection(
        name: String,
        query: String,
        unreadOnly: Boolean,
        bookmarkedOnly: Boolean,
        sort: SmartCollectionSort,
        groupBy: SmartCollectionGroup,
    ) {
        val trimmedName = name.trim()
        val trimmedQuery = query.trim()
        scope.launch {
            if (trimmedName.isBlank() ||
                (trimmedQuery.isBlank() && !unreadOnly && !bookmarkedOnly)
            ) {
                dispatch(
                    SyncSettingsAction.MessageChanged(
                        texts.resolve(SyncSettingsText.SmartCollectionInvalid),
                    ),
                )
                return@launch
            }
            val now = Clock.System.now().toEpochMilliseconds()
            smartCollectionRepository.save(
                SmartCollection(
                    id = "collection-$now",
                    name = trimmedName,
                    description = buildList {
                        if (trimmedQuery.isNotBlank()) {
                            add(
                                texts.resolve(
                                    SyncSettingsText.SmartCollectionQueryLabel(trimmedQuery),
                                ),
                            )
                        }
                        if (unreadOnly) {
                            add(texts.resolve(SyncSettingsText.SmartCollectionUnreadLabel))
                        }
                        if (bookmarkedOnly) {
                            add(texts.resolve(SyncSettingsText.SmartCollectionBookmarkedLabel))
                        }
                    }.joinToString(" · "),
                    rules = SmartCollectionRules(
                        query = trimmedQuery,
                        unreadOnly = unreadOnly,
                        bookmarkedOnly = bookmarkedOnly,
                    ),
                    sort = sort,
                    groupBy = groupBy,
                    position = state.value.smartCollections.size,
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                ),
            )
            dispatch(
                SyncSettingsAction.MessageChanged(
                    texts.resolve(SyncSettingsText.SmartCollectionSaved),
                ),
            )
        }
    }

    fun deleteSmartCollection(id: String) {
        scope.launch { smartCollectionRepository.delete(id) }
    }

    fun toggleSmartCollectionPinned(id: String, pinned: Boolean) {
        scope.launch { smartCollectionRepository.setPinned(id, pinned) }
    }

    fun moveSmartCollection(id: String, delta: Int) {
        val ordered = state.value.smartCollections.toMutableList()
        val from = ordered.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, ordered.lastIndex)
        if (from == to) return
        val moved = ordered.removeAt(from)
        ordered.add(to, moved)
        scope.launch { smartCollectionRepository.reorder(ordered.map { it.id }) }
    }

    private fun dispatch(action: SyncSettingsAction) = store.dispatch(action)
}
