package ai.saniou.thread.feature.desktop

import ai.saniou.thread.feature.shell.WorkbenchNavCodec
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.restoreWorkbenchNav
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
class DesktopWorkbenchStateStoreTest {

    private val root: File = Files.createTempDirectory("thread-desktop-state").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun missingDirectoryAndMissingFileReadAsAbsent() {
        val windowStore = DesktopWindowStateStore(File(root, "not-created-yet"))
        val navStore = DesktopNavTextStore(File(root, "not-created-yet"))

        assertNull(windowStore.read())
        assertNull(navStore.read())
    }

    @Test
    fun windowPlacementRoundTripsThroughTheFile() {
        val store = DesktopWindowStateStore(root)
        val placement = DesktopWindowPlacement(x = -1200, y = 40, width = 1440, height = 900, maximized = true)

        store.write(placement)

        assertEquals(placement, store.read())
        assertTrue(File(root, DesktopWindowStateStore.WindowFileName).isFile)
        // The temp file of the atomic write is gone, not left next to the document.
        assertTrue(File(root, DesktopWindowStateStore.WindowFileName + ".tmp").exists().not())
    }

    @Test
    fun corruptWindowFileReadsAsAbsentAndIsRepairedByTheNextWrite() {
        val file = File(root, DesktopWindowStateStore.WindowFileName)
        file.parentFile?.mkdirs()
        file.writeText("""{"version":1,"width":""")

        val store = DesktopWindowStateStore(root)
        assertNull(store.read())

        val placement = DesktopWindowPlacement(x = 10, y = 20, width = 1280, height = 820)
        store.write(placement)
        assertEquals(placement, store.read())
    }

    @Test
    fun navDocumentRoundTripsAndCorruptNavFallsBackToDefaults() {
        val store = DesktopNavTextStore(root)
        val state = WorkbenchNavState(destination = WorkbenchDestination.Library, sourceId = "nmb")

        store.write(WorkbenchNavCodec.encode(state))
        assertEquals(WorkbenchDestination.Library, store.restoreWorkbenchNav().destination)
        assertEquals("nmb", store.restoreWorkbenchNav().sourceId)

        File(root, DesktopNavTextStore.NavFileName).writeText("{oops")
        assertEquals(WorkbenchNavState(), store.restoreWorkbenchNav())
    }
}
