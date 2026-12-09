package ai.saniou.thread.feature.intake

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ClipboardIntakeReducerTest {

    @Test
    fun aLinkIsOfferedOnceAndReReadingTheSameClipboardDoesNotRemountIt() {
        var state = ClipboardIntakeReducer.reduce(
            ClipboardIntakeState(),
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        assertEquals("https://forum.example/t/1", assertNotNull(state.offer).url)

        val dismissed = ClipboardIntakeReducer.reduce(state, ClipboardIntakeEvent.Dismiss)
        assertNull(dismissed.offer)

        // Dismissing is per-session only: the same link may be offered again later.
        state = ClipboardIntakeReducer.reduce(
            dismissed,
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        assertNotNull(state.offer)
    }

    @Test
    fun theSameFingerprintIsNotReOfferedWhileItIsStillTheOffer() {
        val offered = ClipboardIntakeReducer.reduce(
            ClipboardIntakeState(),
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        // A trailing slash is the same page.
        val again = ClipboardIntakeReducer.reduce(
            offered,
            ClipboardIntakeEvent.Offer("https://forum.example/t/1/"),
        )
        assertEquals(offered.offer, again.offer)
        assertEquals(offered.offer?.fingerprint, again.offer?.fingerprint)
    }

    @Test
    fun suppressRemembersTheLinkAndStopsOfferingItAfterARestart() {
        val offered = ClipboardIntakeReducer.reduce(
            ClipboardIntakeState(),
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        val suppressed = ClipboardIntakeReducer.reduce(offered, ClipboardIntakeEvent.SuppressCurrent)
        assertNull(suppressed.offer)
        assertEquals(1, suppressed.suppressed.size)

        // A fresh state (a restart) restored from the persisted fingerprints.
        val restored = ClipboardIntakeReducer.reduce(
            ClipboardIntakeState(),
            ClipboardIntakeEvent.RestoreSuppressed(suppressed.suppressed),
        )
        val reoffered = ClipboardIntakeReducer.reduce(
            restored,
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        assertNull(reoffered.offer, "a suppressed link must never be offered again")
    }

    @Test
    fun acceptingClearsTheOfferWithoutSuppressingTheLink() {
        val offered = ClipboardIntakeReducer.reduce(
            ClipboardIntakeState(),
            ClipboardIntakeEvent.Offer("https://forum.example/t/1"),
        )
        val accepted = ClipboardIntakeReducer.reduce(offered, ClipboardIntakeEvent.Accept)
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
            val state = ClipboardIntakeReducer.reduce(
                ClipboardIntakeState(),
                ClipboardIntakeEvent.Offer(text),
            )
            assertNull(state.offer, "$text must not be offered")
        }
    }

    @Test
    fun theSuppressionListIsBoundedOldestFirst() {
        var state = ClipboardIntakeState()
        repeat(ClipboardIntakeState.MaxRemembered + 5) { index ->
            state = ClipboardIntakeReducer.reduce(
                state,
                ClipboardIntakeEvent.Offer("https://forum.example/t/$index"),
            )
            state = ClipboardIntakeReducer.reduce(state, ClipboardIntakeEvent.SuppressCurrent)
        }
        assertEquals(ClipboardIntakeState.MaxRemembered, state.suppressed.size)
        assertEquals(false, state.isSuppressed("https://forum.example/t/0"))
        assertEquals(true, state.isSuppressed("https://forum.example/t/${ClipboardIntakeState.MaxRemembered + 4}"))
    }
}

class ClipboardLinkExtractionTest {

    @Test
    fun aLinkIsFoundInsideSurroundingProse() {
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLink("看看这个 https://forum.example/t/1 很有意思"),
        )
    }

    @Test
    fun trailingPunctuationIsNotPartOfTheLink() {
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLink("https://forum.example/t/1。"),
        )
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLink("(https://forum.example/t/1)"),
        )
        assertEquals(
            "https://forum.example/t/1",
            extractClipboardLink("https://forum.example/t/1,"),
        )
    }

    @Test
    fun textWithoutALinkYieldsNothing() {
        assertNull(extractClipboardLink("no link here"))
        assertNull(extractClipboardLink("   "))
        assertNull(extractClipboardLink("thread://thread/1"))
    }

    @Test
    fun theFingerprintIgnoresSchemeCaseDefaultPortFragmentAndTrailingSlash() {
        val base = clipboardFingerprint("https://forum.example/t/1")
        assertEquals(base, clipboardFingerprint("HTTPS://Forum.Example/t/1"))
        assertEquals(base, clipboardFingerprint("https://forum.example:443/t/1"))
        assertEquals(base, clipboardFingerprint("https://forum.example/t/1#post-3"))
        assertEquals(base, clipboardFingerprint("https://forum.example/t/1/"))
        assertEquals(
            clipboardFingerprint("http://forum.example/t/1"),
            clipboardFingerprint("http://forum.example:80/t/1"),
        )
    }

    @Test
    fun twoDifferentPagesHaveDifferentFingerprints() {
        assertEquals(
            false,
            clipboardFingerprint("https://forum.example/t/1") ==
                clipboardFingerprint("https://forum.example/t/2"),
        )
    }

    @Test
    fun aNonHttpUrlHasNoFingerprint() {
        assertNull(clipboardFingerprint("thread://thread/1"))
        assertNull(clipboardFingerprint("mailto:a@b.c"))
    }
}
