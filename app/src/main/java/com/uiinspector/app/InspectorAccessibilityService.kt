package com.uiinspector.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.ImageView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class InspectorAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "UiInspector"
        private const val AUTO_DELAY_MS = 600L
    }

    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val capturePending = AtomicBoolean(false)
    private val overlayCheckPending = AtomicBoolean(false)

    @Volatile private var lastWindowClass: String? = null
    private val lastHash = HashMap<String, String>() // touched only on executor thread

    private var wm: WindowManager? = null
    private var overlay: View? = null
    private var lastX = -1
    private var lastY = -1

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        scheduleOverlayCheck()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(prefListener)
        scheduleOverlayCheck()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val target = Prefs.target(this) ?: return
        val pkg = event.packageName?.toString()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> scheduleOverlayCheck()
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == target) {
                    event.className?.toString()?.let { lastWindowClass = it }
                    maybeAutoCapture("window_state_changed")
                }
                scheduleOverlayCheck()
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (pkg == target) maybeAutoCapture("content_changed")
            AccessibilityEvent.TYPE_VIEW_SCROLLED ->
                if (pkg == target) maybeAutoCapture("scrolled")
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        removeOverlay()
        executor.shutdownNow()
        return super.onUnbind(intent)
    }

    // ---------------------------------------------------------------- capture

    private fun maybeAutoCapture(trigger: String) {
        if (!Prefs.auto(this)) return
        if (capturePending.compareAndSet(false, true)) {
            try {
                executor.schedule({
                    capturePending.set(false)
                    doCapture(trigger, manual = false)
                }, AUTO_DELAY_MS, TimeUnit.MILLISECONDS)
            } catch (e: Exception) {
                capturePending.set(false)
            }
        }
    }

    private fun captureNow() {
        try {
            executor.execute { doCapture("manual", manual = true) }
        } catch (_: Exception) { }
    }

    private fun doCapture(trigger: String, manual: Boolean) {
        try {
            val target = Prefs.target(this)
            if (target == null) {
                if (manual) toast("Select a target app first")
                return
            }
            val json = HierarchyCapturer.capture(
                this, target, trigger, lastWindowClass, Prefs.includeInvisible(this)
            )
            if (json == null) {
                if (manual) toast("Nothing readable from the target app on screen")
                return
            }
            val hash = json.optString("contentHash")
            if (!manual && lastHash[target] == hash) return // identical screen, skip
            lastHash[target] = hash
            SnapshotStore.save(this, target, json)
            if (manual) {
                val n = json.optJSONObject("stats")?.optInt("nodeCount") ?: 0
                toast("Captured $n nodes")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "capture failed", t)
            if (manual) toast("Capture failed: ${t.message}")
        }
    }

    private fun toast(msg: String) {
        main.post { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    // ---------------------------------------------------------------- overlay

    private fun scheduleOverlayCheck() {
        if (overlayCheckPending.compareAndSet(false, true)) {
            try {
                executor.schedule({
                    overlayCheckPending.set(false)
                    try {
                        val show = Prefs.button(this) && Prefs.target(this) != null && isTargetVisible()
                        main.post { if (show) addOverlay() else removeOverlay() }
                    } catch (t: Throwable) {
                        Log.e(TAG, "overlay check failed", t)
                    }
                }, 200, TimeUnit.MILLISECONDS)
            } catch (e: Exception) {
                overlayCheckPending.set(false)
            }
        }
    }

    private fun isTargetVisible(): Boolean {
        val target = Prefs.target(this) ?: return false
        val list = try { windows } catch (e: Exception) { null }
        if (list != null && list.isNotEmpty()) {
            var found = false
            for (w in list) {
                if (!found && w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    val r = try { w.root } catch (e: Exception) { null }
                    if (r != null) {
                        if (r.packageName?.toString() == target) found = true
                        recycleNode(r)
                    }
                }
                recycleWindow(w)
            }
            return found
        }
        val r = try { rootInActiveWindow } catch (e: Exception) { null } ?: return false
        val match = r.packageName?.toString() == target
        recycleNode(r)
        return match
    }

    private fun addOverlay() {
        if (overlay != null) return
        val manager = wm ?: return
        val density = resources.displayMetrics.density
        val size = (52 * density).toInt()
        val pad = (13 * density).toInt()
        val dm = resources.displayMetrics
        if (lastX < 0) {
            lastX = dm.widthPixels - size - (12 * density).toInt()
            lastY = dm.heightPixels / 2
        }

        val v = ImageView(this).apply {
            setImageResource(R.drawable.ic_capture)
            setBackgroundResource(R.drawable.bg_fab)
            setPadding(pad, pad, pad, pad)
            contentDescription = "Capture UI hierarchy now"
            setOnClickListener { captureNow() }
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lastX
            y = lastY
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        v.setOnTouchListener(object : View.OnTouchListener {
            var startX = 0
            var startY = 0
            var downX = 0f
            var downY = 0f
            var moved = false
            override fun onTouch(view: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = lp.x; startY = lp.y
                        downX = e.rawX; downY = e.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX
                        val dy = e.rawY - downY
                        if (abs(dx) > slop || abs(dy) > slop) moved = true
                        if (moved) {
                            lp.x = startX + dx.toInt()
                            lp.y = startY + dy.toInt()
                            lastX = lp.x; lastY = lp.y
                            try { manager.updateViewLayout(view, lp) } catch (_: Exception) { }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) view.performClick()
                        return true
                    }
                }
                return false
            }
        })
        try {
            manager.addView(v, lp)
            overlay = v
        } catch (t: Throwable) {
            Log.e(TAG, "addView failed", t)
        }
    }

    private fun removeOverlay() {
        val v = overlay ?: return
        try { wm?.removeView(v) } catch (_: Exception) { }
        overlay = null
    }
}
