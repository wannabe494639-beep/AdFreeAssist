package de.adfreeassist

import java.util.Locale

internal const val YOUTUBE = "com.google.android.youtube"

internal const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"

internal fun isSupportedPlayerPackage(packageName: String?) =
    packageName == YOUTUBE || packageName == YOUTUBE_MUSIC

internal fun playerResourceId(packageName: String, resourceName: String?): String? =
    resourceName?.takeIf { isSupportedPlayerPackage(packageName) && it.startsWith("$packageName:id/") }
        ?.substringAfter('/')

internal object AdRules {
    private val skipIds = setOf("skip_ad_button", "skip_ad_button_container", "ad_skip_button", "ad_skip_button_container")
    private val playerIds = setOf("player_view", "player_fragment_container", "watch_player", "player_page", "player_controls", "music_player", "now_playing")
    private val badgeIds = setOf("ad_badge", "ad_badge_view", "ad_badge_text", "ad_info_text", "ad_label")
    private val explicitSkipLabels = setOf(
        "skip ad", "skip ads", "werbung überspringen", "anzeigen überspringen", "anzeige überspringen",
        "omitir anuncio", "omitir anuncios", "saltar anuncio", "saltar anuncios",
        "skip advertisement", "skip audio ad", "audio-werbung überspringen",
        "omitir anuncio de audio", "skip this ad", "diese werbung überspringen", "omitir este anuncio"
    )
    private val skipLabels = explicitSkipLabels + setOf("skip", "überspringen", "omitir", "saltar")
    private val audioBadge = Regex("""(?:audio ad|audio advertisement|audio-werbung|anuncio de audio)(?:\s*[·•|–-]\s*\d{1,2}:\d{2})?""")
    private val audioBadgeIds = setOf("audio_ad_badge", "audio_ad_label", "audio_ad_header", "ad_attribution")
    private val adWords = setOf("ad", "ads", "advertisement")
    private val markerWords = setOf("badge", "label", "info", "indicator", "countdown", "timer")
    private val idWords = Regex("""[a-z]+""")
    private val badge = Regex(
        """(?:ad|ads|advertisement|sponsored|werbung|anzeige|anzeigen|gesponsert|anuncio|anuncios|patrocinado)(?:\s*(\d+)\s*(?:of|von|de|/)\s*(\d+))?(?:\s*[·•|–-]\s*\d{1,2}:\d{2})?"""
    )
    private val countdown = Regex("""(?:\d{1,2}:\d{2}|\d{1,2}\s*(?:s|sec|sek\.?))""")
    private val spaces = Regex("""[\s\u00a0\u202f]+""")

    private fun normalized(label: String) = label.replace(spaces, " ").trim().lowercase(Locale.ROOT)
    private fun normalizedControl(label: String) = normalized(label).trimEnd('.', '!', '…').trimEnd()
    private fun tokens(id: String) = idWords.findAll(id).map { it.value }.toSet()

    fun mightBeSkip(id: String?) = id in skipIds || id?.contains("skip") == true

    fun skip(id: String?, labels: List<String>): Boolean {
        if (id in skipIds) return labels.isEmpty() || labels.any { normalizedControl(it) in skipLabels }
        if (id == null || !mightBeSkip(id)) return false
        val words = tokens(id)
        return "skip" in words && words.any(adWords::contains) &&
            ("button" in words || "container" in words) && explicitSkip(labels)
    }

    fun player(id: String) = id in playerIds

    fun playerAdMarker(id: String?, labels: List<String>, inPlayer: Boolean, music: Boolean = false): Boolean {
        if (music && inPlayer && id in audioBadgeIds &&
            labels.any { audioBadge.matches(normalized(it)) }) return true
        if (id in badgeIds && (!music || inPlayer)) return labels.any { badge.matches(normalized(it)) }
        if (!inPlayer || id == null) return false
        val words = tokens(id)
        if (words.none(adWords::contains) || words.none(markerWords::contains)) return false
        return labels.any {
            val label = normalized(it)
            badge.matches(label) || (music && audioBadge.matches(label)) ||
                (("countdown" in words || "timer" in words) && countdown.matches(label))
        }
    }

    fun adPosition(labels: List<String>): AdPosition? =
        labels.mapNotNull { label ->
            val groups = badge.matchEntire(normalized(label))?.groupValues ?: return@mapNotNull null
            val index = groups[1].toIntOrNull() ?: return@mapNotNull null
            val total = groups[2].toIntOrNull() ?: return@mapNotNull null
            if (total >= 2 && index in 1..total) AdPosition(index, total) else null
        }.distinct().singleOrNull()

    fun adaptiveSkip(labels: List<String>, samePlayerHasMarker: Boolean, uniqueCandidate: Boolean) =
        samePlayerHasMarker && uniqueCandidate && explicitSkip(labels)

    fun mightBeMarker(id: String, inPlayer: Boolean) =
        id in badgeIds || (inPlayer && (id in audioBadgeIds || ("ad" in id && markerWords.any(id::contains))))

    fun explicitSkip(labels: List<String>) = labels.any { normalizedControl(it) in explicitSkipLabels }
}

internal data class AdPosition(val index: Int, val total: Int)

internal class AdSession {
    private enum class Phase { IDLE, AD, SKIP_REQUESTED }
    private var phase = Phase.IDLE
    private var started = 0L
    private var position: AdPosition? = null
    var muted = false
        private set
    val inAd get() = phase != Phase.IDLE
    val canSkip get() = phase == Phase.AD
    fun observeAd(now: Long, observed: AdPosition? = null): Boolean {
        if (phase == Phase.IDLE) {
            phase = Phase.AD
            started = now
            position = observed
            return false
        }
        val previous = position
        if (previous == null) {
            position = observed
        } else if (observed != null && previous.total == observed.total && observed.index > previous.index) {
            position = observed
            phase = Phase.AD
            return true
        }
        return false
    }
    fun expired(now: Long) = inAd && now - started >= MAX_SESSION_MS
    fun requestedSkip() { phase = Phase.SKIP_REQUESTED }
    fun recordMute(): Boolean {
        if (muted) return false
        muted = true
        return true
    }
    fun clear() {
        phase = Phase.IDLE
        position = null
        muted = false
    }
    companion object { const val MAX_SESSION_MS = 90_000L }
}

internal fun restorationVolume(original: Int, expected: Int, current: Int): Int? =
    original.takeIf { current == expected && original != expected }


// A fully observed player can release audio immediately. Give an incomplete tree a brief retry.
internal fun adEndWaitMs(complete: Boolean, player: Boolean, missingMs: Long): Long =
    if (complete && player) 0 else (120L - missingMs).coerceAtLeast(0)


internal enum class AdAction { NO_SKIP_CONTROL, SKIP_AVAILABLE, CLICK_ACCEPTED, CLICK_NOT_ACCEPTED }

internal fun observedAdAction(hasSkip: Boolean, clickAccepted: Boolean, attempts: Int): AdAction = when {
    clickAccepted -> AdAction.CLICK_ACCEPTED
    !hasSkip -> AdAction.NO_SKIP_CONTROL
    attempts >= MAX_SKIP_ATTEMPTS -> AdAction.CLICK_NOT_ACCEPTED
    else -> AdAction.SKIP_AVAILABLE
}

internal const val MAX_SKIP_ATTEMPTS = 3
internal const val SKIP_RETRY_MS = 650L
internal fun skipRetryDelay(attempts: Int, elapsedSinceAttempt: Long): Long? =
    (SKIP_RETRY_MS - elapsedSinceAttempt).coerceAtLeast(0).takeIf { attempts < MAX_SKIP_ATTEMPTS }
