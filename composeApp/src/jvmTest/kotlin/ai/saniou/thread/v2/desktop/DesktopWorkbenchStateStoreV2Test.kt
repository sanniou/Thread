package ai.saniou.thread.v2.desktop

import ai.saniou.thread.v2.shell.WorkbenchNavCodecV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.restoreWorkbenchNavV2
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The file slots are the boundary between a crash and a broken launch: a missing,
 * truncated or hand-edited document must read as "nothing stored", and a save
 * must not leave a half-written file behind.
 */
class DesktopWorkbenchStateStoreV2Test {

    private val root: File = Files.createTempDirectory("thread-desktop-state").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun missingDirectoryAndMissingFileReadAsAbsent() {
        val windowStore = DesktopWindowStateStoreV2(File(root, "not-created-yet"))
        val navStore = DesktopNavTextStoreV2(File(root, "not-created-yet"))

        assertNull(windowStore.read())
        assertNull(navStore.read())
    }

    @Test
    fun windowPlacementRoundTripsThroughTheFile() {
        val store = DesktopWindowStateStoreV2(root)
        val placement = DesktopWindowPlacementV2(x = -1200, y = 40, width = 1440, height = 900, maximized = true)

        store.write(placement)

        assertEquals(placement, store.read())
        assertTrue(File(root, DesktopWindowStateStoreV2.WindowFileName).isFile)
        // The temp file of the atomic write is gone, not left next to the document.
        assertTrue(File(root, DesktopWindowStateStoreV2.WindowFileName + ".tmp").exists().not())
    }

    @Test
    fun corruptWindowFileReadsAsAbsentAndIsRepairedByTheNextWrite() {
        val file = File(root, DesktopWindowStateStoreV2.WindowFileName)
        file.parentFile?.mkdirs()
        file.writeText("""{"version":1,"width":""")

        val store = DesktopWindowStateStoreV2(root)
        assertNull(store.read())

        val placement = DesktopWindowPlacementV2(x = 10, y = 20, width = 1280, height = 820)
        store.write(placement)
        assertEquals(placement, store.read())
    }

    @Test
    fun navDocumentRoundTripsAndCorruptNavFallsBackToDefaults() {
        val store = DesktopNavTextStoreV2(root)
        val state = WorkbenchNavState(destination = WorkbenchDestination.Library, sourceId = "nmb")

        store.write(WorkbenchNavCodecV2.encode(state))
        assertEquals(WorkbenchDestination.Library, store.restoreWorkbenchNavV2().destination)
        assertEquals("nmb", store.restoreWorkbenchNavV2().sourceId)

        File(root, DesktopNavTextStoreV2.NavFileName).writeText("{oops")
        assertEquals(WorkbenchNavState(), store.restoreWorkbenchNavV2())
    }
}
