package com.example.wavewall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.util.Random
import kotlin.math.max
import kotlin.math.min

object WallpaperMaker {

    const val EFFECT_DEFAULT = 0
    const val EFFECT_BLUR = 1
    const val EFFECT_SQUARE = 2
    const val EFFECT_COVER_CARD = 3
    const val EFFECT_GLASS_CARD = 4
    const val EFFECT_CD = 5
    const val EFFECT_ZOOM = 6

    const val STYLE_BLUR = 0
    const val STYLE_SOLID = 1
    const val STYLE_GRADIENT = 2
    const val STYLE_ART = 3

    // Your original Default look keeps its own darkness
    private const val DEFAULT_DARKEN = 110

    // Smooth blur for the new effects: bigger number = softer. Darkness: bigger = darker.
    private const val BLUR_RADIUS = 22
    private const val BLUR_DARKEN = 60

    // Zoom Blur option only: ZOOM_STEP bigger = longer streaks, ZOOM_DARKEN bigger = darker
    private const val ZOOM_STEPS = 10
    private const val ZOOM_STEP = 0.04f
    private const val ZOOM_DARKEN = 28

    /** Enhanced art plus a smooth blurred full-screen background, shared by home and lock. */
    class Prepared(val art: Bitmap, val blur: Bitmap, private val ownsArt: Boolean) {
        fun recycle() {
            if (ownsArt && !art.isRecycled) art.recycle()
            if (!blur.isRecycled) blur.recycle()
        }
    }

    private fun smoothPaint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Used by WallpaperController to scale your saved original wallpapers to the screen. */
    fun fitToScreen(context: Context, src: Bitmap): Bitmap {
        val dm = context.resources.displayMetrics
        val out = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        drawCenterCrop(
            Canvas(out), src,
            RectF(0f, 0f, dm.widthPixels.toFloat(), dm.heightPixels.toFloat()),
            smoothPaint()
        )
        return out
    }

    fun prepare(context: Context, artIn: Bitmap): Prepared {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val base = if (artIn.config == Bitmap.Config.HARDWARE)
            (artIn.copy(Bitmap.Config.ARGB_8888, false) ?: artIn) else artIn
        val enhanced = enhance(base, min(w, 1000))
        if (base !== artIn && enhanced !== base) base.recycle()
        return Prepared(enhanced, makeBlur(enhanced, w, h), enhanced !== artIn)
    }

    /** Single-call version: the home screen wallpaper. */
    fun build(context: Context, artIn: Bitmap, title: String, artist: String): Bitmap {
        val p = prepare(context, artIn)
        try {
            return buildHome(context, p, title, artist)
        } finally {
            p.recycle()
        }
    }

    fun buildHome(
        context: Context, p: Prepared, title: String, artist: String,
        effect: Int = Prefs.effect(context)
    ): Bitmap {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        when (effect) {
            EFFECT_BLUR -> {
                drawBackground(canvas, p, w, h)
                // album art in the middle, with soft edges that melt into the blur
                val size = w * 0.86f
                val left = (w - size) / 2f
                val top = h * 0.29f
                drawFeatheredArt(canvas, p.art, RectF(left, top, left + size, top + size), size * 0.07f)
            }

            EFFECT_SQUARE -> {
                drawBackground(canvas, p, w, h)
                val size = w * 0.78f
                val left = (w - size) / 2f
                val top = h * 0.29f
                drawRoundedArt(canvas, p.art, RectF(left, top, left + size, top + size), w * 0.04f)
            }

            EFFECT_COVER_CARD -> {
                drawBackground(canvas, p, w, h)
                drawCard(canvas, p.art, title, artist, w, h, false)
            }

            EFFECT_GLASS_CARD -> {
                drawBackground(canvas, p, w, h)
                drawCard(canvas, p.art, title, artist, w, h, true)
            }

            EFFECT_CD -> {
                drawBackground(canvas, p, w, h)
                drawCd(canvas, p, w, h)
            }

            EFFECT_ZOOM -> {
                val size = w * 0.78f
                val left = (w - size) / 2f
                val top = h * 0.29f
                val zoomBg = makeZoomBg(p.art, w, h, top + size / 2f)
                try {
                    canvas.drawBitmap(zoomBg, null, Rect(0, 0, w, h), smoothPaint())
                    canvas.drawColor(Color.argb(ZOOM_DARKEN, 0, 0, 0))
                } finally {
                    zoomBg.recycle()
                }
                drawRoundedArt(canvas, p.art, RectF(left, top, left + size, top + size), w * 0.04f)
            }

            else -> drawDefault(context, canvas, p.art, title, artist, w, h)
        }
        return out
    }

    /** Lock screen: your chosen lock effect. The default is the smooth blur with a big square cover. */
    fun buildLock(context: Context, p: Prepared, title: String, artist: String): Bitmap {
        val choice = Prefs.lockEffect(context)
        if (choice != 0) {
            // lock chips: 1-5 same as home, 6 = Classic (Default look), 7 = Zoom Blur
            val effect = when (choice) {
                6 -> EFFECT_DEFAULT
                7 -> EFFECT_ZOOM
                else -> choice
            }
            return buildHome(context, p, title, artist, effect)
        }

        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        drawBackground(canvas, p, w, h)

        val size = w * 0.85f
        val left = (w - size) / 2f
        val top = h * 0.25f
        drawRoundedArt(canvas, p.art, RectF(left, top, left + size, top + size), w * 0.025f)
        return out
    }

    // ---------------------------------------------------------------- default (your original look)

    private fun drawDefault(
        context: Context, canvas: Canvas, art: Bitmap,
        title: String, artist: String, w: Int, h: Int
    ) {
        val style = Prefs.style(context)
        val showText = Prefs.showText(context)
        val auto = Prefs.autoColors(context)
        val paint = smoothPaint()
        val full = RectF(0f, 0f, w.toFloat(), h.toFloat())

        var textColor = Color.WHITE
        var drawArt = true

        when (style) {
            STYLE_SOLID, STYLE_GRADIENT -> {
                val base = if (auto) dominantColor(art) else 0xFF16161C.toInt()
                val lum: Double
                if (style == STYLE_SOLID) {
                    canvas.drawColor(base)
                    lum = luminance(base)
                } else {
                    val p = Paint()
                    p.shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(), base, darken(base, 0.35f), Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(full, p)
                    lum = luminance(darken(base, 0.65f))
                }
                if (auto && lum > 0.6) textColor = Color.BLACK
            }

            STYLE_ART -> {
                drawCenterCrop(canvas, art, full, paint)
                drawArt = false
                if (showText) {
                    val scrim = Paint()
                    scrim.shader = LinearGradient(
                        0f, h * 0.60f, 0f, h.toFloat(), Color.TRANSPARENT,
                        Color.argb(210, 0, 0, 0), Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, h * 0.60f, w.toFloat(), h.toFloat(), scrim)
                }
            }

            else -> {
                val tiny = Bitmap.createScaledBitmap(art, 16, 16, true)
                canvas.drawBitmap(tiny, null, Rect(0, 0, w, h), paint)
                if (tiny !== art) tiny.recycle()
                canvas.drawColor(Color.argb(DEFAULT_DARKEN, 0, 0, 0))
            }
        }

        val size = (w * 0.78f).toInt()
        val left = (w - size) / 2f
        val top = h * 0.30f
        val rect = RectF(left, top, left + size, top + size)

        if (drawArt) {
            canvas.save()
            val clip = Path().apply {
                addRoundRect(rect, w * 0.04f, w * 0.04f, Path.Direction.CW)
            }
            canvas.clipPath(clip)
            canvas.drawBitmap(art, null, rect, paint)
            canvas.restore()
        }

        if (showText) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = w * 0.055f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val artistPaint = TextPaint(titlePaint).apply {
                textSize = w * 0.04f
                typeface = Typeface.DEFAULT
                alpha = 200
            }

            val maxWidth = size.toFloat()
            val cx = w / 2f
            val titleY = if (drawArt) rect.bottom + w * 0.1f else h * 0.86f

            canvas.drawText(
                TextUtils.ellipsize(title, titlePaint, maxWidth, TextUtils.TruncateAt.END).toString(),
                cx, titleY, titlePaint
            )
            canvas.drawText(
                TextUtils.ellipsize(artist, artistPaint, maxWidth, TextUtils.TruncateAt.END).toString(),
                cx, titleY + w * 0.07f, artistPaint
            )
        }
    }

    // ---------------------------------------------------------------- cards

    private fun drawCard(
        canvas: Canvas, art: Bitmap, title: String, artist: String,
        w: Int, h: Int, glass: Boolean
    ) {
        val cw = w * 0.78f
        val left = (w - cw) / 2f
        val top = h * 0.29f
        val ch = h * 0.43f
        val card = RectF(left, top, left + cw, top + ch)
        val radius = cw * 0.07f
        val pad = cw * 0.06f
        val path = Path().apply { addRoundRect(card, radius, radius, Path.Direction.CW) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (glass) {
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                0f, top, 0f, top + ch,
                Color.argb(90, 255, 255, 255), Color.argb(40, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)
            paint.shader = null

            // subtle grain
            canvas.save()
            canvas.clipPath(path)
            val gp = Paint(Paint.ANTI_ALIAS_FLAG)
            gp.strokeCap = Paint.Cap.ROUND
            gp.strokeWidth = max(1.5f, w * 0.0018f)
            val rnd = Random(11)
            val count = (cw * ch / 1400f).toInt()
            for (i in 0 until count) {
                val x = left + rnd.nextFloat() * cw
                val y = top + rnd.nextFloat() * ch
                val a = 18 + rnd.nextInt(34)
                gp.color = if (rnd.nextBoolean()) Color.argb(a, 255, 255, 255) else Color.argb(a, 0, 0, 0)
                canvas.drawPoint(x, y, gp)
            }
            canvas.restore()

            // thin light border
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = max(2f, w * 0.003f)
            paint.color = Color.argb(125, 255, 255, 255)
            canvas.drawPath(path, paint)
        } else {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(205, 224, 224, 229)
            canvas.drawPath(path, paint)
        }

        val textH = cw * 0.24f
        val artSize = min(cw - 2f * pad, ch - pad - textH)
        val artLeft = left + (cw - artSize) / 2f
        val artTop = top + pad
        val artRect = RectF(artLeft, artTop, artLeft + artSize, artTop + artSize)
        drawRoundedArt(canvas, art, artRect, cw * 0.045f)

        val titleColor = if (glass) Color.WHITE else 0xFF1C1C21.toInt()
        val artistColor = if (glass) Color.argb(190, 255, 255, 255) else 0xFF5B5B63.toInt()
        val maxW = cw - 2f * pad
        val textLeft = left + pad

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titleColor
            textSize = cw * 0.062f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = artistColor
            textSize = cw * 0.045f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.LEFT
        }
        val titleY = artRect.bottom + titlePaint.textSize * 1.35f
        val artistY = titleY + artistPaint.textSize * 1.45f

        canvas.drawText(
            TextUtils.ellipsize(title, titlePaint, maxW, TextUtils.TruncateAt.END).toString(),
            textLeft, titleY, titlePaint
        )
        canvas.drawText(
            TextUtils.ellipsize(artist, artistPaint, maxW, TextUtils.TruncateAt.END).toString(),
            textLeft, artistY, artistPaint
        )
    }

    // ---------------------------------------------------------------- spinning CD (static, tilted)

    private fun drawCd(canvas: Canvas, p: Prepared, w: Int, h: Int) {
        val d = w * 0.52f
        val r = d / 2f
        val cx = w / 2f
        val cy = h * 0.29f + r
        val artR = r * 0.55f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        canvas.save()
        canvas.rotate(-14f, cx, cy)

        // black disc
        paint.style = Paint.Style.FILL
        paint.color = 0xFF0A0A0C.toInt()
        canvas.drawCircle(cx, cy, r, paint)

        // grooves
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, w * 0.0012f)
        paint.color = Color.argb(26, 255, 255, 255)
        for (k in 0..5) canvas.drawCircle(cx, cy, r * (0.64f + 0.055f * k), paint)

        // vinyl sheen
        paint.style = Paint.Style.FILL
        paint.shader = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.argb(0, 255, 255, 255), Color.argb(48, 255, 255, 255),
                Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255),
                Color.argb(48, 255, 255, 255), Color.argb(0, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.12f, 0.25f, 0.5f, 0.62f, 0.75f, 1f)
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // album art in a circle
        canvas.save()
        val circle = Path().apply { addCircle(cx, cy, artR, Path.Direction.CW) }
        canvas.clipPath(circle)
        drawCenterCrop(canvas, p.art, RectF(cx - artR, cy - artR, cx + artR, cy + artR), smoothPaint())
        canvas.restore()

        // thin white ring around the art
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(3f, w * 0.005f)
        paint.color = Color.argb(230, 255, 255, 255)
        canvas.drawCircle(cx, cy, artR, paint)

        canvas.restore()

        // small hole in the middle (the blurred background shows through)
        val holeR = r * 0.07f
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(cx, cy, holeR, Path.Direction.CW) })
        drawBackground(canvas, p, w, h)
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.argb(200, 0, 0, 0)
        canvas.drawCircle(cx, cy, holeR, paint)
    }

    // ---------------------------------------------------------------- zoom blur (separate option)

    /**
     * Zoom blur: the cover (cropped to the screen) is drawn several times, each copy a bit
     * bigger around the center, and the copies are averaged. Detail gets smeared outward in
     * straight lines from the middle. Built at 1/3 size for speed, then enlarged.
     */
    private fun makeZoomBg(art: Bitmap, w: Int, h: Int, centerY: Float): Bitmap {
        val bw = max(w / 3, 90)
        val bh = max(h / 3, 180)

        val base = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        drawCenterCrop(Canvas(base), art, RectF(0f, 0f, bw.toFloat(), bh.toFloat()), smoothPaint())

        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val px = bw / 2f
        val py = centerY * bh / h
        val p = Paint(Paint.FILTER_BITMAP_FLAG)

        for (i in 0..ZOOM_STEPS) {
            p.alpha = 255 / (i + 1)
            val s = 1f + i * ZOOM_STEP
            c.save()
            c.scale(s, s, px, py)
            c.drawBitmap(base, 0f, 0f, p)
            c.restore()
        }
        base.recycle()

        // tiny blur to smooth the steps between the copies
        StackBlur.blur(out, 2)
        return out
    }

    // ---------------------------------------------------------------- helpers

    /** Smooth blurred background: the art cropped to the screen, blurred, with a light dark layer. */
    private fun drawBackground(canvas: Canvas, p: Prepared, w: Int, h: Int) {
        canvas.drawBitmap(p.blur, null, Rect(0, 0, w, h), smoothPaint())
        canvas.drawColor(Color.argb(BLUR_DARKEN, 0, 0, 0))
    }

    private fun makeBlur(art: Bitmap, w: Int, h: Int): Bitmap {
        val bw = max(w / 4, 48)
        val bh = max(h / 4, 96)
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        drawCenterCrop(Canvas(out), art, RectF(0f, 0f, bw.toFloat(), bh.toFloat()), smoothPaint())
        StackBlur.blur(out, BLUR_RADIUS)
        return out
    }

    /** Draws the art with soft, faded edges so it blends into the blurred background. */
    private fun drawFeatheredArt(canvas: Canvas, art: Bitmap, rect: RectF, feather: Float) {
        val sw = rect.width().toInt()
        val sh = rect.height().toInt()
        val layer = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)
        drawCenterCrop(lc, art, RectF(0f, 0f, sw.toFloat(), sh.toFloat()), smoothPaint())

        val mask = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val mp = Paint(Paint.ANTI_ALIAS_FLAG)
        mp.color = Color.WHITE
        mp.maskFilter = BlurMaskFilter(feather, BlurMaskFilter.Blur.NORMAL)
        val inset = feather * 1.2f
        Canvas(mask).drawRoundRect(
            RectF(inset, inset, sw - inset, sh - inset), feather, feather, mp
        )

        val xp = Paint()
        xp.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        lc.drawBitmap(mask, 0f, 0f, xp)

        canvas.drawBitmap(layer, rect.left, rect.top, smoothPaint())
        layer.recycle()
        mask.recycle()
    }

    private fun drawRoundedArt(c: Canvas, art: Bitmap, rect: RectF, radius: Float) {
        c.save()
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        c.clipPath(clip)
        drawCenterCrop(c, art, rect, smoothPaint())
        c.restore()
    }

    /** Upscales small art smoothly, then sharpens it and adds a little color and contrast. */
    private fun enhance(src: Bitmap, target: Int): Bitmap {
        var cur = src
        var made = false
        try {
            while (cur.width < target && cur.height < target) {
                val nw = minOf(cur.width * 2, target)
                val nh = minOf(cur.height * 2, target)
                val next = Bitmap.createScaledBitmap(cur, nw, nh, true)
                if (made) cur.recycle()
                cur = next
                made = true
            }

            val boosted = Bitmap.createBitmap(cur.width, cur.height, Bitmap.Config.ARGB_8888)
            val cm = ColorMatrix().apply { setSaturation(1.12f) }
            val c = 1.06f
            val t = (-0.5f * c + 0.5f) * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            p.colorFilter = ColorMatrixColorFilter(cm)
            Canvas(boosted).drawBitmap(cur, 0f, 0f, p)
            if (made) cur.recycle()

            return if (made) sharpen(boosted, 0.6f) else boosted
        } catch (e: Throwable) {
            return src.copy(Bitmap.Config.ARGB_8888, false) ?: src
        }
    }

    private fun sharpen(b: Bitmap, amount: Float): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val cc = px[i]
                val l = px[i - 1]
                val r = px[i + 1]
                val u = px[i - w]
                val d = px[i + w]
                var res = 0xFF shl 24
                var shift = 16
                while (shift >= 0) {
                    val cv = (cc shr shift) and 0xFF
                    val sum = ((l shr shift) and 0xFF) + ((r shr shift) and 0xFF) +
                            ((u shr shift) and 0xFF) + ((d shr shift) and 0xFF)
                    var v = (cv + amount * (4 * cv - sum)).toInt()
                    if (v < 0) v = 0
                    if (v > 255) v = 255
                    res = res or (v shl shift)
                    shift -= 8
                }
                out[i] = res
            }
        }
        b.recycle()
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }

    private fun drawCenterCrop(c: Canvas, src: Bitmap, dst: RectF, paint: Paint) {
        val sw = src.width.toFloat()
        val sh = src.height.toFloat()
        val scale = max(dst.width() / sw, dst.height() / sh)
        val cw = dst.width() / scale
        val ch = dst.height() / scale
        val sx = (sw - cw) / 2f
        val sy = (sh - ch) / 2f
        c.drawBitmap(src, Rect(sx.toInt(), sy.toInt(), (sx + cw).toInt(), (sy + ch).toInt()), dst, paint)
    }

    private fun dominantColor(art: Bitmap): Int {
        val s = Bitmap.createScaledBitmap(art, 24, 24, true)
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var total = 0.0
        val hsv = FloatArray(3)
        for (y in 0 until 24) {
            for (x in 0 until 24) {
                val px = s.getPixel(x, y)
                Color.colorToHSV(px, hsv)
                val wt = 0.05 + hsv[1] * hsv[2]
                r += Color.red(px) * wt
                g += Color.green(px) * wt
                b += Color.blue(px) * wt
                total += wt
            }
        }
        if (s !== art) s.recycle()
        return Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt())
    }

    private fun darken(color: Int, f: Float) = Color.rgb(
        (Color.red(color) * f).toInt(),
        (Color.green(color) * f).toInt(),
        (Color.blue(color) * f).toInt()
    )

    private fun luminance(color: Int): Double =
        (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
}