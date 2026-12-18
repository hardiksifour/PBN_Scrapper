package com.uiinspector.app

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Util {
    fun isServiceEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = ComponentName(ctx, InspectorAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    @Suppress("DEPRECATION")
    fun appLabel(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    fun fmtTime(ms: Long, pattern: String = "dd MMM yyyy, HH:mm:ss"): String =
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))

    fun humanSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / 1024.0 / 1024.0)
    }
}

@Suppress("DEPRECATION")
fun recycleNode(n: AccessibilityNodeInfo?) {
    if (Build.VERSION.SDK_INT < 33) {
        try { n?.recycle() } catch (_: Exception) { }
    }
}

@Suppress("DEPRECATION")
fun recycleWindow(w: AccessibilityWindowInfo?) {
    if (Build.VERSION.SDK_INT < 33) {
        try { w?.recycle() } catch (_: Exception) { }
    }
}
