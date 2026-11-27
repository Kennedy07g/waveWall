package com.example.wavewall

import android.graphics.Bitmap

object NowPlaying {
    var title: String? = null
    var artist: String? = null
    var art: Bitmap? = null
    var isPlaying: Boolean = false
    var onChange: (() -> Unit)? = null
}