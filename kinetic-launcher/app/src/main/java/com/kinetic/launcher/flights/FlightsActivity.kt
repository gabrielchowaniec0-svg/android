package com.kinetic.launcher.flights

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.island.FlightDay
import com.kinetic.launcher.ui.icons.KIcon
import com.kinetic.launcher.ui.icons.KineticIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

/**
 * Your flights: add one by hand, or from a boarding pass (a picture, PDF or wallet pass
 * picked here, or shared to Kinetic from another app).
 */
class FlightsActivity : ComponentActivity() {

    private var editing by mutableStateOf<Flight?>(null)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf("")

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importPass) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KineticSettings.init(this)
        FlightStore.load(this)
        if (savedInstanceState == null) {
            FlightStore.tidy(this)
            handle(intent)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = FlightAmber)) {
                Box(Modifier.fillMaxSize().background(FlightBg).systemBarsPadding().padding(top = 14.dp).imePadding()) {
                    val e = editing
                    if (e == null) FlightList() else key(e) { Editor(e) }
                    if (busy) Box(Modifier.fillMaxSize().background(Color(0xAA0B0F1A)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = FlightAmber)
                            Text("Reading boarding pass", color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp))
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        val id = i.getLongExtra(EDIT, 0L)
        if (id != 0L) {
            editing = FlightStore.all.value.firstOrNull { it.id == id }
            return
        }
        val uri = when (i.action) {
            Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> i.data
            else -> null
        }
        uri?.let(::importPass)
    }

    private fun importPass(uri: Uri) {
        if (busy) return
        busy = true
        message = ""
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { PassReader.read(applicationContext, uri) }.getOrDefault(emptyList()).map { f ->
                    // The barcode has no times: borrow them from your calendar if the flight's there.
                    if (f.departs.isEmpty() && f.number.isNotEmpty()) FlightDay.fromCalendar(applicationContext, f) else f
                }
            }
            busy = false
            when {
                found.isEmpty() -> message = "That file couldn't be read as a boarding pass. Try a screenshot of it."
                found.size == 1 -> {
                    val f = found[0]
                    // A new pass for a flight that's already here: start from what you had.
                    val old = FlightStore.all.value.firstOrNull { FlightRules.same(it, f) }
                    editing = if (old != null) FlightRules.merge(old, f) else f
                    message = when {
                        !f.hasCode -> "No barcode found, so the picture itself is saved. Fill in the details."
                        f.departs.isEmpty() -> "Boarding pass read. Its barcode has no times or gate, so add those."
                        else -> "Boarding pass read. Check the times and gate."
                    }
                }
                else -> {
                    withContext(Dispatchers.IO) { found.forEach { FlightStore.save(applicationContext, it) } }
                    message = "Added ${found.size} flights. Tap Edit on each to add its times and gate."
                }
            }
        }
    }

    @Composable
    private fun Header(title: String, onBack: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton("Back", onBack) { KIcon(KineticIcons.get("chevronLeft")!!, Color.White, 24.dp) }
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }
    }

    @Composable
    private fun Message() {
        if (message.isNotEmpty()) Text(
            message, color = Color.White, fontSize = 15.sp,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF3A2A14)).padding(14.dp),
        )
    }

    // ---- the list ---------------------------------------------------------------------------

    @Composable
    private fun FlightList() {
        val all by FlightStore.all.collectAsState()
        val now = System.currentTimeMillis()
        val next = remember(all) { FlightRules.upcoming(all, now) }
        val past = remember(all) { FlightRules.past(all, now) }
        Column(Modifier.fillMaxSize()) {
            Header("Flights") { finish() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Message()
                if (all.isEmpty()) Text(
                    "Add a boarding pass from a screenshot, PDF or wallet pass, or type in a flight. You can also share a pass to ${com.kinetic.launcher.APP_NAME} from your airline's app.",
                    color = FlightSubtle, fontSize = 16.sp, modifier = Modifier.padding(vertical = 12.dp),
                )
                next.forEach { Item(it) }
                if (past.isNotEmpty()) {
                    Text("Past flights", color = FlightSubtle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                    past.forEach { Item(it) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Big("Add boarding pass", true, Modifier.weight(1.4f)) { pick.launch(arrayOf("image/*", "application/pdf", "application/vnd.apple.pkpass", "application/octet-stream", "application/zip")) }
                Big("Type it in", false, Modifier.weight(1f)) {
                    message = ""
                    editing = Flight(0)
                }
            }
        }
    }

    @Composable
    private fun Item(f: Flight) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(20.dp)).background(FlightCard)
                .clickable { startActivity(PassActivity.intent(this, f.id)) }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                val route = if (f.from.isNotEmpty() && f.to.isNotEmpty()) "  ${f.from} \u2192 ${f.to}" else ""
                Text(f.shown + route, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                val whenText = listOf(FlightRules.dayWords(f, LocalDate.now()), FlightRules.clock(f.departs)).filter { it.isNotEmpty() }.joinToString(" ")
                Text(listOf(whenText, FlightRules.details(f)).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "Tap Edit to add the details" }, color = FlightSubtle, fontSize = 14.sp)
                if (!f.hasPass) Text("No boarding pass yet", color = FlightAmber, fontSize = 14.sp)
            }
            Text(
                "Edit", color = FlightAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).clickable { message = ""; editing = f }.padding(horizontal = 14.dp, vertical = 14.dp),
            )
        }
    }

    // ---- one flight ---------------------------------------------------------------------------

    private fun close() {
        message = ""
        editing = null
        if (intent.hasExtra(EDIT)) finish()
    }

    @Composable
    private fun Editor(start: Flight) {
        var f by remember { mutableStateOf(start) }
        var number by remember { mutableStateOf(start.airline + start.number) }
        var sure by remember { mutableStateOf(false) }
        BackHandler { close() }
        Column(Modifier.fillMaxSize()) {
            Header(if (start.id == 0L) "New flight" else "Edit flight", ::close)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Message()
                Two({ m -> Input("Flight number", number, m, caps = true) { number = it } }, { m ->
                    PickField("Date", FlightRules.dayWords(f, LocalDate.now()), m, clear = { f = f.copy(date = "") }) {
                        val d = FlightRules.day(f) ?: LocalDate.now()
                        DatePickerDialog(this@FlightsActivity, { _, y, mo, day -> f = f.copy(date = LocalDate.of(y, mo + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                    }
                })
                Two({ m -> Input("From (ORD)", f.from, m, caps = true, max = 3) { f = f.copy(from = it) } }, { m -> Input("To (KRK)", f.to, m, caps = true, max = 3) { f = f.copy(to = it) } })
                Two({ m -> Time("Boards", f.boards, m) { f = f.copy(boards = it) } }, { m -> Time("Departs", f.departs, m) { f = f.copy(departs = it) } })
                Two({ m -> Time("Arrives (local time)", f.arrives, m) { f = f.copy(arrives = it) } }, { m -> Input("Terminal", f.terminal, m, caps = true, max = 5) { f = f.copy(terminal = it) } })
                Two({ m -> Input("Gate", f.gate, m, caps = true, max = 5) { f = f.copy(gate = it) } }, { m -> Input("Seat", f.seat, m, caps = true, max = 5) { f = f.copy(seat = it) } })
                Two({ m -> Input("Group", f.group, m, caps = true, max = 5) { f = f.copy(group = it) } }, { m -> Input("Booking code", f.booking, m, caps = true, max = 13) { f = f.copy(booking = it) } })
                Input("Passenger", f.passenger, Modifier.fillMaxWidth()) { f = f.copy(passenger = it) }
                Input("Notes (hotel, baggage, connection)", f.notes, Modifier.fillMaxWidth(), lines = 5) { f = f.copy(notes = it) }
                Text(if (f.hasCode) "Boarding pass barcode saved" else if (f.hasPass) "Boarding pass picture saved" else "No boarding pass yet. Save this, then add the pass later: it finds this flight by its number and date.", color = FlightSubtle, fontSize = 14.sp)
                if (start.id != 0L) Text(
                    if (sure) "Tap again to delete this flight" else "Delete flight", color = Color(0xFFFF6B61), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        if (sure) {
                            FlightStore.delete(applicationContext, start.id)
                            close()
                        } else sure = true
                    }.padding(vertical = 14.dp, horizontal = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            Big("Save", true, Modifier.fillMaxWidth().padding(16.dp)) {
                val n = FlightRules.splitNumber(number)
                if (n == null && number.isNotBlank()) {
                    message = "That flight number doesn't look right. It should be like UA1234 or LO4."
                } else {
                    val ok = runCatching {
                        FlightStore.save(applicationContext, f.copy(airline = n?.first.orEmpty(), number = n?.second.orEmpty(), notes = f.notes.trim(), passenger = f.passenger.trim()))
                    }.isSuccess
                    if (ok) close() else message = "Couldn't save. Is the phone's storage full?"
                }
            }
        }
    }

    @Composable
    private fun Two(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            a(Modifier.weight(1f))
            b(Modifier.weight(1f))
        }

    @Composable
    private fun Input(label: String, value: String, modifier: Modifier, caps: Boolean = false, max: Int = 400, lines: Int = 1, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = { onChange((if (caps) it.uppercase() else it).take(max)) },
        label = { Text(label, maxLines = 1) },
        singleLine = lines == 1,
        maxLines = lines,
        keyboardOptions = KeyboardOptions(capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    )

    @Composable
    private fun Time(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) =
        PickField(label, FlightRules.clock(value), modifier, clear = { onChange("") }) {
            val t = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.NOON)
            TimePickerDialog(this, { _, h, m -> onChange(LocalTime.of(h, m).toString()) }, t.hour, t.minute, android.text.format.DateFormat.is24HourFormat(this)).show()
        }

    /** Looks like the text fields, but opens a picker. */
    @Composable
    private fun PickField(label: String, value: String, modifier: Modifier, clear: () -> Unit, open: () -> Unit) = Row(
        modifier.padding(top = 8.dp).height(56.dp).clip(RoundedCornerShape(14.dp)).background(FlightCard).clickable(onClick = open).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (value.isNotEmpty()) Text(label, color = FlightSubtle, fontSize = 12.sp, maxLines = 1)
            Text(value.ifEmpty { label }, color = if (value.isEmpty()) FlightSubtle else Color.White, fontSize = 16.sp, maxLines = 1)
        }
        if (value.isNotEmpty()) RoundButton("Clear $label", clear) { KIcon(KineticIcons.get("close")!!, FlightSubtle, 16.dp) }
    }

    @Composable
    private fun Big(label: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) = Text(
        label, color = if (main) Color(0xFF241400) else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = modifier.clip(CircleShape).background(if (main) FlightAmber else Color(0xFF232A3D)).clickable(onClick = onClick).padding(vertical = 15.dp, horizontal = 8.dp),
    )

    companion object {
        const val EDIT = "edit"
    }
}
