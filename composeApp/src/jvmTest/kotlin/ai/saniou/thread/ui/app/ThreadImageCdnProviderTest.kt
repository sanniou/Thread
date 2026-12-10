package ai.saniou.thread.ui.app

import ai.saniou.coreui.components.primitives.LocalThreadImageUrlTransformer
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.settings.NetworkSettingsKeys
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The app root's CDN seam: the persisted 图片 CDN 加速 setting must change the URL
 * `ThreadImage` actually hands to Sketch, not just the Settings card's own text.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImageCdnProviderTest {

    @Test
    fun changingThePersistedCdnSettingChangesTheRequestedUrl() = runDesktopComposeUiTest {
        val settings = MutableSettingsRepository()
        var requested = ""

        setContent {
            ThreadImageCdnProvider(settings) {
                requested = LocalThreadImageUrlTransformer.current("https://i.imgur.com/a.jpg")
            }
        }
        waitForIdle()
        assertEquals("https://i.imgur.com/a.jpg", requested)

        settings.set(NetworkSettingsKeys.IMAGE_CDN, true)
        settings.set(NetworkSettingsKeys.IMAGE_CDN_BASE, "https://cdn.example.test")
        waitForIdle()

        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/format=auto/a.jpg",
            requested,
        )
    }

    @Test
    fun turningTheCdnOffReturnsToTheOriginalUrl() = runDesktopComposeUiTest {
        val settings = MutableSettingsRepository(
            NetworkSettingsKeys.IMAGE_CDN to true,
            NetworkSettingsKeys.IMAGE_CDN_BASE to "https://cdn.example.test",
        )
        var requested = ""

        setContent {
            ThreadImageCdnProvider(settings) {
                requested = LocalThreadImageUrlTransformer.current("https://i.imgur.com/a.jpg")
            }
        }
        waitForIdle()
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/format=auto/a.jpg",
            requested,
        )

        settings.set(NetworkSettingsKeys.IMAGE_CDN, false)
        waitForIdle()

        assertEquals("https://i.imgur.com/a.jpg", requested)
    }
}

/** Observable in-memory settings store; `observeValue` re-emits on every write. */
private class MutableSettingsRepository(
    vararg initial: Pair<String, Any?>,
) : SettingsRepository {
    private val values = initial.toMap().toMutableMap()
    private val flows = mutableMapOf<String, MutableStateFlow<Any?>>()

    fun set(key: String, value: Any?) {
        values[key] = value
        flowOf(key).value = value
    }

    private fun flowOf(key: String): MutableStateFlow<Any?> =
        flows.getOrPut(key) { MutableStateFlow(values[key]) }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(key) as Flow<T?>

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        set(key, value)
    }
}
