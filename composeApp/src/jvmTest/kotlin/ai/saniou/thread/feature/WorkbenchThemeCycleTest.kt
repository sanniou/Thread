package ai.saniou.thread.feature

import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * ⌘T is the theme cycle in the registry.
 */
class WorkbenchThemeCycleTest {

    @Test
    fun commandTIsTheThemeCycleInTheRegistry() {
        assertEquals(
            WorkbenchShortcutId.ThemeCycle,
            WorkbenchShortcuts.resolve(
                key = Key.T,
                command = true,
                shift = false,
                alt = false,
            )?.id,
        )
    }
}
