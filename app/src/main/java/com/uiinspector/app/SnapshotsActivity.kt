package com.uiinspector.app

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.uiinspector.app.databinding.ActivitySnapshotsBinding
import java.util.concurrent.Executors

class SnapshotsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PKG = "pkg"
    }

    private lateinit var b: ActivitySnapshotsBinding
    private lateinit var adapter: SnapshotAdapter
    private var pkg: String? = null
    private var items: List<SnapshotStore.Item> = emptyList()
    private var pendingItem: SnapshotStore.Item? = null
    private val io = Executors.newSingleThreadExecutor()

    private val saveJson = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val item = pendingItem
        if (uri != null && item != null) runIo("Saved") { Exporter.copyTo(this, item.file, uri) }
    }

    private val saveZip = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val snapshot = items
        if (uri != null) runIo("Saved ZIP (${snapshot.size} files)") { Exporter.zipTo(this, snapshot, uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySnapshotsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        pkg = intent.getStringExtra(EXTRA_PKG)
        supportActionBar?.title = pkg?.let { "Captures • ${Util.appLabel(this, it)}" } ?: "All saved captures"

        adapter = SnapshotAdapter(onClick = { openViewer(it) }, onMore = { showActions(it) })
        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    private fun load() {
        io.execute {
            val list = SnapshotStore.list(this, pkg)
            val labels = HashMap<String, String>()
            list.map { it.pkg }.distinct().forEach { labels[it] = Util.appLabel(this, it) }
            runOnUiThread {
                items = list
                adapter.submit(list, labels)
                b.empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun runIo(okMsg: String, block: () -> Unit) {
        io.execute {
            val msg = try { block(); okMsg } catch (t: Throwable) { "Failed: ${t.message}" }
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }
    }

    private fun openViewer(item: SnapshotStore.Item) {
        startActivity(
            Intent(this, ViewerActivity::class.java).putExtra(ViewerActivity.EXTRA_PATH, item.file.absolutePath)
        )
    }

    private fun showActions(item: SnapshotStore.Item) {
        MaterialAlertDialogBuilder(this)
            .setItems(arrayOf("Open", "Download (.json)", "Share", "Delete")) { _, which ->
                when (which) {
                    0 -> openViewer(item)
                    1 -> { pendingItem = item; saveJson.launch(Exporter.friendlyName(item)) }
                    2 -> shareItem(item)
                    3 -> { SnapshotStore.delete(item); load() }
                    else -> {}
                }
            }
            .show()
    }

    private fun shareItem(item: SnapshotStore.Item) {
        io.execute {
            try {
                val f = Exporter.stageJson(this, item)
                runOnUiThread { startActivity(Exporter.shareIntent(this, f, "application/json")) }
            } catch (t: Throwable) {
                runOnUiThread { Toast.makeText(this, "Share failed: ${t.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun zipName(): String =
        "ui-hierarchy_${pkg ?: "all"}_${Util.fmtTime(System.currentTimeMillis(), "yyyyMMdd_HHmmss")}.zip"

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.snapshots_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.action_save_zip -> {
                if (items.isEmpty()) toastEmpty() else saveZip.launch(zipName())
            }
            R.id.action_share_zip -> {
                if (items.isEmpty()) toastEmpty() else {
                    val snapshot = items
                    val name = zipName()
                    io.execute {
                        try {
                            val f = Exporter.stageZip(this, snapshot, name)
                            runOnUiThread { startActivity(Exporter.shareIntent(this, f, "application/zip")) }
                        } catch (t: Throwable) {
                            runOnUiThread {
                                Toast.makeText(this, "Share failed: ${t.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
            R.id.action_delete_all -> {
                if (items.isEmpty()) toastEmpty() else {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Delete all captures?")
                        .setMessage("${items.size} file(s) will be removed from this phone.")
                        .setPositiveButton("Delete") { _, _ ->
                            io.execute { SnapshotStore.deleteAll(this, pkg); runOnUiThread { load() } }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun toastEmpty() = Toast.makeText(this, "Nothing to export", Toast.LENGTH_SHORT).show()
}
