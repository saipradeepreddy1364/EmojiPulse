package com.emojipulse.app.emojipulse

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager

object EmojiOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: EmojiAnimationView? = null
    private var isAttached = false

    fun canDrawOverlays(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context.applicationContext)
        } else {
            true
        }
    }

    fun play(
        context: Context,
        emoji: String,
        style: String,
        intensity: String = "normal",
        sizeScale: String = "medium"
    ): Boolean {
        val appContext = context.applicationContext
        if (!canDrawOverlays(appContext)) return false

        mainHandler.post {
            try {
                if (!ensureAttached(appContext)) return@post
                overlayView?.spawn(emoji, style, intensity, sizeScale)
            } catch (_: Exception) {
                detachInternal()
            }
        }
        return true
    }

    fun release() {
        mainHandler.post { detachInternal() }
    }

    private fun ensureAttached(appContext: Context): Boolean {
        if (isAttached && overlayView != null) return true
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        windowManager = wm

        val view = EmojiAnimationView(appContext) {
            mainHandler.post { detachInternal() }
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        wm.addView(view, params)
        overlayView = view
        isAttached = true
        return true
    }

    private fun detachInternal() {
        val view = overlayView
        val wm = windowManager
        overlayView = null
        isAttached = false
        if (view != null && wm != null) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
                // Already detached
            }
        }
    }
}
