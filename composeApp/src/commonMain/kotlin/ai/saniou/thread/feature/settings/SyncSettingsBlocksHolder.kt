package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.usecase.block.AddContentBlockUseCase
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.block.RemoveContentBlockUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Owns local content blocks (keyword and user rules): observing them plus add/remove actions.
 */
class SyncSettingsBlocksHolder(
    private val store: SyncSettingsStore,
    private val observeContentBlocks: ObserveContentBlocksUseCase,
    private val addContentBlock: AddContentBlockUseCase,
    private val removeContentBlock: RemoveContentBlockUseCase,
    private val texts: SyncSettingsTextResolver,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<SyncSettingsUiState> = store.state

    init {
        scope.launch {
            observeContentBlocks().collect { blocks ->
                dispatch(SyncSettingsAction.ContentBlocksLoaded(blocks))
            }
        }
    }

    /** Accepts the raw comma/space/ideographic-comma separated keyword field. */
    fun addKeywordBlock(raw: String) {
        val keywords = raw.split(',', ' ', '，', '、', '\t', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        scope.launch {
            runCatching { addContentBlock.keyword(keywords) }.fold(
                onSuccess = {
                    dispatch(
                        SyncSettingsAction.MessageChanged(
                            texts.resolve(SyncSettingsText.ContentBlockAdded),
                        ),
                    )
                },
                onFailure = { error -> showFailure(error) },
            )
        }
    }

    fun addUserBlock(userId: String, userName: String) {
        scope.launch {
            runCatching { addContentBlock.user(userId, userName) }.fold(
                onSuccess = {
                    dispatch(
                        SyncSettingsAction.MessageChanged(
                            texts.resolve(SyncSettingsText.ContentBlockAdded),
                        ),
                    )
                },
                onFailure = { error -> showFailure(error) },
            )
        }
    }

    fun removeBlock(id: Long) {
        scope.launch {
            runCatching { removeContentBlock(id) }.fold(
                onSuccess = {
                    dispatch(
                        SyncSettingsAction.MessageChanged(
                            texts.resolve(SyncSettingsText.ContentBlockRemoved),
                        ),
                    )
                },
                onFailure = { error -> showFailure(error) },
            )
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
