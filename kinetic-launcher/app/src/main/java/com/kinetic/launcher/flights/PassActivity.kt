package com.kinetic.launcher.flights

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.ui.icons.KIcon
import com.kinetic.launcher.ui.icons.KineticIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val FlightBg = Color(0xFF0B0F1A)
internal val FlightCard = Color(0xFF151B2B)
internal val FlightAmber = Color(0xFFFFB057)
internal val FlightSubtle = Color(0xFF9AA6C0)

/**
 * The boarding pass, full screen and bright, over the lock screen. Swipe sideways for your
 * other flights. While the phone is locked it only shows upcoming flights and can't change
 * anything; Settings ▸ Flights can keep it off the lock screen altogether.
 */
class PassActivity : ComponentActivity() {

    private val wanted = mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KineticSettings.init(this)
        FlightStore.load(this)
        read(intent)
        if (!KineticSettings.current.flightsOnLock) {
            setShowWhenLocked(false)
            keyguard().takeIf { it.isKeyguardLocked }?.requestDismissKeyguard(this, null)
        }
        // Scanners need a bright screen that doesn't switch off in the queue.
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = FlightAmber)) {
                LaunchedEffect(Unit) {
                    delay(5 * 60_000L)
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                Passes()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(i: Intent) {
        wanted.longValue = i.data?.lastPathSegment?.toLongOrNull() ?: 0L
    }

    private fun keyguard() = getSystemService(KeyguardManager::class.java)

    /** Runs [then] once the phone is unlocked (asking for it if needed). */
    private fun unlocked(then: () -> Unit) {
        if (!keyguard().isKeyguardLocked) return then()
        keyguard().requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = then()
        })
    }

    @Composable
    private fun Passes() {
        val all by FlightStore.all.collectAsState()
        val id = wanted.longValue
        val locked = keyguard().isKeyguardLocked
        val list = remember(all, id, locked) {
            val now = System.currentTimeMillis()
            val next = FlightRules.upcoming(all, now)
            // An old flight opened from the list (never while locked).
            if (!locked && next.none { it.id == id }) all.filter { it.id == id } + next else next
        }
        Column(Modifier.fillMaxSize().background(FlightBg).systemBarsPadding().padding(top = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundButton("Close", { finish() }) { KIcon(KineticIcons.get("close")!!, Color.White, 22.dp) }
                Spacer(Modifier.weight(1f))
                Text(
                    "All flights", color = FlightAmber, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable {
                        unlocked { startActivity(Intent(this@PassActivity, FlightsActivity::class.java)) }
                    }.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No upcoming flights", color = FlightSubtle, fontSize = 17.sp)
                }
                return@Column
            }
            key(id) {
                val pager = rememberPagerState(initialPage = list.indexOfFirst { it.id == id }.coerceAtLeast(0)) { list.size }
                HorizontalPager(pager, Modifier.weight(1f), key = { list.getOrNull(it)?.id ?: it }) { i ->
                    list.getOrNull(i)?.let { Pass(it) }
                }
                if (list.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
                        list.indices.forEach { Box(Modifier.size(7.dp).clip(CircleShape).background(if (it == pager.currentPage) Color.White else Color(0x44FFFFFF))) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Pass(f: Flight) {
        var original by remember(f.id) { mutableStateOf(false) }
        val code by produceState<ImageBitmap?>(null, f.codeFormat, f.codeData) {
            value = if (f.hasCode) withContext(Dispatchers.Default) { PassReader.barcode(f.codeFormat, f.codeData) }?.asImageBitmap() else null
        }
        val picture by produceState<ImageBitmap?>(null, f.picture) {
            value = withContext(Dispatchers.IO) { PassReader.picture(this@PassActivity, f.picture) }?.asImageBitmap()
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(FlightCard)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(f.shown, color = FlightAmber, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(FlightRules.dayWords(f, FlightRules.today(System.currentTimeMillis())), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (f.from.isNotEmpty() || f.to.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Airport(f.from, FlightRules.clock(f.departs), Alignment.Start)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { KIcon(KineticIcons.Plane, FlightSubtle, 26.dp) }
                        Airport(f.to, FlightRules.clock(f.arrives), Alignment.End)
                    }
                    val facts = listOf(
                        "Gate" to f.gate, "Boards" to FlightRules.clock(f.boards), "Seat" to f.seat, "Group" to f.group,
                        "Terminal" to f.terminal, "Departs" to (if (f.from.isEmpty()) FlightRules.clock(f.departs) else ""),
                        "Booking" to f.booking, "Sequence" to f.sequence,
                    ).filter { it.second.isNotEmpty() }
                    facts.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                            row.forEach { (k, v) -> Fact(k, v, Modifier.weight(1f)) }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (f.passenger.isNotEmpty()) Fact("Passenger", f.passenger, Modifier.padding(top = 14.dp))
                    if (f.notes.isNotEmpty()) Fact("Notes", f.notes, Modifier.padding(top = 14.dp), lines = 12)
                }
                if (f.hasPass) {
                    // The tear line of a paper pass.
                    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                        drawLine(FlightBg, Offset(0f, 1f), Offset(size.width, 1f), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
                    }
                    val pic = picture
                    val showPicture = pic != null && (original || !f.hasCode)
                    Box(Modifier.fillMaxWidth().background(Color.White).padding(18.dp), contentAlignment = Alignment.Center) {
                        when {
                            showPicture -> Image(pic!!, "Original boarding pass", Modifier.fillMaxWidth().aspectRatio(pic.width.toFloat() / pic.height), contentScale = ContentScale.Fit)
                            code != null -> Image(
                                code!!, "Boarding pass barcode",
                                Modifier.fillMaxWidth(if (PassReader.isWide(f.codeFormat)) 1f else 0.8f).aspectRatio(code!!.width.toFloat() / code!!.height),
                                contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
                            )
                            else -> Spacer(Modifier.height(220.dp))
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 10.dp)) {
                if (f.hasCode && picture != null) Action(if (original) "Show barcode" else "Show original") { original = !original }
                Action("Edit") {
                    unlocked { startActivity(Intent(this@PassActivity, FlightsActivity::class.java).putExtra(FlightsActivity.EDIT, f.id)) }
                }
            }
        }
    }

    @Composable
    private fun Airport(code: String, time: String, side: Alignment.Horizontal) {
        Column(horizontalAlignment = side) {
            Text(code.ifEmpty { "—" }, color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            if (time.isNotEmpty()) Text(time, color = FlightSubtle, fontSize = 16.sp)
        }
    }

    @Composable
    private fun Fact(label: String, value: String, modifier: Modifier, lines: Int = 1) {
        Column(modifier) {
            Text(label, color = FlightSubtle, fontSize = 13.sp)
            Text(value, color = Color.White, fontSize = if (lines > 1) 16.sp else 20.sp, fontWeight = FontWeight.SemiBold, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun Action(label: String, onClick: () -> Unit) = Text(
        label, color = FlightAmber, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
    )

    companion object {
        /** Opens one flight's pass; null = the next flight. */
        fun intent(context: Context, id: Long?): Intent =
            Intent(context, PassActivity::class.java).setData(Uri.parse("kinetic-flight://pass/${id ?: "next"}"))
    }
}

@Composable
internal fun RoundButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
    contentAlignment = Alignment.Center,
) { content() }
