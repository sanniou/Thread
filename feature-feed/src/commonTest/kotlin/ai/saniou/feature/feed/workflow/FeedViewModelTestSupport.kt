package ai.saniou.feature.feed.workflow

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.coroutines.CoroutineContext

/**
 * Runs a [FeedViewModel] adapter test with `Dispatchers.Main` replaced by the test scheduler,
 * because Voyager's `screenModelScope` captures `Dispatchers.Main.immediate` at construction time.
 *
 * Voyager gives models a standalone `SupervisorJob()` and only cancels it when the owning `Screen`
 * is disposed; adapter tests build models directly, so their coroutines would outlive `runTest`.
 * After `resetMain()` the captured `Dispatchers.Main` falls back to the real platform dispatcher,
 * and leftover model coroutines keep dispatching on the AWT event thread while the next test calls
 * `setMain()`. `TestMainDispatcher` rejects that overlap (poisoning the next `setMain`/`resetMain`)
 * with "Dispatchers.Main is used concurrently with setting it".
 * [LeakGuardedMainDispatcher] cancels the coroutines started by the test on foreign scopes before
 * Main is reset, so teardown is part of the shared fixture instead of each test's responsibility.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runFeedViewModelTest(body: suspend TestScope.() -> Unit) = runTest {
    val mainDispatcher = LeakGuardedMainDispatcher(
        delegate = StandardTestDispatcher(testScheduler),
        testRootJob = coroutineContext[Job],
    )
    Dispatchers.setMain(mainDispatcher)
    try {
        body()
    } finally {
        try {
            mainDispatcher.cancelLeakedCoroutines()
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

/**
 * Delegating main dispatcher that records every [Job] dispatched through it and cancels the
 * foreign top-level coroutines before `Dispatchers.Main` is reset.
 *
 * Voyager stores a single `SupervisorJob()`-based scope per JVM for models that are built outside
 * the composition (the dependency key is not screen-bound when no `rememberScreenModel` ran), so
 * that scope must stay usable for later tests. Cancelling its live top-level children instead of
 * the scope keeps the fixture reusable while guaranteeing that no coroutine started by this test
 * can still dispatch after `resetMain()` has restored the real platform main dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
private class LeakGuardedMainDispatcher(
    private val delegate: TestDispatcher,
    private val testRootJob: Job?,
) : CoroutineDispatcher(), Delay {

    private val dispatchedJobs = MutableStateFlow<Set<Job>>(emptySet())

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        context[Job]?.let { job ->
            dispatchedJobs.update { jobs -> if (job in jobs) jobs else jobs + job }
        }
        delegate.dispatch(context, block)
    }

    override fun isDispatchNeeded(context: CoroutineContext): Boolean =
        delegate.isDispatchNeeded(context)

    override fun scheduleResumeAfterDelay(
        timeMillis: Long,
        continuation: CancellableContinuation<Unit>,
    ) = delegate.scheduleResumeAfterDelay(timeMillis, continuation)

    override fun invokeOnTimeout(
        timeMillis: Long,
        block: Runnable,
        context: CoroutineContext,
    ): DisposableHandle = delegate.invokeOnTimeout(timeMillis, block, context)

    fun cancelLeakedCoroutines() {
        val leaked = dispatchedJobs.value.filter { job ->
            job.isActive && job.parent === job.rootJob() && job.rootJob() !== testRootJob
        }
        leaked.forEach { it.cancel() }
        dispatchedJobs.value = emptySet()
        check(leaked.none { it.isActive }) { "A leaked test coroutine did not cancel" }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun Job.rootJob(): Job = generateSequence(this) { it.parent }.last()
