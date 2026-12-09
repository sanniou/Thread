package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import ai.saniou.thread.domain.model.block.ContentBlockType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Settings -> 屏蔽规则: the rule list, the scope picker and the hide-mode row.
 *
 * Before this slice existed the reader had no way to add a keyword rule at all — the matcher
 * understood keywords, but nothing in the app ever wrote one, and the only block entry point was
 * the per-author menu. These cases pin the three writes (keyword / user / hide mode), the scope
 * they carry, and the exact state a failed write leaves behind.
 */
class SettingsBlockReducerTest {

    private fun state(): SettingsState = SettingsState()

    @Test
    fun loadCarriesRulesAndPersistedHideMode() {
        val loaded = reduce(
            state(),
            SettingsBlockEvent.BlocksLoaded(
                rules = listOf(
                    ContentBlock(id = 1, type = ContentBlockType.KEYWORD, keywords = listOf("剧透")),
                    ContentBlock(
                        id = 2,
                        type = ContentBlockType.USER,
                        userName = "广告哥",
                        scope = ContentBlockScope.source("discourse"),
                    ),
                ),
                hideMode = BlockHideMode.HIDDEN,
            ),
        )

        assertEquals(BlockHideMode.HIDDEN, loaded.state.block.hideMode)
        assertTrue(loaded.state.block.loaded)
        assertEquals(listOf("剧透", "广告哥"), loaded.state.block.rules.map { it.title })
        assertEquals("全部来源", loaded.state.block.rules[0].scopeLabel)
        assertEquals("仅 discourse", loaded.state.block.rules[1].scopeLabel)
    }

    @Test
    fun addingAKeywordEmitsOneWriteAndKeepsTheDraftUntilTheServerAnswers() {
        val typed = reduce(
            reduce(state(), SettingsBlockEvent.KeywordDraftChanged("剧透, 结局")).state,
            SettingsBlockEvent.AddKeyword,
        )

        val effect = assertIs<SettingsEffect.BlockWrite>(typed.effects.single())
        val write = assertIs<SettingsBlockEffect.AddKeyword>(effect.write)
        assertEquals(listOf("剧透", "结局"), write.keywords)
        assertEquals(ContentBlockScope.Global, write.scope)
        assertTrue(typed.state.block.writing)
        assertEquals("剧透, 结局", typed.state.block.keywordDraft, "a pending write keeps the draft")

        val settled = reduce(
            typed.state,
            SettingsBlockEvent.BlockWriteSucceeded(
                rules = listOf(
                    ContentBlock(id = 7, type = ContentBlockType.KEYWORD, keywords = write.keywords),
                ),
                hideMode = BlockHideMode.TIP,
            ),
        )
        assertEquals("", settled.state.block.keywordDraft)
        assertEquals(SettingsFeedback.Saved, settled.state.block.feedback)
        assertEquals(listOf(7L), settled.state.block.rules.map { it.id })
    }

    @Test
    fun addingAUserRuleCarriesTheChosenScope() {
        val scoped = reduce(
            reduce(
                reduce(
                    reduce(
                        state(),
                        SettingsBlockEvent.ScopeKindChanged(ContentBlockScopeKind.CHANNEL),
                    ).state,
                    SettingsBlockEvent.ScopeSourceChanged("discourse"),
                ).state,
                SettingsBlockEvent.ScopeTargetChanged("12"),
            ).let { reduce(it.state, SettingsBlockEvent.UserDraftChanged(" 广告哥 ")) }.state,
            SettingsBlockEvent.AddUser,
        )

        val effect = assertIs<SettingsEffect.BlockWrite>(scoped.effects.single())
        val write = assertIs<SettingsBlockEffect.AddUser>(effect.write)
        assertEquals("广告哥", write.userName)
        assertEquals(ContentBlockScope.channel("discourse", "12"), write.scope)
    }

    @Test
    fun aScopedDraftWithoutATargetIsRejectedLocally() {
        val typed = reduce(
            reduce(
                state(),
                SettingsBlockEvent.ScopeKindChanged(ContentBlockScopeKind.TOPIC),
            ).state,
            SettingsBlockEvent.UserDraftChanged("a"),
        )
        val rejected = reduce(typed.state, SettingsBlockEvent.AddUser)

        assertTrue(rejected.effects.isEmpty(), "no request is sent for an incomplete scope")
        assertIs<SettingsFeedback.Failed>(rejected.state.block.feedback)
    }

    @Test
    fun hideModeSelectionWritesThePreferenceAndBothModesExist() {
        assertEquals(
            listOf(BlockHideMode.TIP, BlockHideMode.HIDDEN),
            SettingsBlockReducer.hideModes,
        )
        val selected = reduce(state(), SettingsBlockEvent.HideModeSelected(BlockHideMode.HIDDEN))

        val effect = assertIs<SettingsEffect.BlockWrite>(selected.effects.single())
        assertEquals(
            SettingsBlockEffect.SaveHideMode(BlockHideMode.HIDDEN),
            effect.write,
        )

        val settled = reduce(
            selected.state,
            SettingsBlockEvent.BlockWriteSucceeded(emptyList(), BlockHideMode.HIDDEN),
        )
        val repeated = reduce(settled.state, SettingsBlockEvent.HideModeSelected(BlockHideMode.HIDDEN))
        assertTrue(repeated.effects.isEmpty(), "re-selecting the persisted mode writes nothing")
    }

    @Test
    fun aFailedWriteKeepsThePreviousRulesAndExplainsItself() {
        val loaded = reduce(
            state(),
            SettingsBlockEvent.BlocksLoaded(
                rules = listOf(ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1")),
                hideMode = BlockHideMode.TIP,
            ),
        ).state
        val failed = reduce(
            loaded,
            SettingsBlockEvent.BlockWriteFailed("数据库不可写"),
        )

        assertEquals(listOf(1L), failed.state.block.rules.map { it.id })
        val feedback = assertIs<SettingsFeedback.Failed>(failed.state.block.feedback)
        assertEquals("数据库不可写", feedback.message)
    }

    @Test
    fun removingARuleAsksTheStoreRatherThanDroppingTheRow() {
        val loaded = reduce(
            state(),
            SettingsBlockEvent.BlocksLoaded(
                rules = listOf(ContentBlock(id = 4, type = ContentBlockType.USER, userId = "a1")),
                hideMode = BlockHideMode.TIP,
            ),
        ).state
        val removing = reduce(loaded, SettingsBlockEvent.RemoveRule(4))

        val effect = assertIs<SettingsEffect.BlockWrite>(removing.effects.single())
        assertEquals(SettingsBlockEffect.RemoveRule(4), effect.write)
        assertEquals(
            listOf(4L),
            removing.state.block.rules.map { it.id },
            "the row disappears only after the store confirms the delete",
        )
    }

    @Test
    fun everyScopeKindHasALabel() {
        ContentBlockScopeKind.entries.forEach { kind ->
            assertTrue(SettingsBlockReducer.scopeKindLabel(kind).isNotBlank())
        }
        assertNull(BlockRuleFormat.scopeOf(BlockScopeDraft(kind = ContentBlockScopeKind.SOURCE)))
    }

    private fun reduce(
        state: SettingsState,
        event: SettingsBlockEvent,
    ): SettingsReduction = SettingsBlockReducer.reduce(state, event)
}
