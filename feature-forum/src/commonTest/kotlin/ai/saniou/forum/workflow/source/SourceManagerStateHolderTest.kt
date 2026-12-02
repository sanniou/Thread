package ai.saniou.forum.workflow.source

import ai.saniou.forum.workflow.source.SourceManagerContract.Event
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SourceManagerStateHolderTest {

    private val existing = SourceDescriptor(
        id = "existing",
        type = SourceType.DISCOURSE,
        displayName = "Existing",
        baseUrl = "https://existing.example.com/",
        enabled = false,
    )

    private class Fakes {
        val descriptors = MutableStateFlow<List<SourceDescriptor>>(emptyList())
        val upserts = mutableListOf<SourceDescriptor>()
        val enabledCalls = mutableListOf<Pair<String, Boolean>>()
        val removals = mutableListOf<String>()
        var upsertHandler: suspend (SourceDescriptor) -> Unit = {}
        var enabledHandler: suspend (String, Boolean) -> Unit = { _, _ -> }
        var removeHandler: suspend (String) -> Unit = {}

        fun dependencies() = SourceManagerDependencies(
            observeDescriptors = { descriptors },
            upsertDescriptor = { descriptor ->
                upserts += descriptor
                upsertHandler(descriptor)
            },
            setSourceEnabled = { sourceId, enabled ->
                enabledCalls += sourceId to enabled
                enabledHandler(sourceId, enabled)
            },
            removeDescriptor = { sourceId ->
                removals += sourceId
                removeHandler(sourceId)
            },
        )
    }

    private fun TestScope.createHolder(fakes: Fakes) =
        SourceManagerStateHolder(fakes.dependencies(), backgroundScope)

    private fun TestScope.collectEffects(
        holder: SourceManagerStateHolder,
    ): List<SourceManagerEffect> {
        val effects = mutableListOf<SourceManagerEffect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()
        return effects
    }

    @Test
    fun observedDescriptorsReplaceListAndStopLoading() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()
        assertEquals(false, holder.state.value.isLoading)
        assertEquals(emptyList<SourceDescriptor>(), holder.state.value.descriptors)

        fakes.descriptors.value = listOf(existing)
        runCurrent()

        assertEquals(listOf(existing), holder.state.value.descriptors)
    }

    @Test
    fun addOpensEmptyEditorAndEditLoadsDescriptor() = runTest {
        val holder = createHolder(Fakes())
        runCurrent()

        holder.onEvent(Event.AddDiscourse)
        assertTrue(holder.state.value.showEditor)
        assertNull(holder.state.value.editing)

        holder.onEvent(Event.Edit(existing))
        assertTrue(holder.state.value.showEditor)
        assertEquals(existing, holder.state.value.editing)
    }

    @Test
    fun dismissClosesEditor() = runTest {
        val holder = createHolder(Fakes())
        runCurrent()
        holder.onEvent(Event.Edit(existing))

        holder.onEvent(Event.DismissEditor)

        assertEquals(false, holder.state.value.showEditor)
        assertNull(holder.state.value.editing)
    }

    @Test
    fun saveNormalizesFieldsAndClosesEditor() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()
        holder.onEvent(Event.Edit(existing))

        holder.onEvent(
            Event.SaveDiscourse(
                id = "  New_ID  ",
                displayName = "  New Name  ",
                baseUrl = "  https://forum.example.com  ",
                developmentApiKey = "  secret  ",
            ),
        )
        runCurrent()

        val saved = fakes.upserts.single()
        assertEquals("new_id", saved.id)
        assertEquals("New Name", saved.displayName)
        assertEquals("https://forum.example.com/", saved.baseUrl)
        assertEquals(false, saved.enabled)
        assertEquals(mapOf("developmentApiKey" to "secret"), saved.options)
        assertEquals(false, holder.state.value.showEditor)
        assertNull(holder.state.value.editing)
        assertEquals(false, holder.state.value.isSaving)
        assertEquals(
            listOf(SourceManagerEffect.Message(SourceManagerMessage.Saved)),
            effects,
        )
    }

    @Test
    fun blankApiKeyIsDroppedFromOptions() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.SaveDiscourse("discourse", "Name", "https://x.example", "   "))
        runCurrent()

        assertEquals(emptyMap<String, String>(), fakes.upserts.single().options)
    }

    @Test
    fun invalidBaseUrlKeepsEditorOpenAndReportsValidationMessage() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()
        holder.onEvent(Event.AddDiscourse)

        holder.onEvent(Event.SaveDiscourse("discourse", "Name", "ftp://x", ""))
        runCurrent()

        assertEquals(emptyList<SourceDescriptor>(), fakes.upserts)
        assertEquals(true, holder.state.value.showEditor)
        assertEquals(false, holder.state.value.isSaving)
        assertEquals(
            listOf(SourceManagerEffect.Message(SourceManagerMessage.InvalidBaseUrl)),
            effects,
        )
    }

    @Test
    fun saveFailureReportsErrorAndKeepsEditorOpen() = runTest {
        val fakes = Fakes().apply { upsertHandler = { error("write failed") } }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()
        holder.onEvent(Event.AddDiscourse)

        holder.onEvent(Event.SaveDiscourse("discourse", "Name", "https://x.example", ""))
        runCurrent()

        assertEquals(true, holder.state.value.showEditor)
        assertEquals(false, holder.state.value.isSaving)
        assertEquals(
            listOf(
                SourceManagerEffect.Message(
                    SourceManagerMessage.UnknownError("write failed"),
                ),
            ),
            effects,
        )
    }

    @Test
    fun setEnabledCallsCatalogWithoutSuccessMessage() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.SetEnabled("existing", false))
        runCurrent()

        assertEquals(listOf("existing" to false), fakes.enabledCalls)
        assertEquals(emptyList<SourceManagerEffect>(), effects)
        assertEquals(false, holder.state.value.isSaving)
    }

    @Test
    fun removeCallsCatalogAndReportsSuccess() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.Remove("existing"))
        runCurrent()

        assertEquals(listOf("existing"), fakes.removals)
        assertEquals(
            listOf(SourceManagerEffect.Message(SourceManagerMessage.Removed)),
            effects,
        )
    }

    @Test
    fun mutationFailureWithoutMessageUsesUnknownErrorWithNullDetail() = runTest {
        val fakes = Fakes().apply { removeHandler = { throw IllegalStateException() } }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.Remove("existing"))
        runCurrent()

        assertEquals(
            listOf(SourceManagerEffect.Message(SourceManagerMessage.UnknownError(null))),
            effects,
        )
        assertEquals(false, holder.state.value.isSaving)
    }

    @Test
    fun secondMutationWhileSavingIsIgnored() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fakes = Fakes().apply { upsertHandler = { gate.await() } }
        val holder = createHolder(fakes)
        runCurrent()
        holder.onEvent(Event.AddDiscourse)

        holder.onEvent(Event.SaveDiscourse("discourse", "Name", "https://x.example", ""))
        runCurrent()
        assertEquals(true, holder.state.value.isSaving)

        holder.onEvent(Event.SaveDiscourse("other", "Other", "https://y.example", ""))
        holder.onEvent(Event.Remove("existing"))
        runCurrent()

        assertEquals(1, fakes.upserts.size)
        assertEquals(emptyList<String>(), fakes.removals)

        gate.complete(Unit)
        runCurrent()
        assertEquals(false, holder.state.value.isSaving)
    }
}
