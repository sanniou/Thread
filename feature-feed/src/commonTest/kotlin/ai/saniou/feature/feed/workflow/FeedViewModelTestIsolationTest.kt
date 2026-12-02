package ai.saniou.feature.feed.workflow

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Guards the fixture contract of [runFeedViewModelTest]: every coroutine a test starts on a
 * Voyager `screenModelScope` must be cancelled before `runTest` returns, while the shared Voyager
 * scope itself must stay alive so later tests can reuse it.
 *
 * Regression: an undisposed model coroutine keeps dispatching on the real platform main dispatcher
 * after `resetMain()`; that dispatch overlaps the next test's `setMain()` and `TestMainDispatcher`
 * reports "Dispatchers.Main is used concurrently with setting it".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTestIsolationTest {

    @Test
    fun coroutinesStartedOnTheTestMainDispatcherAreCancelledBeforeTheTestEnds() {
        lateinit var scope: CoroutineScope
        lateinit var job: Job
        var cancellationRan = false

        runFeedViewModelTest {
            val screenModel = object : ScreenModel {}
            scope = screenModel.screenModelScope
            job = scope.launch {
                try {
                    awaitCancellation()
                } finally {
                    cancellationRan = true
                }
            }
            runCurrent()

            assertTrue(job.isActive)
        }

        assertFalse(job.isActive)
        assertTrue(cancellationRan)
        // Voyager reuses one scope per JVM for models built outside the composition; cancelling
        // the scope itself would break every following ViewModel test.
        assertTrue(scope.isActive)
    }
}
