package ai.saniou.thread.v2.social

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure source-management reducer: form validation, real effects and failures. */
class SocialSourcesReducerV2Test {

    private val mastodon = SocialSourceAccountV2(
        id = "mastodon",
        name = "Mastodon 实例",
        baseUrl = "https://social.example",
        enabled = true,
    )
    private val another = SocialSourceAccountV2(
        id = "another",
        name = "另一个实例",
        baseUrl = "https://another.example",
        enabled = false,
    )

    private fun ready(vararg accounts: SocialSourceAccountV2): SocialSourcesStateV2 =
        SocialSourcesReducerV2.reduce(
            SocialSourcesStateV2(),
            SocialSourcesEventV2.Loaded(accounts.toList()),
        ).state

    @Test
    fun savingANewSourceRequiresNameUrlAndToken() {
        val started = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.StartAdd,
        ).state

        val blank = SocialSourcesReducerV2.reduce(started, SocialSourcesEventV2.Save)

        assertEquals("请填写来源名称", blank.state.formError)
        assertTrue(blank.effects.isEmpty())
        assertFalse(blank.state.saving)
    }

    @Test
    fun aValidNewSourceEmitsOneSaveEffectAndStaysPendingUntilItSucceeds() {
        val started = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.StartAdd,
        ).state
        val filled = started.copy(
            form = SocialSourceFormV2(
                displayName = "新实例",
                baseUrl = "https://new.example",
                accessToken = "token-2",
            ),
        )

        val saving = SocialSourcesReducerV2.reduce(filled, SocialSourcesEventV2.Save)

        assertTrue(saving.state.saving)
        assertEquals(
            listOf(
                SocialSourcesEffectV2.Save(
                    SocialSourceDraftV2(
                        id = null,
                        displayName = "新实例",
                        baseUrl = "https://new.example",
                        accessToken = "token-2",
                    ),
                ),
            ),
            saving.effects,
        )

        val saved = SocialSourcesReducerV2.reduce(
            saving.state,
            SocialSourcesEventV2.SaveSucceeded(
                SocialSourceAccountV2("new-example", "新实例", "https://new.example", true),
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
            form = SocialSourceFormV2(
                displayName = "新实例",
                baseUrl = "https://new.example",
                accessToken = "token",
            ),
            saving = true,
        )

        val failed = SocialSourcesReducerV2.reduce(
            state,
            SocialSourcesEventV2.SaveFailed("该服务器已添加：Mastodon 实例"),
        )

        assertEquals("该服务器已添加：Mastodon 实例", failed.state.formError)
        assertFalse(failed.state.saving)
        assertEquals("新实例", failed.state.form?.displayName)
        assertNull(failed.state.notice)
    }

    @Test
    fun editingPrefillsTheAccountAndNeverReadsTheStoredTokenIntoTheForm() {
        val editing = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.StartEdit("mastodon"),
        ).state

        assertEquals(
            SocialSourceFormV2(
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
        val toggling = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.Toggle("mastodon", false),
        )

        assertEquals(setOf("mastodon"), toggling.state.togglingIds)
        assertEquals(
            listOf(SocialSourcesEffectV2.SetEnabled("mastodon", false)),
            toggling.effects,
        )
        assertTrue(toggling.state.accounts.single().enabled)

        val done = SocialSourcesReducerV2.reduce(
            toggling.state,
            SocialSourcesEventV2.ToggleSucceeded("mastodon", false),
        )
        assertTrue(done.state.togglingIds.isEmpty())
        assertFalse(done.state.accounts.single().enabled)
        assertEquals("已停用「Mastodon 实例」", done.state.notice)
    }

    @Test
    fun aToggleFailureRestoresNothingOptimisticallyAndSurfacesTheError() {
        val toggling = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.Toggle("mastodon", false),
        ).state

        val failed = SocialSourcesReducerV2.reduce(
            toggling,
            SocialSourcesEventV2.ToggleFailed("mastodon", "database locked"),
        )

        assertTrue(failed.state.togglingIds.isEmpty())
        assertTrue(failed.state.accounts.single().enabled)
        assertEquals("database locked", failed.state.actionError)
        assertNull(failed.state.notice)
    }

    @Test
    fun removalNeedsAnExplicitConfirmationAndOnlyThenCallsTheRepository() {
        val requested = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.RequestRemove("mastodon"),
        )
        assertEquals("mastodon", requested.state.pendingRemovalId)
        assertTrue(requested.effects.isEmpty())
        assertEquals(1, requested.state.accounts.size)

        val confirmed = SocialSourcesReducerV2.reduce(
            requested.state,
            SocialSourcesEventV2.ConfirmRemove("mastodon"),
        )
        assertNull(confirmed.state.pendingRemovalId)
        assertEquals("mastodon", confirmed.state.removingId)
        assertEquals(
            listOf(SocialSourcesEffectV2.Remove("mastodon")),
            confirmed.effects,
        )

        val removed = SocialSourcesReducerV2.reduce(
            confirmed.state,
            SocialSourcesEventV2.RemoveSucceeded("mastodon"),
        )
        assertTrue(removed.state.accounts.isEmpty())
        assertNull(removed.state.removingId)
        assertEquals("已删除「Mastodon 实例」", removed.state.notice)
    }

    @Test
    fun cancellingTheConfirmationLeavesTheAccountUntouched() {
        val requested = SocialSourcesReducerV2.reduce(
            ready(mastodon),
            SocialSourcesEventV2.RequestRemove("mastodon"),
        ).state

        val cancelled = SocialSourcesReducerV2.reduce(
            requested,
            SocialSourcesEventV2.CancelRemove,
        )

        assertNull(cancelled.state.pendingRemovalId)
        assertEquals(listOf(mastodon), cancelled.state.accounts)
        assertTrue(cancelled.effects.isEmpty())
    }

    @Test
    fun aLoadFailureIsVisibleAndRetryAsksAgain() {
        val failed = SocialSourcesReducerV2.reduce(
            SocialSourcesStateV2(),
            SocialSourcesEventV2.LoadFailed("io error"),
        )

        assertFalse(failed.state.loading)
        assertEquals("io error", failed.state.loadError)

        val retried = SocialSourcesReducerV2.reduce(failed.state, SocialSourcesEventV2.Retry)
        assertTrue(retried.state.loading)
        assertNull(retried.state.loadError)
        assertEquals(listOf(SocialSourcesEffectV2.Load), retried.effects)
    }

    @Test
    fun loadedAccountsAreSortedAndKeepTheirEnabledState() {
        val loaded = SocialSourcesReducerV2.reduce(
            SocialSourcesStateV2(),
            SocialSourcesEventV2.Loaded(listOf(mastodon, another)),
        ).state

        assertEquals(listOf(mastodon, another), loaded.accounts)
        assertFalse(loaded.accounts.last().enabled)
        assertFalse(loaded.loading)
    }
}
