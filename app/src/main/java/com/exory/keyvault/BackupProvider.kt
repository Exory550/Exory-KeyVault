package com.exory.keyvault

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val BACKUP_AUTHORITY = "com.exory.keyvault.backup"

class BackupProvider : ContentProvider() {
    private val name = Regex("vault-\\d{8}-\\d{6}\\.kdbx")

    override fun onCreate(): Boolean = true

    private fun target(uri: Uri): File? {
        val dir = context?.filesDir ?: return null
        val seg = uri.pathSegments
        if (seg.size == 2 && seg[0] == "vault") return File(dir, "vault.kdbx")
        if (seg.size == 2 && seg[0] == "backups" && name.matches(seg[1])) return File(File(dir, "backups"), seg[1])
        return null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException()
        val f = target(uri)
        if (f == null || !f.exists()) throw FileNotFoundException()
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?,
                       selectionArgs: Array<String>?, sortOrder: String?): Cursor? {
        val f = target(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cursor.newRow()
        for (col in cols) {
            when (col) {
                OpenableColumns.DISPLAY_NAME -> row.add(uri.lastPathSegment)
                OpenableColumns.SIZE -> row.add(f.length())
                else -> row.add(null)
            }
        }
        return cursor
    }

    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}

fun shareBackup(ctx: Context, backupName: String?) {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    val uri = if (backupName == null) {
        Uri.parse("content://$BACKUP_AUTHORITY/vault/keyvault-$stamp.kdbx")
    } else {
        Uri.parse("content://$BACKUP_AUTHORITY/backups/$backupName")
    }
    val send = Intent(Intent.ACTION_SEND)
    send.type = "application/octet-stream"
    send.putExtra(Intent.EXTRA_STREAM, uri)
    send.clipData = ClipData.newRawUri("backup", uri)
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.share_title)))
    } catch (_: Exception) {}
}
