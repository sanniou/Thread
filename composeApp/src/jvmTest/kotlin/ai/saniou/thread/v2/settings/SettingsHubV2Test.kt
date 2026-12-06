package ai.saniou.thread.v2.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The hub is the only way to reach a settings row now, so its index must stay in
 * sync with the real rows and its reducer must be the only writer of the selection.
 */
class SettingsHubV2Test {

    @Test
    fun catalogCoversEverySectionWithAtLeastOneRow() {
        SettingsSectionIdV2.entries.forEach { section ->
            assertTrue(
                SettingsCatalogV2.rows.any { it.section == section },
                "no searchable row for $section",
            )
        }
    }

    @Test
    fun searchMatchesTitlesKeywordsAndSectionNames() {
        assertEquals(
            listOf("行高"),
            SettingsCatalogV2.search("行高").map { it.title },
        )
        // Keyword, not title: the words users type.
        assertTrue(
            SettingsCatalogV2.search("socks").any { it.title == "代理" },
            "keyword socks must find 代理",
        )
        // Section name alone matches every row of that section.
        val appearance = SettingsCatalogV2.search("外观")
        assertTrue(appearance.isNotEmpty())
        assertTrue(appearance.all { it.section == SettingsSectionIdV2.Appearance })
        // Case-insensitive.
        assertEquals(
            SettingsCatalogV2.search("WebDAV").map { it.title },
            SettingsCatalogV2.search("webdav").map { it.title },
        )
    }

    @Test
    fun blankQueryReturnsNothingSoTheIndexShowsTheTree() {
        assertTrue(SettingsCatalogV2.search("").isEmpty())
        assertTrue(SettingsCatalogV2.search("   ").isEmpty())
    }

    @Test
    fun selectingASectionClearsTheQueryAndIndexRequestReturnsToTheTree() {
        val searched = SettingsReducerV2.reduce(
            loadedSettingsState(),
            SettingsHubEventV2.QueryChanged("行高"),
        ).state
        assertTrue(searched.hub.isSearching)

        val selected = SettingsReducerV2.reduce(
            searched,
            SettingsHubEventV2.SectionSelected(SettingsSectionIdV2.Reading),
        ).state
        assertEquals(SettingsSectionIdV2.Reading, selected.hub.selected)
        assertEquals("", selected.hub.query)

        val back = SettingsReducerV2.reduce(selected, SettingsHubEventV2.IndexRequested).state
        assertNull(back.hub.selected)
        assertEquals("", back.hub.query)
    }

    @Test
    fun queryIsCappedSoAPastedBlobCannotGrowState() {
        val state = SettingsReducerV2.reduce(
            loadedSettingsState(),
            SettingsHubEventV2.QueryChanged("x".repeat(500)),
        ).state
        assertEquals(80, state.hub.query.length)
    }

    @Test
    fun wideWindowsDefaultToAppearanceWhileNarrowOnesStartAtTheIndex() {
        val hub = SettingsHubV2()
        assertEquals(SettingsSectionIdV2.Appearance, hub.detailSection(wide = true))
        assertNull(hub.detailSection(wide = false))
    }

    @Test
    fun queryChangesEmitNoPersistenceEffect() {
        val reduction = SettingsReducerV2.reduce(
            loadedSettingsState(),
            SettingsHubEventV2.QueryChanged("主题"),
        )
        assertTrue(reduction.effects.isEmpty(), "hub navigation must not write settings")
        assertIs<SettingsHubV2>(reduction.state.hub)
    }
}
