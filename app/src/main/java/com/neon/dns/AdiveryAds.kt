package com.neon.dns

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.adivery.sdk.Adivery
import com.adivery.sdk.AdiveryAdListener
import com.adivery.sdk.AdiveryNativeAdView

object AdiveryAds {
    const val APP_ID = "896e0e81-034a-4fde-a7dc-0ec6c5188aa0"
    const val ENTRY_PLACEMENT = "8cd2e682-3b88-4406-ae35-1da0e6c411e1"
    const val CONNECT_PLACEMENT = "b4b65a71-d21b-4a4a-b0b4-9ec905f4be19"
    private const val TAG = "PingoDNS-Adivery"
    private const val LOAD_TIMEOUT_MS = 7000L
    private val handler = Handler(Looper.getMainLooper())
    private var configured = false
    private var overlay: FrameLayout? = null
    private var nativeView: AdiveryNativeAdView? = null
    private var activeActivity: Activity? = null
    private var completion: (() -> Unit)? = null
    private var waitingForReturn = false
    private var pausedAfterClick = false
    private var completed = false
    private var timeout: Runnable? = null

    @Synchronized
    fun configure(application: android.app.Application) {
        if (configured) return
        try {
            Adivery.configure(application, APP_ID)
            configured = true
        } catch (e: Exception) {
            Log.e(TAG, "Adivery initialization failed", e)
        }
    }

    fun show(activity: Activity, placementId: String, onFinished: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) {
            onFinished()
            return
        }
        runOnMain {
            if (activity.isFinishing || activity.isDestroyed) {
                onFinished()
                return@runOnMain
            }
            dismiss(false)
            completion = onFinished
            activeActivity = activity
            waitingForReturn = false
            pausedAfterClick = false
            completed = false

            try {
                val root = FrameLayout(activity).apply {
                    setBackgroundColor(Color.parseColor("#E6040812"))
                    isClickable = true
                    isFocusable = true
                }
                val ad = AdiveryNativeAdView(activity).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    ).also { it.setMargins(dp(activity, 12), dp(activity, 64), dp(activity, 12), dp(activity, 24)) }
                    setPlacementId(placementId)
                    val layoutId = activity.resources.getIdentifier(
                        "adivery_fullscreen_native", "layout", activity.packageName
                    )
                    if (layoutId == 0) throw IllegalStateException("Adivery native layout not found")
                    setNativeAdLayout(layoutId)
                }
                val close = TextView(activity).apply {
                    text = "✕"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.TRANSPARENT)
                    contentDescription = "بستن تبلیغ"
                    layoutParams = FrameLayout.LayoutParams(dp(activity, 48), dp(activity, 48), Gravity.TOP or Gravity.END)
                        .also { it.setMargins(dp(activity, 12), dp(activity, 20), dp(activity, 12), dp(activity, 12)) }
                    setOnClickListener {
                        // Close only. The ad's own CTA remains the only way to open the advertiser.
                        dismiss(true)
                    }
                }

                ad.setListener(object : AdiveryAdListener() {
                    override fun onAdLoaded() {
                        if (overlay !== root) return
                        cancelTimeout()
                        root.visibility = View.VISIBLE
                    }

                    override fun onAdShown() {
                        Log.d(TAG, "Adivery ad shown: $placementId")
                    }

                    override fun onAdClicked() {
                        if (overlay === root) waitingForReturn = true
                    }

                    override fun onError(reason: String) {
                        Log.w(TAG, "Adivery ad error: $reason")
                        if (overlay === root) dismiss(true)
                    }
                })

                root.visibility = View.INVISIBLE
                root.addView(ad)
                root.addView(close)
                activity.addContentView(root, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
                overlay = root
                nativeView = ad

                timeout = Runnable {
                    if (overlay === root && root.visibility != View.VISIBLE) {
                        Log.w(TAG, "Adivery load timeout: $placementId")
                        dismiss(true)
                    }
                }.also { handler.postDelayed(it, LOAD_TIMEOUT_MS) }
                ad.post { if (overlay === root) ad.loadAd() }
            } catch (e: Exception) {
                Log.e(TAG, "Unable to show Adivery ad", e)
                dismiss(true)
            }
        }
    }

    fun onPause() {
        if (waitingForReturn && overlay != null) pausedAfterClick = true
    }

    fun onResume() {
        if (waitingForReturn && pausedAfterClick && overlay != null) {
            waitingForReturn = false
            pausedAfterClick = false
            dismiss(true)
        }
    }

    fun destroy() {
        dismiss(false)
    }

    private fun dismiss(finish: Boolean) {
        cancelTimeout()
        val old = overlay
        overlay = null
        nativeView = null
        activeActivity = null
        waitingForReturn = false
        pausedAfterClick = false
        old?.let {
            try { (it.parent as? ViewGroup)?.removeView(it) } catch (_: Exception) { }
        }
        if (finish && !completed) {
            completed = true
            val callback = completion
            completion = null
            callback?.invoke()
        } else if (!finish) {
            completion = null
            completed = true
        }
    }

    private fun cancelTimeout() {
        timeout?.let { handler.removeCallbacks(it) }
        timeout = null
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else handler.post(block)
    }
}
