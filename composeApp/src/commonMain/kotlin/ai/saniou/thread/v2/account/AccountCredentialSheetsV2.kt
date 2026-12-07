package ai.saniou.thread.v2.account

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.intake.rememberClipboardReaderV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

const val AccountCredentialCopyTagV2: String = "v2-account-credential-copy"
const val AccountQrImportTagV2: String = "v2-account-qr-import"

/**
 * Warning gate in front of the raw-credential copy.
 *
 * A BDUSS / cookie / API key *is* the account: anyone holding it can post as the reader.
 * The value is not read from the port until 复制凭据 is pressed, and the dialog says so.
 */
@Composable
fun AccountCredentialCopySheetV2(
    account: AccountV2,
    sourceName: String,
    onEvent: (AccountEventV2) -> Unit,
) {
    ThreadSheetScaffold(
        title = "复制登录凭据？",
        subtitle = "$sourceName · ${account.displayName}",
        onDismiss = { onEvent(AccountEventV2.CancelCredentialCopy) },
        dismissContentDescription = "取消复制登录凭据",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.CancelCredentialCopy) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEventV2.ConfirmCredentialCopy) },
                text = "复制凭据",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("account-copy-confirm"),
            )
        },
    ) {
        Text(
            text = "凭据等同于密码：任何拿到它的人都能以你的身份发言。" +
                "只在自己备份或迁移到自己的设备时复制，粘贴到别处前请三思。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier
                .padding(horizontal = ThreadThemeV2.spacing.s6)
                .testTag(AccountCredentialCopyTagV2),
        )
    }
}

/**
 * QR / pasted-cookie handoff.
 *
 * The reference Android client scans a QR that decodes to `{"name":…,"cookie":…}`
 * (`docs/reference/lightdao-inventory.md:287-288`). Desktop has no camera, so the same payload
 * arrives by paste or clipboard; the decoder here is the one both paths share, and the login
 * connector still probes the site before anything is stored.
 */
@Composable
fun AccountQrImportSheetV2(
    state: AccountStateV2,
    qr: AccountQrImportV2,
    onEvent: (AccountEventV2) -> Unit,
) {
    val source = state.source(qr.sourceId)
    val scope = rememberCoroutineScope()
    val readClipboard = rememberClipboardReaderV2()
    ThreadSheetScaffold(
        title = "导入二维码",
        subtitle = source?.name,
        onDismiss = { onEvent(AccountEventV2.CancelQrImport) },
        dismissContentDescription = "取消导入二维码",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.CancelQrImport) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEventV2.SubmitQrImport) },
                text = "导入",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Compact,
                enabled = !qr.submitting && qr.draft.isNotBlank(),
                loading = qr.submitting,
                modifier = Modifier.testTag("account-qr-submit"),
            )
        },
    ) {
        Text(
            text = "用手机扫码后，把二维码里的内容原样粘贴到这里；" +
                "格式是 {\"name\":\"昵称\",\"cookie\":\"…\"}。",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s6),
        )
        Spacer(Modifier.height(ThreadThemeV2.spacing.s3))
        ThreadTextField(
            value = qr.draft,
            onValueChange = { onEvent(AccountEventV2.QrDraftChanged(it)) },
            label = "二维码内容",
            placeholder = "{\"name\":\"昵称\",\"cookie\":\"…\"}",
            error = qr.error,
            enabled = !qr.submitting,
            singleLine = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThreadThemeV2.spacing.s6)
                .testTag(AccountQrImportTagV2),
        )
        Spacer(Modifier.height(ThreadThemeV2.spacing.s3))
        Row(
            modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s6),
            horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
        ) {
            ThreadButton(
                onClick = {
                    scope.launch {
                        readClipboard()?.let { onEvent(AccountEventV2.QrDraftChanged(it)) }
                    }
                },
                text = "从剪贴板粘贴",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !qr.submitting,
                modifier = Modifier.testTag("account-qr-paste"),
            )
            if (qr.submitting) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    ThreadSpinner()
                    Text(
                        text = "正在校验…",
                        style = ThreadThemeV2.typography.meta,
                        color = ThreadThemeV2.colors.inkMuted,
                    )
                }
            }
        }
        Spacer(Modifier.height(ThreadThemeV2.spacing.s4))
    }
}

/**
 * Confirm for invalidating the credential on the source's own server.
 *
 * Separate from 退出 on purpose: revoking is an irreversible server-side action, while sign-out
 * only deletes the local row. Saying so is the whole point of the dialog.
 */
@Composable
fun AccountRevokeSheetV2(
    account: AccountV2,
    sourceName: String,
    onEvent: (AccountEventV2) -> Unit,
) {
    ThreadSheetScaffold(
        title = "在站点注销凭据？",
        subtitle = "$sourceName · ${account.displayName}",
        onDismiss = { onEvent(AccountEventV2.CancelRevoke) },
        dismissContentDescription = "取消注销凭据",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.CancelRevoke) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEventV2.ConfirmRevoke) },
                text = "注销凭据",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("account-revoke-confirm"),
            )
        },
    ) {
        Text(
            text = "站点会立即作废这个凭据，之后需要重新登录；其他设备上的同一凭据也会失效。" +
                "本机的账户记录不会被删除，可再点「退出」移除。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier
                .padding(horizontal = ThreadThemeV2.spacing.s6)
                .testTag("account-revoke-body"),
        )
    }
}
