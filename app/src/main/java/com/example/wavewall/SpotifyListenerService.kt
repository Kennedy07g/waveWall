package com.example.wavewall

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL

class SpotifyListenerService : NotificationListenerService() {

    private val main = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null
    private var sessionManager: MediaSessionManager? = null
    private var receiverRegistered = false
    private var lastTriedArtUri: String? = null

    private val pushWallpaper = Runnable { WallpaperController.update(applicationContext) }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { attachToPlayer(it) }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = attachToPlayer(null)
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            if (intent.data?.schemeSpecificPart == controller?.packageName) {
                Log.d("WaveWall", "Player removed")
                attachToPlayer(null)
            }
        }
    }

    override fun onListenerConnected() {
        val sm = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
        sessionManager = sm
        val component = ComponentName(this, SpotifyListenerService::class.java)

        try {
            sm.removeOnActiveSessionsChangedListener(sessionsListener)
            sm.addOnActiveSessionsChangedListener(sessionsListener, component)
            attachToPlayer(sm.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.e("WaveWall", "No notification access", e)
        }

        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun onListenerDisconnected() {
        cleanup()
        try {
            requestRebind(ComponentName(this, SpotifyListenerService::class.java))
        } catch (e: Throwable) {
            Log.e("WaveWall", "Rebind failed", e)
        }
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        main.removeCallbacks(pushWallpaper)
        controller?.unregisterCallback(controllerCallback)
        controller = null
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Throwable) {
        }
        if (receiverRegistered) {
            try {
                unregisterReceiver(packageReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
    }

    private fun attachToPlayer(controllers: List<MediaController>?) {
        val old = controller
        val candidates = controllers?.filter { it.packageName != packageName } ?: emptyList()
        val picked = candidates.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: candidates.firstOrNull { it.packageName == old?.packageName }
            ?: candidates.firstOrNull()

        old?.unregisterCallback(controllerCallback)
        controller = picked
        picked?.registerCallback(controllerCallback)
        publish()
    }

    private fun publish() {
        val c = controller
        val meta = c?.metadata

        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val bmp = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        val songChanged = title != NowPlaying.title || artist != NowPlaying.artist

        NowPlaying.title = title
        NowPlaying.artist = artist
        NowPlaying.art = when {
            bmp != null -> bmp
            songChanged -> null
            else -> NowPlaying.art
        }
        NowPlaying.isPlaying = c?.playbackState?.state == PlaybackState.STATE_PLAYING

        if (bmp == null && NowPlaying.art == null && meta != null) {
            val uri = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            if (uri != null && uri != lastTriedArtUri) {
                lastTriedArtUri = uri
                fetchArt(uri, title, artist)
            }
        }

        Log.d(
            "WaveWall",
            "pkg=${c?.packageName} title=${NowPlaying.title} playing=${NowPlaying.isPlaying} art=${NowPlaying.art != null}"
        )
        main.post { NowPlaying.onChange?.invoke() }
        schedulePush()
    }

    private fun schedulePush() {
        main.removeCallbacks(pushWallpaper)
        main.postDelayed(pushWallpaper, if (NowPlaying.isPlaying) 150L else 1500L)
    }

    private fun fetchArt(uriStr: String, title: String?, artist: String?) {
        Thread {
            var bmp: Bitmap? = null
            try {
                val uri = Uri.parse(uriStr)
                bmp = if (uri.scheme == "http" || uri.scheme == "https") {
                    val conn = URL(uriStr).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.inputStream.use { BitmapFactory.decodeStream(it) }
                } else {
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }
            } catch (e: Throwable) {
                Log.e("WaveWall", "art fetch failed", e)
            }
            val result = bmp
            main.post {
                if (result != null && NowPlaying.title == title && NowPlaying.artist == artist) {
                    NowPlaying.art = result
                    NowPlaying.onChange?.invoke()
                    schedulePush()
                }
            }
        }.start()
    }
}