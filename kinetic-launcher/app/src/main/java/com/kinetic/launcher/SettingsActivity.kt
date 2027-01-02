package com.kinetic.launcher

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetic.launcher.island.DynamicIslandService
import com.kinetic.wallpaper.WallpaperSignals
import kotlin.math.roundToInt

private val Bg = Color(0xFF0B0F1A)
private val Card = Color(0xFF151B2B)
private val Accent = Color(0xFF8FA6D8)
private val Subtle = Color(0xFF8C93A6)
private val Good = Color(0xFF30D158)
private val Warn = Color(0xFFFF9F0A)

/** Kinetic's settings: Dynamic Island, home screen, wallpaper reactions and permissions. */
class SettingsActivity : ComponentActivity() {

    @Deprecated("Simple permission result for the living wallpaper's location")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41) {
            LivingWallpaper.refreshNow(this)
            recreate()
        }
    }

    /** Bumped on every resume so permission statuses refresh after visiting Android settings. */
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KineticSettings.init(this)
        FocusModes.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
                SettingsScreen(resumeTick.intValue, onBack = ::finish)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }

    private fun textDialog(title: String, message: String, hint: String, start: String, multiline: Boolean = false, onSave: (String) -> Unit) {
        val field = android.widget.EditText(this).apply {
            this.hint = hint
            setText(start)
            if (multiline) {
                minLines = 3
                gravity = android.view.Gravity.TOP
            } else {
                setSingleLine()
            }
        }
        val box = android.widget.FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
        }
        android.app.AlertDialog.Builder(this).setTitle(title).setMessage(message).setView(box)
            .setPositiveButton("Save") { _, _ -> onSave(field.text.toString()) }
            .setNegativeButton("Cancel", null).show()
    }

    /** S Pen shapes: pick a shape, type the command it runs. */
    private fun editShapes() {
        val shapes = com.kinetic.launcher.pen.PenShapes.names
        val glyph = mapOf("Heart" to "♥", "Circle" to "○", "Check" to "✓", "Star" to "★", "Triangle" to "△")
        val items = shapes.map { s ->
            val c = com.kinetic.launcher.pen.PenShapes.command(this, s)
            "${glyph[s]}  $s  →  " + c.ifBlank { "nothing" }
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Draw a shape to…")
            .setItems(items) { _, i ->
                val s = shapes[i]
                textDialog(
                    "${glyph[s]} $s", "Type any $APP_NAME command, e.g. \"call mom\", \"open spotify\", \"camera\". Leave empty to turn it off.",
                    "call mom", com.kinetic.launcher.pen.PenShapes.command(this, s),
                ) { com.kinetic.launcher.pen.PenShapes.setCommand(this, s, it) }
            }
            .setNegativeButton("Done", null).show()
    }

    /** Command chains: a name that runs several commands. */
    private fun editChains() {
        val chains = com.kinetic.launcher.pen.CommandChains.all(this)
        val names = chains.keys.toList()
        val items = (names.map { "$it  (${chains[it]?.size ?: 0} steps)" } + "＋ New chain…").toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Command chains")
            .setItems(items) { _, i ->
                if (i == names.size) {
                    newChain("", "")
                } else {
                    val n = names[i]
                    android.app.AlertDialog.Builder(this).setTitle(n)
                        .setMessage(chains[n].orEmpty().joinToString("\n"))
                        .setPositiveButton("Edit") { _, _ -> newChain(n, chains[n].orEmpty().joinToString("\n")) }
                        .setNeutralButton("Delete") { _, _ -> com.kinetic.launcher.pen.CommandChains.remove(this, n) }
                        .setNegativeButton("Close", null).show()
                }
            }
            .setNegativeButton("Done", null).show()
    }

    private fun newChain(name: String, lines: String) {
        textDialog("Chain name", "What you'll write or type to run it, e.g. \"gaming mode\".", "gaming mode", name) { n ->
            if (n.isBlank()) return@textDialog
            textDialog(
                "Commands for \u201C$n\u201D", "One command per line, run in order. For example:\nfocus 60 min\nopen roblox",
                "focus 60 min\nopen roblox", lines, multiline = true,
            ) { l ->
                if (n != name && name.isNotBlank()) com.kinetic.launcher.pen.CommandChains.remove(this, name)
                com.kinetic.launcher.pen.CommandChains.put(this, n, l)
            }
        }
    }

    /** Writing shortcuts: "m" → "call mom". */
    private fun editShortcuts() {
        val all = com.kinetic.launcher.ui.Commands3.shortcuts(this)
        val keys = all.keys.toList()
        val items = (keys.map { "$it  →  ${all[it]}" } + "＋ New shortcut…").toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Writing shortcuts")
            .setItems(items) { _, i ->
                if (i == keys.size) {
                    newShortcut("", "")
                } else {
                    val k = keys[i]
                    android.app.AlertDialog.Builder(this).setTitle(k).setMessage(all[k])
                        .setPositiveButton("Edit") { _, _ -> newShortcut(k, all[k].orEmpty()) }
                        .setNeutralButton("Delete") { _, _ -> com.kinetic.launcher.ui.Commands3.setShortcut(this, k, "") }
                        .setNegativeButton("Close", null).show()
                }
            }
            .setNegativeButton("Done", null).show()
    }

    private fun newShortcut(short: String, command: String) {
        textDialog("Shortcut", "What you'll write, e.g. \"m\" or \"home\".", "m", short) { k ->
            if (k.isBlank()) return@textDialog
            textDialog("\u201C$k\u201D means…", "The full command, e.g. \"call mom\" or \"route to home\".", "call mom", command) { c ->
                if (k != short && short.isNotBlank()) com.kinetic.launcher.ui.Commands3.setShortcut(this, short, "")
                com.kinetic.launcher.ui.Commands3.setShortcut(this, k.trim(), c.trim())
            }
        }
    }

    /** "My teams" for live scores in the island. */
    /** Lists pinned countdowns; tap one to remove it. */
    private fun editCountdowns() {
        val all = com.kinetic.launcher.island.Countdowns.load(this)
        if (all.isEmpty()) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Countdowns")
                .setMessage("Write \u201Ccountdown to christmas\u201D or \u201Ccountdown to my trip on March 3\u201D in search to pin one. You can have up to 3.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val zone = java.time.ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        android.app.AlertDialog.Builder(this)
            .setTitle("Tap one to remove it")
            .setItems(all.map { "${it.label} \u00B7 ${com.kinetic.launcher.island.CountdownRules.value(now, it.at, zone)}" }.toTypedArray()) { _, i ->
                com.kinetic.launcher.island.Countdowns.remove(this, all[i].id)
            }
            .setNegativeButton("Done", null)
            .show()
    }

    private fun editTeams() {
        val field = android.widget.EditText(this).apply {
            hint = "Bears, Cubs, Bulls"
            setText(KineticSettings.current.myTeams)
            setSingleLine()
        }
        val box = android.widget.FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("My teams")
            .setMessage("Only these teams' games show in the island. Leave empty for every game.")
            .setView(box)
            .setPositiveButton("Save") { _, _ -> KineticSettings.setString(this, KineticSettings.MY_TEAMS, field.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Pick which app a shake opens. */
    private fun pickShakeApp() {
        val la = getSystemService(android.content.pm.LauncherApps::class.java)
        val apps = la.getActivityList(null, android.os.Process.myUserHandle())
            .map { it.applicationInfo.packageName to it.label.toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        android.app.AlertDialog.Builder(this)
            .setTitle("Shake opens…")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                KineticSettings.setString(this, KineticSettings.SHAKE_APP, apps[i].first)
                KineticSettings.setString(this, KineticSettings.SHAKE_ACTION, "app")
            }
            .show()
    }

    @Composable
    private fun SettingsScreen(tick: Int, onBack: () -> Unit) {
        val s by KineticSettings.values.collectAsState()
        val islandOn = remember(tick) { DynamicIslandService.isEnabled(this) }
        val notificationsOn = remember(tick) { NotificationHub.isEnabled(this) }
        val isHome = remember(tick) {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == packageName
        }
        fun bool(key: String) = { v: Boolean -> KineticSettings.setBoolean(this, key, v) }

        Column(
            Modifier
                .fillMaxSize()
                .background(Bg)
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    color = Color.White,
                    fontSize = 30.sp,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(horizontal = 12.dp),
                )
                Text(if (PB) "Pulse Bar" else "Kinetic settings", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            // Search: only matching settings (and their sections) stay on screen.
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { SettingsSearch.query = "" } }
            androidx.compose.foundation.text.BasicTextField(
                SettingsSearch.query, { SettingsSearch.query = it }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 16.dp, vertical = 13.dp),
                decorationBox = { inner ->
                    if (SettingsSearch.query.isEmpty()) Text("Search settings", color = Subtle, fontSize = 16.sp)
                    inner()
                },
            )

            // ---- permissions -----------------------------------------------------------
            Section("Setup") {
                if (!PB) LinkRow(
                    "Default Home app",
                    if (isHome) "Kinetic is your Home app" else "Needed for app shortcuts and the home button",
                    on = isHome,
                ) { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                LinkRow(
                    "Notification access",
                    if (notificationsOn) "On — rings, music, calls, timers, directions" else "Needed for rings and most island features",
                    on = notificationsOn,
                ) { NotificationHub.openSettings(this@SettingsActivity) }
                val usageOn = remember(tick) { com.kinetic.launcher.ui.KineticCommands.hasUsageAccess(this@SettingsActivity) }
                LinkRow(
                    "Usage access (optional)",
                    if (usageOn) "On — Commands use the app you use most" else "Lets Commands pick the app you use most for calls, music, maps…",
                    on = usageOn,
                ) { com.kinetic.launcher.ui.KineticCommands.openUsageAccess(this@SettingsActivity) }
                LinkRow(
                    "Dynamic Island",
                    if (islandOn) "On" else "Off — turn on \"${getString(R.string.island_label)}\" in Accessibility",
                    on = islandOn,
                ) { DynamicIslandService.openSettings(this@SettingsActivity) }
            }

            // ---- moving from Kinetic to Pulse Bar ------------------------------------------------
            if (PB) {
                if (remember(tick) { com.kinetic.launcher.move.MoveIn.kineticInstalled(this@SettingsActivity) }) Section("Move from Kinetic") { MoveRows(tick) }
            } else {
                Section("Pulse Bar") { PulseBarRow(tick) }
            }

            // ---- updates ------------------------------------------------------------------------
            Section("Updates") { UpdatesSection() }

            // ---- focus & wallpaper ------------------------------------------------------------
            Section("Personalise") {
                val focus by FocusModes.active.collectAsState()
                LinkRow("Focus", focus?.let { "${it.name} is on" } ?: "Sleep, School, Gaming… silence and calm things down", on = focus != null) {
                    FocusActivity.open(this@SettingsActivity)
                }
                LinkRow("Wallpaper", "Styles, colours, speed, grain and detail", on = true) {
                    startActivity(Intent(this@SettingsActivity, WallpaperStudioActivity::class.java))
                }
                if (PB) {
                    SwitchRow("StandBy", "Charging and turned sideways: a big clock, photos or calendar (red at night)", s.standBy, bool(KineticSettings.STANDBY))
                    SwitchRow("Haptics", "Little vibrations for the island", s.haptics, bool(KineticSettings.HAPTICS))
                }
            }

            // ---- privacy ------------------------------------------------------------------
            Section("Flights") {
                val flights by com.kinetic.launcher.flights.FlightStore.all.collectAsState()
                LaunchedEffect(Unit) { com.kinetic.launcher.flights.FlightStore.load(this@SettingsActivity) }
                LinkRow(
                    "Flights & boarding passes",
                    if (flights.isEmpty()) "Save flights and boarding passes, with a widget for the home and lock screen" else "${flights.size} saved",
                    on = flights.isNotEmpty(),
                ) { startActivity(Intent(this@SettingsActivity, com.kinetic.launcher.flights.FlightsActivity::class.java)) }
                SwitchRow(
                    "Boarding passes on the lock screen",
                    "Opens without unlocking. Anyone holding your phone can then see your name, seat and booking code",
                    s.flightsOnLock,
                ) { on ->
                    KineticSettings.setBoolean(this@SettingsActivity, KineticSettings.FLIGHTS_ON_LOCK, on)
                    com.kinetic.launcher.flights.FlightWidget.refresh(this@SettingsActivity)
                }
                if (PB) LinkRow("Plane spotter", "Point the camera at a plane to see its flight", on = true) {
                    startActivity(Intent(this@SettingsActivity, com.kinetic.launcher.planes.PlaneSpotterActivity::class.java))
                }
            }

            if (!PB) Section("Privacy") {
                val hasCode = com.kinetic.launcher.vault.VaultCrypto.isSetUp(this@SettingsActivity)
                LinkRow("Vault", "Encrypted photos & videos, opened with your Kinetic code", on = hasCode) {
                    com.kinetic.launcher.vault.VaultActivity.open(this@SettingsActivity)
                }
                SwitchRow(
                    "Secure screenshot",
                    "Volume Up, Up, Down, Down: the screen goes straight into the Vault, never the gallery (needs the Dynamic Island switch)",
                    s.secureScreenshot,
                    bool(KineticSettings.SECURE_SCREENSHOT),
                )
                SwitchRow("Intruder photo", "After 3 wrong codes, the front camera quietly photographs whoever tried, into the Vault", s.intruderPhoto, bool(KineticSettings.INTRUDER))
                if (hasCode) {
                    val hasDecoy = com.kinetic.launcher.vault.VaultCrypto.hasDecoy(this@SettingsActivity)
                    LinkRow("Decoy code", if (hasDecoy) "On · opens a harmless fake Vault. Tap to change" else "A second code that opens a fake, empty Vault", on = hasDecoy) {
                        com.kinetic.launcher.vault.VaultActivity.decoySetup(this@SettingsActivity)
                    }
                    if (hasDecoy) {
                        LinkRow("Remove decoy code", "Deletes the fake Vault and its code", on = false) {
                            com.kinetic.launcher.vault.VaultCrypto.removeDecoy(this@SettingsActivity)
                            android.widget.Toast.makeText(this@SettingsActivity, "Decoy code removed", android.widget.Toast.LENGTH_SHORT).show()
                            recreate()
                        }
                    }
                    LinkRow("Change Kinetic code", "The PIN or pattern for the Vault and hidden apps", on = false) {
                        com.kinetic.launcher.vault.VaultActivity.changeCode(this@SettingsActivity)
                    }
                }
            }

            // ---- island -------------------------------------------------------------------
            Section("Dynamic Island") {
                LinkRow("Island Studio", "Shape, glow colour, animation style, sounds and a mini game, with a live preview", on = true) {
                    startActivity(Intent(this@SettingsActivity, com.kinetic.launcher.ui.IslandStudioActivity::class.java))
                }
                ChoiceRow(
                    "Island look",
                    listOf("black" to "Black", "glass" to "Glass", "outline" to "Outline"),
                    s.islandTheme,
                ) { KineticSettings.setString(this@SettingsActivity, KineticSettings.ISLAND_THEME, it) }
                SwitchRow("Show resting pill", "The black pill around the camera when nothing's going on", s.islandRestingPill, bool(KineticSettings.ISLAND_RESTING))
                SwitchRow("Music glow", "A soft glow in the album's colours while music plays", s.islandMusicGlow, bool(KineticSettings.ISLAND_MUSIC_GLOW))
                SwitchRow("Lock animation", "A padlock that opens when you unlock", s.islandUnlock, bool(KineticSettings.ISLAND_UNLOCK))
                SliderRow(
                    "Shrink paused music after",
                    "${s.islandMinimalSeconds} s",
                    s.islandMinimalSeconds.toFloat(),
                    3f..60f,
                ) { KineticSettings.setInt(this@SettingsActivity, KineticSettings.ISLAND_MINIMAL_SECONDS, it.roundToInt()) }
                SliderRow(
                    "Gap above the island",
                    "${s.islandGapDp} dp (the pill gets slimmer so it stays centred on the camera)",
                    s.islandGapDp.toFloat(),
                    0f..7f,
                    steps = 6,
                ) { KineticSettings.setInt(this@SettingsActivity, KineticSettings.ISLAND_GAP, it.roundToInt()) }
            }

            Section("What shows in the island") {
                SwitchRow("Chowaniec messages", "New Chowaniec messages drop down from the island, with Reply", s.islandChowaniecPeek, bool(KineticSettings.ISLAND_CHOWANIEC))
                SwitchRow("Messages from all apps", "Same for every messaging app", s.islandAllMessagesPeek, bool(KineticSettings.ISLAND_ALL_MESSAGES))
                SwitchRow("All notifications", "Every notification shows in the island: pull down or hold for its buttons", s.islandNotifications, bool(KineticSettings.ISLAND_NOTIFICATIONS))
                SwitchRow("Timers, stopwatch & alarms", "Countdown in orange; alarms ring with Snooze / Stop", s.islandTimers, bool(KineticSettings.ISLAND_TIMERS))
                SwitchRow("Directions", "Next turn and distance from Google Maps", s.islandNavigation, bool(KineticSettings.ISLAND_NAVIGATION))
                SwitchRow("Progress bars", "Downloads, uploads and other progress show in the island", s.islandProgress, bool(KineticSettings.ISLAND_PROGRESS))
                SwitchRow(
                    "Screenshot preview",
                    if (com.kinetic.launcher.island.ScreenshotPreview.hasAccess(this@SettingsActivity)) "After a screenshot, a preview drops from the island with Edit${if (PB) " and Share" else ", Share and Vault"}"
                    else "Tap to allow photo access (needed to see new screenshots)",
                    s.islandScreenshots,
                ) { on ->
                    KineticSettings.setBoolean(this@SettingsActivity, KineticSettings.ISLAND_SCREENSHOTS, on)
                    if (on && !com.kinetic.launcher.island.ScreenshotPreview.hasAccess(this@SettingsActivity)) {
                        com.kinetic.launcher.ui.PermissionActivity.start(this@SettingsActivity, android.Manifest.permission.READ_MEDIA_IMAGES, "")
                    }
                }
                SwitchRow("Up next", "Your next calendar event counts down 15 minutes before", s.islandUpNext, bool(KineticSettings.ISLAND_UP_NEXT))
                SwitchRow("Rain in minutes", "\u201CRain in 12 min\u201D or \u201CRain stops in 20 min\u201D, with a chart of the next 2 hours (needs location)", s.islandRain, bool(KineticSettings.ISLAND_RAIN))
                SwitchRow("Earbuds & headphones", "Show when they connect, with their battery", s.islandEarbuds, bool(KineticSettings.ISLAND_EARBUDS))
                val countdowns by com.kinetic.launcher.island.Countdowns.all.collectAsState()
                LaunchedEffect(Unit) { com.kinetic.launcher.island.Countdowns.load(this@SettingsActivity) }
                LinkRow(
                    "Countdowns",
                    if (countdowns.isEmpty()) "None yet \u00B7 write \u201Ccountdown to christmas\u201D to pin one (up to 3)"
                    else countdowns.joinToString(" \u00B7 ") { it.label } + " \u00B7 tap to remove one",
                    on = countdowns.isNotEmpty(),
                ) { editCountdowns() }
                SwitchRow("Flight day", "A flight in your calendar counts down, shows boarding and the gate, then how far along you are in the air (works in airplane mode)", s.islandFlightDay, bool(KineticSettings.ISLAND_FLIGHT_DAY))
                SwitchRow("One-time codes", "Codes from texts and emails show big in the island with a Copy button (never on the lock screen)", s.islandCodes, bool(KineticSettings.ISLAND_CODES))
                SwitchRow("Smart clipboard", "Copy a flight, address, link, phone number or parcel number and the island offers Track, Directions, Open or Call", s.islandSmartClipboard, bool(KineticSettings.ISLAND_SMART_CLIPBOARD))
                SwitchRow("Drop shelf", "Drag photos, links or text onto the island to keep them for an hour, then drag them out into any app", s.islandShelf, bool(KineticSettings.ISLAND_SHELF))
                SwitchRow(
                    "Music bars follow the beat",
                    if (com.kinetic.launcher.island.AudioPulse.allowed(this@SettingsActivity)) "The bars next to the album art move to the real sound"
                    else "Tap to allow: Android files this under the microphone, but $APP_NAME only reads what the phone is playing",
                    s.islandVisualizer && com.kinetic.launcher.island.AudioPulse.allowed(this@SettingsActivity),
                ) { on ->
                    KineticSettings.setBoolean(this@SettingsActivity, KineticSettings.ISLAND_VISUALIZER, on)
                    if (on && !com.kinetic.launcher.island.AudioPulse.allowed(this@SettingsActivity)) {
                        com.kinetic.launcher.ui.PermissionActivity.start(this@SettingsActivity, android.Manifest.permission.RECORD_AUDIO, "")
                    }
                }
                LinkRow("My teams", s.myTeams.ifBlank { "Live scores for every game · tap to pick your teams" }, on = s.myTeams.isNotBlank()) { editTeams() }
            }

            Section("Search") {
                val model by com.kinetic.launcher.search.AiModel.state.collectAsState()
                LaunchedEffect(Unit) { com.kinetic.launcher.search.AiModel.refresh(this@SettingsActivity) }
                SwitchRow("AI answers", "Ask a question in the island's search and an AI on your phone answers it", s.searchAi, bool(KineticSettings.SEARCH_AI))
                SwitchRow("Look things up online", "Lets the AI check the weather, news, Wikipedia and links you give it. Only what it looks up is sent (a city, a few search words), never your calendar", s.searchOnline, bool(KineticSettings.SEARCH_ONLINE))
                LinkRow(
                    "AI model",
                    when (val m = model) {
                        com.kinetic.launcher.search.AiModel.State.Absent -> "Not downloaded \u00B7 tap to get it (2.6 GB, Wi-Fi only)"
                        is com.kinetic.launcher.search.AiModel.State.Downloading -> (if (m.waiting) "Waiting for Wi-Fi" else "Downloading") + " \u00B7 ${m.percent}% \u00B7 tap to cancel"
                        com.kinetic.launcher.search.AiModel.State.Checking -> "Checking the download"
                        com.kinetic.launcher.search.AiModel.State.Ready -> "Gemma 4 E2B is ready \u00B7 tap to delete it and free 2.6 GB"
                        is com.kinetic.launcher.search.AiModel.State.Failed -> m.why + " \u00B7 tap to try again"
                    },
                    on = model == com.kinetic.launcher.search.AiModel.State.Ready,
                ) {
                    val remove = when (model) {
                        is com.kinetic.launcher.search.AiModel.State.Downloading -> "Cancel the download?"
                        com.kinetic.launcher.search.AiModel.State.Ready -> "Delete the AI model?"
                        else -> null
                    }
                    if (remove == null) com.kinetic.launcher.search.AiModel.start(this@SettingsActivity)
                    else android.app.AlertDialog.Builder(this@SettingsActivity).setTitle(remove)
                        .setMessage("You can download it again any time.")
                        .setPositiveButton(if (remove.startsWith("Cancel")) "Stop download" else "Delete") { _, _ -> com.kinetic.launcher.search.AiModel.remove(this@SettingsActivity) }
                        .setNegativeButton("Keep it", null).show()
                }
                SwitchRow("Recent apps", "Show the last apps you opened from search before you type", s.searchRecents, bool(KineticSettings.SEARCH_RECENTS))
            }

            Section("Resting pill") {
                SwitchRow("Glance", "Tap or hold the small island for weather, your next event and battery", s.islandGlance, bool(KineticSettings.ISLAND_GLANCE))
                ChoiceRow("Pull down on it", listOf("search" to "Search", "notifications" to "Notifications"), s.islandSwipeDown) {
                    KineticSettings.setString(this@SettingsActivity, KineticSettings.ISLAND_SWIPE_DOWN, it)
                }
                ChoiceRow("Swipe left on it", com.kinetic.launcher.island.IslandQuick.CHOICES, s.islandSwipeLeft) {
                    KineticSettings.setString(this@SettingsActivity, KineticSettings.ISLAND_SWIPE_LEFT, it)
                }
                ChoiceRow("Swipe right on it", com.kinetic.launcher.island.IslandQuick.CHOICES, s.islandSwipeRight) {
                    KineticSettings.setString(this@SettingsActivity, KineticSettings.ISLAND_SWIPE_RIGHT, it)
                }
            }

            Section("Gestures & capture") {
                SwitchRow(
                    "Quiet photo",
                    "Press Volume Up, Down, Up, Down quickly: a photo with the back camera, no camera screen or shutter sound, saved to the ${getString(R.string.app_name)} album in Gallery",
                    s.comboPhoto, bool(KineticSettings.COMBO_PHOTO),
                )
                SwitchRow(
                    "Audio recording",
                    "Press Volume Down, Down, Up, Up quickly to start, and again (or tap Stop in the island) to stop. Saved to My Files ▸ Recordings",
                    s.comboRecord, bool(KineticSettings.COMBO_RECORD),
                )
                SwitchRow("Capture menu", "Double-tap the resting pill: Record, Photo, Flashlight, Timer", s.captureMenu, bool(KineticSettings.CAPTURE_MENU))
                ChoiceRow("Face down", com.kinetic.launcher.island.FlipGesture.CHOICES, s.flipAction) {
                    KineticSettings.setString(this@SettingsActivity, KineticSettings.FLIP_ACTION, it)
                }
                Text(
                    "Face down undoes itself when you pick the phone up. Android always shows its green (camera) or orange (microphone) dot while they're in use. Please only record people who know and agree.",
                    color = Subtle, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Section("Status bar, home bar & buttons") {
                SwitchRow("$APP_NAME status bar", "Its own time, battery and signal around the island. Hide Samsung's first: Good Lock → QuickStar", s.statusBar, bool(KineticSettings.STATUS_BAR))
                if (s.statusBar) ChoiceRow(
                    "Status bar text",
                    listOf("auto" to "Auto", "light" to "White", "dark" to "Black"),
                    s.statusBarTint,
                ) { KineticSettings.setString(this@SettingsActivity, KineticSettings.STATUS_BAR_TINT, it) }
                SwitchRow("$APP_NAME home bar", "Its own bar at the bottom that glows with music, calls and Focus. Hide Samsung's first: Good Lock → NavStar", s.homeBar, bool(KineticSettings.HOME_BAR))
                SwitchRow("Volume slider", "Volume buttons show a slider in the island instead of One UI's", s.islandVolume, bool(KineticSettings.ISLAND_VOLUME))
                if (s.islandVolume) ChoiceRow(
                    "Volume buttons change",
                    listOf("media" to "Media", "ring" to "Ringtone"),
                    s.volumeKeys,
                ) { KineticSettings.setString(this@SettingsActivity, KineticSettings.VOLUME_KEYS, it) }
                SwitchRow("Brightness slider", "Changing brightness shows it in the island (when auto-brightness is off)", s.islandBrightness, bool(KineticSettings.ISLAND_BRIGHTNESS))
            }

            // ---- home ---------------------------------------------------------------------
            if (!PB) Section("Home screen") {
                SwitchRow("Notification rings", "A spinning ring around apps with notifications", s.notificationRings, bool(KineticSettings.RINGS))
                SwitchRow("StandBy", "Charging and turned sideways: a big clock, photos or calendar (red at night)", s.standBy, bool(KineticSettings.STANDBY))
                SwitchRow("Number badges", "A red count on apps with unread notifications", s.badges, bool(KineticSettings.BADGES))
                SwitchRow("\u201CNew\u201D folder", "Newly installed apps wait in a New folder in the app list for a week", s.newAppsFolder, bool(KineticSettings.NEW_APPS_FOLDER))
                SwitchRow("Haptics", "Little vibrations for the island and edit mode", s.haptics, bool(KineticSettings.HAPTICS))
                SliderRow(
                    "Icon size",
                    "${s.iconSizeDp} dp",
                    s.iconSizeDp.toFloat(),
                    50f..70f,
                    steps = 9,
                ) { KineticSettings.setInt(this@SettingsActivity, KineticSettings.ICON_SIZE, it.roundToInt()) }
                Text(
                    "Smart stacks: in edit mode, tap a widget ▸ Add widget to stack…",
                    color = Subtle,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            // ---- looks & gestures ----------------------------------------------------------
            if (!PB) Section("Icons & pages") {
                ChoiceRow(
                    "Icon style",
                    listOf("default" to "Normal", "tinted" to "Tinted", "glass" to "Glass", "mono" to "Mono"),
                    s.iconStyle,
                ) { KineticSettings.setString(this@SettingsActivity, KineticSettings.ICON_STYLE, it) }
                ChoiceRow(
                    "Page transition",
                    listOf("depth" to "Depth", "flat" to "Flat", "cube" to "Cube", "carousel" to "Carousel", "fade" to "Fade"),
                    s.pageTransition,
                ) { KineticSettings.setString(this@SettingsActivity, KineticSettings.PAGE_TRANSITION, it) }
            }
            Section("Gestures") {
                if (!PB) SwitchRow("Double-tap to lock", "Double-tap empty wallpaper to turn the screen off (needs the Dynamic Island switch)", s.doubleTapLock, bool(KineticSettings.DOUBLE_TAP_LOCK))
                if (!PB) SwitchRow("Multi-finger shortcuts", "Two fingers down: Focus · three-finger tap: search & Commands", s.multiFinger, bool(KineticSettings.MULTI_FINGER))
                ChoiceRow(
                    "Shake to…",
                    listOf("off" to "Off", "flashlight" to "Flashlight", "camera" to "Camera", "search" to "Search", "focus" to "Focus", "app" to "An app…"),
                    s.shakeAction,
                ) { choice ->
                    if (choice == "app") pickShakeApp() else KineticSettings.setString(this@SettingsActivity, KineticSettings.SHAKE_ACTION, choice)
                }
                if (s.shakeAction == "app" && s.shakeApp.isNotBlank()) {
                    Text(
                        "Opens " + runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.shakeApp, 0)) }.getOrDefault(s.shakeApp),
                        color = Subtle,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 16.dp, bottom = 10.dp),
                    )
                }
            }

            // ---- wallpaper ----------------------------------------------------------------
            Section("Wallpaper reactions") {
                SwitchRow("Music glow", "Ribbons pick up the album's colours while music plays", s.wpMusicGlow, bool(WallpaperSignals.KEY_MUSIC_GLOW))
                SwitchRow("Unlock ripple", "A wave spreads from the middle when you unlock", s.wpUnlockRipple, bool(WallpaperSignals.KEY_UNLOCK_RIPPLE))
                if (!PB) SwitchRow("App ripples", "Opening an app ripples out from its icon", s.wpAppRipples, bool(WallpaperSignals.KEY_APP_RIPPLES))
                SwitchRow("Notification pulse", "A soft pulse from the top when something arrives", s.wpNotificationPulse, bool(WallpaperSignals.KEY_NOTIFICATION_PULSE))
                SwitchRow("Charging wave", "A green wave rises when you plug in", s.wpChargingWave, bool(WallpaperSignals.KEY_CHARGING_WAVE))
                SwitchRow("Calm on low battery", "Slower and dimmer below 20% or in Battery Saver", s.wpBatteryCalm, bool(WallpaperSignals.KEY_BATTERY_CALM))
                if (!PB) SwitchRow("Icons ride the waves", "Home icons hop as a ripple passes them", s.wpIconWave, bool(WallpaperSignals.KEY_ICON_WAVE))
            }

            // ---- living wallpaper ---------------------------------------------------------
            Section("Living wallpaper") {
                SwitchRow(
                    "Rain when it's raining",
                    if (LivingWallpaper.hasLocation(this@SettingsActivity)) "Streaks fall and colours cool when it rains where you are"
                    else "Needs your rough location (tap to allow)",
                    s.wpWeatherRain && LivingWallpaper.hasLocation(this@SettingsActivity),
                ) { on ->
                    KineticSettings.setBoolean(this@SettingsActivity, WallpaperSignals.KEY_WEATHER_RAIN, on)
                    if (on && !LivingWallpaper.hasLocation(this@SettingsActivity)) {
                        requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION), 41)
                    }
                }
                SwitchRow("Snow, fog & wind", "Snowflakes, a rising haze, and rain that slants with the wind", s.wpWeatherExtra, bool(WallpaperSignals.KEY_WEATHER_EXTRA))
                SwitchRow("Sunset & moon", "Warmer colours at sunrise and sunset; at night, the real moon with its phase and craters", s.wpSky, bool(WallpaperSignals.KEY_SKY))
                SwitchRow("Stars & planets", "The real night sky over you, facing south; it turns slowly through the night", s.wpStars, bool(WallpaperSignals.KEY_STARS))
                if (s.wpStars) SwitchRow("Constellation lines", "Faint lines for Orion, the Big Dipper and Cassiopeia", s.wpConstellations, bool(WallpaperSignals.KEY_CONSTELLATIONS))
                SwitchRow("Planes & space station", "Real planes flying over you, with their real lights; the ISS when it passes", s.wpSkyPlanes, bool(WallpaperSignals.KEY_SKY_PLANES))
                ChoiceRow(
                    "Show the sky on",
                    listOf("lock" to "Lock screen", "both" to "Both", "home" to "Home", "off" to "Off"),
                    s.wpSkyWhere,
                ) { KineticSettings.setString(this@SettingsActivity, WallpaperSignals.KEY_SKY_WHERE, it) }
                SwitchRow("Battery tide", "A glowing waterline: high tide when full, green while charging, red when low", s.wpBatteryTide, bool(WallpaperSignals.KEY_BATTERY_TIDE))
                SwitchRow("Fireflies", "One firefly drifts for each app with unread notifications", s.wpFireflies, bool(WallpaperSignals.KEY_FIREFLIES))
            }

            // ---- S Pen ---------------------------------------------------------------------
            if (PB) Section("Commands") {
                LinkRow("Command chains", "One name in search runs several commands", on = false) { editChains() }
                LinkRow("Shortcuts", "Short words for long commands (\u201Cm\u201D → call mom)", on = false) { editShortcuts() }
            } else Section("S Pen") {
                SwitchRow("Write on the home screen", "Write \"mom\", \"timer 10 min\" or an app's name anywhere with the S Pen", s.penInk, bool(KineticSettings.PEN_INK))
                LinkRow("Shapes", "Draw a heart, circle, check, star or triangle to run a command", on = false) { editShapes() }
                LinkRow("All commands", "Everything you can write, with Try buttons", on = false) { startActivity(Intent(this@SettingsActivity, com.kinetic.launcher.ui.HelpActivity::class.java)) }
                LinkRow("Command chains", "One name runs several commands (also works typed in search)", on = false) { editChains() }
                LinkRow("Writing shortcuts", "Short words for long commands (\u201Cm\u201D → call mom)", on = false) { editShortcuts() }
            }

            // ---- battery & help ---------------------------------------------------------------
            Section("Battery & help") {
                ChoiceRow(
                    "Wallpaper smoothness",
                    listOf("balanced" to "Balanced", "full" to "Always smooth"),
                    s.wpMotion,
                ) { KineticSettings.setString(this@SettingsActivity, WallpaperSignals.KEY_MOTION, it) }
                Text(
                    "Balanced draws the wallpaper at 30 fps while nothing on it moves, and at your screen's full rate when you touch it or it reacts. It always follows your screen's refresh rate and resolution. Power saving mode also pauses the plane look-ups and the status bar's colour checks.",
                    color = Subtle, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LinkRow("Report a problem", "Makes one file with $APP_NAME's log (crashes, errors) and settings to send. Nothing is sent by itself.", on = false) {
                    ProblemReport.send(this@SettingsActivity)
                }
            }

            // Extras that are handy for testing but too busy for every day.
            Section("Developer options") {
                SwitchRow(
                    "Download speed",
                    "Shows upload and download speed in the island whenever the phone moves a lot of data (videos and reels count too)",
                    s.islandNetSpeed, bool(KineticSettings.ISLAND_NET_SPEED),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** In Kinetic: gets Pulse Bar, or opens it. */
@Composable
private fun SettingsActivity.PulseBarRow(tick: Int) {
    val scope = rememberCoroutineScope()
    val state by Updater.state.collectAsState()
    val open = remember(tick, state) { packageManager.getLaunchIntentForPackage(com.kinetic.launcher.move.MoveRules.PULSE_BAR) }
    LinkRow(
        "Move to Pulse Bar",
        when {
            open != null -> "Installed. Open it to bring your settings, flights and AI model over"
            state is Updater.State.Downloading -> "Downloading\u2026"
            state is Updater.State.Installing -> "Confirm Android's prompt"
            else -> "The island, wallpapers and flights in one app, for any home screen. Tap to install"
        },
        on = open != null,
    ) {
        if (open != null) startActivity(open)
        else if (state !is Updater.State.Downloading && state !is Updater.State.Installing) scope.launch { Updater.installPulseBar(this@PulseBarRow) }
    }
}

/** In Pulse Bar while Kinetic is still on the phone: copy everything, set the wallpaper, delete Kinetic. */
@Composable
private fun SettingsActivity.MoveRows(tick: Int) {
    val move by com.kinetic.launcher.move.MoveIn.state.collectAsState()
    val model by com.kinetic.launcher.search.AiModel.state.collectAsState()
    val moved = remember(tick, move) { com.kinetic.launcher.move.MoveIn.moved(this) }
    val copyingModel = model is com.kinetic.launcher.search.AiModel.State.Downloading || model == com.kinetic.launcher.search.AiModel.State.Checking
    LinkRow(
        "1. Bring everything over",
        when (val m = move) {
            com.kinetic.launcher.move.MoveIn.State.Copying -> "Copying\u2026"
            is com.kinetic.launcher.move.MoveIn.State.Failed -> m.why
            else -> when {
                !moved -> "Settings, wallpaper look, Focus, countdowns, flights, boarding passes and the AI model"
                copyingModel -> "Done. The AI model is still copying" + ((model as? com.kinetic.launcher.search.AiModel.State.Downloading)?.let { ": ${it.percent}%" } ?: "")
                else -> "Done. Tap to copy again"
            }
        },
        on = moved,
    ) {
        android.app.AlertDialog.Builder(this).setTitle("Bring everything over?")
            .setMessage("Pulse Bar's settings are replaced with Kinetic's. Kinetic itself isn't changed.\n\nThe Vault doesn't move: Pulse Bar doesn't have one.")
            .setPositiveButton("Bring over") { _, _ -> com.kinetic.launcher.move.MoveIn.start(this) }
            .setNegativeButton("Cancel", null).show()
    }
    val wallpaper = remember(tick) { android.app.WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }
    LinkRow("2. Set the wallpaper", if (wallpaper) "Done" else "Choose Pulse Bar's wallpaper: the same looks as Kinetic's", on = wallpaper) {
        startActivity(Intent(this, WallpaperStudioActivity::class.java))
    }
    LinkRow(
        "Delete Kinetic (optional)",
        if (moved && !copyingModel) "Or keep both: Kinetic leaves the island and its gestures to Pulse Bar" else "You can also keep both",
        on = false,
    ) {
        if (!moved || copyingModel) {
            android.widget.Toast.makeText(this, "Finish step 1 first", android.widget.Toast.LENGTH_SHORT).show()
            return@LinkRow
        }
        val vault = com.kinetic.launcher.move.MoveIn.vaultMayHaveThings(this)
        val d = android.app.AlertDialog.Builder(this).setTitle("Delete Kinetic?")
            .setPositiveButton("Delete Kinetic") { _, _ -> com.kinetic.launcher.move.MoveIn.deleteKinetic(this) }
            .setNegativeButton("Cancel", null)
        if (vault) {
            d.setMessage("Photos and videos in Kinetic's Vault are deleted with it, for good. First open the Vault and use Move to gallery on everything you want to keep.\n\nKinetic's home screen and its S Pen writing go too.")
                .setNeutralButton("Open the Vault") { _, _ -> com.kinetic.launcher.move.MoveIn.openVault(this) }
        } else {
            d.setMessage("Kinetic's home screen and its S Pen writing go too. Your phone goes back to its own home screen.")
        }
        d.show()
    }
}

/** Version, "Check now", and a one-tap install when GitHub has a newer build. */
@Composable
private fun SettingsActivity.UpdatesSection() {
    val state by Updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Updater.check(this@UpdatesSection, force = false, minIntervalMs = 10 * 60_000L) }
    val installed = remember { Updater.installedCode(this) }
    val (subtitle, action) = when (val st = state) {
        Updater.State.Idle, Updater.State.UpToDate -> "Build $installed · up to date" to "Check now"
        Updater.State.Checking -> "Checking GitHub…" to null
        is Updater.State.Available -> "Build ${st.release.code} is ready (you have $installed)" to "Update"
        is Updater.State.Downloading -> "Downloading… ${(st.progress * 100).toInt()}%" to null
        is Updater.State.Installing -> "Installing — confirm Android's prompt" to null
        is Updater.State.Failed -> st.message to "Try again"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("$APP_NAME updates", color = Color.White, fontSize = 16.sp)
            Text(subtitle, color = Subtle, fontSize = 13.sp)
        }
        if (action != null) {
            Text(
                action,
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (state is Updater.State.Available) Good else Accent)
                    .clickable {
                        scope.launch {
                            val st = state
                            if (st is Updater.State.Available) Updater.downloadAndInstall(this@UpdatesSection, st.release)
                            else Updater.check(this@UpdatesSection, force = true)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
    val st = state
    if (st is Updater.State.Available && st.release.notes.isNotBlank()) {
        Text(
            st.release.notes.take(400),
            color = Subtle,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )
    }
    if (!Updater.canInstall(this)) {
        Text(
            "First time: allow $APP_NAME to install updates ›",
            color = Accent,
            fontSize = 13.sp,
            modifier = Modifier.clickable { Updater.openInstallPermission(this) }.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val q = SettingsSearch.query.trim()
    val hits = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val titleMatch = q.isNotEmpty() && title.contains(q, ignoreCase = true)
    val visible = q.isEmpty() || titleMatch || hits.isNotEmpty()
    if (visible) {
        Row(Modifier.padding(start = 6.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SECTION_ICONS[title]?.let { name ->
                com.kinetic.launcher.ui.icons.KineticIcons.get(name)?.let { com.kinetic.launcher.ui.icons.KIcon(it, Accent, 17.dp) }
                Spacer(Modifier.width(8.dp))
            }
            Text(title, color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalHits provides hits,
        // A matching section shows all of its settings.
        LocalShowAll provides titleMatch,
    ) {
        Column(
            if (visible) {
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Card)
                    .padding(vertical = 4.dp)
            } else {
                // Still composed (so matches inside can show it), just not visible.
                Modifier.height(0.dp).clipToBounds()
            },
        ) { content() }
    }
}

/** Kinetic's icon beside each settings section's title. */
private val SECTION_ICONS = mapOf(
    "Setup" to "check",
    "Updates" to "download",
    "Personalise" to "person",
    "Flights" to "plane",
    "Search" to "search",
    "Privacy" to "shield",
    "Dynamic Island" to "island",
    "What shows in the island" to "notifications",
    "Status bar, home bar & buttons" to "battery",
    "Home screen" to "home",
    "Icons & pages" to "grid",
    "Gestures" to "touch",
    "Wallpaper reactions" to "sparkle",
    "Living wallpaper" to "wallpaper",
    "S Pen" to "pencil",
    "Battery & help" to "help",
    "Commands" to "search",
    "Move from Kinetic" to "download",
    "Pulse Bar" to "island",
)

/** What's typed in the settings search box. */
private object SettingsSearch {
    var query by mutableStateOf("")
}

private val LocalHits = androidx.compose.runtime.compositionLocalOf<MutableMap<String, Boolean>?> { null }
private val LocalShowAll = androidx.compose.runtime.compositionLocalOf { false }

/** False when searching and this setting doesn't match (it then isn't drawn). */
@Composable
private fun shown(vararg words: String): Boolean {
    val q = SettingsSearch.query.trim()
    if (q.isEmpty() || LocalShowAll.current) return true
    val match = words.any { it.contains(q, ignoreCase = true) }
    if (match) {
        val hits = LocalHits.current
        val key = words.first()
        androidx.compose.runtime.DisposableEffect(key, hits) {
            hits?.put(key, true)
            onDispose { hits?.remove(key) }
        }
    }
    return match
}

/** A row of pill choices. */
@Composable
private fun ChoiceRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    if (!shown(title, *options.map { it.second }.toTypedArray())) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp)
        Row(
            Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (id, label) ->
                val on = id == selected
                Text(
                    label,
                    color = if (on) Color.Black else Color.White,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) Accent else Color(0xFF232A3D))
                        .clickable { onSelect(id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    if (!shown(title, subtitle)) return
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp)
            Text(subtitle, color = Subtle, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
        )
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit,
) {
    if (!shown(title, valueText)) return
    // Follow the finger locally; save when it's let go.
    var live by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Subtle, fontSize = 13.sp)
        }
        Slider(
            value = live,
            onValueChange = { live = it },
            onValueChangeFinished = { onChange(live) },
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent),
        )
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, on: Boolean, onClick: () -> Unit) {
    if (!shown(title, subtitle)) return
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Good else Warn))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp)
            Text(subtitle, color = Subtle, fontSize = 13.sp)
        }
        com.kinetic.launcher.ui.icons.KIcon(com.kinetic.launcher.ui.icons.KineticIcons.ChevronRight, Subtle, 18.dp)
    }
}

/** This is Pulse Bar (the island on its own): Kinetic's home screen and Vault settings stay hidden. */
private val PB = BuildConfig.PULSE_BAR
