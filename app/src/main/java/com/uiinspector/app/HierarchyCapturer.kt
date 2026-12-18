package com.uiinspector.app

import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction as AA
import android.view.accessibility.AccessibilityWindowInfo
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Walks the accessibility node tree of every window that belongs to the target
 * package and converts it to a stable JSON structure (see README for the schema).
 */
@Suppress("DEPRECATION")
object HierarchyCapturer {
    const val SCHEMA_VERSION = 1
    private const val MAX_NODES = 8000
    private const val MAX_DEPTH = 100

    private class Stats(val includeInvisible: Boolean) {
        var nodes = 0
        var maxDepth = 0
        var truncated = false
    }

    private val ACTION_NAMES: Map<Int, String> by lazy {
        mapOf(
            AccessibilityNodeInfo.ACTION_FOCUS to "FOCUS",
            AccessibilityNodeInfo.ACTION_CLEAR_FOCUS to "CLEAR_FOCUS",
            AccessibilityNodeInfo.ACTION_SELECT to "SELECT",
            AccessibilityNodeInfo.ACTION_CLEAR_SELECTION to "CLEAR_SELECTION",
            AccessibilityNodeInfo.ACTION_CLICK to "CLICK",
            AccessibilityNodeInfo.ACTION_LONG_CLICK to "LONG_CLICK",
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS to "ACCESSIBILITY_FOCUS",
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS to "CLEAR_ACCESSIBILITY_FOCUS",
            AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY to "NEXT_AT_MOVEMENT_GRANULARITY",
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY to "PREVIOUS_AT_MOVEMENT_GRANULARITY",
            AccessibilityNodeInfo.ACTION_NEXT_HTML_ELEMENT to "NEXT_HTML_ELEMENT",
            AccessibilityNodeInfo.ACTION_PREVIOUS_HTML_ELEMENT to "PREVIOUS_HTML_ELEMENT",
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD to "SCROLL_FORWARD",
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD to "SCROLL_BACKWARD",
            AccessibilityNodeInfo.ACTION_COPY to "COPY",
            AccessibilityNodeInfo.ACTION_PASTE to "PASTE",
            AccessibilityNodeInfo.ACTION_CUT to "CUT",
            AccessibilityNodeInfo.ACTION_SET_SELECTION to "SET_SELECTION",
            AccessibilityNodeInfo.ACTION_EXPAND to "EXPAND",
            AccessibilityNodeInfo.ACTION_COLLAPSE to "COLLAPSE",
            AccessibilityNodeInfo.ACTION_DISMISS to "DISMISS",
            AccessibilityNodeInfo.ACTION_SET_TEXT to "SET_TEXT",
            AA.ACTION_SHOW_ON_SCREEN.id to "SHOW_ON_SCREEN",
            AA.ACTION_SCROLL_TO_POSITION.id to "SCROLL_TO_POSITION",
            AA.ACTION_SCROLL_UP.id to "SCROLL_UP",
            AA.ACTION_SCROLL_LEFT.id to "SCROLL_LEFT",
            AA.ACTION_SCROLL_DOWN.id to "SCROLL_DOWN",
            AA.ACTION_SCROLL_RIGHT.id to "SCROLL_RIGHT",
            AA.ACTION_CONTEXT_CLICK.id to "CONTEXT_CLICK",
            AA.ACTION_SET_PROGRESS.id to "SET_PROGRESS"
        )
    }

    /** Returns null when no window of [target] is currently visible/readable. */
    fun capture(
        service: AccessibilityService,
        target: String,
        trigger: String,
        windowClass: String?,
        includeInvisible: Boolean
    ): JSONObject? {
        val st = Stats(includeInvisible)
        val windows = JSONArray()

        val list: List<AccessibilityWindowInfo> = try {
            service.windows ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        for (w in list) {
            val root = try { w.root } catch (e: Exception) { null }
            if (root != null) {
                try {
                    if (root.packageName?.toString() == target) {
                        windows.put(windowJson(w, root, st))
                    }
                } finally {
                    recycleNode(root)
                }
            }
        }
        for (w in list) recycleWindow(w)

        if (windows.length() == 0) {
            // Fallback when the windows API is unavailable/empty.
            val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
            if (root != null) {
                try {
                    if (root.packageName?.toString() == target) {
                        val o = JSONObject()
                        o.put("id", root.windowId)
                        o.put("type", "APPLICATION")
                        o.put("layer", JSONObject.NULL)
                        o.put("title", JSONObject.NULL)
                        o.put("active", true)
                        o.put("focused", true)
                        val r = Rect(); root.getBoundsInScreen(r)
                        o.put("bounds", rectJson(r))
                        o.put("root", nodeJson(root, 0, "0", st))
                        windows.put(o)
                    }
                } finally {
                    recycleNode(root)
                }
            }
        }
        if (windows.length() == 0) return null

        val now = System.currentTimeMillis()
        val out = JSONObject()
        out.put("schemaVersion", SCHEMA_VERSION)
        out.put("capturedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date(now)))
        out.put("capturedAtMillis", now)
        out.put("trigger", trigger)
        out.put("activity", windowClass ?: JSONObject.NULL)
        out.put("app", appJson(service, target))
        out.put("device", deviceJson(service))
        out.put(
            "stats", JSONObject()
                .put("nodeCount", st.nodes)
                .put("maxDepth", st.maxDepth)
                .put("windowCount", windows.length())
                .put("truncated", st.truncated)
                .put("includeInvisible", includeInvisible)
        )
        out.put("contentHash", sha1(windows.toString()))
        out.put("windows", windows)
        return out
    }

    private fun windowJson(w: AccessibilityWindowInfo, root: AccessibilityNodeInfo, st: Stats): JSONObject {
        val o = JSONObject()
        o.put("id", w.id)
        o.put("type", windowTypeName(w.type))
        o.put("layer", w.layer)
        o.put("title", w.title?.toString() ?: JSONObject.NULL)
        o.put("active", w.isActive)
        o.put("focused", w.isFocused)
        o.put("accessibilityFocused", w.isAccessibilityFocused)
        if (Build.VERSION.SDK_INT >= 33) o.put("pictureInPicture", w.isInPictureInPictureMode)
        val r = Rect(); w.getBoundsInScreen(r)
        o.put("bounds", rectJson(r))
        o.put("root", nodeJson(root, 0, "0", st))
        return o
    }

    private fun nodeJson(n: AccessibilityNodeInfo, depth: Int, path: String, st: Stats): JSONObject {
        st.nodes++
        if (depth > st.maxDepth) st.maxDepth = depth

        val o = JSONObject()
        o.put("path", path)
        o.put("depth", depth)
        o.put("class", n.className?.toString() ?: JSONObject.NULL)
        o.put("resourceId", n.viewIdResourceName ?: JSONObject.NULL)

        val isPwd = n.isPassword
        val text = n.text?.toString()
        o.put("text", if (isPwd && !text.isNullOrEmpty()) "[MASKED_PASSWORD]" else (text ?: JSONObject.NULL))
        o.put("contentDescription", n.contentDescription?.toString() ?: JSONObject.NULL)

        putIfPresent(o, "error", n.error)
        if (Build.VERSION.SDK_INT >= 26) putIfPresent(o, "hintText", n.hintText)
        if (Build.VERSION.SDK_INT >= 28) {
            putIfPresent(o, "paneTitle", n.paneTitle)
            putIfPresent(o, "tooltipText", n.tooltipText)
        }
        if (Build.VERSION.SDK_INT >= 30) putIfPresent(o, "stateDescription", n.stateDescription)
        try {
            putIfPresent(o, "roleDescription", n.extras?.getCharSequence("AccessibilityNodeInfo.roleDescription"))
        } catch (_: Exception) { }

        val r = Rect(); n.getBoundsInScreen(r)
        o.put("bounds", rectJson(r))

        val s = JSONObject()
        s.put("visibleToUser", n.isVisibleToUser)
        s.put("enabled", n.isEnabled)
        s.put("clickable", n.isClickable)
        s.put("longClickable", n.isLongClickable)
        s.put("contextClickable", n.isContextClickable)
        s.put("focusable", n.isFocusable)
        s.put("focused", n.isFocused)
        s.put("accessibilityFocused", n.isAccessibilityFocused)
        s.put("checkable", n.isCheckable)
        s.put("checked", n.isChecked)
        s.put("selected", n.isSelected)
        s.put("scrollable", n.isScrollable)
        s.put("editable", n.isEditable)
        s.put("multiLine", n.isMultiLine)
        s.put("password", isPwd)
        s.put("dismissable", n.isDismissable)
        s.put("contentInvalid", n.isContentInvalid)
        s.put("canOpenPopup", n.canOpenPopup())
        s.put("importantForAccessibility", n.isImportantForAccessibility)
        if (Build.VERSION.SDK_INT >= 26) s.put("showingHintText", n.isShowingHintText)
        if (Build.VERSION.SDK_INT >= 28) {
            s.put("heading", n.isHeading)
            s.put("screenReaderFocusable", n.isScreenReaderFocusable)
        }
        if (Build.VERSION.SDK_INT >= 29) s.put("textEntryKey", n.isTextEntryKey)
        if (Build.VERSION.SDK_INT >= 33) s.put("textSelectable", n.isTextSelectable)
        o.put("state", s)

        val actions = JSONArray()
        try {
            for (a in n.actionList) {
                actions.put(ACTION_NAMES[a.id] ?: a.label?.toString() ?: "ACTION_${a.id}")
            }
        } catch (_: Exception) { }
        o.put("actions", actions)

        if (n.inputType != 0) o.put("inputType", n.inputType)
        if (n.maxTextLength >= 0) o.put("maxTextLength", n.maxTextLength)
        if (n.liveRegion != 0) o.put("liveRegion", n.liveRegion)
        if (n.drawingOrder != 0) o.put("drawingOrder", n.drawingOrder)
        if (n.textSelectionStart >= 0) {
            o.put("textSelection", JSONObject().put("start", n.textSelectionStart).put("end", n.textSelectionEnd))
        }

        n.collectionInfo?.let { c ->
            o.put(
                "collection", JSONObject()
                    .put("rows", c.rowCount).put("columns", c.columnCount)
                    .put("hierarchical", c.isHierarchical).put("selectionMode", c.selectionMode)
            )
        }
        n.collectionItemInfo?.let { c ->
            o.put(
                "collectionItem", JSONObject()
                    .put("rowIndex", c.rowIndex).put("rowSpan", c.rowSpan)
                    .put("columnIndex", c.columnIndex).put("columnSpan", c.columnSpan)
                    .put("heading", c.isHeading).put("selected", c.isSelected)
            )
        }
        n.rangeInfo?.let { ri ->
            o.put(
                "range", JSONObject()
                    .put("type", when (ri.type) { 0 -> "int"; 1 -> "float"; 2 -> "percent"; else -> "unknown" })
                    .put("min", safe(ri.min)).put("max", safe(ri.max)).put("current", safe(ri.current))
            )
        }

        val count = n.childCount
        o.put("childCount", count)
        val children = JSONArray()
        if (depth >= MAX_DEPTH) {
            if (count > 0) st.truncated = true
        } else {
            for (i in 0 until count) {
                if (st.nodes >= MAX_NODES) { st.truncated = true; break }
                val c = try { n.getChild(i) } catch (e: Exception) { null } ?: continue
                try {
                    if (!st.includeInvisible && !c.isVisibleToUser) continue
                    children.put(nodeJson(c, depth + 1, "$path.$i", st))
                } finally {
                    recycleNode(c)
                }
            }
        }
        o.put("children", children)
        return o
    }

    private fun putIfPresent(o: JSONObject, key: String, v: CharSequence?) {
        if (!v.isNullOrEmpty()) o.put(key, v.toString())
    }

    private fun safe(f: Float): Double = if (f.isNaN() || f.isInfinite()) 0.0 else f.toDouble()

    private fun rectJson(r: Rect): JSONObject = JSONObject()
        .put("left", r.left).put("top", r.top).put("right", r.right).put("bottom", r.bottom)
        .put("width", r.width()).put("height", r.height())
        .put("centerX", r.centerX()).put("centerY", r.centerY())

    private fun windowTypeName(t: Int) = when (t) {
        AccessibilityWindowInfo.TYPE_APPLICATION -> "APPLICATION"
        AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "INPUT_METHOD"
        AccessibilityWindowInfo.TYPE_SYSTEM -> "SYSTEM"
        AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "ACCESSIBILITY_OVERLAY"
        AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> "SPLIT_SCREEN_DIVIDER"
        else -> "UNKNOWN_$t"
    }

    private fun appJson(service: AccessibilityService, pkg: String): JSONObject {
        val o = JSONObject().put("package", pkg)
        try {
            val pm = service.packageManager
            o.put("label", pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString())
            val pi = pm.getPackageInfo(pkg, 0)
            o.put("versionName", pi.versionName ?: JSONObject.NULL)
            o.put("versionCode", if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong())
        } catch (_: PackageManager.NameNotFoundException) {
        } catch (_: Exception) {
        }
        return o
    }

    private fun deviceJson(service: AccessibilityService): JSONObject {
        val dm = service.resources.displayMetrics
        val orientation = if (service.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"
        return JSONObject()
            .put("manufacturer", Build.MANUFACTURER)
            .put("model", Build.MODEL)
            .put("androidRelease", Build.VERSION.RELEASE)
            .put("sdkInt", Build.VERSION.SDK_INT)
            .put("locale", Locale.getDefault().toLanguageTag())
            .put(
                "screen", JSONObject()
                    .put("widthPx", dm.widthPixels).put("heightPx", dm.heightPixels)
                    .put("densityDpi", dm.densityDpi).put("orientation", orientation)
            )
    }

    private fun sha1(s: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }
}
