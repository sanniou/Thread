package ai.saniou.thread.v2.profile

import androidx.compose.runtime.Immutable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/** Hard field limits shared by the reducer, the adapter and the sheet UI. */
const val PROFILE_NICKNAME_MAX_V2: Int = 30
const val PROFILE_INTRO_MAX_V2: Int = 500

/** Avatar bytes accepted by the adapter before handing them to a connector. */
const val PROFILE_AVATAR_MAX_BYTES_V2: Int = 10 * 1024 * 1024

/** Field-level messages. A null field means that field is valid. */
@Immutable
data class ProfileEditValidationV2(
    val nickname: String? = null,
    val intro: String? = null,
    val birthday: String? = null,
) {
    val isValid: Boolean
        get() = nickname == null && intro == null && birthday == null
}

/**
 * Pure validation for the self-profile sheet.
 *
 * Only real constraints the connector can enforce are checked: a non-blank
 * nickname, the intro length ceiling, and an optional ISO calendar date. A blank
 * birthday is valid and means "leave unset" (`0` on the wire).
 */
fun validateProfileEditV2(
    nickname: String,
    intro: String,
    birthdayLabel: String,
): ProfileEditValidationV2 {
    val trimmedNickname = nickname.trim()
    val nicknameError = when {
        trimmedNickname.isEmpty() -> "请填写昵称"
        trimmedNickname.length > PROFILE_NICKNAME_MAX_V2 ->
            "昵称最多 $PROFILE_NICKNAME_MAX_V2 个字符"

        else -> null
    }
    val introError = if (intro.length > PROFILE_INTRO_MAX_V2) {
        "简介最多 $PROFILE_INTRO_MAX_V2 个字符"
    } else {
        null
    }
    val birthdayError = when {
        birthdayLabel.isBlank() -> null
        parseBirthdayDateV2(birthdayLabel) == null -> "生日格式应为 YYYY-MM-DD"
        else -> null
    }
    return ProfileEditValidationV2(
        nickname = nicknameError,
        intro = introError,
        birthday = birthdayError,
    )
}

/**
 * Parses the optional `YYYY-MM-DD` birthday field.
 *
 * Returns null for blank or unparseable input, and the UTC start-of-day epoch
 * seconds otherwise. UTC is deliberate: the field carries a calendar date, not a
 * timezone, so two devices in different zones send the same instant.
 */
fun parseBirthdayEpochSecondsV2(label: String): Long? {
    val date = parseBirthdayDateV2(label) ?: return null
    return date.atStartOfDayIn(TimeZone.UTC).epochSeconds
}

private fun parseBirthdayDateV2(label: String): LocalDate? {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) return null
    if (!BIRTHDAY_PATTERN.matches(trimmed)) return null
    return try {
        LocalDate.parse(trimmed)
    } catch (_: IllegalArgumentException) {
        null
    }
}

private val BIRTHDAY_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")
