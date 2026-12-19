package de.adfreeassist

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class Protection { DISCONNECTED, PAUSED, WAITING, YOUTUBE, AD, MUTED }
internal enum class Activation { OFF, STARTING, ON, PERMISSION_REQUIRED }

internal fun activationStatus(requested: Boolean, allowed: Boolean, state: Protection): Activation = when {
    !requested -> Activation.OFF
    !allowed -> Activation.PERMISSION_REQUIRED
    state == Protection.DISCONNECTED || state == Protection.PAUSED -> Activation.STARTING
    else -> Activation.ON
}

internal val protection = MutableStateFlow(Protection.DISCONNECTED)
internal val lastAdAction = MutableStateFlow<AdAction?>(null)
internal val audioIssue = MutableStateFlow(false)

class AdService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audio by lazy { AudioLease(this) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val session = AdSession()
    private var settings: Preferences? = null
    private var receiving = false
    private var activeApp: String? = null
    private var skipWindow = -1
    private var settingsJob: Job? = null
    private var attempts = 0
    private var override = false
    private var blockedUntilClear = false
    private var lastAttempt: Long? = null
    private var skipRequestedAt: Long? = null
    private var firstMissingAt: Long? = null
    private val scan = Runnable { inspect() }
    private val deadline = Runnable {
        blockedUntilClear = true
        finishAd()
        publish(Protection.YOUTUBE)
    }
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> leaveYouTube()
                else -> if (audio.pending) observeVolume()
            }
        }
    }

    override fun onServiceConnected() {
        if (receiving) return
        audio.restore()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeReceiver, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(volumeReceiver, filter)
        receiving = true
        publish(Protection.PAUSED)
        settingsJob = scope.launch {
            store.data.combine(protectionChange.map { it?.enabled }.distinctUntilChanged()) { prefs, _ -> prefs }
                .collect {
                    settings = it
                    if (!running()) {
                        lastAdAction.value = null
                        leaveYouTube()
                    } else {
                        if (!it.enabled(Option.MUTE) || !it.enabled(Option.RESTORE)) audio.restore()
                        inspect()
                    }
                    updateNotification(protection.value)
                }
        }
    }

    private fun running() = settings?.let { effectiveProtection(it.protectionEnabled, protectionChange.value) } == true

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!running()) return
        val content = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        if (content && !isSupportedPlayerPackage(event.packageName?.toString())) return
        if (!content) {
            handler.removeCallbacks(scan)
            inspect()
        } else if (session.inAd || audio.pending) {
            // An incoming player event takes precedence over a delayed confirmation scan.
            handler.removeCallbacks(scan)
            handler.post(scan)
        } else if (!handler.hasCallbacks(scan)) {
            handler.postDelayed(scan, 60)
        }
    }

    private fun inspect() {
        try {
            inspectActiveWindow()
        } catch (_: RuntimeException) {
            leaveYouTube()
        }
    }

    private fun inspectActiveWindow() {
        if (!running()) return
        val active = windows.firstOrNull { it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        // Some window transitions expose the active root before the window list is populated.
        val root = active?.root ?: rootInActiveWindow
        val app = root?.packageName?.toString()
        if (root == null || app == null || !isSupportedPlayerPackage(app) || !root.isVisibleToUser) {
            leaveYouTube()
            return
        }
        if (activeApp != app) {
            finishAd()
            blockedUntilClear = false
            lastAdAction.value = null
            activeApp = app
        }
        val window = root.windowId
        val snapshot = readPlayer(root, app)
        val now = SystemClock.elapsedRealtime()
        if (snapshot.skip == null && !snapshot.ad) {
            if (session.inAd) {
                val missing = firstMissingAt ?: now.also { firstMissingAt = it }
                val remaining = adEndWaitMs(snapshot.complete, snapshot.player, now - missing)
                if (remaining > 0) {
                    if (!handler.hasCallbacks(scan)) handler.postDelayed(scan, remaining)
                    return
                }
                if (snapshot.complete && snapshot.player && skipWindow == window &&
                    skipRequestedAt?.let { now - it <= 2_500 } == true) increment(skipped)
                finishAd()
            }
            if (snapshot.complete) blockedUntilClear = false
            publish(Protection.YOUTUBE)
            return
        }
        firstMissingAt = null
        val sinceSkip = skipRequestedAt?.let { now - it }
        if (sinceSkip != null && sinceSkip < 200 && !handler.hasCallbacks(scan)) {
            handler.postDelayed(scan, 250 - sinceSkip)
        }
        if (blockedUntilClear || session.expired(now)) {
            blockedUntilClear = true
            finishAd()
            publish(Protection.YOUTUBE)
            return
        }
        if (!session.inAd) handler.postDelayed(deadline, AdSession.MAX_SESSION_MS)
        if (session.observeAd(now, snapshot.position)) {
            if (skipWindow == window && skipRequestedAt?.let { now - it <= 2_500 } == true) {
                increment(skipped)
            }
            skipRequestedAt = null
            skipWindow = -1
            lastAttempt = null
            attempts = 0
        }
        val current = settings ?: return
        val skip = snapshot.skip
        if (skip != null && session.canSkip) {
            val wait = skipRetryDelay(attempts, lastAttempt?.let { now - it } ?: SKIP_RETRY_MS)
            if (wait == 0L) {
                lastAttempt = now
                attempts++
                if (clickSkip(skip, window, app)) {
                    session.requestedSkip()
                    skipRequestedAt = now
                    skipWindow = window
                    if (!handler.hasCallbacks(scan)) handler.postDelayed(scan, 80)
                } else if (attempts < MAX_SKIP_ATTEMPTS && !handler.hasCallbacks(scan)) {
                    handler.postDelayed(scan, SKIP_RETRY_MS)
                }
            } else if (wait != null && !handler.hasCallbacks(scan)) {
                handler.postDelayed(scan, wait)
            }
        }
        lastAdAction.value = observedAdAction(skip != null, skipRequestedAt != null, attempts)
        if (session.canSkip && !session.muted && !override && current.enabled(Option.MUTE) &&
            current.enabled(Option.RESTORE) && audio.mute() && session.recordMute()) increment(silenced)
        publish(if (audio.pending && !override) Protection.MUTED else Protection.AD)
    }

    private fun clickSkip(target: SkipTarget, window: Int, app: String): Boolean = try {
        val node = target.node
        node.refresh() && node.isVisibleToUser && node.isEnabled && node.isClickable &&
            node.packageName?.toString() == app && node.windowId == window &&
            (if (target.adaptive) AdRules.explicitSkip(labels(node))
             else AdRules.skip(playerResourceId(app, node.viewIdResourceName), labels(node))) &&
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    } catch (_: RuntimeException) { false }

    private data class SkipTarget(val node: AccessibilityNodeInfo, val adaptive: Boolean)
    private data class Snapshot(
        val skip: SkipTarget?, val ad: Boolean, val player: Boolean, val complete: Boolean,
        val position: AdPosition?
    )
    private data class ScanNode(val node: AccessibilityNodeInfo, val player: AccessibilityNodeInfo? = null)

    private fun readPlayer(root: AccessibilityNodeInfo, app: String): Snapshot {
        val pending = ArrayDeque<ScanNode>()
        pending.add(ScanNode(root))
        var budget = 480
        var ad = false
        var player = false
        var truncated = false
        var knownSkip: AccessibilityNodeInfo? = null
        val adPlayers = mutableSetOf<AccessibilityNodeInfo>()
        val positions = mutableSetOf<AdPosition>()
        val adaptiveTargets = mutableListOf<ScanNode>()
        while (pending.isNotEmpty() && budget-- > 0) {
            val (node, parentPlayer) = pending.removeFirst()
            if (!node.isVisibleToUser || node.packageName?.toString() != app) continue
            val id = playerResourceId(app, node.viewIdResourceName)
            // Preserve the outer player boundary when its controls use nested player wrappers.
            val currentPlayer = parentPlayer ?: node.takeIf { id != null && AdRules.player(id) }
            player = player || currentPlayer != null
            if (id != null && AdRules.mightBeMarker(id, currentPlayer != null)) {
                val description = labels(node)
                if (AdRules.playerAdMarker(id, description, currentPlayer != null, music = app == YOUTUBE_MUSIC)) {
                    ad = true
                    if (currentPlayer != null) {
                        adPlayers.add(currentPlayer)
                        AdRules.adPosition(description)?.let(positions::add)
                    }
                }
            }
            if (node.isClickable && node.isEnabled && (AdRules.mightBeSkip(id) || currentPlayer != null)) {
                val description = labels(node)
                if (AdRules.skip(id, description)) knownSkip = node
                else if (currentPlayer != null && AdRules.explicitSkip(description)) {
                    adaptiveTargets.add(ScanNode(node, currentPlayer))
                }
            }
            val children = node.childCount
            val limit = minOf(children, budget - pending.size).coerceAtLeast(0)
            if (limit < children) truncated = true
            for (index in 0 until limit) {
                val child = node.getChild(index)
                if (child != null) pending.addLast(ScanNode(child, currentPlayer))
                else truncated = true
            }
        }
        val complete = !truncated && pending.isEmpty()
        val skip = knownSkip?.let { SkipTarget(it, false) } ?: adaptiveTargets.firstOrNull()?.let { candidate ->
            if (complete && AdRules.adaptiveSkip(
                    labels(candidate.node), candidate.player in adPlayers, adaptiveTargets.size == 1
                )) {
                SkipTarget(candidate.node, true)
            } else null
        }
        return Snapshot(skip, ad, player, complete, positions.singleOrNull())
    }

    private fun labels(node: AccessibilityNodeInfo) = listOfNotNull(node.text, node.contentDescription)
        .map(CharSequence::toString).filter(String::isNotBlank)

    private fun observeVolume() {
        if (audio.releaseIfChanged()) {
            override = true
            if (session.inAd) publish(Protection.AD)
        }
    }

    private fun increment(key: Preferences.Key<Long>) {
        if (settings?.enabled(Option.STATS) != true) return
        scope.launch {
            store.edit { if (it.enabled(Option.STATS)) it[key] = (it[key] ?: 0L) + 1 }
        }
    }

    private fun finishAd() {
        handler.removeCallbacks(deadline)
        audio.restore()
        session.clear()
        override = false
        firstMissingAt = null
        skipRequestedAt = null
        lastAttempt = null
        attempts = 0
        skipWindow = -1
    }

    private fun leaveYouTube() {
        activeApp = null
        handler.removeCallbacks(scan)
        finishAd()
        blockedUntilClear = false
        publish(if (running()) Protection.WAITING else Protection.PAUSED)
    }

    private fun publish(state: Protection) {
        if (protection.value == state) return
        protection.value = state
        updateNotification(state)
    }

    private fun updateNotification(state: Protection) {
        if (!running() || settings?.enabled(Option.NOTIFY) != true || state == Protection.DISCONNECTED ||
            (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            notifications.cancel(1)
            return
        }
        val localized = localizedContext(this, settings?.appLanguage ?: AppLanguage.SYSTEM)
        notifications.createNotificationChannel(NotificationChannel("status", localized.getString(R.string.protection_status), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            notifications.notify(1, Notification.Builder(this, "status").setSmallIcon(R.drawable.shield)
                .setContentTitle(localized.getString(R.string.app_name)).setContentText(localized.getString(state.labelRes))
                .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).build())
        } catch (_: SecurityException) {
            // The notification permission can change after the check.
        }
    }

    override fun onInterrupt() = leaveYouTube()
    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        disconnect()
        scope.cancel()
        super.onDestroy()
    }
    private fun disconnect() {
        handler.removeCallbacksAndMessages(null)
        settingsJob?.cancel()
        settingsJob = null
        finishAd()
        if (receiving) unregisterReceiver(volumeReceiver)
        receiving = false
        settings = null
        lastAdAction.value = null
        publish(Protection.DISCONNECTED)
    }
}

internal val Protection.labelRes: Int get() = when (this) {
    Protection.DISCONNECTED -> R.string.state_disconnected
    Protection.PAUSED -> R.string.state_paused
    Protection.WAITING -> R.string.state_waiting
    Protection.YOUTUBE -> R.string.state_youtube
    Protection.AD -> R.string.state_ad
    Protection.MUTED -> R.string.state_muted
}
