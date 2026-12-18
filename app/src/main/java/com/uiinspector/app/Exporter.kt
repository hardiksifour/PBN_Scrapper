package com.uiinspector.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Exporter {
    fun friendlyName(item: SnapshotStore.Item): String =
        "${item.pkg}_${Util.fmtTime(item.millis, "yyyyMMdd_HHmmss")}.json"

    fun copyTo(ctx: Context, src: File, uri: Uri) {
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        } ?: throw IllegalStateException("Cannot open destination")
    }

    fun zipTo(ctx: Context, items: List<SnapshotStore.Item>, uri: Uri) {
        ctx.contentResolver.openOutputStream(uri)?.use { writeZip(items, it) }
            ?: throw IllegalStateException("Cannot open destination")
    }

    private fun writeZip(items: List<SnapshotStore.Item>, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { z ->
            for (item in items) {
                z.putNextEntry(ZipEntry("${item.pkg}/${friendlyName(item)}"))
                item.file.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }

    private fun exportDir(ctx: Context): File {
        val d = File(ctx.cacheDir, "exports")
        d.deleteRecursively()
        d.mkdirs()
        return d
    }

    fun stageJson(ctx: Context, item: SnapshotStore.Item): File {
        val dst = File(exportDir(ctx), friendlyName(item))
        item.file.copyTo(dst, overwrite = true)
        return dst
    }

    fun stageZip(ctx: Context, items: List<SnapshotStore.Item>, name: String): File {
        val dst = File(exportDir(ctx), name)
        dst.outputStream().use { writeZip(items, it) }
        return dst
    }

    fun shareIntent(ctx: Context, file: File, mime: String): Intent {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share UI hierarchy")
    }
}
