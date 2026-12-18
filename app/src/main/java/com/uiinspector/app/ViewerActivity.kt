package com.uiinspector.app

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.uiinspector.app.databinding.ActivityViewerBinding
import java.io.File
import java.util.concurrent.Executors

class ViewerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATH = "path"
        private const val MAX_CHARS = 200_000
    }

    private lateinit var b: ActivityViewerBinding
    private lateinit var file: File
    private lateinit var item: SnapshotStore.Item
    private val io = Executors.newSingleThreadExecutor()

    private val saveJson = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) io.execute {
            val msg = try { Exporter.copyTo(this, file, uri); "Saved" } catch (t: Throwable) { "Failed: ${t.message}" }
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityViewerBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        file = File(intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return })
        val pkg = file.parentFile?.name ?: ""
        val parts = file.nameWithoutExtension.split('_')
        item = SnapshotStore.Item(
            file, pkg,
            parts.getOrNull(0)?.toLongOrNull() ?: file.lastModified(),
            parts.getOrNull(1)?.toIntOrNull() ?: 0,
            file.length(), null
        )
        supportActionBar?.title = Util.appLabel(this, pkg)
        b.info.text = "${Util.fmtTime(item.millis)}  •  ${item.nodes} nodes  •  ${Util.humanSize(item.size)}"

        io.execute {
            val text = try {
                file.bufferedReader().use { r ->
                    val buf = CharArray(MAX_CHARS)
                    val n = r.read(buf)
                    val s = if (n > 0) String(buf, 0, n) else ""
                    if (n == MAX_CHARS && r.read() != -1)
                        s + "\n\n… preview truncated. Use Download or Share to get the full JSON file."
                    else s
                }
            } catch (t: Throwable) {
                "Cannot read file: ${t.message}"
            }
            runOnUiThread { b.json.text = text }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.viewer_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { finish(); true }
        R.id.action_save -> { saveJson.launch(Exporter.friendlyName(this.item)); true }
        R.id.action_share -> {
            io.execute {
                try {
                    val f = Exporter.stageJson(this, this.item)
                    runOnUiThread { startActivity(Exporter.shareIntent(this, f, "application/json")) }
                } catch (t: Throwable) {
                    runOnUiThread { Toast.makeText(this, "Share failed: ${t.message}", Toast.LENGTH_LONG).show() }
                }
            }
            true
        }
        else -> super.onOptionsItemSelected(item)
    }
}
