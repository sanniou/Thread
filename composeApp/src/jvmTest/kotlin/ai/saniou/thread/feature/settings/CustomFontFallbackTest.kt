package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.withFontFamily
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceFont
import androidx.compose.ui.text.font.FontFamily
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * A custom font is only painted when the platform actually resolved it. A missing path,
 * an unreadable file or a resolver returning null must install the stock style, not an
 * empty family.
 */
class CustomFontFallbackTest {

    @Test
    fun `missing and unreadable files resolve to null`() {
        val port = ai.saniou.thread.platform.DesktopCustomFontPort()
        assertNull(port.resolve("/definitely/not/a/real/font.ttf"))

        val garbage = Files.createTempFile("thread-font-", ".ttf").toFile()
        try {
            garbage.writeBytes(ByteArray(64) { 0x42 })
            assertNull(port.resolve(garbage.absolutePath))
        } finally {
            garbage.delete()
        }
    }

    @Test
    fun `custom preference resolves the loaded family`() {
        val preferences = AppearancePreferences(
            fontFamily = InterfaceFont.CUSTOM,
            customFontPath = "/fonts/reader.ttf",
            customFontName = "reader.ttf",
        )
        val style = SettingsAppearanceMapper.themeStyle(preferences) { FontFamily.Serif }
        assertEquals(ai.saniou.coreui.components.theme.ThreadFontFamily.Custom, style.fontFamily)
        assertSame(FontFamily.Serif, style.customFontFamily)
    }

    @Test
    fun `unresolvable custom preference falls back to stock`() {
        val preferences = AppearancePreferences(
            fontFamily = InterfaceFont.CUSTOM,
            customFontPath = "/fonts/deleted.ttf",
        )
        val style = SettingsAppearanceMapper.themeStyle(preferences) { null }
        assertEquals(ai.saniou.coreui.components.theme.ThreadFontFamily.System, style.fontFamily)
        assertNull(style.customFontFamily)
        assertEquals(
            ai.saniou.coreui.components.theme.ThreadTypography.Default,
            ai.saniou.coreui.components.theme.ThreadTypography.Default
                .withFontFamily(ai.saniou.coreui.components.theme.ThreadFontFamily.Custom),
        )
    }
}
