package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** OP marker; keeps the holiday glyph but renders through [ThreadTag]. */
@Composable
fun PoTag(isPo: Boolean) {
    if (!isPo) return
    val holidayEmoji = remember { getHolidayEmoji() }
    ThreadTag(
        text = holidayEmoji ?: "PO",
        tone = ThreadTone.Brand,
    )
}

@OptIn(ExperimentalTime::class)
private fun getHolidayEmoji(): String? {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return when {
        now.month.number == 12 && now.day == 25 -> "🎄"
        now.month.number == 1 && now.day == 1 -> "🎉"
        now.month.number == 10 && now.day == 1 -> "🇨🇳"
        else -> null
    }
}
