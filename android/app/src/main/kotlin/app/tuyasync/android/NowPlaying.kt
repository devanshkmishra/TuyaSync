package app.tuyasync.android

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import app.tuyasync.core.ArtPalette

/**
 * Android only lets an app read other apps' media sessions while it holds notification access; this service is that
 * grant. TuyaSync reads no notifications.
 */
class MediaListener : NotificationListenerService()

/** Follows what the phone is playing (title, artist, artwork) and publishes it to [Live.nowPlaying]. */
class NowPlayingWatcher(private val context: Context) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var holders = 0
    private var listening = false
    private var controllers: List<MediaController> = emptyList()

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { list -> track(list.orEmpty()) }

    fun hasAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** The settings screen where the user grants access, straight to TuyaSync's switch where Android allows it. */
    fun accessIntent(): android.content.Intent =
        if (Build.VERSION.SDK_INT >= 30) {
            android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else {
            android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }

    fun fallbackAccessIntent() = android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun acquire() = main.post {
        holders++
        if (!listening) begin()
    }

    fun release() = main.post {
        holders = (holders - 1).coerceAtLeast(0)
        if (holders == 0) end()
    }

    /** Try again after the user comes back from the access screen. */
    fun recheck() = main.post { if (holders > 0 && !listening) begin() }

    private fun begin() {
        if (!hasAccess()) return
        try {
            sessions.addOnActiveSessionsChangedListener(changed, component, main)
            listening = true
            track(sessions.getActiveSessions(component))
        } catch (_: SecurityException) {
            listening = false
        }
    }

    private fun end() {
        if (listening) runCatching { sessions.removeOnActiveSessionsChangedListener(changed) }
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = emptyList()
        listening = false
    }

    private fun track(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = list
        list.forEach { it.registerCallback(callback, main) }
        refresh()
    }

    private fun refresh() {
        val controller = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: controllers.firstOrNull()
        if (controller == null) {
            Live.nowPlaying.value = null
            return
        }
        val md = controller.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        val key = "${controller.packageName}\u0000$title\u0000$artist"
        val previous = Live.nowPlaying.value
        if (previous != null && previous.key == key && previous.art != null) {
            if (previous.playing != playing) Live.nowPlaying.value = previous.copy(playing = playing)
            return
        }
        val art = md?.let { artwork(it) }
        Live.nowPlaying.value = NowPlaying(key, title, artist, playing, art, art?.let(::palette) ?: emptyList())
    }

    private fun artwork(md: MediaMetadata): Bitmap? {
        val bitmap = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                .firstNotNullOfOrNull { md.getString(it) }?.let(::load)
            ?: return null
        val soft = if (Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        // Keep a small copy for the app; the session's own bitmap can be recycled by its owner.
        val side = 320
        return if (soft.width > side || soft.height > side) Bitmap.createScaledBitmap(soft, side, side * soft.height / soft.width.coerceAtLeast(1), true)
        else soft.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Only local artwork (content:// or file://); TuyaSync does not fetch from the internet for this. */
    private fun load(uri: String): Bitmap? = runCatching {
        val parsed = Uri.parse(uri)
        if (parsed.scheme !in setOf("content", "file", "android.resource")) return null
        context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    private fun palette(art: Bitmap): List<Triple<Int, Int, Int>> {
        val small = Bitmap.createScaledBitmap(art, 48, 48, true)
        val pixels = IntArray(48 * 48)
        small.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        return ArtPalette.extract(pixels.map { it and 0xFFFFFF }.toIntArray(), 3)
    }
}
