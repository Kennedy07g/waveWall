package com.example.wavewall

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

object WallpaperController {

    private const val TAG = "WaveWall"
    private const val HOME = WallpaperManager.FLAG_SYSTEM
    private const val LOCK = WallpaperManager.FLAG_LOCK
    private const val BOTH = HOME or LOCK
    private const val FADE_STEPS = 3
    private const val FADE_DELAY_MS = 40L

    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastKey: String? = null

    // only used when "Smooth fade" is switched on
    private var currentHome: Bitmap? = null
    private var currentLock: Bitmap? = null

    fun resetState() {
        lastKey = null
    }

    fun update(context: Context) {
        val ctx = context.applicationContext
        val enabled = Prefs.enabled(ctx)
        val playing = NowPlaying.isPlaying
        val title = NowPlaying.title
        val artist = NowPlaying.artist ?: ""
        val art = NowPlaying.art
        val target = targetFlags(ctx)
        val settingsKey =
            "${Prefs.effect(ctx)}|${Prefs.lockEffect(ctx)}|${Prefs.style(ctx)}|${Prefs.showText(ctx)}|${Prefs.autoColors(ctx)}|$target"

        executor.execute {
            try {
                val wm = WallpaperManager.getInstance(ctx)
                if (!wm.isWallpaperSupported || !wm.isSetWallpaperAllowed) {
                    Log.w(TAG, "wallpaper changes not allowed on this device")
                    return@execute
                }

                val applied = appliedMask(ctx)

                if (!enabled || !playing) {
                    if (applied != 0) restore(ctx, wm, applied)
                    lastKey = null
                    return@execute
                }

                if (art == null || title == null) return@execute

                val key = "$title|$artist|$settingsKey"
                if (key == lastKey && applied == target) return@execute
                lastKey = key

                val leftover = applied and target.inv()
                if (leftover != 0) restore(ctx, wm, leftover)

                apply(ctx, wm, art, title, artist, target)
            } catch (e: Throwable) {
                Log.e(TAG, "update crashed", e)
            }
        }
    }

    private fun apply(
        ctx: Context,
        wm: WallpaperManager,
        art: Bitmap,
        title: String,
        artist: String,
        target: Int
    ) {
        val t0 = System.currentTimeMillis()
        var prepared: WallpaperMaker.Prepared? = null
        var home: Bitmap? = null
        var lock: Bitmap? = null
        try {
            prepared = WallpaperMaker.prepare(ctx, art)
            if ((target and HOME) != 0) home = WallpaperMaker.buildHome(ctx, prepared, title, artist)
            if ((target and LOCK) != 0) lock = WallpaperMaker.buildLock(ctx, prepared, title, artist)
            val t1 = System.currentTimeMillis()

            val fade = Prefs.fade(ctx)
            home?.let { setSurface(ctx, wm, it, HOME, fade) }
            home = null
            lock?.let { setSurface(ctx, wm, it, LOCK, fade) }
            lock = null

            Log.d(TAG, "applied: $title (build ${t1 - t0}ms, set ${System.currentTimeMillis() - t1}ms)")
        } catch (e: Throwable) {
            lastKey = null
            Log.e(TAG, "apply failed", e)
        } finally {
            prepared?.recycle()
            home?.recycle()
            lock?.recycle()
        }
    }

    /** Takes ownership of [built]: it is either kept as the fade start for next time or recycled. */
    private fun setSurface(ctx: Context, wm: WallpaperManager, built: Bitmap, flag: Int, fade: Boolean) {
        val file = if (flag == HOME) "original_home.png" else "original_lock.png"
        val prev = current(flag)
        val from = if (fade) (prev ?: loadOriginal(ctx, file)) else null
        var ok = false
        try {
            crossfade(ctx, wm, from, built, flag)
            setMask(ctx, appliedMask(ctx) or flag)
            ok = true
        } finally {
            if (ok && fade) {
                from?.recycle()
                setCurrent(flag, built)
            } else {
                built.recycle()
                if (from != null && from !== prev) from.recycle()
                if (!fade) {
                    prev?.recycle()
                    setCurrent(flag, null)
                }
            }
        }
    }

    private fun restore(ctx: Context, wm: WallpaperManager, mask: Int) {
        for ((flag, file) in listOf(HOME to "original_home.png", LOCK to "original_lock.png")) {
            if ((mask and flag) == 0) continue
            var orig: Bitmap? = null
            try {
                orig = loadOriginal(ctx, file)
                if (orig != null) {
                    crossfade(ctx, wm, current(flag), orig, flag)
                    Log.d(TAG, "restored $file")
                } else {
                    wm.clear(flag)
                    Log.d(TAG, "no $file saved, cleared to default")
                }
                setMask(ctx, appliedMask(ctx) and flag.inv())
                current(flag)?.recycle()
                setCurrent(flag, null)
            } catch (e: Throwable) {
                Log.e(TAG, "restore failed", e)
            } finally {
                orig?.recycle()
            }
        }
    }

    private fun current(flag: Int) = if (flag == HOME) currentHome else currentLock

    private fun setCurrent(flag: Int, b: Bitmap?) {
        if (flag == HOME) currentHome = b else currentLock = b
    }

    private fun crossfade(
        ctx: Context,
        wm: WallpaperManager,
        from: Bitmap?,
        to: Bitmap,
        flags: Int
    ) {
        if (from != null && !from.isRecycled && Prefs.fade(ctx) &&
            from.width == to.width && from.height == to.height
        ) {
            for (i in 1 until FADE_STEPS) {
                val frame = from.copy(Bitmap.Config.ARGB_8888, true) ?: break
                val p = Paint()
                p.alpha = 255 * i / FADE_STEPS
                Canvas(frame).drawBitmap(to, 0f, 0f, p)
                try {
                    wm.setBitmap(frame, null, true, flags)
                } finally {
                    frame.recycle()
                }
                Thread.sleep(FADE_DELAY_MS)
            }
        }
        wm.setBitmap(to, null, true, flags)
    }

    private fun loadOriginal(ctx: Context, fileName: String): Bitmap? {
        val f = File(ctx.filesDir, fileName)
        if (!f.exists()) return null
        val raw = BitmapFactory.decodeFile(f.path) ?: return null
        val fitted = WallpaperMaker.fitToScreen(ctx, raw)
        raw.recycle()
        return fitted
    }

    private fun targetFlags(ctx: Context) = when (Prefs.target(ctx)) {
        1 -> HOME
        2 -> LOCK
        else -> BOTH
    }

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("wavewall", Context.MODE_PRIVATE)

    private fun appliedMask(ctx: Context): Int {
        val p = prefs(ctx)
        if (!p.contains("applied_mask") && p.getBoolean("applied", false)) return BOTH
        return p.getInt("applied_mask", 0)
    }

    private fun setMask(ctx: Context, v: Int) {
        prefs(ctx).edit().putInt("applied_mask", v).apply()
    }
}