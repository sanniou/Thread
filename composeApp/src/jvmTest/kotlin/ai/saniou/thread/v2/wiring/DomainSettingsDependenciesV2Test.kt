package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Sources section must reflect declared connector flags, never implied ones. */
class DomainSettingsDependenciesV2Test {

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
            sourceCapabilityLabelsV2(capabilities),
        )
    }

    @Test
    fun anEmptyCapabilitySetProducesNoLabels() {
        val capabilities = SourceCapabilities(
            supportsChannelCatalog = false,
            supportsFeedAggregation = false,
            supportsPagination = false,
        )

        assertTrue(sourceCapabilityLabelsV2(capabilities).isEmpty())
    }
}
