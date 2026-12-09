package ai.saniou.thread.feature.chat

import androidx.compose.runtime.Immutable

/**
 * New-conversation sheet. Mirrors [ChatComposeDialog]'s parsing so a half-typed username stays
 * visible, and so empty/duplicate/self lists are rejected before any request.
 */
@Immutable
data class ChatNewChatDialog(
    val recipients: String = "",
    /** Optional group name; the server treats a non-blank name as a group DM. */
    val name: String = "",
    val error: String? = null,
    val selfUsername: String? = null,
) {
    val parsedRecipients: List<String>
        get() = recipients
            .split(',', '，', ';', '；', ' ', '\n')
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }

    val recipientList: List<String>
        get() = parsedRecipients.distinctBy { it.lowercase() }

    val duplicateRecipients: List<String>
        get() = parsedRecipients
            .groupBy { it.lowercase() }
            .filterValues { it.size > 1 }
            .values
            .map { it.first() }

    val selfRecipient: String?
        get() = selfUsername
            ?.takeIf(String::isNotBlank)
            ?.let { self -> recipientList.firstOrNull { it.equals(self, ignoreCase = true) } }

    /** Group DMs need at least two other participants, matching the reference's count label. */
    val isGroup: Boolean
        get() = recipientList.size > 1 || name.isNotBlank()

    val canSubmit: Boolean
        get() = recipientList.isNotEmpty() &&
            duplicateRecipients.isEmpty() &&
            selfRecipient == null
}
