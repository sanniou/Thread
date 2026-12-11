package ai.saniou.corecommon.utils

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** NMB `now` strings, including the weekday suffix, must parse without killing a page. */
class DateParserTest {

    @Test
    fun parsesTheNmbWeekdayFormatTheReferenceHtmlUses() {
        val parsed = assertNotNull("2022-06-18(六)05:10:29".toTimeOrNull())
        assertEquals(
            LocalDateTime(2022, 6, 18, 5, 10, 29)
                .toInstant(TimeZone.currentSystemDefault()),
            parsed,
        )
    }

    @Test
    fun stripsHtmlBeforeParsing() {
        assertNotNull("<span class=\"h-threads-info-createdat\">2022-06-18(六)05:10:29</span>".toTimeOrNull())
    }

    @Test
    fun acceptsRelativeLabelsAndMinutesWithoutSeconds() {
        assertNotNull("3分钟前".toTimeOrNull())
        assertNotNull("刚刚".toTimeOrNull())
        assertNotNull("2022-06-18 05:10".toTimeOrNull())
    }

    @Test
    fun unreadableTextIsAbsenceNotAnException() {
        assertNull("not a timestamp".toTimeOrNull())
        assertNull("".toTimeOrNull())
    }
}
