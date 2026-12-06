package ai.saniou.thread.v2.settings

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
class SettingsBlockReducerV2Test {

    private fun state(): SettingsStateV2 = SettingsStateV2()

    @Test
    fun loadCarriesRulesAndPersistedHideMode() {
        val loaded = reduce(
            state(),
            SettingsBlockEventV2.BlocksLoaded(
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
            reduce(state(), SettingsBlockEventV2.KeywordDraftChanged("剧透, 结局")).state,
            SettingsBlockEventV2.AddKeyword,
        )

        val effect = assertIs<SettingsEffectV2.BlockWrite>(typed.effects.single())
        val write = assertIs<SettingsBlockEffectV2.AddKeyword>(effect.write)
        assertEquals(listOf("剧透", "结局"), write.keywords)
        assertEquals(ContentBlockScope.Global, write.scope)
        assertTrue(typed.state.block.writing)
        assertEquals("剧透, 结局", typed.state.block.keywordDraft, "a pending write keeps the draft")

        val settled = reduce(
            typed.state,
            SettingsBlockEventV2.BlockWriteSucceeded(
                rules = listOf(
                    ContentBlock(id = 7, type = ContentBlockType.KEYWORD, keywords = write.keywords),
                ),
                hideMode = BlockHideMode.TIP,
            ),
        )
        assertEquals("", settled.state.block.keywordDraft)
        assertEquals(SettingsFeedbackV2.Saved, settled.state.block.feedback)
        assertEquals(listOf(7L), settled.state.block.rules.map { it.id })
    }

    @Test
    fun addingAUserRuleCarriesTheChosenScope() {
        val scoped = reduce(
            reduce(
                reduce(
                    reduce(
                        state(),
                        SettingsBlockEventV2.ScopeKindChanged(ContentBlockScopeKind.CHANNEL),
                    ).state,
                    SettingsBlockEventV2.ScopeSourceChanged("discourse"),
                ).state,
                SettingsBlockEventV2.ScopeTargetChanged("12"),
            ).let { reduce(it.state, SettingsBlockEventV2.UserDraftChanged(" 广告哥 ")) }.state,
            SettingsBlockEventV2.AddUser,
        )

        val effect = assertIs<SettingsEffectV2.BlockWrite>(scoped.effects.single())
        val write = assertIs<SettingsBlockEffectV2.AddUser>(effect.write)
        assertEquals("广告哥", write.userName)
        assertEquals(ContentBlockScope.channel("discourse", "12"), write.scope)
    }

    @Test
    fun aScopedDraftWithoutATargetIsRejectedLocally() {
        val typed = reduce(
            reduce(
                state(),
                SettingsBlockEventV2.ScopeKindChanged(ContentBlockScopeKind.TOPIC),
            ).state,
            SettingsBlockEventV2.UserDraftChanged("a"),
        )
        val rejected = reduce(typed.state, SettingsBlockEventV2.AddUser)

        assertTrue(rejected.effects.isEmpty(), "no request is sent for an incomplete scope")
        assertIs<SettingsFeedbackV2.Failed>(rejected.state.block.feedback)
    }

    @Test
    fun hideModeSelectionWritesThePreferenceAndBothModesExist() {
        assertEquals(
            listOf(BlockHideMode.TIP, BlockHideMode.HIDDEN),
            SettingsBlockReducerV2.hideModes,
        )
        val selected = reduce(state(), SettingsBlockEventV2.HideModeSelected(BlockHideMode.HIDDEN))

        val effect = assertIs<SettingsEffectV2.BlockWrite>(selected.effects.single())
        assertEquals(
            SettingsBlockEffectV2.SaveHideMode(BlockHideMode.HIDDEN),
            effect.write,
        )

        val settled = reduce(
            selected.state,
            SettingsBlockEventV2.BlockWriteSucceeded(emptyList(), BlockHideMode.HIDDEN),
        )
        val repeated = reduce(settled.state, SettingsBlockEventV2.HideModeSelected(BlockHideMode.HIDDEN))
        assertTrue(repeated.effects.isEmpty(), "re-selecting the persisted mode writes nothing")
    }

    @Test
    fun aFailedWriteKeepsThePreviousRulesAndExplainsItself() {
        val loaded = reduce(
            state(),
            SettingsBlockEventV2.BlocksLoaded(
                rules = listOf(ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1")),
                hideMode = BlockHideMode.TIP,
            ),
        ).state
        val failed = reduce(
            loaded,
            SettingsBlockEventV2.BlockWriteFailed("数据库不可写"),
        )

        assertEquals(listOf(1L), failed.state.block.rules.map { it.id })
        val feedback = assertIs<SettingsFeedbackV2.Failed>(failed.state.block.feedback)
        assertEquals("数据库不可写", feedback.message)
    }

    @Test
    fun removingARuleAsksTheStoreRatherThanDroppingTheRow() {
        val loaded = reduce(
            state(),
            SettingsBlockEventV2.BlocksLoaded(
                rules = listOf(ContentBlock(id = 4, type = ContentBlockType.USER, userId = "a1")),
                hideMode = BlockHideMode.TIP,
            ),
        ).state
        val removing = reduce(loaded, SettingsBlockEventV2.RemoveRule(4))

        val effect = assertIs<SettingsEffectV2.BlockWrite>(removing.effects.single())
        assertEquals(SettingsBlockEffectV2.RemoveRule(4), effect.write)
        assertEquals(
            listOf(4L),
            removing.state.block.rules.map { it.id },
            "the row disappears only after the store confirms the delete",
        )
    }

    @Test
    fun everyScopeKindHasALabel() {
        ContentBlockScopeKind.entries.forEach { kind ->
            assertTrue(SettingsBlockReducerV2.scopeKindLabel(kind).isNotBlank())
        }
        assertNull(BlockRuleFormatV2.scopeOf(BlockScopeDraftV2(kind = ContentBlockScopeKind.SOURCE)))
    }

    private fun reduce(
        state: SettingsStateV2,
        event: SettingsBlockEventV2,
    ): SettingsReductionV2 = SettingsBlockReducerV2.reduce(state, event)
}
