package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.ui.pages.channels.ThreadReaderCoverTag
import ai.saniou.thread.ui.pages.channels.ThreadReaderPane
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The E12 hero screenshots: the reader's cover band above the title block.
 *
 * The cover URL points at the loopback server, so the band shows bytes — the same real
 * `ThreadRemoteImage` path the app uses, not a fabricated rectangle. The preview state carries
 * no cover by itself, so the shot also proves the band only exists because the topic has one.
 *
 * Both themes are shot (`design-reader-hero.png`, `design-reader-hero-graphite.png`) and both
 * assert the promise the fade makes: by the cover's lower edge the photo has become the theme
 * surface, so the title below it keeps its token contrast instead of sitting on an arbitrary
 * photograph.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderHeroScreenshotTest {

    @Test
    fun paperReaderHero() = shoot(ThreadThemeMode.Paper, "design-reader-hero.png")

    @Test
    fun graphiteReaderHero() = shoot(ThreadThemeMode.Graphite, "design-reader-hero-graphite.png")

    private fun shoot(mode: ThreadThemeMode, fileName: String) =
        runDesktopComposeUiTest(width = 1180, height = 900) {
            val state = previewThreadState().let { base ->
                base.copy(
                    header = base.header!!.copy(coverUrl = E7ImageServer.url("cover-1.png")),
                    // The body attachment rides the same loopback server, so the shot does not
                    // carry the preview's `https://example.test` placeholder failure band below
                    // the hero. The cover band itself is still the topic's real `coverUrl`.
                    posts = base.posts.map { post ->
                        post.copy(
                            images = post.images.map { media ->
                                media.copy(url = E7ImageServer.url("cover-2.png"))
                            },
                        )
                    },
                )
            }
            var ink: Color? = null
            var surface: Color? = null
            setContent {
                ThreadTheme(mode = mode, reducedMotion = true) {
                    // The very tokens the title block paints with; read inside the theme so
                    // the assertion cannot drift from the rendered palette.
                    ink = ThreadTheme.colors.ink
                    surface = ThreadTheme.colors.surface
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("reader-hero-root"),
                    ) {
                        ThreadReaderPane(state = state, onEvent = {}, onBack = null)
                    }
                }
            }
            waitForIdle()
            val cover = onNodeWithTag(ThreadReaderCoverTag)
            cover.assertExists()
            settleImages()
            waitForIdle()

            val coverImage = cover.captureToImage().toAwtImage()
            val image = onNodeWithTag("reader-hero-root").captureToImage().toAwtImage()
            val directory = File("build/reports/workspace")
            directory.mkdirs()
            ImageIO.write(image, "png", File(directory, fileName))
            image.assertNoDefectBands(fileName)

            val inkColor = requireNotNull(ink) { "$fileName: the title ink was not read" }
            val surfaceColor = requireNotNull(surface) { "$fileName: the surface was not read" }
            assertFadeEndsOnSurface(coverImage, surfaceColor, fileName)
            assertTitleContrastOnFade(coverImage, inkColor, fileName)
        }

    /**
     * The last rows of the cover must sit on the theme surface (or very near it), which is
     * what makes the title's contrast a token promise instead of a photo lottery.
     */
    private fun assertFadeEndsOnSurface(image: BufferedImage, surface: Color, label: String) {
        val pixel = averageBottomRow(image, rows = 3)
        // java.awt.Color's float constructor takes 0..1, the same range as Compose's.
        val target = java.awt.Color(surface.red, surface.green, surface.blue)
        val distance = maxOf(
            abs(pixel.red - target.red),
            abs(pixel.green - target.green),
            abs(pixel.blue - target.blue),
        )
        println("$label: fade bottom = $pixel, surface = $target, max channel delta = $distance")
        assertTrue(distance <= 12, "$label: the cover fade stops $distance/255 away from the surface")
    }

    /** WCAG AA for the display-sized title: the fade's worst row against the ink token. */
    private fun assertTitleContrastOnFade(image: BufferedImage, ink: Color, label: String) {
        val worst = averageBottomRow(image, rows = 24)
        val ratio = contrastRatio(ink, worst)
        println("$label: title ink vs fade bottom = ${"%.2f".format(ratio)}:1")
        assertTrue(ratio >= 4.5, "$label: title contrast on the cover fade is only ${"%.2f".format(ratio)}:1")
    }

    private fun averageBottomRow(image: BufferedImage, rows: Int): java.awt.Color {
        var red = 0L
        var green = 0L
        var blue = 0L
        var samples = 0L
        val startX = image.width / 2 - image.width / 8
        val endX = image.width / 2 + image.width / 8
        for (y in max(0, image.height - rows) until image.height) {
            for (x in startX until endX) {
                val rgb = image.getRGB(x, y)
                red += (rgb shr 16) and 0xFF
                green += (rgb shr 8) and 0xFF
                blue += rgb and 0xFF
                samples++
            }
        }
        return java.awt.Color(
            (red / samples).toInt(),
            (green / samples).toInt(),
            (blue / samples).toInt(),
        )
    }

    private fun contrastRatio(foreground: Color, background: java.awt.Color): Double {
        val lighter = maxOf(luminance(foreground), luminance(background))
        val darker = minOf(luminance(foreground), luminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double = luminance(
        (color.red * 255f).toInt(),
        (color.green * 255f).toInt(),
        (color.blue * 255f).toInt(),
    )

    private fun luminance(background: java.awt.Color): Double =
        luminance(background.red, background.green, background.blue)

    private fun luminance(red: Int, green: Int, blue: Int): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red) + 0.7152 * channel(green) + 0.0722 * channel(blue)
    }
}
