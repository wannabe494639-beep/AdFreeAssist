package de.adfreeassist

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var selectedLanguage = AppLanguage.SYSTEM
    private var youtubeInstalled by mutableStateOf(false)
    private var youtubeMusicInstalled by mutableStateOf(false)
    private var allowed by mutableStateOf(false)
    private val accessibilityObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refreshAccessibilityPermission()
    }
    private var batteryExempt by mutableStateOf(false)
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) lifecycleScope.launch { store.edit { it[Option.NOTIFY.key] = true } }
        else Toast.makeText(this, localizedContext(this, selectedLanguage).getString(R.string.notification_denied), Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences by store.data.collectAsState(initial = null)
            val state by protection.collectAsState()
            val audioWarning by audioIssue.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val dark = preferences?.themeMode?.isDark(systemDark) ?: systemDark
            val language = preferences?.appLanguage ?: AppLanguage.SYSTEM
            val context = LocalContext.current
            val configuration = LocalConfiguration.current
            val localized = remember(context, configuration, language) { localizedContext(context, language) }
            SideEffect {
                selectedLanguage = language
                val insets = WindowCompat.getInsetsController(window, window.decorView)
                insets.isAppearanceLightStatusBars = !dark
                insets.isAppearanceLightNavigationBars = !dark
            }
            val colors = if (dark) darkColorScheme(
                primary = Color(0xFFA8CAFF), background = Color(0xFF0D1117),
                surface = Color(0xFF151B24), surfaceVariant = Color(0xFF202A38)
            ) else lightColorScheme(
                primary = Color(0xFF174E9E), background = Color(0xFFF5F8FE),
                surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE7EEF9)
            )
            CompositionLocalProvider(LocalContext provides localized) {
                MaterialTheme(colorScheme = colors) {
                    val current = preferences
                    if (current == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        val scope = rememberCoroutineScope()
                        val set: (Option, Boolean) -> Unit = { option, value ->
                            if (option == Option.NOTIFY && value && Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (option == Option.ENABLED) {
                                changeProtection(value)
                            } else {
                                scope.launch { store.edit { it[option.key] = value } }
                            }
                        }
                        var page by rememberSaveable { mutableStateOf("home") }
                        BackHandler(page != "home") { page = "home" }
                        Surface(color = colors.background, modifier = Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                                key(page, current.enabled(Option.SETUP)) {
                                    Column(
                                        Modifier.widthIn(max = 640.dp).fillMaxWidth()
                                            .verticalScroll(rememberScrollState()).padding(24.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        if (!current.enabled(Option.SETUP)) Setup { muteAds ->
                                            scope.launch {
                                                store.edit {
                                                    it[Option.MUTE.key] = muteAds
                                                    it[Option.SETUP.key] = true
                                                    it.setProtection(true)
                                                }
                                            }
                                        } else when (page) {
                                            "settings" -> {
                                                PageHeader(stringResource(R.string.settings)) { page = "home" }
                                                SettingsPanel(current, set) {
                                                    scope.launch {
                                                        store.edit {
                                                            it.remove(skipped)
                                                            it.remove(silenced)
                                                        }
                                                    }
                                                }
                                            }
                                            "diagnostics" -> {
                                                PageHeader(stringResource(R.string.diagnostics)) { page = "home" }
                                                Diagnostics(state, audioWarning)
                                            }
                                            else -> Dashboard(current, state, dark, set, { page = it })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        for (setting in listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_ENABLED)) {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, accessibilityObserver)
        }
        refreshAccessibilityPermission()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(accessibilityObserver)
        super.onStop()
    }

    private fun refreshAccessibilityPermission() {
        val manager = getSystemService(AccessibilityManager::class.java)
        val component = ComponentName(this, AdService::class.java)
        val enabledServices = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val accessibilityEnabled = Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, -1)
        if (accessibilityEnabled == 0) {
            allowed = false
        } else if (enabledServices != null) {
            allowed = containsEnabledService(enabledServices, component.flattenToString(), component.flattenToShortString())
        } else {
            allowed = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { service -> service.id?.let(ComponentName::unflattenFromString) == component }
        }
    }

    override fun onResume() {
        super.onResume()
        youtubeInstalled = packageManager.getLaunchIntentForPackage(YOUTUBE) != null
        youtubeMusicInstalled = packageManager.getLaunchIntentForPackage(YOUTUBE_MUSIC) != null
        refreshAccessibilityPermission()
        batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        if (protection.value == Protection.DISCONNECTED) AudioLease(this).restore()
    }

    private fun openSetting(action: String, uri: Uri? = null) {
        runCatching { startActivity(Intent(action, uri)) }.onFailure {
            Toast.makeText(this, localizedContext(this, selectedLanguage).getString(R.string.settings_unavailable), Toast.LENGTH_LONG).show()
        }
    }

    @Composable private fun Setup(finish: (Boolean) -> Unit) {
        var muteAds by rememberSaveable { mutableStateOf(false) }
        val muteLabel = stringResource(R.string.setup_mute)
        Brand()
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
        Section(stringResource(R.string.setup_permission)) {
            if (allowed) {
                Text(stringResource(R.string.setup_allowed, stringResource(R.string.app_name)))
            } else {
                Text(stringResource(R.string.setup_steps, stringResource(R.string.app_name)))
                Text(stringResource(R.string.setup_privacy, stringResource(R.string.app_name)))
                AccessibilityHelp()
            }
        }
        Section(stringResource(R.string.setup_audio)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.setup_mute), Modifier.weight(1f))
                Switch(checked = muteAds, onCheckedChange = { muteAds = it },
                    modifier = Modifier.semantics { contentDescription = muteLabel })
            }
            Text(stringResource(R.string.setup_music, stringResource(R.string.app_name)))
        }
        Button(onClick = { finish(muteAds) }, enabled = allowed, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.protection_activate))
        }
    }

    @Composable private fun AccessibilityHelp() {
        var showHelp by rememberSaveable { mutableStateOf(false) }
        if (showHelp) {
            Text(stringResource(R.string.access_denied), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.restricted_step_one))
            OutlinedButton(onClick = {
                openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
            }) { Text(stringResource(R.string.app_info_step)) }
            Text(stringResource(R.string.restricted_step_two, stringResource(R.string.app_name)))
            Text(stringResource(R.string.restricted_missing, stringResource(R.string.app_name)),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS) }) {
            Text(if (showHelp) stringResource(R.string.access_open_step) else stringResource(R.string.access_open))
        }
        if (Build.VERSION.SDK_INT >= 33 && !showHelp) {
            TextButton(onClick = { showHelp = true }) { Text(stringResource(R.string.access_help)) }
        }
    }

    @Composable private fun Dashboard(
        prefs: Preferences, state: Protection, dark: Boolean,
        set: (Option, Boolean) -> Unit, navigate: (String) -> Unit
    ) {
        Brand()
        val change by protectionChange.collectAsState()
        val saveFailed by protectionSaveFailed.collectAsState()
        val enabled = effectiveProtection(prefs.protectionEnabled, change)
        val saving = change?.saving == true
        val activation = activationStatus(enabled, allowed, state)
        val statusColor by animateColorAsState(
            when (activation) {
                Activation.ON -> if (dark) Color(0xFF8EE6B4) else Color(0xFF126235)
                Activation.OFF -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }, label = "protectionStatus"
        )
        Section(stringResource(R.string.protection_title)) {
            val status = stringResource(when (activation) {
                Activation.ON -> R.string.protection_on
                Activation.OFF -> R.string.protection_off
                Activation.STARTING -> R.string.protection_starting
                Activation.PERMISSION_REQUIRED -> R.string.access_missing
            })
            Text(status, color = statusColor, style = MaterialTheme.typography.headlineSmall)
            if (activation == Activation.ON) Text(stringResource(state.labelRes))
            if (activation == Activation.STARTING) {
                Text(stringResource(R.string.access_service_pending, stringResource(R.string.app_name)), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS) }) {
                    Text(stringResource(R.string.access_open))
                }
            }
            if (saveFailed) Text(stringResource(R.string.protection_save_failed), color = MaterialTheme.colorScheme.error)
            if (!allowed) AccessibilityHelp()
            else if (prefs.buttonStyle == ProtectionButtonStyle.POWER) {
                PowerControl(enabled, activation, saving) { set(Option.ENABLED, !enabled) }
            } else Button(
                onClick = { set(Option.ENABLED, !enabled) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                colors = if (enabled) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) else ButtonDefaults.buttonColors()
            ) {
                Image(painterResource(R.drawable.shield), contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (enabled) stringResource(R.string.protection_off_action) else stringResource(R.string.protection_on_action),
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        if (activation == Activation.ON && state == Protection.WAITING) {
            if (youtubeInstalled) Button(onClick = { openPlayer(YOUTUBE) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_youtube))
            }
            if (youtubeMusicInstalled) Button(onClick = { openPlayer(YOUTUBE_MUSIC) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_youtube_music))
            }
            Text(stringResource(R.string.youtube_restart_help), style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.statistics), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric(stringResource(R.string.skipped), (prefs[skipped] ?: 0L).toString(), Modifier.weight(1f))
            Metric(stringResource(R.string.muted), (prefs[silenced] ?: 0L).toString(), Modifier.weight(1f))
        }
        Metric(stringResource(R.string.time_saved), stringResource(R.string.not_measurable))
        Text(stringResource(R.string.time_note),
            style = MaterialTheme.typography.bodySmall)
        if (!prefs.enabled(Option.STATS)) Text(stringResource(R.string.stats_paused))
        OutlinedButton(onClick = { navigate("settings") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings)) }
        OutlinedButton(onClick = { navigate("diagnostics") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.diagnostics)) }
    }

    @Composable private fun SettingsPanel(prefs: Preferences, set: (Option, Boolean) -> Unit, reset: () -> Unit) {
        var confirm by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        Section(stringResource(R.string.appearance)) {
            ChoiceMenu(stringResource(R.string.theme), prefs.themeMode, ThemeMode.entries,
                label = { stringResource(it.labelRes) }) { mode ->
                scope.launch { store.edit { it[themeKey] = mode.name } }
            }
            ChoiceMenu(stringResource(R.string.language), prefs.appLanguage, AppLanguage.entries,
                label = { it.nativeName ?: stringResource(R.string.system_setting) }) { language ->
                scope.launch {
                    store.edit {
                        val tag = language.tag
                        if (tag == null) it.remove(languageKey) else it[languageKey] = tag
                    }
                }
            }
            ChoiceMenu(stringResource(R.string.button_style), prefs.buttonStyle, ProtectionButtonStyle.entries,
                label = { stringResource(it.labelRes) }) { style ->
                scope.launch { store.edit { it[buttonStyleKey] = style.name } }
            }
        }
        Section(stringResource(R.string.advertising)) {
            Toggle(Option.MUTE, prefs, set, prefs.enabled(Option.RESTORE))
            Toggle(Option.RESTORE, prefs, set)
            Text(stringResource(R.string.audio_note),
                style = MaterialTheme.typography.bodySmall)
        }
        Section(stringResource(R.string.operation)) {
            Toggle(Option.NOTIFY, prefs, set)
            Toggle(Option.STATS, prefs, set)
            TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.reset_all)) }
        }
        Section(stringResource(R.string.outside_youtube)) {
            Text(stringResource(R.string.pip_note))
            Text(stringResource(R.string.background_note))
            OutlinedButton(onClick = {
                openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$YOUTUBE".toUri())
            }) { Text(stringResource(R.string.youtube_info)) }
        }
        Section(stringResource(R.string.experiments)) {
            Toggle(Option.EXPERIMENTS, prefs, set)
            if (prefs.enabled(Option.EXPERIMENTS)) Text(
                stringResource(R.string.filter_note)
            )
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.clear_statistics)) },
            text = { Text(stringResource(R.string.clear_note)) },
            confirmButton = { TextButton(onClick = { reset(); confirm = false }) { Text(stringResource(R.string.reset)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    private fun openPlayer(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        runCatching { startActivity(intent) }
    }

    @Composable private fun Diagnostics(state: Protection, warning: Boolean) {
        val action by lastAdAction.collectAsState()
        Section(stringResource(R.string.service)) {
            Text(stringResource(state.labelRes))
            Text(if (allowed) stringResource(R.string.access_granted) else stringResource(R.string.access_missing))
            if (!allowed) AccessibilityHelp()
            if (state != Protection.DISCONNECTED && state != Protection.PAUSED) {
                action?.let {
                    Text(stringResource(R.string.last_ad_check), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(when (it) {
                        AdAction.NO_SKIP_CONTROL -> R.string.ad_no_skip
                        AdAction.SKIP_AVAILABLE -> R.string.ad_skip_available
                        AdAction.CLICK_ACCEPTED -> R.string.ad_click_accepted
                        AdAction.CLICK_NOT_ACCEPTED -> R.string.ad_click_failed
                    }))
                }
            }
            if (warning) Text(stringResource(R.string.volume_warning))
        }
        BatteryPanel()
        Section(stringResource(R.string.privacy)) {
            Text(stringResource(R.string.privacy_note))
        }
    }

    @Composable private fun BatteryPanel() {
        Section(stringResource(R.string.battery)) {
            Text(if (batteryExempt) stringResource(R.string.battery_exempt) else stringResource(R.string.battery_not_exempt))
            Text(stringResource(R.string.battery_note))
            OutlinedButton(onClick = { openSetting(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }) { Text(stringResource(R.string.battery_open)) }
            TextButton(onClick = { openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()) }) { Text(stringResource(R.string.app_info)) }
        }
    }
}

@Composable private fun Brand() {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.shield), contentDescription = null, modifier = Modifier.size(56.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable private fun PageHeader(title: String, back: () -> Unit) {
    TextButton(onClick = back, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.home_back)) }
    Text(title, style = MaterialTheme.typography.headlineMedium)
}

@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun Toggle(option: Option, prefs: Preferences, set: (Option, Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(option.labelRes), Modifier.weight(1f))
        Switch(checked = prefs.enabled(option) && enabled, enabled = enabled, onCheckedChange = { set(option, it) })
    }
}

@Composable private fun <T> ChoiceMenu(
    title: String, selected: T, options: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Text(title, style = MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(label(selected)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable private fun PowerControl(
    enabled: Boolean, activation: Activation, saving: Boolean, onClick: () -> Unit
) {
    val glow by animateColorAsState(
        when (activation) {
            Activation.ON -> Color(powerGlowColor(true))
            Activation.OFF -> Color(powerGlowColor(false))
            else -> Color(0xFFFFC670)
        }, tween(240), label = "powerGlow"
    )
    val action = stringResource(if (enabled) R.string.protection_off_action else R.string.protection_on_action)
    val halo = remember { Animatable(0.28f) }
    var tap by remember { mutableIntStateOf(0) }
    LaunchedEffect(tap) {
        if (tap != 0 && (coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f) {
            halo.animateTo(0.62f, tween(120))
            halo.animateTo(0.28f, tween(440))
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(156.dp)
                .background(Brush.radialGradient(listOf(glow.copy(alpha = halo.value), Color.Transparent)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = {
                    tap++
                    onClick()
                },
                enabled = !saving,
                modifier = Modifier.size(110.dp),
                shape = CircleShape,
                border = BorderStroke(2.dp, glow),
                contentPadding = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF151B24), contentColor = glow)
            ) {
                Icon(painterResource(R.drawable.power), contentDescription = action, modifier = Modifier.size(46.dp))
            }
        }
        Text(action, style = MaterialTheme.typography.bodySmall)
    }
}
