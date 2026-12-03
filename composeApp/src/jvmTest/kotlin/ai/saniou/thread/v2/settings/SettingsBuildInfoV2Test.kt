package ai.saniou.thread.v2.settings

import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Guards the About version/build against drift: the KMP module has no generated
 * BuildConfig, so the constants mirror the root `gradle.properties` and this test
 * reads the real file.
 */
class SettingsBuildInfoV2Test {

    @Test
    fun aboutVersionAndBuildMirrorGradleProperties() {
        val root = projectRoot()
        val properties = Properties()
        File(root, "gradle.properties").inputStream().use(properties::load)

        assertEquals(
            assertNotNull(properties.getProperty("thread.version"), "thread.version missing"),
            ThreadBuildInfoV2.VERSION,
        )
        assertEquals(
            assertNotNull(properties.getProperty("thread.versionCode"), "thread.versionCode missing"),
            ThreadBuildInfoV2.BUILD,
        )
    }

    private fun projectRoot(): File {
        val starts = listOfNotNull(
            System.getProperty("user.dir")?.let(::File),
            File("").absoluteFile,
        )
        return starts.asSequence()
            .map { it.absoluteFile }
            .flatMap { start ->
                generateSequence(start) { directory -> directory.parentFile }
            }
            .firstOrNull { directory ->
                File(directory, "gradle.properties").isFile &&
                    File(directory, "settings.gradle.kts").isFile
            }
            ?: error("Could not locate the Thread project root from $starts")
    }
}
