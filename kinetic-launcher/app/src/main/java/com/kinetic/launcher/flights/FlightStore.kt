package com.kinetic.launcher.flights

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Your saved flights, kept in Kinetic's private storage on this phone only. */
object FlightStore {
    private val _all = MutableStateFlow<List<Flight>>(emptyList())
    val all: StateFlow<List<Flight>> = _all.asStateFlow()
    private var loaded = false

    private fun dir(c: Context) = File(c.filesDir, "flights").apply { mkdirs() }
    private fun file(c: Context) = AtomicFile(File(dir(c), "flights.json"))

    fun load(context: Context): List<Flight> = synchronized(this) {
        if (!loaded) {
            val f = file(context)
            _all.value = if (!f.baseFile.exists()) emptyList() else runCatching { decode(String(f.readFully())) }.getOrElse {
                // Never overwrite a file that couldn't be read: set it aside.
                f.baseFile.copyTo(File(dir(context), "flights-unreadable.json"), overwrite = true)
                emptyList()
            }
            loaded = true
        }
        _all.value
    }

    /** Adds or updates [flight] (a new pass for a flight you already have updates it). Returns it as saved. */
    fun save(context: Context, flight: Flight): Flight {
        val saved = synchronized(this) {
            val now = load(context)
            val old = if (flight.id == 0L) now.firstOrNull { FlightRules.same(it, flight) } else null
            val f = when {
                old != null -> FlightRules.merge(old, flight)
                flight.id == 0L -> flight.copy(id = maxOf(System.currentTimeMillis(), (now.maxOfOrNull { it.id } ?: 0L) + 1))
                else -> flight
            }
            write(context, now.filter { it.id != f.id } + f)
            f
        }
        FlightWidget.refresh(context)
        return saved
    }

    fun delete(context: Context, id: Long) {
        synchronized(this) { write(context, load(context).filter { it.id != id }) }
        FlightWidget.refresh(context)
    }

    private fun write(context: Context, list: List<Flight>) {
        val f = file(context)
        val out = f.startWrite()
        try {
            out.write(encode(list).toByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
        _all.value = list
    }

    /** Removes pictures no flight uses any more (deleted flights, imports that were cancelled). */
    fun tidy(context: Context) = synchronized(this) {
        val used = load(context).map { it.picture }.toSet()
        dir(context).listFiles()?.filter { it.name.endsWith(".jpg") && it.name !in used }?.forEach { it.delete() }
    }

    fun savePicture(context: Context, bmp: Bitmap): String {
        val name = "p${System.nanoTime()}.jpg"
        File(dir(context), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return name
    }

    /** From Kinetic: [list] joins the flights that are here already (the same flight isn't added twice). */
    fun bringIn(context: Context, list: List<Flight>) {
        synchronized(this) {
            val new = list.map { it.id }.toSet()
            write(context, load(context).filter { it.id !in new } + list)
        }
        FlightWidget.refresh(context)
    }

    fun bringPicture(context: Context, name: String, from: java.io.InputStream) {
        File(dir(context), name).outputStream().use { from.copyTo(it) }
    }

    fun pictureFile(context: Context, name: String): File? =
        if (name.isEmpty() || '/' in name) null else File(dir(context), name).takeIf { it.exists() }

    internal fun encode(list: List<Flight>): String = JSONArray(
        list.map { f ->
            JSONObject().put("id", f.id).also { o -> FIELDS.forEach { (k, get) -> get(f).let { v -> if (v.isNotEmpty()) o.put(k, v) } } }
        },
    ).toString()

    internal fun decode(text: String): List<Flight> {
        val a = JSONArray(text)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            fun s(k: String) = o.optString(k)
            Flight(
                o.getLong("id"), s("airline"), s("number"), s("from"), s("to"), s("date"), s("departs"), s("boards"), s("arrives"),
                s("terminal"), s("gate"), s("seat"), s("group"), s("passenger"), s("booking"), s("sequence"), s("notes"),
                s("codeFormat"), s("codeData"), s("picture"),
            )
        }
    }

    private val FIELDS: List<Pair<String, (Flight) -> String>> = listOf(
        "airline" to { it.airline }, "number" to { it.number }, "from" to { it.from }, "to" to { it.to }, "date" to { it.date },
        "departs" to { it.departs }, "boards" to { it.boards }, "arrives" to { it.arrives }, "terminal" to { it.terminal },
        "gate" to { it.gate }, "seat" to { it.seat }, "group" to { it.group }, "passenger" to { it.passenger },
        "booking" to { it.booking }, "sequence" to { it.sequence }, "notes" to { it.notes }, "codeFormat" to { it.codeFormat },
        "codeData" to { it.codeData }, "picture" to { it.picture },
    )
}
