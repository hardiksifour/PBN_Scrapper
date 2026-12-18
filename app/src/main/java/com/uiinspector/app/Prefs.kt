package com.uiinspector.app

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val NAME = "inspector_prefs"
    private const val K_TARGET = "target_pkg"
    private const val K_AUTO = "auto_capture"
    private const val K_BUTTON = "floating_button"
    private const val K_INVISIBLE = "include_invisible"

    fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun target(ctx: Context): String? = sp(ctx).getString(K_TARGET, null)
    fun setTarget(ctx: Context, pkg: String?) = sp(ctx).edit().putString(K_TARGET, pkg).apply()

    fun auto(ctx: Context) = sp(ctx).getBoolean(K_AUTO, true)
    fun setAuto(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_AUTO, v).apply()

    fun button(ctx: Context) = sp(ctx).getBoolean(K_BUTTON, true)
    fun setButton(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BUTTON, v).apply()

    fun includeInvisible(ctx: Context) = sp(ctx).getBoolean(K_INVISIBLE, true)
    fun setIncludeInvisible(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_INVISIBLE, v).apply()
}
