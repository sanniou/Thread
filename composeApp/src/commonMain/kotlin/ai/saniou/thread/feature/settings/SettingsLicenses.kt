package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadTheme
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
internal object SettingsLicenses {

    data class LicenseEntry(
        val name: String,
        val license: String,
        val url: String,
    )

    val entries: List<LicenseEntry> = listOf(
        LicenseEntry(
            name = "Kotlin / kotlinx.coroutines / kotlinx.serialization / kotlinx-datetime",
            license = "Apache-2.0",
            url = "https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Compose Multiplatform（runtime / foundation / ui / material3）",
            license = "Apache-2.0",
            url = "https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Ktor client",
            license = "Apache-2.0",
            url = "https://github.com/ktorio/ktor/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Ktorfit",
            license = "Apache-2.0",
            url = "https://github.com/Foso/Ktorfit/blob/master/LICENSE",
        ),
        LicenseEntry(
            name = "Kodein DI",
            license = "MPL-2.0",
            url = "https://github.com/Kodein-Framework/Kodein-DI/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "SQLDelight",
            license = "Apache-2.0",
            url = "https://github.com/sqldelight/sqldelight/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Coil 3（图片加载）",
            license = "Apache-2.0",
            url = "https://github.com/coil-kt/coil/blob/main/LICENSE.txt",
        ),
        LicenseEntry(
            name = "Voyager（导航）",
            license = "Apache-2.0",
            url = "https://github.com/adrielcafe/voyager/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Compose WebView（KevinnZou）",
            license = "Apache-2.0",
            url = "https://github.com/KevinnZou/compose-webview-multiplatform/blob/main/LICENSE",
        ),
        LicenseEntry(
            name = "Wire（Protocol Buffers）",
            license = "Apache-2.0",
            url = "https://github.com/square/wire/blob/master/LICENSE.txt",
        ),
        LicenseEntry(
            name = "AndroidX（core / activity / lifecycle / paging）",
            license = "Apache-2.0",
            url = "https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt",
        ),
    )
}

private const val LICENSES_SHEET_TAG = "settings-licenses-sheet"

/** Sheet listing the direct dependencies and their licences. */
@Composable
internal fun SettingsLicensesSheet(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "开源许可",
        subtitle = "直接依赖与其许可证",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭开源许可",
        modifier = Modifier.testTag(LICENSES_SHEET_TAG),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsLicenses.entries.forEachIndexed { index, entry ->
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
