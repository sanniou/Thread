package ai.saniou.thread.feature.channels

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.feature.wiring.toChannelItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The catalog mapper must carry the board's channel chrome — colour, emoji, logo and
 * banner — from the domain `Channel` instead of dropping it at the presentation boundary.
 */
class ChannelCatalogMapperTest {

    private fun channel(
        color: String? = null,
        emoji: String? = null,
        logoUrl: String? = null,
        bannerUrl: String? = null,
    ) = Channel(
        id = "c1",
        name = "技术交流",
        displayName = null,
        description = "<p>技术改变世界</p>",
        descriptionText = "技术改变世界，交流成就未来",
        groupId = "g1",
        groupName = "综合",
        sourceName = "A岛",
        sort = 1,
        topicCount = 120,
        postCount = 860,
        autoDelete = null,
        color = color,
        emoji = emoji,
        logoUrl = logoUrl,
        bannerUrl = bannerUrl,
    )

    @Test
    fun theCatalogsChannelChromeSurvivesTheMapping() {
        val item = channel(
            color = "#3B6CF6",
            emoji = "🦉",
            logoUrl = "https://cdn.example/logo.png",
            bannerUrl = "https://cdn.example/banner.png",
        ).toChannelItem()

        assertEquals("#3B6CF6", item.color)
        assertEquals("🦉", item.emoji)
        assertEquals("https://cdn.example/logo.png", item.logoUrl)
        assertEquals("https://cdn.example/banner.png", item.bannerUrl)
        assertEquals("技术改变世界，交流成就未来", item.description)
    }

    @Test
    fun aCatalogWithoutChromeKeepsTheFieldsAbsent() {
        val item = channel().toChannelItem()

        assertNull(item.color)
        assertNull(item.emoji)
        assertNull(item.logoUrl)
        assertNull(item.bannerUrl)
    }
}
