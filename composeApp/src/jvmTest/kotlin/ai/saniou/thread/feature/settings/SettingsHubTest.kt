package ai.saniou.thread.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The hub is the only way to reach a settings row now, so its index must stay in
 * sync with the real rows and its reducer must be the only writer of the selection.
 */
class SettingsHubTest {

    @Test
    fun catalogCoversEverySectionWithAtLeastOneRow() {
        SettingsSectionId.entries.forEach { section ->
            assertTrue(
                SettingsCatalog.rows.any { it.section == section },
                "no searchable row for $section",
            )
        }
    }

    @Test
    fun searchMatchesTitlesKeywordsAndSectionNames() {
        assertEquals(
            listOf("行高"),
            SettingsCatalog.search("行高").map { it.title },
        )
        // Keyword, not title: the words users type.
        assertTrue(
            SettingsCatalog.search("socks").any { it.title == "代理" },
            "keyword socks must find 代理",
        )
        // Section name alone matches every row of that section.
        val appearance = SettingsCatalog.search("外观")
        assertTrue(appearance.isNotEmpty())
        assertTrue(appearance.all { it.section == SettingsSectionId.Appearance })
        // Case-insensitive.
        assertEquals(
            SettingsCatalog.search("WebDAV").map { it.title },
            SettingsCatalog.search("webdav").map { it.title },
        )
    }

    @Test
    fun blankQueryReturnsNothingSoTheIndexShowsTheTree() {
        assertTrue(SettingsCatalog.search("").isEmpty())
        assertTrue(SettingsCatalog.search("   ").isEmpty())
    }

    @Test
    fun selectingASectionClearsTheQueryAndIndexRequestReturnsToTheTree() {
        val searched = SettingsReducer.reduce(
            loadedSettingsState(),
            SettingsHubEvent.QueryChanged("行高"),
        ).state
        assertTrue(searched.hub.isSearching)

        val selected = SettingsReducer.reduce(
            searched,
            SettingsHubEvent.SectionSelected(SettingsSectionId.Reading),
        ).state
        assertEquals(SettingsSectionId.Reading, selected.hub.selected)
        assertEquals("", selected.hub.query)

        val back = SettingsReducer.reduce(selected, SettingsHubEvent.IndexRequested).state
        assertNull(back.hub.selected)
        assertEquals("", back.hub.query)
    }

    @Test
    fun queryIsCappedSoAPastedBlobCannotGrowState() {
        val state = SettingsReducer.reduce(
            loadedSettingsState(),
            SettingsHubEvent.QueryChanged("x".repeat(500)),
        ).state
        assertEquals(80, state.hub.query.length)
    }

    @Test
    fun wideWindowsDefaultToAppearanceWhileNarrowOnesStartAtTheIndex() {
        val hub = SettingsHub()
        assertEquals(SettingsSectionId.Appearance, hub.detailSection(wide = true))
        assertNull(hub.detailSection(wide = false))
    }

    @Test
    fun queryChangesEmitNoPersistenceEffect() {
        val reduction = SettingsReducer.reduce(
            loadedSettingsState(),
            SettingsHubEvent.QueryChanged("主题"),
        )
        assertTrue(reduction.effects.isEmpty(), "hub navigation must not write settings")
        assertIs<SettingsHub>(reduction.state.hub)
    }
}
