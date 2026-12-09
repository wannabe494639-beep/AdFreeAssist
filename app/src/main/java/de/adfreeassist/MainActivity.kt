package de.adfreeassist

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private var batteryExempt by mutableStateOf(false)
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) lifecycleScope.launch { store.edit { it[Option.NOTIFY.key] = true } }
        else Toast.makeText(this, "Statusbenachrichtigungen sind in Android deaktiviert.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences by store.data.collectAsState(initial = null)
            val state by protection.collectAsState()
            val audioWarning by audioIssue.collectAsState()
            val dark = isSystemInDarkTheme()
            val colors = if (dark) darkColorScheme(
                primary = Color(0xFFA8CAFF), background = Color(0xFF0D1117),
                surface = Color(0xFF151B24), surfaceVariant = Color(0xFF202A38)
            ) else lightColorScheme(
                primary = Color(0xFF174E9E), background = Color(0xFFF5F8FE),
                surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE7EEF9)
            )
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
                        } else {
                            scope.launch {
                                store.edit {
                                    if (option == Option.ENABLED) it.setProtection(value)
                                    else it[option.key] = value
                                }
                            }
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
                                            PageHeader("Einstellungen") { page = "home" }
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
                                            PageHeader("Diagnose") { page = "home" }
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

    override fun onResume() {
        super.onResume()
        val manager = getSystemService(AccessibilityManager::class.java)
        val component = ComponentName(this, AdService::class.java)
        allowed = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { service ->
                val info = service.resolveInfo.serviceInfo
                ComponentName(info.packageName, info.name) == component
            }
        batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        if (protection.value == Protection.DISCONNECTED) AudioLease(this).restore()
    }

    private fun openSetting(action: String, uri: Uri? = null) {
        runCatching { startActivity(Intent(action, uri)) }.onFailure {
            Toast.makeText(this, "Diese Einstellung ist auf dem Gerät nicht direkt erreichbar.", Toast.LENGTH_LONG).show()
        }
    }

    @Composable private fun Setup(finish: (Boolean) -> Unit) {
        var muteAds by rememberSaveable { mutableStateOf(false) }
        Brand()
        Text("YouTube-Schutz einrichten", style = MaterialTheme.typography.headlineMedium)
        Section("1. Bedienungshilfe freigeben") {
            if (allowed) {
                Text("AdFree Assist ist in Android aktiviert.")
            } else {
                Text("Öffne die Bedienungshilfen. Tippe auf „AdFree Assist“, gegebenenfalls unter „Installierte Apps“, aktiviere den Dienst und kehre hierher zurück.")
                Text("Die Freigabe erlaubt AdFree Assist, Werbeschaltflächen in YouTube zu erkennen und zu betätigen. Die Verarbeitung bleibt auf dem Gerät.")
                AccessibilityHelp()
            }
        }
        Section("2. Ton auswählen") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Werbung zusätzlich stummschalten", Modifier.weight(1f))
                Switch(checked = muteAds, onCheckedChange = { muteAds = it },
                    modifier = Modifier.semantics { contentDescription = "Werbung zusätzlich stummschalten" })
            }
            Text("Beim Musikhören empfiehlt sich „Aus“. AdFree Assist überspringt erkannte Werbung weiterhin und lässt die Medienlautstärke in Ruhe.")
        }
        Button(onClick = { finish(muteAds) }, enabled = allowed, modifier = Modifier.fillMaxWidth()) {
            Text("Schutz aktivieren")
        }
    }

    @Composable private fun AccessibilityHelp() {
        var showHelp by rememberSaveable { mutableStateOf(false) }
        if (showHelp) {
            Text("App wurde Zugriff verweigert", style = MaterialTheme.typography.titleMedium)
            Text("1. Öffne unten die App-Info. Tippe oben rechts auf ⋮ und dann auf „Eingeschränkte Einstellungen zulassen“. Bestätige die Android-Abfrage.")
            OutlinedButton(onClick = {
                openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
            }) { Text("1. App-Info öffnen") }
            Text("2. Kehre hierher zurück. Öffne die Bedienungshilfen und schalte AdFree Assist unter „Heruntergeladene Apps“ ein. Kehre danach wieder hierher zurück.")
            Text("Fehlt der Menüpunkt in der App-Info? Versuche zuerst, AdFree Assist in den Bedienungshilfen einzuschalten. Schließe die Android-Meldung und öffne die App-Info erneut.",
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS) }) {
            Text(if (showHelp) "2. Bedienungshilfen öffnen" else "Bedienungshilfen öffnen")
        }
        if (Build.VERSION.SDK_INT >= 33 && !showHelp) {
            TextButton(onClick = { showHelp = true }) { Text("Zugriff verweigert?") }
        }
    }

    @Composable private fun Dashboard(
        prefs: Preferences, state: Protection, dark: Boolean,
        set: (Option, Boolean) -> Unit, navigate: (String) -> Unit
    ) {
        Brand()
        val running = state in setOf(Protection.WAITING, Protection.YOUTUBE, Protection.AD, Protection.MUTED)
        val statusColor by animateColorAsState(
            if (running) if (dark) Color(0xFF8EE6B4) else Color(0xFF126235)
            else MaterialTheme.colorScheme.onSurfaceVariant, label = "Schutzstatus"
        )
        Section("YouTube-Schutz") {
            val enabled = prefs.protectionEnabled
            Text(state.label, color = statusColor, style = MaterialTheme.typography.titleLarge)
            if (!allowed) AccessibilityHelp()
            else Button(
                onClick = { set(Option.ENABLED, !enabled) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                colors = if (enabled) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) else ButtonDefaults.buttonColors()
            ) {
                Image(painterResource(R.drawable.shield), contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (enabled) "Schutz ausschalten" else "Schutz einschalten",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        Text("Lokale Statistiken", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric("Übersprungen", (prefs[skipped] ?: 0L).toString(), Modifier.weight(1f))
            Metric("Stummgeschaltet", (prefs[silenced] ?: 0L).toString(), Modifier.weight(1f))
        }
        Metric("Messbar eingesparte Zeit", "Nicht messbar")
        Text("YouTube stellt die tatsächliche Restlaufzeit übersprungener Werbung über die Bedienungshilfe nicht verlässlich bereit.",
            style = MaterialTheme.typography.bodySmall)
        if (!prefs.enabled(Option.STATS)) Text("Statistikerfassung pausiert")
        OutlinedButton(onClick = { navigate("settings") }, modifier = Modifier.fillMaxWidth()) { Text("Einstellungen") }
        OutlinedButton(onClick = { navigate("diagnostics") }, modifier = Modifier.fillMaxWidth()) { Text("Diagnose") }
    }

    @Composable private fun SettingsPanel(prefs: Preferences, set: (Option, Boolean) -> Unit, reset: () -> Unit) {
        var confirm by rememberSaveable { mutableStateOf(false) }
        Section("Werbung") {
            Toggle(Option.MUTE, prefs, set, prefs.enabled(Option.RESTORE))
            Toggle(Option.RESTORE, prefs, set)
            Text("Das automatische Stummschalten setzt die Wiederherstellung voraus. Die Medienlautstärke gilt systemweit.",
                style = MaterialTheme.typography.bodySmall)
        }
        Section("Betrieb und Daten") {
            Toggle(Option.NOTIFY, prefs, set)
            Toggle(Option.STATS, prefs, set)
            TextButton(onClick = { confirm = true }) { Text("Alle Statistiken zurücksetzen") }
        }
        Section("Wiedergabe außerhalb von YouTube") {
            Text("Wenn YouTube Bild-in-Bild für dein Video anbietet, kannst du in den Android-Einstellungen Bild-in-Bild erlauben und in YouTube unter „Allgemein“ einschalten.")
            Text("Ob Musik bei gesperrtem Bildschirm weiterläuft, entscheidet YouTube. Die Funktion ist in der Regel Teil von YouTube Premium.")
            OutlinedButton(onClick = {
                openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$YOUTUBE".toUri())
            }) { Text("YouTube-App-Info öffnen") }
        }
        Section("Experimente") {
            Toggle(Option.EXPERIMENTS, prefs, set)
            if (prefs.enabled(Option.EXPERIMENTS)) Text(
                "Derzeit ist kein zuverlässiger Netzwerkfilter belegt. Diese Option zeigt den Untersuchungsstand an."
            )
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Statistiken löschen?") },
            text = { Text("Alle lokal erfassten Zähler werden gelöscht.") },
            confirmButton = { TextButton(onClick = { reset(); confirm = false }) { Text("Zurücksetzen") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } }
        )
    }

    @Composable private fun Diagnostics(state: Protection, warning: Boolean) {
        Section("Dienst") {
            Text(state.label)
            Text(if (allowed) "Android-Freigabe erteilt" else "Android-Freigabe fehlt")
            if (!allowed) AccessibilityHelp()
            if (warning) Text("Die Lautstärkewiederherstellung war nicht verifizierbar. Prüfe die Medienlautstärke in Android.")
        }
        BatteryPanel()
        Section("Datenschutz") {
            Text("Die App verarbeitet sichtbare Bedienelemente des offiziellen YouTube-Pakets im Arbeitsspeicher. Einstellungen und Zähler bleiben auf diesem Gerät.")
        }
    }

    @Composable private fun BatteryPanel() {
        Section("Akku und HyperOS") {
            Text(if (batteryExempt) "Android meldet eine Ausnahme von der Akkuoptimierung." else "Android meldet keine Ausnahme von der Akkuoptimierung.")
            Text("Optional bei Dienstunterbrechungen auf Xiaomi. In der App-Info kann je nach HyperOS-Version unter Akku „Keine Einschränkungen“ und unter Apps „Autostart“ verfügbar sein.")
            OutlinedButton(onClick = { openSetting(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }) { Text("Akkuoptimierung öffnen") }
            TextButton(onClick = { openSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()) }) { Text("App-Info öffnen") }
        }
    }
}

@Composable private fun Brand() {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.shield), contentDescription = null, modifier = Modifier.size(56.dp))
        Text("AdFree Assist", style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable private fun PageHeader(title: String, back: () -> Unit) {
    TextButton(onClick = back, contentPadding = PaddingValues(0.dp)) { Text("‹ Zur Startseite") }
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
        Text(option.label, Modifier.weight(1f))
        Switch(checked = prefs.enabled(option) && enabled, enabled = enabled, onCheckedChange = { set(option, it) })
    }
}
