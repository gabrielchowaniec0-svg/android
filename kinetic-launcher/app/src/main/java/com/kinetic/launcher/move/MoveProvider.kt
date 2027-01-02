package com.kinetic.launcher.move

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.kinetic.launcher.flights.FlightStore
import com.kinetic.launcher.search.AiModel
import com.kinetic.launcher.vault.VaultCrypto
import java.io.File
import java.io.FileNotFoundException

/**
 * Kinetic's side of moving to Pulse Bar: lets Pulse Bar read your settings, flights and the
 * downloaded AI model. Only Pulse Bar signed with the same key gets an answer, it can only
 * read, and the Vault isn't offered at all.
 */
class MoveProvider : ContentProvider() {
    private fun check(): Context {
        val c = context ?: throw SecurityException("not ready")
        val who = callingPackage
        if (who != MoveRules.PULSE_BAR || c.packageManager.checkSignatures(c.packageName, who) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("Only Pulse Bar can read this")
        }
        return c
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val c = check()
        if (method != "list") return null
        return Bundle().apply {
            putStringArrayList("pictures", ArrayList(FlightStore.load(c).map { it.picture }.filter(MoveRules::safeName)))
            putLong("model", AiModel.complete(c)?.length() ?: 0L)
            putBoolean("vault", VaultCrypto.isSetUp(c))
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val c = check()
        if (mode != "r") throw SecurityException("Read only")
        val path = uri.pathSegments
        val file = when (path.firstOrNull()) {
            "settings" -> return text(c, MoveRules.encode(MoveRules.FILES.associateWith { c.getSharedPreferences(it, Context.MODE_PRIVATE).all }))
            "flights" -> return text(c, FlightStore.encode(FlightStore.load(c)))
            "picture" -> path.getOrNull(1)?.takeIf(MoveRules::safeName)?.let { FlightStore.pictureFile(c, it) }
            "model" -> AiModel.complete(c)
            else -> null
        } ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Hands over [s] through a short-lived file (deleted at once; the open copy stays readable). */
    private fun text(c: Context, s: String): ParcelFileDescriptor {
        val f = File.createTempFile("move", ".json", c.cacheDir)
        try {
            f.writeText(s)
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            f.delete()
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
}
