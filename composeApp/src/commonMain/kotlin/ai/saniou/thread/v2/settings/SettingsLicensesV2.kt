package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * Third-party licences bundled with the app.
 *
 * The list names the direct runtime dependencies declared in
 * `gradle/libs.versions.toml` and each project's real SPDX licence. Versions are
 * deliberately absent: they live in the version catalog, and a copy here would go
 * stale silently. The full licence text ships inside each artifact; this sheet is
 * the attribution list, not a replacement for the texts (the row says so).
 */
internal object SettingsLicensesV2 {

    data class LicenseEntryV2(
        val name: String,
        val license: String,
        val url: String,
    )

    val entries: List<LicenseEntryV2> = listOf(
        LicenseEntryV2(
            name = "Kotlin / kotlinx.coroutines / kotlinx.serialization / kotlinx-datetime",
            license = "Apache-2.0",
            url = "https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "Compose Multiplatform（runtime / foundation / ui / material3）",
            license = "Apache-2.0",
            url = "https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "Ktor client",
            license = "Apache-2.0",
            url = "https://github.com/ktorio/ktor/blob/main/LICENSE",
        ),
        LicenseEntryV2(
            name = "Ktorfit",
            license = "Apache-2.0",
            url = "https://github.com/Foso/Ktorfit/blob/master/LICENSE",
        ),
        LicenseEntryV2(
            name = "Kodein DI",
            license = "MPL-2.0",
            url = "https://github.com/Kodein-Framework/Kodein-DI/blob/master/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "SQLDelight",
            license = "Apache-2.0",
            url = "https://github.com/sqldelight/sqldelight/blob/master/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "Coil 3（图片加载）",
            license = "Apache-2.0",
            url = "https://github.com/coil-kt/coil/blob/main/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "Voyager（导航）",
            license = "Apache-2.0",
            url = "https://github.com/adrielcafe/voyager/blob/main/LICENSE",
        ),
        LicenseEntryV2(
            name = "Compose WebView（KevinnZou）",
            license = "Apache-2.0",
            url = "https://github.com/KevinnZou/compose-webview-multiplatform/blob/main/LICENSE",
        ),
        LicenseEntryV2(
            name = "Wire（Protocol Buffers）",
            license = "Apache-2.0",
            url = "https://github.com/square/wire/blob/master/LICENSE.txt",
        ),
        LicenseEntryV2(
            name = "AndroidX（core / activity / lifecycle / paging）",
            license = "Apache-2.0",
            url = "https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt",
        ),
    )
}

private const val LICENSES_SHEET_TAG = "settings-licenses-sheet"

/** Sheet listing the direct dependencies and their licences. */
@Composable
internal fun SettingsLicensesSheetV2(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "开源许可",
        subtitle = "直接依赖与其许可证",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭开源许可",
        modifier = Modifier.testTag(LICENSES_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsLicensesV2.entries.forEachIndexed { index, entry ->
                if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s5, vertical = spacing.s3)
                        .testTag("settings-license-${index}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.name,
                            style = typography.uiBody,
                            color = colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.license,
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                    ThreadButton(
                        onClick = { onOpen(entry.url) },
                        text = "查看",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        contentDescription = "查看 ${entry.name} 的许可证",
                    )
                }
            }
            Text(
                text = "完整的许可证文本随各自依赖的发布包提供；此处的清单只做署名与链接。",
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(
                    start = spacing.s5,
                    end = spacing.s5,
                    top = spacing.s3,
                    bottom = spacing.s4,
                ),
            )
        }
    }
}
