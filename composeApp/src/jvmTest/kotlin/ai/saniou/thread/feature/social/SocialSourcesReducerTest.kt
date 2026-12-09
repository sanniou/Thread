package ai.saniou.thread.feature.social

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure source-management reducer: form validation, real effects and failures. */
class SocialSourcesReducerTest {

    private val mastodon = SocialSourceAccount(
        id = "mastodon",
        name = "Mastodon 实例",
        baseUrl = "https://social.example",
        enabled = true,
    )
    private val another = SocialSourceAccount(
        id = "another",
        name = "另一个实例",
        baseUrl = "https://another.example",
        enabled = false,
    )

    private fun ready(vararg accounts: SocialSourceAccount): SocialSourcesState =
        SocialSourcesReducer.reduce(
            SocialSourcesState(),
            SocialSourcesEvent.Loaded(accounts.toList()),
        ).state

    @Test
    fun savingANewSourceRequiresNameUrlAndToken() {
        val started = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.StartAdd,
        ).state

        val blank = SocialSourcesReducer.reduce(started, SocialSourcesEvent.Save)

        assertEquals("请填写来源名称", blank.state.formError)
        assertTrue(blank.effects.isEmpty())
        assertFalse(blank.state.saving)
    }

    @Test
    fun aValidNewSourceEmitsOneSaveEffectAndStaysPendingUntilItSucceeds() {
        val started = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.StartAdd,
        ).state
        val filled = started.copy(
            form = SocialSourceForm(
                displayName = "新实例",
                baseUrl = "https://new.example",
                accessToken = "token-2",
            ),
        )

        val saving = SocialSourcesReducer.reduce(filled, SocialSourcesEvent.Save)

        assertTrue(saving.state.saving)
        assertEquals(
            listOf(
                SocialSourcesEffect.Save(
                    SocialSourceDraft(
                        id = null,
                        displayName = "新实例",
                        baseUrl = "https://new.example",
                        accessToken = "token-2",
                    ),
                ),
            ),
            saving.effects,
        )

        val saved = SocialSourcesReducer.reduce(
            saving.state,
            SocialSourcesEvent.SaveSucceeded(
                SocialSourceAccount("new-example", "新实例", "https://new.example", true),
            ),
        )
        assertFalse(saved.state.saving)
        assertNull(saved.state.form)
        assertEquals(listOf("Mastodon 实例", "新实例"), saved.state.accounts.map { it.name })
        assertEquals("已保存「新实例」", saved.state.notice)
    }

    @Test
    fun aSaveFailureKeepsTheFormAndShowsTheRealMessage() {
        val state = ready(mastodon).copy(
            form = SocialSourceForm(
                displayName = "新实例",
                baseUrl = "https://new.example",
                accessToken = "token",
            ),
            saving = true,
        )

        val failed = SocialSourcesReducer.reduce(
            state,
            SocialSourcesEvent.SaveFailed("该服务器已添加：Mastodon 实例"),
        )

        assertEquals("该服务器已添加：Mastodon 实例", failed.state.formError)
        assertFalse(failed.state.saving)
        assertEquals("新实例", failed.state.form?.displayName)
        assertNull(failed.state.notice)
    }

    @Test
    fun editingPrefillsTheAccountAndNeverReadsTheStoredTokenIntoTheForm() {
        val editing = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.StartEdit("mastodon"),
        ).state

        assertEquals(
            SocialSourceForm(
                id = "mastodon",
                displayName = "Mastodon 实例",
                baseUrl = "https://social.example",
                accessToken = "",
            ),
            editing.form,
        )
        // A blank token on an edit is valid; the adapter preserves the stored one.
        assertTrue(editing.canSave)
    }

    @Test
    fun aToggleIsPendingUntilTheRepositoryConfirmsIt() {
        val toggling = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.Toggle("mastodon", false),
        )

        assertEquals(setOf("mastodon"), toggling.state.togglingIds)
        assertEquals(
            listOf(SocialSourcesEffect.SetEnabled("mastodon", false)),
            toggling.effects,
        )
        assertTrue(toggling.state.accounts.single().enabled)

        val done = SocialSourcesReducer.reduce(
            toggling.state,
            SocialSourcesEvent.ToggleSucceeded("mastodon", false),
        )
        assertTrue(done.state.togglingIds.isEmpty())
        assertFalse(done.state.accounts.single().enabled)
        assertEquals("已停用「Mastodon 实例」", done.state.notice)
    }

    @Test
    fun aToggleFailureRestoresNothingOptimisticallyAndSurfacesTheError() {
        val toggling = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.Toggle("mastodon", false),
        ).state

        val failed = SocialSourcesReducer.reduce(
            toggling,
            SocialSourcesEvent.ToggleFailed("mastodon", "database locked"),
        )

        assertTrue(failed.state.togglingIds.isEmpty())
        assertTrue(failed.state.accounts.single().enabled)
        assertEquals("database locked", failed.state.actionError)
        assertNull(failed.state.notice)
    }

    @Test
    fun removalNeedsAnExplicitConfirmationAndOnlyThenCallsTheRepository() {
        val requested = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.RequestRemove("mastodon"),
        )
        assertEquals("mastodon", requested.state.pendingRemovalId)
        assertTrue(requested.effects.isEmpty())
        assertEquals(1, requested.state.accounts.size)

        val confirmed = SocialSourcesReducer.reduce(
            requested.state,
            SocialSourcesEvent.ConfirmRemove("mastodon"),
        )
        assertNull(confirmed.state.pendingRemovalId)
        assertEquals("mastodon", confirmed.state.removingId)
        assertEquals(
            listOf(SocialSourcesEffect.Remove("mastodon")),
            confirmed.effects,
        )

        val removed = SocialSourcesReducer.reduce(
            confirmed.state,
            SocialSourcesEvent.RemoveSucceeded("mastodon"),
        )
        assertTrue(removed.state.accounts.isEmpty())
        assertNull(removed.state.removingId)
        assertEquals("已删除「Mastodon 实例」", removed.state.notice)
    }

    @Test
    fun cancellingTheConfirmationLeavesTheAccountUntouched() {
        val requested = SocialSourcesReducer.reduce(
            ready(mastodon),
            SocialSourcesEvent.RequestRemove("mastodon"),
        ).state

        val cancelled = SocialSourcesReducer.reduce(
            requested,
            SocialSourcesEvent.CancelRemove,
        )

        assertNull(cancelled.state.pendingRemovalId)
        assertEquals(listOf(mastodon), cancelled.state.accounts)
        assertTrue(cancelled.effects.isEmpty())
    }

    @Test
    fun aLoadFailureIsVisibleAndRetryAsksAgain() {
        val failed = SocialSourcesReducer.reduce(
            SocialSourcesState(),
            SocialSourcesEvent.LoadFailed("io error"),
        )

        assertFalse(failed.state.loading)
        assertEquals("io error", failed.state.loadError)

        val retried = SocialSourcesReducer.reduce(failed.state, SocialSourcesEvent.Retry)
        assertTrue(retried.state.loading)
        assertNull(retried.state.loadError)
        assertEquals(listOf(SocialSourcesEffect.Load), retried.effects)
    }

    @Test
    fun loadedAccountsAreSortedAndKeepTheirEnabledState() {
        val loaded = SocialSourcesReducer.reduce(
            SocialSourcesState(),
            SocialSourcesEvent.Loaded(listOf(mastodon, another)),
        ).state

        assertEquals(listOf(mastodon, another), loaded.accounts)
        assertFalse(loaded.accounts.last().enabled)
        assertFalse(loaded.loading)
    }
}
