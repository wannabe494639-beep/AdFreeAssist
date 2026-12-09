package de.adfreeassist

import org.junit.Assert.*
import org.junit.Test

class AdRulesTest {
    @Test fun recognizesExactLocalizedSkipControls() {
        assertTrue(AdRules.skip("skip_ad_button", listOf(" Skip ad ")))
        assertTrue(AdRules.skip("skip_ad_button_container", listOf("WERBUNG\u00a0ÜBERSPRINGEN")))
        assertTrue(AdRules.skip("skip_ad_button", emptyList()))
    }

    @Test fun ignoresVideoNavigationAndUnrelatedText() {
        assertFalse(AdRules.skip("next_button", listOf("Skip ad")))
        assertFalse(AdRules.skip("skip_ad_button", listOf("Next video")))
        assertFalse(AdRules.playerAdMarker("video_title", listOf("Werbung"), false))
        assertFalse(AdRules.playerAdMarker("ad_badge", listOf("Werbung im Fernsehen"), false))
    }

    @Test fun recognizesLocalizedPlayerBadges() {
        assertTrue(AdRules.playerAdMarker("ad_badge", listOf("Ad 1 of 2 · 0:18"), false))
        assertTrue(AdRules.playerAdMarker("ad_label", listOf("Werbung 2 von 2"), false))
    }

    @Test fun recognizesRenamedAdMarkersOnlyInPlayer() {
        assertTrue(AdRules.playerAdMarker("inline_ad_indicator_v3", listOf("Ad 1 of 2"), true))
        assertTrue(AdRules.playerAdMarker("video_ad_countdown", listOf("0:14"), true))
        assertFalse(AdRules.playerAdMarker("inline_ad_indicator_v3", listOf("Ad 1 of 2"), false))
        assertFalse(AdRules.playerAdMarker("download_timer", listOf("0:14"), true))
        assertFalse(AdRules.playerAdMarker("video_ad_badge_v3", listOf("Werbung im Fernsehen"), true))
    }

    @Test fun renamedSkipNeedsExplicitLabelAndUniqueTargetInConfirmedPlayer() {
        assertTrue(AdRules.adaptiveSkip(listOf("Werbung überspringen"), true, true))
        assertTrue(AdRules.adaptiveSkip(listOf("Skip ads"), true, true))
        assertFalse(AdRules.adaptiveSkip(listOf("Skip"), true, true))
        assertFalse(AdRules.adaptiveSkip(listOf("Skip ad"), false, true))
        assertFalse(AdRules.adaptiveSkip(listOf("Skip ad"), true, false))
    }

    @Test fun clearPlayerRestoresAudioImmediately() {
        assertEquals(0L, adEndWaitMs(complete = true, player = true, missingMs = 0))
    }

    @Test fun partialTreeGetsOnlyABoundedRetry() {
        assertEquals(120L, adEndWaitMs(complete = false, player = true, missingMs = 0))
        assertEquals(20L, adEndWaitMs(complete = true, player = false, missingMs = 100))
        assertEquals(0L, adEndWaitMs(complete = false, player = false, missingMs = 150))
    }

    @Test fun repeatedEventsDoNotRearmClickOrMute() {
        val session = AdSession()
        session.observeAd(100)
        assertTrue(session.canSkip)
        assertTrue(session.recordMute())
        session.requestedSkip()
        session.observeAd(200)
        assertFalse(session.canSkip)
        assertFalse(session.recordMute())
        assertFalse(session.expired(90_099))
        assertTrue(session.expired(90_100))
        session.clear()
        session.observeAd(91_000)
        assertTrue(session.canSkip)
        assertTrue(session.recordMute())
    }

    @Test fun restoresOnlyWhenAppStillOwnsMute() {
        assertEquals(7, restorationVolume(7, 0, 0))
        assertNull(restorationVolume(7, 0, 3))
        assertNull(restorationVolume(0, 0, 0))
    }
}
