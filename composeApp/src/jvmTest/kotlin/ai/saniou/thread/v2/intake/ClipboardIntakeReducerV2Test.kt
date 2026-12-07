package ai.saniou.thread.v2.intake

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ClipboardIntakeReducerV2Test {

    @Test
    fun aLinkIsOfferedOnceAndReReadingTheSameClipboardDoesNotRemountIt() {
        var state = ClipboardIntakeReducerV2.reduce(
            ClipboardIntakeStateV2(),
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        assertEquals("https://forum.example/t/1", assertNotNull(state.offer).url)

        val dismissed = ClipboardIntakeReducerV2.reduce(state, ClipboardIntakeEventV2.Dismiss)
        assertNull(dismissed.offer)

        // Dismissing is per-session only: the same link may be offered again later.
        state = ClipboardIntakeReducerV2.reduce(
            dismissed,
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        assertNotNull(state.offer)
    }

    @Test
    fun theSameFingerprintIsNotReOfferedWhileItIsStillTheOffer() {
        val offered = ClipboardIntakeReducerV2.reduce(
            ClipboardIntakeStateV2(),
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        // A trailing slash is the same page.
        val again = ClipboardIntakeReducerV2.reduce(
            offered,
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1/"),
        )
        assertEquals(offered.offer, again.offer)
        assertEquals(offered.offer?.fingerprint, again.offer?.fingerprint)
    }

    @Test
    fun suppressRemembersTheLinkAndStopsOfferingItAfterARestart() {
        val offered = ClipboardIntakeReducerV2.reduce(
            ClipboardIntakeStateV2(),
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        val suppressed = ClipboardIntakeReducerV2.reduce(offered, ClipboardIntakeEventV2.SuppressCurrent)
        assertNull(suppressed.offer)
        assertEquals(1, suppressed.suppressed.size)

        // A fresh state (a restart) restored from the persisted fingerprints.
        val restored = ClipboardIntakeReducerV2.reduce(
            ClipboardIntakeStateV2(),
            ClipboardIntakeEventV2.RestoreSuppressed(suppressed.suppressed),
        )
        val reoffered = ClipboardIntakeReducerV2.reduce(
            restored,
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        assertNull(reoffered.offer, "a suppressed link must never be offered again")
    }

    @Test
    fun acceptingClearsTheOfferWithoutSuppressingTheLink() {
        val offered = ClipboardIntakeReducerV2.reduce(
            ClipboardIntakeStateV2(),
            ClipboardIntakeEventV2.Offer("https://forum.example/t/1"),
        )
        val accepted = ClipboardIntakeReducerV2.reduce(offered, ClipboardIntakeEventV2.Accept)
        assertNull(accepted.offer)
        assertEquals(emptySet(), accepted.suppressed)
    }

    @Test
    fun nonHttpClipboardTextIsNeverOffered() {
        listOf(
            "thread://thread/1",
            "just some prose",
            "ftp://forum.example/t/1",
            "",
        ).forEach { text ->
            val state = ClipboardIntakeReducerV2.reduce(
                ClipboardIntakeStateV2(),
                ClipboardIntakeEventV2.Offer(text),
            )
            assertNull(state.offer, "$text must not be offered")
        }
    }

    @Test
    fun theSuppressionListIsBoundedOldestFirst() {
        var state = ClipboardIntakeStateV2()
        repeat(ClipboardIntakeStateV2.MaxRemembered + 5) { index ->
            state = ClipboardIntakeReducerV2.reduce(
                state,
                ClipboardIntakeEventV2.Offer("https://forum.example/t/$index"),
            )
            state = ClipboardIntakeReducerV2.reduce(state, ClipboardIntakeEventV2.SuppressCurrent)
        }
        assertEquals(ClipboardIntakeStateV2.MaxRemembered, state.suppressed.size)
        assertEquals(false, state.isSuppressed("https://forum.example/t/0"))
        assertEquals(true, state.isSuppressed("https://forum.example/t/${ClipboardIntakeStateV2.MaxRemembered + 4}"))
    }
}

class ClipboardLinkExtractionV2Test {

    @Test
    fun aLinkIsFoundInsideSurroundingProse() {
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLinkV2("看看这个 https://forum.example/t/1 很有意思"),
        )
    }

    @Test
    fun trailingPunctuationIsNotPartOfTheLink() {
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLinkV2("https://forum.example/t/1。"),
        )
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLinkV2("(https://forum.example/t/1)"),
        )
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLinkV2("https://forum.example/t/1,"),
        )
    }

    @Test
    fun textWithoutALinkYieldsNothing() {
        assertNull(extractClipboardLinkV2("no link here"))
        assertNull(extractClipboardLinkV2("   "))
        assertNull(extractClipboardLinkV2("thread://thread/1"))
    }

    @Test
    fun theFingerprintIgnoresSchemeCaseDefaultPortFragmentAndTrailingSlash() {
        val base = clipboardFingerprintV2("https://forum.example/t/1")
        assertEquals(base, clipboardFingerprintV2("HTTPS://Forum.Example/t/1"))
        assertEquals(base, clipboardFingerprintV2("https://forum.example:443/t/1"))
        assertEquals(base, clipboardFingerprintV2("https://forum.example/t/1#post-3"))
        assertEquals(base, clipboardFingerprintV2("https://forum.example/t/1/"))
        assertEquals(
            clipboardFingerprintV2("http://forum.example/t/1"),
            clipboardFingerprintV2("http://forum.example:80/t/1"),
        )
    }

    @Test
    fun twoDifferentPagesHaveDifferentFingerprints() {
        assertEquals(
            false,
            clipboardFingerprintV2("https://forum.example/t/1") ==
                clipboardFingerprintV2("https://forum.example/t/2"),
        )
    }

    @Test
    fun aNonHttpUrlHasNoFingerprint() {
        assertNull(clipboardFingerprintV2("thread://thread/1"))
        assertNull(clipboardFingerprintV2("mailto:a@b.c"))
    }
}
