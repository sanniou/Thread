package ai.saniou.thread.feature

import ai.saniou.corecommon.compose.rememberParameterizedScreenModel
import ai.saniou.coreui.theme.ThreadTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.screen.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import org.kodein.di.DI
import org.kodein.di.bindFactory
import org.kodein.di.compose.withDI

private data class HelperParams(val route: String)

private class HelperScreenModel(
    val params: HelperParams,
    val constructionIndex: Int,
) : ScreenModel

/**
 * Minimal screen that exercises [rememberParameterizedScreenModel] through a real Kodein graph
 * without any product UI. Voyager keys the store by screen class + tag, so instances of this
 * class with different tags must not share a model.
 */
private class HelperScreen(
    private val params: HelperParams,
    private val tag: String,
    private val onModel: (HelperScreenModel) -> Unit,
) : Screen {
    @Composable
    override fun Content() {
        val viewModel: HelperScreenModel = rememberParameterizedScreenModel(tag = tag) { params }
        onModel(viewModel)
    }
}

private fun helperDi(created: MutableList<HelperScreenModel>): DI = DI {
    bindFactory<HelperParams, HelperScreenModel> { params ->
        HelperScreenModel(params, created.size).also { created += it }
    }
}

/**
 * Contract of the shared parameterized ScreenModel helper: one untagged Kodein factory binding,
 * one model per Voyager tag.
 */
@OptIn(ExperimentalTestApi::class)
class RememberParameterizedScreenModelTest {

    @Test
    fun resolvesTheUntaggedFactoryAndForwardsParams() = runComposeUiTest {
        val created = mutableListOf<HelperScreenModel>()
        val di = helperDi(created)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                withDI(di) {
                    HelperScreen(
                        params = HelperParams("route-a"),
                        tag = "helper-factory-a",
                        onModel = {},
                    ).Content()
                }
            }
        }
        waitForIdle()

        assertEquals(1, created.size, "the factory must be resolved exactly once")
        assertEquals(HelperParams("route-a"), created.single().params)
    }

    @Test
    fun differentTagsGetIndependentModels() = runComposeUiTest {
        val created = mutableListOf<HelperScreenModel>()
        val di = helperDi(created)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                withDI(di) {
                    Column {
                        HelperScreen(
                            params = HelperParams("route-a"),
                            tag = "helper-isolation-a",
                            onModel = {},
                        ).Content()
                        HelperScreen(
                            params = HelperParams("route-b"),
                            tag = "helper-isolation-b",
                            onModel = {},
                        ).Content()
                    }
                }
            }
        }
        waitForIdle()

        assertEquals(2, created.size, "two tags must construct two models")
        assertEquals(listOf("route-a", "route-b"), created.map { it.params.route })
        assertNotSame(created[0], created[1])
    }

    @Test
    fun oneTagKeepsOneModel() = runComposeUiTest {
        val created = mutableListOf<HelperScreenModel>()
        val di = helperDi(created)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                withDI(di) {
                    Column {
                        HelperScreen(
                            params = HelperParams("route-a"),
                            tag = "helper-shared",
                            onModel = {},
                        ).Content()
                        HelperScreen(
                            params = HelperParams("route-b"),
                            tag = "helper-shared",
                            onModel = {},
                        ).Content()
                    }
                }
            }
        }
        waitForIdle()

        assertEquals(1, created.size, "a repeated tag must reuse the stored model")
        assertEquals("route-a", created.single().params.route)
    }
}
