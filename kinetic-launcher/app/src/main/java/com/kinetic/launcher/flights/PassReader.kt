package com.kinetic.launcher.flights

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

/**
 * Turns a boarding pass (screenshot, photo, PDF or .pkpass) into flights, on the phone:
 * nothing is sent anywhere. Barcodes are kept as their contents and redrawn sharp.
 */
object PassReader {
    private const val MAX_FILE = 25 * 1024 * 1024
    private const val MAX_SIDE = 2400

    /** Runs off the main thread. Flights come back unsaved (id 0), with their picture already stored. */
    fun read(context: Context, uri: Uri): List<Flight> {
        if (uri.scheme != "content") return emptyList()
        val tmp = File.createTempFile("pass", null, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return emptyList()
            val ok = input.use { i -> tmp.outputStream().use { o -> copy(i, o::write, MAX_FILE) } }
            if (!ok) return emptyList()
            val head = tmp.inputStream().use { i -> ByteArray(4).also { i.read(it) } }
            val today = LocalDate.now()
            return when {
                head.startsWith("%PDF") -> pdf(context, tmp, today)
                head.startsWith("PK") -> pkpass(tmp, today)
                else -> image(context, tmp, today)
            }
        } finally {
            tmp.delete()
        }
    }

    private fun ByteArray.startsWith(s: String) = s.indices.all { it < size && this[it].toInt().toChar() == s[it] }

    /** False if there was more than [max]. */
    private fun copy(from: InputStream, write: (ByteArray, Int, Int) -> Unit, max: Int): Boolean {
        val buf = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = from.read(buf)
            if (n < 0) return true
            total += n
            if (total > max) return false
            write(buf, 0, n)
        }
    }

    private fun pkpass(file: File, today: LocalDate): List<Flight> {
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: return emptyList()
                if (e.name != "pass.json") continue
                val out = java.io.ByteArrayOutputStream()
                if (!copy(zip, out::write, 2 * 1024 * 1024)) return emptyList()
                val bytes = out.toByteArray()
                // Usually UTF-8, but some airlines write UTF-16.
                val utf16 = bytes.size > 1 && (bytes[0].toInt() == 0 || bytes[1].toInt() == 0 || bytes[0] == 0xFE.toByte() || bytes[0] == 0xFF.toByte())
                val text = String(bytes, if (utf16) Charsets.UTF_16 else Charsets.UTF_8).removePrefix("\uFEFF")
                return PkPass.parse(text, today)
            }
        }
    }

    private fun image(context: Context, file: File, today: LocalDate): List<Flight> {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > MAX_SIDE) {
                val k = MAX_SIDE.toFloat() / side
                d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
        }
        return page(context, bmp, today)
            // No barcode found: still keep the picture, so the pass is there to show.
            ?: listOf(Flight(id = 0, picture = FlightStore.savePicture(context, bmp)))
    }

    private fun pdf(context: Context, file: File, today: LocalDate): List<Flight> {
        val out = ArrayList<Flight>()
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                for (i in 0 until minOf(pdf.pageCount, 12)) pdf.openPage(i).use { p ->
                    val k = 2200f / maxOf(p.width, p.height)
                    val bmp = Bitmap.createBitmap((p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page(context, bmp, today)?.let(out::addAll)
                    if (i == 0 && pdf.pageCount == 1 && out.isEmpty()) out += Flight(id = 0, picture = FlightStore.savePicture(context, bmp))
                    bmp.recycle()
                }
            }
        }
        return out
    }

    /** The flights on one picture, or null if there's no barcode on it. */
    private fun page(context: Context, bmp: Bitmap, today: LocalDate): List<Flight>? {
        val r = decode(bmp) ?: return null
        val picture = FlightStore.savePicture(context, bmp)
        return flights(r.text, r.barcodeFormat.name, today).map { it.copy(picture = picture) }
    }

    internal fun flights(text: String, format: String, today: LocalDate): List<Flight> =
        Bcbp.parse(text, today).ifEmpty { listOf(Flight(id = 0)) }.map { it.copy(codeFormat = format, codeData = text) }

    private fun decode(bmp: Bitmap): Result? {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        decode(px, w, h)?.let { return it }
        // Big, slightly blurry photos often read better at half size.
        if (minOf(w, h) < 700) return null
        val half = Bitmap.createScaledBitmap(bmp, w / 2, h / 2, true)
        val small = IntArray(half.width * half.height)
        half.getPixels(small, 0, half.width, 0, 0, half.width, half.height)
        return decode(small, half.width, half.height)
    }

    internal fun decode(px: IntArray, w: Int, h: Int): Result? {
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.AZTEC, BarcodeFormat.PDF_417, BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX),
        )
        val src = RGBLuminanceSource(w, h, px)
        val turned = lazy {
            // A sideways PDF417 (long bars) has to be turned upright first.
            val t = IntArray(px.size)
            for (y in 0 until h) for (x in 0 until w) t[x * h + (h - 1 - y)] = px[y * w + x]
            RGBLuminanceSource(h, w, t)
        }
        val tries = sequenceOf(
            { BinaryBitmap(HybridBinarizer(src)) },
            { BinaryBitmap(GlobalHistogramBinarizer(src)) },
            { BinaryBitmap(HybridBinarizer(src.invert())) },
            { BinaryBitmap(HybridBinarizer(turned.value)) },
        )
        for (t in tries) {
            val r = runCatching { MultiFormatReader().decode(t(), hints) }.getOrNull()
            if (r != null && !r.text.isNullOrEmpty()) return r
        }
        return null
    }

    /** The barcode's black squares, at least [w] x [h] with a white margin. */
    internal fun matrix(format: String, data: String, w: Int, h: Int) =
        MultiFormatWriter().encode(data, BarcodeFormat.valueOf(format), w, h)

    /** A sharp picture of the barcode (null if it can't be drawn: show the original instead). */
    fun barcode(format: String, data: String, size: Int = 900): Bitmap? = runCatching {
        val m = matrix(format, data, size, if (isWide(format)) size * 2 / 5 else size)
        val px = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) Color.BLACK else Color.WHITE }
        Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.RGB_565)
    }.getOrNull()

    fun isWide(format: String) = format == "PDF_417" || format == "CODE_128"

    fun picture(context: Context, name: String): Bitmap? =
        FlightStore.pictureFile(context, name)?.let { BitmapFactory.decodeFile(it.path) }
}
