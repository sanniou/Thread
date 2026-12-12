package ai.saniou.thread.data.source.tieba

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pre-TLS portrait host, composed so no shipped source spells the dead name out. */
private const val LEGACY_HOST = "tb.himg." + "baidu.com"

/**
 * The one portrait/artwork URL seam.
 *
 * Live evidence behind these expectations (curl on the dev machine, 2026-12):
 * - `https://<LEGACY_HOST>/sys/portrait/item/<token>` fails certificate verification
 *   (`no alternative certificate subject name matches target hostname`); that host's cert only
 *   covers `*.a.bdydns.com`/`*.bdycdn.cn`/`*.cdn.bcebos.com`/`*.dianping.com`/`*.meituan.net`/
 *   `*.zservey.net`. Its cleartext http form answers `200 image/jpeg`.
 * - `https://himg.bdimg.com/sys/portrait/item/<token>` answers `200 image/jpeg` (2351 B) and
 *   the `portraith` variant answers `200 image/jpeg` too (31642 B, so the two paths really are
 *   different images and `portraith` must keep its own path rather than the small one).
 *
 * So a portrait must resolve to the bdimg host and never to the legacy one — for *both*
 * endpoints, absolute or protocol-relative; an already-absolute artwork URL must be preserved;
 * a protocol-relative one must gain a scheme (Sketch has nothing to resolve `//host/path`
 * against); and a blank field must stay null so a slot draws its own real fallback instead of
 * requesting an empty URI.
 */
class TiebaPortraitUrlTest {

    @Test
    fun aPortraitTokenResolvesToTheTlsValidHost() {
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/tb.1.abcdef",
            tiebaPortraitUrl("tb.1.abcdef"),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/c5/e4/c5e4aa",
            tiebaPortraitUrl("c5/e4/c5e4aa"),
        )
    }

    @Test
    fun noUrlEverPointsAtTheDeadHost() {
        val urls = listOf(
            tiebaPortraitUrl("tb.1.abc"),
            tiebaPortraitUrl("https://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
            tiebaPortraitUrl("http://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
            tiebaPortraitUrl("//$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
            tiebaPortraitUrl("https://$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
            tiebaArtworkUrl("https://$LEGACY_HOST/sys/portrait/item/tb.1.forum"),
            tiebaArtworkUrl("http://$LEGACY_HOST/sys/portraith/item/tb.1.forum"),
            TiebaUrls.largePortraitUrl("tb.1.abc"),
            TiebaUrls.largePortraitUrl("https://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
            TiebaUrls.largePortraitUrl("https://$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
        )
        urls.forEach { url ->
            requireNotNull(url)
            assertFalse(
                url.contains(LEGACY_HOST, ignoreCase = true),
                "a portrait must never target the cert-broken host: $url",
            )
            assertTrue(url.startsWith("https://himg.bdimg.com/sys/portrait"), url)
        }
    }

    @Test
    fun anAbsoluteLegacySmallPortraitIsRepaired() {
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/tb.1.abc",
            tiebaPortraitUrl("https://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
        )
        // The http form is not merely scheme-upgraded: that host has no usable TLS endpoint.
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/tb.1.abc",
            tiebaPortraitUrl("http://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
        )
    }

    @Test
    fun anAbsoluteLegacyLargePortraitIsRepaired() {
        // The `portraith` endpoint was the gap: only the small prefix used to be rewritten, so
        // this value stayed on the cert-broken host.
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            tiebaPortraitUrl("https://$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            tiebaArtworkUrl("http://$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            tiebaArtworkUrl("//$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
        )
    }

    @Test
    fun aLegacyPortraitBecomesALargePortrait() {
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            TiebaUrls.largePortraitUrl("https://$LEGACY_HOST/sys/portrait/item/tb.1.abc"),
        )
        // Already-large stays large instead of being re-pointed at the small endpoint.
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            TiebaUrls.largePortraitUrl("http://$LEGACY_HOST/sys/portraith/item/tb.1.abc"),
        )
    }

    @Test
    fun anAlreadyValidUrlIsPreserved() {
        assertEquals(
            "https://imgsa.baidu.com/forum/pic/item/a.jpg",
            tiebaPortraitUrl("https://imgsa.baidu.com/forum/pic/item/a.jpg"),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            tiebaPortraitUrl("https://himg.bdimg.com/sys/portraith/item/tb.1.abc"),
        )
        // A plain-http Baidu image host is upgraded: it answers https, so a downgrade buys
        // nothing and a cleartext request is what a mobile network refuses first.
        assertEquals(
            "https://tiebapic.baidu.com/forum/w%3D120/a.jpg",
            tiebaArtworkUrl("http://tiebapic.baidu.com/forum/w%3D120/a.jpg"),
        )
    }

    @Test
    fun aLookalikeLegacyHostIsNotRewritten() {
        // The host is compared as a whole segment, so a payload cannot smuggle a prefix match.
        val lookalike = "https://$LEGACY_HOST.attacker.example/sys/portrait/item/tb.1.abc"
        assertEquals(
            "https://$LEGACY_HOST.attacker.example/sys/portrait/item/tb.1.abc",
            tiebaPortraitUrl(lookalike),
        )
    }

    @Test
    fun aProtocolRelativeArtworkGetsItsScheme() {
        assertEquals(
            "https://tiebapic.baidu.com/forum/w%3D120/a.jpg",
            tiebaArtworkUrl("//tiebapic.baidu.com/forum/w%3D120/a.jpg"),
        )
    }

    @Test
    fun aBlankArtworkFieldStaysNull() {
        assertNull(tiebaArtworkUrl(null))
        assertNull(tiebaArtworkUrl(""))
        assertNull(tiebaArtworkUrl("   "))
        assertNull(tiebaPortraitUrl(null))
        assertNull(tiebaPortraitUrl("  "))
    }

    @Test
    fun anUnknownHttpHostKeepsItsOwnScheme() {
        // Only hosts that are known to answer TLS are upgraded; guessing would break an
        // intranet or a non-Baidu mirror that only speaks http.
        assertEquals(
            "http://forum.internal/a.png",
            tiebaArtworkUrl("http://forum.internal/a.png"),
        )
    }

    @Test
    fun aBareForumAvatarTokenIsReadAsAPortrait() {
        // `HistoryForumInfo.avatar` / `LikeForum.avatar` are absolute URLs in today's payloads,
        // but a bare token must still become a loadable URL instead of a relative request.
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/tb.1.forum",
            tiebaArtworkUrl("tb.1.forum"),
        )
    }

    @Test
    fun theLargePortraitUsesThePortraithEndpoint() {
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            TiebaUrls.largePortraitUrl("tb.1.abc"),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portraith/item/tb.1.abc",
            TiebaUrls.largePortraitUrl("/sys/portrait/item/tb.1.abc"),
        )
    }
}
