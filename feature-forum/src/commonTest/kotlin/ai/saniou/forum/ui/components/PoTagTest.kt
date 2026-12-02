package ai.saniou.forum.ui.components

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Calendar rule behind the PO marker: the clock is supplied, so no wall-clock is involved. */
class PoTagTest {

    @Test
    fun christmasShowsTreeGlyph() {
        assertEquals("🎄", holidayEmojiFor(atLocal(2026, 12, 25), TimeZone.UTC))
    }

    @Test
    fun newYearShowsPartyGlyph() {
        assertEquals("🎉", holidayEmojiFor(atLocal(2027, 1, 1), TimeZone.UTC))
    }

    @Test
    fun nationalDayShowsFlagGlyph() {
        assertEquals("🇨🇳", holidayEmojiFor(atLocal(2026, 10, 1), TimeZone.UTC))
    }

    @Test
    fun ordinaryDayHasNoGlyph() {
        assertNull(holidayEmojiFor(atLocal(2026, 3, 14), TimeZone.UTC))
        assertNull(holidayEmojiFor(atLocal(2026, 12, 24), TimeZone.UTC))
        assertNull(holidayEmojiFor(atLocal(2026, 1, 2), TimeZone.UTC))
    }

    @Test
    fun glyphUsesTheSuppliedTimeZone() {
        // 2026-12-25T02:00Z is still 2026-12-24 in America/New_York (UTC-5).
        val instant = atLocal(2026, 12, 25, hour = 2)
        assertEquals("🎄", holidayEmojiFor(instant, TimeZone.UTC))
        assertNull(holidayEmojiFor(instant, TimeZone.of("America/New_York")))
    }

    private fun atLocal(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 12,
    ) = LocalDateTime(year, month, day, hour, 0).toInstant(TimeZone.UTC)
}
