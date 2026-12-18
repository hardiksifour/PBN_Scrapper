package com.uiinspector.app

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Stores each capture as filesDir/snapshots/<package>/<millis>_<nodeCount>.json */
object SnapshotStore {
    private const val MAX_PER_APP = 300

    data class Item(
        val file: File,
        val pkg: String,
        val millis: Long,
        val nodes: Int,
        val size: Long,
        val activity: String?
    )

    private fun root(ctx: Context) = File(ctx.filesDir, "snapshots").apply { mkdirs() }
    private fun dir(ctx: Context, pkg: String) = File(root(ctx), pkg).apply { mkdirs() }

    @Synchronized
    fun save(ctx: Context, pkg: String, json: JSONObject): File {
        val d = dir(ctx, pkg)
        val millis = json.optLong("capturedAtMillis", System.currentTimeMillis())
        val nodes = json.optJSONObject("stats")?.optInt("nodeCount") ?: 0
        val f = File(d, "${millis}_$nodes.json")
        val tmp = File(d, "${millis}_$nodes.tmp")
        tmp.writeText(json.toString(2))
        tmp.renameTo(f)
        prune(d)
        return f
    }

    private fun prune(d: File) {
        val files = d.listFiles { f -> f.isFile && f.extension == "json" } ?: return
        if (files.size <= MAX_PER_APP) return
        files.sortedBy { it.name.substringBefore('_').toLongOrNull() ?: 0L }
            .take(files.size - MAX_PER_APP)
            .forEach { it.delete() }
    }

    fun list(ctx: Context, pkg: String?): List<Item> {
        val dirs: List<File> = if (pkg != null) {
            listOfNotNull(File(root(ctx), pkg).takeIf { it.isDirectory })
        } else {
            root(ctx).listFiles { f -> f.isDirectory }?.toList() ?: emptyList()
        }
        val out = ArrayList<Item>()
        for (d in dirs) {
            val files = d.listFiles { f -> f.isFile && f.extension == "json" } ?: continue
            for (f in files) {
                val parts = f.nameWithoutExtension.split('_')
                out.add(
                    Item(
                        file = f,
                        pkg = d.name,
                        millis = parts.getOrNull(0)?.toLongOrNull() ?: f.lastModified(),
                        nodes = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                        size = f.length(),
                        activity = readActivity(f)
                    )
                )
            }
        }
        return out.sortedByDescending { it.millis }
    }

    private val ACTIVITY_RE = Regex("\"activity\"\\s*:\\s*\"([^\"]*)\"")

    private fun readActivity(f: File): String? = try {
        f.bufferedReader().use { r ->
            val buf = CharArray(1500)
            val n = r.read(buf)
            if (n <= 0) null else ACTIVITY_RE.find(String(buf, 0, n))?.groupValues?.get(1)
        }
    } catch (e: Exception) {
        null
    }

    fun delete(item: Item) { item.file.delete() }

    fun deleteAll(ctx: Context, pkg: String?) {
        if (pkg != null) File(root(ctx), pkg).deleteRecursively() else root(ctx).deleteRecursively()
    }
}
