package com.example.wavewall

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.chip.ChipGroup

class PreviewActivity : AppCompatActivity() {

    private lateinit var iv: ImageView
    private lateinit var spStyle: Spinner
    private lateinit var swText: CompoundButton
    private lateinit var swAuto: CompoundButton
    private lateinit var tvDefaultHint: TextView
    private lateinit var llHomeEffects: View
    private lateinit var llLockEffects: View

    private var shown: Bitmap? = null
    private var lockView = false

    // home chip id -> effect number (same order as WallpaperMaker.EFFECT_*)
    private val effectIds = listOf(
        R.id.chipDefault, R.id.chipBlur, R.id.chipSquare,
        R.id.chipCover, R.id.chipGlass, R.id.chipCd, R.id.chipZoom
    )

    // lock chip id -> lock effect number (0 = Lock look, 1-5 = same effects, 6 = Classic, 7 = Zoom Blur)
    private val lockEffectIds = listOf(
        R.id.chipLockLook, R.id.chipLBlur, R.id.chipLSquare,
        R.id.chipLCover, R.id.chipLGlass, R.id.chipLCd, R.id.chipLClassic, R.id.chipLZoom
    )

    private val askPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) save() else toast("Storage permission denied")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_preview)

        iv = findViewById(R.id.ivPreview)
        spStyle = findViewById(R.id.spStyle)
        swText = findViewById(R.id.swText)
        swAuto = findViewById(R.id.swAuto)
        tvDefaultHint = findViewById(R.id.tvDefaultHint)
        llHomeEffects = findViewById(R.id.llHomeEffects)
        llLockEffects = findViewById(R.id.llLockEffects)
        val cgScreen = findViewById<ChipGroup>(R.id.cgScreen)
        val cgEffect = findViewById<ChipGroup>(R.id.cgEffect)
        val cgLockEffect = findViewById<ChipGroup>(R.id.cgLockEffect)

        // Home / Lock preview switch
        cgScreen.setOnCheckedStateChangeListener { _, ids ->
            lockView = ids.firstOrNull() == R.id.chipLockView
            updateOptionsVisibility()
            refresh()
        }

        // Home effect chips
        cgEffect.check(effectIds[Prefs.effect(this).coerceIn(0, effectIds.size - 1)])
        cgEffect.setOnCheckedStateChangeListener { _, ids ->
            val idx = effectIds.indexOf(ids.firstOrNull())
            if (idx >= 0 && idx != Prefs.effect(this)) {
                Prefs.setEffect(this, idx)
                updateOptionsVisibility()
                refresh()
            }
        }

        // Lock effect chips
        cgLockEffect.check(lockEffectIds[Prefs.lockEffect(this).coerceIn(0, lockEffectIds.size - 1)])
        cgLockEffect.setOnCheckedStateChangeListener { _, ids ->
            val idx = lockEffectIds.indexOf(ids.firstOrNull())
            if (idx >= 0 && idx != Prefs.lockEffect(this)) {
                Prefs.setLockEffect(this, idx)
                updateOptionsVisibility()
                refresh()
            }
        }

        spStyle.adapter = whiteAdapter(
            this,
            listOf("Blurred background (default)", "Solid color", "Gradient", "Art only")
        )
        spStyle.setSelection(Prefs.style(this))
        spStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos != Prefs.style(this@PreviewActivity)) {
                    Prefs.setStyle(this@PreviewActivity, pos)
                    refresh()
                }
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        swText.isChecked = Prefs.showText(this)
        swText.setOnCheckedChangeListener { _, on ->
            Prefs.setShowText(this, on)
            refresh()
        }

        swAuto.isChecked = Prefs.autoColors(this)
        swAuto.setOnCheckedChangeListener { _, on ->
            Prefs.setAutoColors(this, on)
            refresh()
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }

        updateOptionsVisibility()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        WallpaperController.resetState()
        WallpaperController.update(this)
    }

    /** Shows the effect row for the screen being previewed. Style options only apply to the Default/Classic look. */
    private fun updateOptionsVisibility() {
        llHomeEffects.visibility = if (lockView) View.GONE else View.VISIBLE
        llLockEffects.visibility = if (lockView) View.VISIBLE else View.GONE

        val showDefaultOptions =
            if (lockView) Prefs.lockEffect(this) == 6
            else Prefs.effect(this) == WallpaperMaker.EFFECT_DEFAULT
        val vis = if (showDefaultOptions) View.VISIBLE else View.GONE
        tvDefaultHint.visibility = vis
        spStyle.visibility = vis
        swText.visibility = vis
        swAuto.visibility = vis
    }

    private fun refresh() {
        val art = NowPlaying.art ?: sampleArt()
        val title = NowPlaying.title ?: "Sample song"
        val artist = NowPlaying.artist ?: "Sample artist"

        val prepared = WallpaperMaker.prepare(this, art)
        val bmp = try {
            if (lockView) WallpaperMaker.buildLock(this, prepared, title, artist)
            else WallpaperMaker.buildHome(this, prepared, title, artist)
        } finally {
            prepared.recycle()
        }

        val old = shown
        iv.setImageBitmap(bmp)
        shown = bmp
        if (old != null && !old.isRecycled) old.recycle()
    }

    private fun sampleArt(): Bitmap {
        val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val p = Paint()
        p.shader = LinearGradient(
            0f, 0f, 600f, 600f, 0xFFFF7043.toInt(), 0xFF5C6BC0.toInt(), Shader.TileMode.CLAMP
        )
        Canvas(b).drawRect(0f, 0f, 600f, 600f, p)
        return b
    }

    private fun save() {
        val bmp = shown ?: return
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            askPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        Thread {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "WaveWall_${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= 29) {
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            Environment.DIRECTORY_PICTURES + "/WaveWall"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri == null) {
                    runOnUiThread { toast("Save failed") }
                    return@Thread
                }
                contentResolver.openOutputStream(uri)?.use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                }
                runOnUiThread { toast("Saved to Pictures/WaveWall") }
            } catch (e: Throwable) {
                runOnUiThread { toast("Save failed: ${e.message}") }
            }
        }.start()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}