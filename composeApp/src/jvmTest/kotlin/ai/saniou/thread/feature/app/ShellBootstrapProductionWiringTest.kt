package ai.saniou.thread.feature.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Production wiring guard for the shell's background coordinator.
 *
 * The coordinator used to be constructed only by `feature/app/ThreadAppDependencies.kt`,
 * a file with zero call sites, so the notification gate and the reader refresh loop were
 * dead code. This test pins the fix: the live `ui/app/ThreadApp.kt` starts the coordinator,
 * the desktop host hoists one instance for its windows, and the only construction site is
 * the shared production factory wired to the real inbox and preferences repositories.
 */
class ShellBootstrapProductionWiringTest {

    @Test
    fun threadAppStartsTheOneProductionCoordinator() {
        val root = projectRoot()
        val threadApp = File(root, THREAD_APP).readText()
        assertTrue(
            threadApp.contains("rememberShellBootstrapCoordinator("),
            "ThreadApp must build the shell coordinator through the production factory",
        )
        assertTrue(
            threadApp.contains("bootstrap.start()"),
            "ThreadApp must start the coordinator it owns; a constructed-only coordinator is dead code",
        )
        assertTrue(
            threadApp.contains("bootstrap.stop()"),
            "ThreadApp must stop the coordinator when it leaves composition",
        )
        assertTrue(
            threadApp.contains("LocalSystemNotificationService.current") &&
                threadApp.contains("LocalBackgroundRefreshBridge.current"),
            "ThreadApp must read the platform delivery ports, not invent its own",
        )

        val desktop = File(root, DESKTOP_APP).readText()
        assertTrue(
            desktop.contains("shellBootstrap = shellBootstrap") &&
                desktop.contains("shellBootstrap.start()"),
            "the desktop host must hoist one coordinator and start it for its windows",
        )
        // The dead file that used to hold the only construction is gone; a reintroduced
        // second wiring would compile but never run, which is exactly the defect.
        assertFalse(
            File(root, DEAD_WIRING).exists(),
            "the dead ThreadAppDependencies wiring must not come back",
        )
    }

    @Test
    fun theFactoryIsTheOnlyConstructionSiteAndUsesTheRealStores() {
        val root = projectRoot()
        val factory = File(root, FACTORY).readText()
        assertTrue(
            factory.contains("repositories.inboxRepository.observeSummary()"),
            "the notification loop must read the real inbox repository",
        )
        assertTrue(
            factory.contains("repositories.notificationPreferencesRepository?.observe()"),
            "the gate must read the persisted notification preferences",
        )
        assertTrue(
            factory.contains("NOTIFICATION_COALESCE_MILLIS"),
            "one sync pass must be coalesced into one notification delta",
        )

        val commonMain = File(root, COMMON_MAIN)
        val sites = commonMain.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) ->
                        // A word boundary keeps `rememberShellBootstrapCoordinator(` out:
                        // only a real constructor call starts a new token here.
                        Regex("""\bShellBootstrapCoordinator\s*\(""").containsMatchIn(line) &&
                            !line.trimStart().startsWith("class ")
                    }
                    .map { (_, line) -> "${file.relativeTo(commonMain).invariantSeparatorsPath}: $line" }
            }
            .toList()
        assertEquals(
            listOf(FACTORY_RELATIVE),
            sites.map { it.substringBefore(':') },
            "the coordinator must be constructed in the production factory only:\n$sites",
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
                    File(directory, COMMON_MAIN).isDirectory
            }
            ?: error("Could not locate the Thread project root from $starts")
    }

    private companion object {
        const val COMMON_MAIN = "composeApp/src/commonMain/kotlin/ai/saniou/thread"
        const val THREAD_APP = "$COMMON_MAIN/ui/app/ThreadApp.kt"
        const val FACTORY_RELATIVE = "feature/app/ThreadShellBootstrap.kt"
        const val FACTORY = "$COMMON_MAIN/$FACTORY_RELATIVE"
        const val DEAD_WIRING = "$COMMON_MAIN/feature/app/ThreadAppDependencies.kt"
        const val DESKTOP_APP = "composeApp/src/jvmMain/kotlin/ai/saniou/thread/ui/DesktopThreadApp.kt"
    }
}
