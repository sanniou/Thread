package ai.saniou.thread.v2.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Anti-drift guard for the two constants this slice duplicates from core-data.
 *
 * The import pre-check has to recognise the app's own export without parsing the
 * internal `UserDataBundle`, and the storage probe has to measure the database file
 * that `DriverFactory` actually opens. Both are read from the real source files here,
 * so changing them in core-data fails this test instead of silently breaking backup.
 */
class SettingsBackupPayloadDriftTest {

    @Test
    fun userDataFormatMarkersMatchCoreData() {
        val source = File(projectRoot(), USER_DATA_BUNDLE).readText()

        assertTrue(
            source.contains("const val FORMAT = \"${BackupValidationV2.USER_DATA_FORMAT}\""),
            "UserDataBundle.FORMAT no longer matches BackupValidationV2.USER_DATA_FORMAT",
        )
        assertTrue(
            source.contains("const val CURRENT_VERSION = ${BackupValidationV2.CURRENT_USER_DATA_VERSION}"),
            "UserDataBundle.CURRENT_VERSION no longer matches the settings pre-check",
        )
    }

    @Test
    fun desktopDatabaseFileNameMatchesDriverFactory() {
        val source = File(projectRoot(), DRIVER_FACTORY).readText()

        assertTrue(
            source.contains("DATABADE_FILE_NAME = \"$DESKTOP_DATABASE_FILE_NAME_V2\""),
            "DriverFactory.DATABADE_FILE_NAME no longer matches the storage probe",
        )
    }

    private fun projectRoot(): File {
        val starts = listOfNotNull(
            System.getProperty("user.dir")?.let(::File),
            File("").absoluteFile,
        )
        return starts.asSequence()
            .map { it.absoluteFile }
            .flatMap { start -> generateSequence(start) { directory -> directory.parentFile } }
            .firstOrNull { directory ->
                File(directory, "settings.gradle.kts").isFile &&
                    File(directory, USER_DATA_BUNDLE).isFile
            }
            ?: error("Could not locate the Thread project root from $starts")
    }

    private companion object {
        const val USER_DATA_BUNDLE =
            "core-data/src/commonMain/kotlin/ai/saniou/thread/data/sync/UserDataBundle.kt"
        const val DRIVER_FACTORY =
            "core-data/src/commonMain/kotlin/ai/saniou/thread/data/database/DriverFactory.kt"
    }
}
