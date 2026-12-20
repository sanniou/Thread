package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadSheet
import ai.saniou.coreui.design.primitives.ThreadSheetSide
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Test tags of the profile edit sheet, shared by the page and its render tests. */
object ThreadProfileEditTestTags {
    const val Sheet: String = "thread-profile-edit-sheet"
    const val Nickname: String = "thread-profile-edit-nickname"
    const val Signature: String = "thread-profile-edit-signature"
    const val AvatarUrl: String = "thread-profile-edit-avatar-url"
    const val Save: String = "thread-profile-edit-save"
    const val Cancel: String = "thread-profile-edit-cancel"
    const val Error: String = "thread-profile-edit-error"
}

/** Field ceiling the source enforces; the sheet counts against it instead of guessing. */
const val THREAD_PROFILE_NICKNAME_MAX: Int = 30
const val THREAD_PROFILE_SIGNATURE_MAX: Int = 500

/**
 * What one source's profile writer really accepts.
 *
 * The sheet renders a field only when the source models it: a source without an avatar
 * route never shows an avatar field that would silently do nothing. [save] is the real
 * connector call — its success message is the server's own text, and its failure is shown
 * as-is, so the sheet never claims a write it did not perform.
 */
data class ThreadProfileEditSupport(
    val nickname: String = "",
    val signature: String = "",
    /** True only when the source can write an avatar URL (Tieba uploads bytes instead). */
    val supportsAvatarUrl: Boolean = false,
    val avatarUrl: String = "",
    /** Loaded values the sheet does not edit; they ride through a save unchanged. */
    val sex: Int? = null,
    val birthdayTimeSec: Long? = null,
    val save: suspend (ThreadProfileEditValues) -> Result<String>,
)

/** One submitted draft, already trimmed by the sheet. */
data class ThreadProfileEditValues(
    val nickname: String,
    val signature: String,
    val avatarUrl: String? = null,
    /** Not rendered here, but carried so the source's whole-document write keeps it. */
    val sex: Int? = null,
    val birthdayTimeSec: Long? = null,
)

/**
 * The 编辑资料 sheet. Renders only when [support] is non-null, and closes only after a
 * successful save; [onSaved] carries the server's message so the host can refresh the
 * header from the source instead of patching local strings.
 */
@Composable
internal fun ThreadProfileEditSheet(
    support: ThreadProfileEditSupport?,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (support == null) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var nickname by remember(support) { mutableStateOf(support.nickname) }
    var signature by remember(support) { mutableStateOf(support.signature) }
    var avatarUrl by remember(support) { mutableStateOf(support.avatarUrl) }
    val sex = remember(support) { support.sex }
    val birthdayTimeSec = remember(support) { support.birthdayTimeSec }
    var saving by remember(support) { mutableStateOf(false) }
    var error by remember(support) { mutableStateOf<String?>(null) }
    var showValidation by remember(support) { mutableStateOf(false) }
    val trimmedNickname = nickname.trim()
    val nicknameError = when {
        trimmedNickname.isEmpty() -> "请填写昵称"
        trimmedNickname.length > THREAD_PROFILE_NICKNAME_MAX ->
            "昵称最多 $THREAD_PROFILE_NICKNAME_MAX 个字符"

        else -> null
    }
    val signatureError = if (signature.length > THREAD_PROFILE_SIGNATURE_MAX) {
        "签名最多 $THREAD_PROFILE_SIGNATURE_MAX 个字符"
    } else {
        null
    }
    ThreadSheet(
        visible = true,
        onDismiss = { if (!saving) onDismiss() },
        title = "编辑资料",
        subtitle = "修改后的资料会立即提交到该来源",
        side = ThreadSheetSide.Right,
        modifier = modifier.testTag(ThreadProfileEditTestTags.Sheet),
    ) {
        ThreadField(
            value = nickname,
            onValueChange = { nickname = it },
            label = "昵称",
            placeholder = "必填，最多 $THREAD_PROFILE_NICKNAME_MAX 个字符",
            errorMessage = if (showValidation) nicknameError else null,
            enabled = !saving,
            modifier = Modifier.testTag(ThreadProfileEditTestTags.Nickname),
        )
        ThreadField(
            value = signature,
            onValueChange = { signature = it },
            label = "签名",
            placeholder = "介绍一下自己（可留空）",
            type = ThreadFieldType.Multiline,
            helper = "${signature.length} / $THREAD_PROFILE_SIGNATURE_MAX",
            errorMessage = if (showValidation) signatureError else null,
            enabled = !saving,
            modifier = Modifier.testTag(ThreadProfileEditTestTags.Signature),
        )
        if (support.supportsAvatarUrl) {
            ThreadField(
                value = avatarUrl,
                onValueChange = { avatarUrl = it },
                label = "头像地址",
                placeholder = "https://…",
                enabled = !saving,
                modifier = Modifier.testTag(ThreadProfileEditTestTags.AvatarUrl),
            )
        }
        error?.let { message ->
            BasicText(
                text = message,
                style = typography.meta.copy(color = colors.danger),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ThreadProfileEditTestTags.Error),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.hairline),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s4),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadButton(
                text = "取消",
                onClick = { if (!saving) onDismiss() },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Medium,
                enabled = !saving,
                modifier = Modifier.testTag(ThreadProfileEditTestTags.Cancel),
            )
            ThreadButton(
                text = "保存",
                onClick = {
                    showValidation = true
                    if (nicknameError != null || signatureError != null || saving) return@ThreadButton
                    saving = true
                    error = null
                    scope.launch {
                        support.save(
                            ThreadProfileEditValues(
                                nickname = trimmedNickname,
                                signature = signature.trim(),
                                avatarUrl = avatarUrl.trim().takeIf { it.isNotEmpty() }
                                    ?.takeIf { support.supportsAvatarUrl },
                                sex = sex,
                                birthdayTimeSec = birthdayTimeSec,
                            ),
                        ).onSuccess { message ->
                            saving = false
                            onSaved(message)
                        }.onFailure { failure ->
                            saving = false
                            error = failure.message?.takeIf { it.isNotBlank() } ?: "保存失败"
                        }
                    }
                },
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Medium,
                enabled = !saving,
                loading = saving,
                modifier = Modifier.testTag(ThreadProfileEditTestTags.Save),
            )
        }
    }
}
