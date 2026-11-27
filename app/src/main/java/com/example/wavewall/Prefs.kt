package com.example.wavewall

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.service.notification.NotificationListenerService
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView

object Prefs {
    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("wavewall_settings", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("enabled", true)
    fun setEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("enabled", v).apply()

    // Home screen effect: 0 = Default (your original look), 1 = Blur, 2 = Square,
    // 3 = Cover Card, 4 = Glass Card, 5 = Spinning CD
    fun effect(ctx: Context) = sp(ctx).getInt("effect", 0)
    fun setEffect(ctx: Context, v: Int) = sp(ctx).edit().putInt("effect", v).apply()

    // Lock screen effect: 0 = Lock look (default), 1 = Blur, 2 = Square, 3 = Cover Card,
    // 4 = Glass Card, 5 = Spinning CD, 6 = Classic
    fun lockEffect(ctx: Context) = sp(ctx).getInt("lockEffect", 0)
    fun setLockEffect(ctx: Context, v: Int) = sp(ctx).edit().putInt("lockEffect", v).apply()

    // Used by the Default / Classic look only: 0 = blurred background, 1 = solid, 2 = gradient, 3 = art only
    fun style(ctx: Context) = sp(ctx).getInt("style", 0)
    fun setStyle(ctx: Context, v: Int) = sp(ctx).edit().putInt("style", v).apply()

    fun showText(ctx: Context) = sp(ctx).getBoolean("showText", true)
    fun setShowText(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("showText", v).apply()

    fun autoColors(ctx: Context) = sp(ctx).getBoolean("autoColors", true)
    fun setAutoColors(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("autoColors", v).apply()

    // 0 = home + lock, 1 = home only, 2 = lock only
    fun target(ctx: Context) = sp(ctx).getInt("target", 0)
    fun setTarget(ctx: Context, v: Int) = sp(ctx).edit().putInt("target", v).apply()

    fun fade(ctx: Context) = sp(ctx).getBoolean("fade", false)
    fun setFade(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("fade", v).apply()
}

/** Forces Android to disconnect and reconnect the notification listener. */
fun restartListener(ctx: Context) {
    try {
        val cn = ComponentName(ctx, SpotifyListenerService::class.java)
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(
            cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        NotificationListenerService.requestRebind(cn)
    } catch (_: Throwable) {
    }
}

fun whiteAdapter(ctx: Context, items: List<String>): ArrayAdapter<String> =
    object : ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, items) {
        init {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getView(position, convertView, parent) as TextView
            v.setTextColor(Color.WHITE)
            return v
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getDropDownView(position, convertView, parent) as TextView
            v.setTextColor(Color.WHITE)
            v.setBackgroundColor(0xFF1A1A24.toInt())
            return v
        }
    }