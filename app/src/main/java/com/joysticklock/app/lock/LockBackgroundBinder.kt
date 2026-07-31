package com.joysticklock.app.lock

import android.content.Context
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.joysticklock.app.R
import com.joysticklock.app.input.AppearancePreferences
import java.util.WeakHashMap

/**
 * Binds static, animated (GIF/WebP), or looping video backgrounds onto a lock overlay.
 */
object LockBackgroundBinder {

    private data class VideoSession(
        val player: MediaPlayer,
        val listener: TextureView.SurfaceTextureListener,
    )

    private val sessions = WeakHashMap<View, VideoSession>()

    fun bind(root: View, context: Context, slot: AppearancePreferences.ScreenSlot) {
        release(root)
        val image = root.findViewById<ImageView>(R.id.lockWallpaper)
        val video = root.findViewById<TextureView>(R.id.lockVideo)

        when (AppearancePreferences.getBackgroundMode(context)) {
            AppearancePreferences.BackgroundMode.WALLPAPER -> {
                showImage(image, video)
                LockStyleApplier.applyStaticWallpaper(image, context)
            }
            AppearancePreferences.BackgroundMode.SOLID -> {
                showImage(image, video)
                image.setImageDrawable(ColorDrawable(AppearancePreferences.getSolidColor(context)))
            }
            AppearancePreferences.BackgroundMode.CUSTOM -> {
                val uri = AppearancePreferences.imageUriFor(context, slot)
                if (uri == null) {
                    showImage(image, video)
                    LockStyleApplier.applyStaticWallpaper(image, context)
                    return
                }
                val mime = context.contentResolver.getType(uri).orEmpty()
                if (mime.startsWith("video/")) {
                    showVideo(image, video)
                    startVideo(root, video, context, uri)
                } else {
                    showImage(image, video)
                    loadImageOrAnimation(image, context, uri)
                }
            }
        }
    }

    fun release(root: View) {
        sessions.remove(root)?.let { session ->
            try {
                session.player.stop()
            } catch (_: Throwable) {
            }
            try {
                session.player.release()
            } catch (_: Throwable) {
            }
        }
        root.findViewById<TextureView>(R.id.lockVideo)?.surfaceTextureListener = null
    }

    private fun showImage(image: ImageView, video: TextureView) {
        image.visibility = View.VISIBLE
        video.visibility = View.GONE
    }

    private fun showVideo(image: ImageView, video: TextureView) {
        image.visibility = View.GONE
        video.visibility = View.VISIBLE
    }

    private fun loadImageOrAnimation(image: ImageView, context: Context, uri: Uri) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                val drawable = android.graphics.ImageDecoder.decodeDrawable(source)
                image.setImageDrawable(drawable)
                image.scaleType = ImageView.ScaleType.CENTER_CROP
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.start()
                }
            } else {
                image.setImageURI(uri)
                image.scaleType = ImageView.ScaleType.CENTER_CROP
            }
        } catch (_: Throwable) {
            image.setImageDrawable(
                ColorDrawable(ContextCompat.getColor(context, R.color.background)),
            )
        }
    }

    private fun startVideo(
        root: View,
        textureView: TextureView,
        context: Context,
        uri: Uri,
    ) {
        val player = MediaPlayer()
        val listener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                try {
                    player.setSurface(Surface(surface))
                    if (!player.isPlaying) {
                        player.start()
                    }
                } catch (_: Throwable) {
                }
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                try {
                    player.setSurface(null)
                } catch (_: Throwable) {
                }
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        textureView.surfaceTextureListener = listener
        sessions[root] = VideoSession(player, listener)

        try {
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.setDataSource(context, uri)
            player.setOnVideoSizeChangedListener { _, vw, vh ->
                fitVideo(textureView, vw, vh)
            }
            player.setOnPreparedListener { mp ->
                fitVideo(textureView, mp.videoWidth, mp.videoHeight)
                if (textureView.isAvailable) {
                    mp.setSurface(Surface(textureView.surfaceTexture))
                }
                mp.start()
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            release(root)
            showImage(
                root.findViewById(R.id.lockWallpaper),
                textureView,
            )
            LockStyleApplier.applyStaticWallpaper(
                root.findViewById(R.id.lockWallpaper),
                context,
            )
        }
    }

    private fun fitVideo(textureView: TextureView, videoWidth: Int, videoHeight: Int) {
        if (videoWidth <= 0 || videoHeight <= 0) return
        val viewWidth = textureView.width.toFloat().takeIf { it > 0 } ?: return
        val viewHeight = textureView.height.toFloat().takeIf { it > 0 } ?: return
        val scale = maxOf(viewWidth / videoWidth, viewHeight / videoHeight)
        val scaledW = videoWidth * scale
        val scaledH = videoHeight * scale
        val matrix = android.graphics.Matrix()
        matrix.setScale(scaledW / viewWidth, scaledH / viewHeight)
        matrix.postTranslate((viewWidth - scaledW) / 2f, (viewHeight - scaledH) / 2f)
        textureView.setTransform(matrix)
    }
}
