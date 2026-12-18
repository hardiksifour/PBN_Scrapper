package com.uiinspector.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.uiinspector.app.databinding.ActivityMainBinding
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var adapter: AppAdapter
    private var allApps: List<AppEntry> = emptyList()
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)

        adapter = AppAdapter(Prefs.target(this)) { onAppPicked(it) }
        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter
        b.search.doAfterTextChanged { applyFilter() }

        b.btnEnable.setOnClickListener { showEnableDialog() }
        b.btnOpen.setOnClickListener { openTarget() }
        b.btnCaptures.setOnClickListener {
            startActivity(
                Intent(this, SnapshotsActivity::class.java)
                    .putExtra(SnapshotsActivity.EXTRA_PKG, Prefs.target(this))
            )
        }
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    // ------------------------------------------------------------- app list

    @Suppress("DEPRECATION")
    private fun loadApps() {
        b.progress.visibility = View.VISIBLE
        io.execute {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(intent, 0)
                .map { ri ->
                    AppEntry(
                        ri.loadLabel(pm).toString(),
                        ri.activityInfo.packageName,
                        ri.loadIcon(pm)
                    )
                }
                .filter { it.pkg != packageName }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase(Locale.getDefault()) }
            runOnUiThread {
                allApps = list
                b.progress.visibility = View.GONE
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        val q = b.search.text?.toString()?.trim()?.lowercase(Locale.getDefault()).orEmpty()
        adapter.submit(
            if (q.isEmpty()) allApps
            else allApps.filter { it.label.lowercase(Locale.getDefault()).contains(q) || it.pkg.contains(q) }
        )
    }

    private fun onAppPicked(e: AppEntry) {
        Prefs.setTarget(this, e.pkg)
        adapter.select(e.pkg)
        updateStatus()
        val snack = Snackbar.make(b.root, "Target: ${e.label}", Snackbar.LENGTH_LONG)
        if (Util.isServiceEnabled(this)) {
            snack.setAction("OPEN APP") { openTarget() }
        } else {
            snack.setText("Target: ${e.label} — now enable the accessibility service")
            snack.setAction("ENABLE") { showEnableDialog() }
        }
        snack.show()
    }

    private fun openTarget() {
        val t = Prefs.target(this) ?: return
        val i = packageManager.getLaunchIntentForPackage(t)
        if (i != null) startActivity(i)
        else Toast.makeText(this, "This app can't be launched", Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------- status

    private fun updateStatus() {
        val enabled = Util.isServiceEnabled(this)
        b.serviceStatus.text =
            if (enabled) "● Accessibility service: ON" else "○ Accessibility service: OFF"
        b.btnEnable.visibility = if (enabled) View.GONE else View.VISIBLE
        val t = Prefs.target(this)
        b.targetText.text =
            if (t == null) "No target app selected. Tap an app below."
            else "Target: ${Util.appLabel(this, t)}\n$t"
        b.btnOpen.isEnabled = t != null
        b.btnCaptures.isEnabled = t != null
        adapter.select(t)
    }

    private fun showEnableDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Enable accessibility service")
            .setMessage(
                "1. Android 13+ (sideloaded APK): if the toggle is greyed out, open App info, " +
                    "tap the ⋮ menu (top right) and choose \"Allow restricted settings\".\n\n" +
                    "2. Open Accessibility settings → Installed apps (or Downloaded apps) → " +
                    "UI Hierarchy Inspector → turn it ON."
            )
            .setPositiveButton("Accessibility settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNeutralButton("App info") { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------- menu

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_all -> {
            startActivity(Intent(this, SnapshotsActivity::class.java)); true
        }
        R.id.action_settings -> { showSettings(); true }
        R.id.action_help -> { showHelp(); true }
        else -> super.onOptionsItemSelected(item)
    }

    private fun showSettings() {
        val items = arrayOf(
            "Auto-capture when the target app's UI changes",
            "Show floating capture button over the target app",
            "Include invisible / off-screen nodes"
        )
        val checked = booleanArrayOf(Prefs.auto(this), Prefs.button(this), Prefs.includeInvisible(this))
        MaterialAlertDialogBuilder(this)
            .setTitle("Settings")
            .setMultiChoiceItems(items, checked) { _, which, isChecked ->
                when (which) {
                    0 -> Prefs.setAuto(this, isChecked)
                    1 -> Prefs.setButton(this, isChecked)
                    2 -> Prefs.setIncludeInvisible(this, isChecked)
                    else -> {}
                }
            }
            .setPositiveButton("Done", null)
            .show()
    }

    private fun showHelp() {
        MaterialAlertDialogBuilder(this)
            .setTitle("How to use")
            .setMessage(
                "1. Enable the accessibility service (button on the main screen).\n" +
                    "2. Tap an app in the list to make it the target.\n" +
                    "3. Open the target app. Its UI hierarchy is saved automatically whenever the " +
                    "screen changes (and a floating button lets you capture on demand).\n" +
                    "4. Come back here → \"Target captures\" to view, download (.json / .zip) or share.\n\n" +
                    "Tips: open dialogs, menus and bottom sheets, then tap the floating button to " +
                    "capture them too. Password fields are always masked. Only the selected app is read; " +
                    "everything stays on your phone."
            )
            .setPositiveButton("OK", null)
            .show()
    }
}
