package com.capy.launcher

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.movtery.zalithlauncher.R

private val VIDEOS = intArrayOf(R.raw.capy_load1, R.raw.capy_load2, R.raw.capy_load3, R.raw.capy_load4)

/** Her acilista bir oncekinden farkli, rastgele bir video secer. */
private fun nextVideo(ctx: Context): Int {
    val sp = ctx.getSharedPreferences("capy_loading", Context.MODE_PRIVATE)
    val last = sp.getInt("last", -1)
    val index = VIDEOS.indices.filter { it != last }.random()
    sp.edit().putInt("last", index).apply()
    return VIDEOS[index]
}

/** Sessiz, donen, ekrani dolduran yukleme videosu. */
@Composable
fun CapyLoadingVideo(modifier: Modifier) {
    val ctx = LocalContext.current
    val video = remember { nextVideo(ctx) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply { surfaceTextureListener = VideoPlayer(this, video) }
        }
    )
}

private class VideoPlayer(private val view: TextureView, private val video: Int) : TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        try {
            val target = Surface(texture)
            surface = target
            player = MediaPlayer().apply {
                view.resources.openRawResourceFd(video).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setSurface(target)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h -> crop(w, h) }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        } catch (e: Exception) {
            release()
        }
    }

    /** Goruntuyu bozmadan ekrani dolduracak sekilde kirpar. */
    private fun crop(w: Int, h: Int) {
        val vw = view.width.toFloat()
        val vh = view.height.toFloat()
        if (w <= 0 || h <= 0 || vw <= 0f || vh <= 0f) return
        val scale = maxOf(vw / w, vh / h)
        view.setTransform(Matrix().apply { setScale(w * scale / vw, h * scale / vh, vw / 2f, vh / 2f) })
    }

    private fun release() {
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        player?.let { crop(it.videoWidth, it.videoHeight) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
}
