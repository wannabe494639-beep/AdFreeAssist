package de.adfreeassist

import org.junit.Assert.*
import org.junit.Test

class AdRulesTest {
    @Test fun onlyOfficialPlayerPackagesAndTheirOwnIdsAreAccepted() {
        assertTrue(isSupportedPlayerPackage(YOUTUBE))
        assertTrue(isSupportedPlayerPackage(YOUTUBE_MUSIC))
        assertFalse(isSupportedPlayerPackage("com.example.youtube.music"))
        assertNull(playerResourceId(YOUTUBE_MUSIC, "$YOUTUBE:id/skip_ad_button"))
        assertEquals("skip_ad_button", playerResourceId(YOUTUBE_MUSIC, "$YOUTUBE_MUSIC:id/skip_ad_button"))
    }

    @Test fun musicAudioAdsNeedAPlayerMarkerAndTitlesStayUntouched() {
        assertTrue(AdRules.playerAdMarker("audio_ad_header", listOf("Audio ad"), true, music = true))
        assertTrue(AdRules.playerAdMarker("audio_ad_label", listOf("Anuncio de audio"), true, music = true))
        assertFalse(AdRules.playerAdMarker("audio_ad_header", listOf("Audio ad"), false, music = true))
        assertFalse(AdRules.playerAdMarker("title", listOf("Audio ad"), true, music = true))
        assertFalse(AdRules.playerAdMarker("ad_badge", listOf("Sponsored"), false, music = true))
        assertFalse(AdRules.adaptiveSkip(listOf("Skip to next track"), true, true))
        assertTrue(AdRules.skip("audio_ad_skip_button", listOf("Skip audio ad")))
        assertTrue(AdRules.skip("skip_ad_button", listOf("Diese Werbung überspringen.")))
        assertFalse(AdRules.skip("skip_ad_button", listOf("Skip ad in 5…")))
    }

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

    @Test fun renamedResourceNeedsBothAdTokensAndExplicitSkipLabel() {
        assertTrue(AdRules.skip("video_ads_skip_button_v3", listOf("Skip ads")))
        assertFalse(AdRules.skip("video_ads_skip_button_v3", listOf("Skip")))
        assertFalse(AdRules.skip("skip_navigation_button", listOf("Skip ads")))
        assertFalse(AdRules.skip("download_skip_button", listOf("Skip ads")))
    }

    @Test fun supportsSpanishAdControlsWithoutMatchingGenericNavigation() {
        assertTrue(AdRules.skip("skip_ad_button", listOf("Omitir anuncio")))
        assertTrue(AdRules.adaptiveSkip(listOf("Saltar anuncios"), true, true))
        assertFalse(AdRules.adaptiveSkip(listOf("Omitir"), true, true))
        assertEquals(AdPosition(2, 3), AdRules.adPosition(listOf("Anuncio 2 de 3")))
    }

    @Test fun parsesAdPositionsInGermanAndEnglish() {
        assertEquals(AdPosition(1, 2), AdRules.adPosition(listOf("Ad 1 of 2 • 0:14")))
        assertEquals(AdPosition(2, 2), AdRules.adPosition(listOf("Werbung 2 von 2 – 0:05")))
        assertNull(AdRules.adPosition(listOf("Werbung 3 von 2")))
        assertNull(AdRules.adPosition(listOf("Ad 1 of 2", "Ad 2 of 2")))
    }

    @Test fun onlyAForwardPositionRearmsSkipDuringAnAdBreak() {
        val session = AdSession()
        session.observeAd(100, AdPosition(1, 3))
        session.requestedSkip()
        session.recordMute()
        assertFalse(session.observeAd(200, AdPosition(1, 3)))
        assertFalse(session.observeAd(300))
        assertFalse(session.observeAd(400, AdPosition(2, 2)))
        assertFalse(session.canSkip)
        assertTrue(session.observeAd(500, AdPosition(2, 3)))
        assertTrue(session.canSkip)
        assertTrue(session.muted)
        session.requestedSkip()
        assertFalse(session.observeAd(600, AdPosition(1, 3)))
        assertFalse(session.canSkip)
    }

    @Test fun detectedAdWithoutSkipButtonHasItsOwnDiagnosticState() {
        assertEquals(AdAction.NO_SKIP_CONTROL, observedAdAction(false, false, 0))
        assertEquals(AdAction.SKIP_AVAILABLE, observedAdAction(true, false, 1))
        assertEquals(AdAction.CLICK_NOT_ACCEPTED, observedAdAction(true, false, 3))
        assertEquals(AdAction.CLICK_ACCEPTED, observedAdAction(false, true, 1))
    }

    @Test fun failedClicksWaitAndStopAfterThreeAttempts() {
        assertEquals(0L, skipRetryDelay(0, 650))
        assertEquals(550L, skipRetryDelay(1, 100))
        assertEquals(0L, skipRetryDelay(2, 650))
        assertNull(skipRetryDelay(3, 10_000))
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
