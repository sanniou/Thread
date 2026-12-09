package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Sources section must reflect declared connector flags, never implied ones. */
class DomainSettingsDependenciesTest {

    @Test
    fun capabilityLabelsOnlyIncludeDeclaredFlags() {
        val capabilities = SourceCapabilities(
            supportsChannelCatalog = false,
            supportsFeedAggregation = false,
            supportsSearch = true,
            supportsReplies = true,
            supportsTopicCreation = false,
            supportsAttachments = false,
            supportsLogin = false,
        )

        assertEquals(
            listOf("搜索", "回复"),
            sourceCapabilityLabels(capabilities),
        )
    }

    @Test
    fun anEmptyCapabilitySetProducesNoLabels() {
        val capabilities = SourceCapabilities(
            supportsChannelCatalog = false,
            supportsFeedAggregation = false,
            supportsPagination = false,
        )

        assertTrue(sourceCapabilityLabels(capabilities).isEmpty())
    }
}
