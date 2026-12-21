package com.neon.dns

import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
    private const val LOAD_TIMEOUT_MS = 3500L

    private val handler = Handler(Looper.getMainLooper())
    private var configured = false
    private var overlay: FrameLayout? = null
    private var nativeView: AdiveryNativeAdView? = null
    private var completion: (() -> Unit)? = null
    private var waitingForReturn = false
    private var pausedAfterClick = false
    private var xClickedForCurrentAd = false
    private var completed = false
    private var timeout: Runnable? = null

    @Synchronized
    fun configure(application: android.app.Application) {
        if (configured) return
        try {
            Adivery.configure(application, APP_ID)
            configured = true
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.e(TAG, "Adivery initialization failed", e)
            }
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
            waitingForReturn = false
            pausedAfterClick = false
            xClickedForCurrentAd = false
            completed = false

            try {
                val root = FrameLayout(activity).apply {
                    setBackgroundColor(Color.parseColor("#E6040812"))
                    isClickable = true
                    isFocusable = true
                    visibility = View.INVISIBLE
                }

                val closeBtn = TextView(activity).apply {
                    text = "✕"
                    setTextColor(Color.parseColor("#EF4444"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    gravity = Gravity.CENTER
                    contentDescription = "باز کردن تبلیغ و ادامه"
                    layoutParams = FrameLayout.LayoutParams(
                        dp(activity, 48),
                        dp(activity, 48),
                        Gravity.TOP or Gravity.LEFT
                    ).also {
                        it.setMargins(dp(activity, 16), dp(activity, 20), dp(activity, 16), dp(activity, 16))
                    }
                }

                val ad = AdiveryNativeAdView(activity).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    ).also {
                        it.setMargins(dp(activity, 12), dp(activity, 64), dp(activity, 12), dp(activity, 24))
                    }
                    setPlacementId(placementId)
                    val layoutId = activity.resources.getIdentifier(
                        "adivery_fullscreen_native", "layout", activity.packageName
                    )
                    if (layoutId == 0) throw IllegalStateException("Adivery native layout not found")
                    setNativeAdLayout(layoutId)
                }

                ad.setListener(object : AdiveryAdListener() {
                    override fun onAdLoaded() {
                        if (overlay !== root) return
                        cancelTimeout()
                        ad.findViewById<Button>(R.id.adivery_call_to_action)?.let { cta ->
                            if (cta.text.isNullOrBlank()) {
                                cta.text = "نصب / مشاهده"
                            }
                        }
                        ad.findViewById<TextView>(R.id.adivery_advertiser)?.let { adv ->
                            if (adv.text.isNullOrBlank()) {
                                adv.text = "پیشنهاد ویژه"
                            }
                        }
                        root.visibility = View.VISIBLE
                        root.bringToFront()
                    }

                    override fun onAdShown() {
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Adivery ad shown: $placementId")
                        }
                    }

                    override fun onAdClicked() {
                        if (overlay === root) {
                            xClickedForCurrentAd = true
                            waitingForReturn = true
                        }
                    }

                    override fun onError(reason: String) {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "Adivery ad error: $reason")
                        }
                        if (overlay === root) dismiss(true)
                    }
                })

                closeBtn.setOnClickListener {
                    if (overlay !== root) return@setOnClickListener
                    if (!xClickedForCurrentAd) {
                        xClickedForCurrentAd = true
                        waitingForReturn = true
                        pausedAfterClick = false

                        val triggered = triggerNativeAdClick(activity, ad)
                        if (!triggered) {
                            dismiss(true)
                        }
                    } else {
                        dismiss(true)
                    }
                }

                root.addView(ad)
                root.addView(closeBtn)
                activity.addContentView(
                    root,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )

                overlay = root
                nativeView = ad

                timeout = Runnable {
                    if (overlay === root && root.visibility != View.VISIBLE) {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "Adivery load timeout: $placementId")
                        }
                        dismiss(true)
                    }
                }.also { handler.postDelayed(it, LOAD_TIMEOUT_MS) }

                ad.post { if (overlay === root) ad.loadAd() }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "Unable to show Adivery ad", e)
                }
                dismiss(true)
            }
        }
    }

    private fun triggerNativeAdClick(activity: Activity, ad: AdiveryNativeAdView): Boolean {
        return try {
            val ctaId = activity.resources.getIdentifier("adivery_call_to_action", "id", activity.packageName)
            if (ctaId != 0) {
                val cta = ad.findViewById<View>(ctaId)
                if (cta != null && cta.performClick()) return true
            }
            val wrapperId = activity.resources.getIdentifier("adivery_wrapper", "id", activity.packageName)
            if (wrapperId != 0) {
                val wrapper = ad.findViewById<View>(wrapperId)
                if (wrapper != null && wrapper.performClick()) return true
            }
            ad.performClick()
        } catch (_: Exception) {
            false
        }
    }

    fun onPause() {
        if (waitingForReturn && overlay != null) {
            pausedAfterClick = true
        }
    }

    fun onResume() {
        if (waitingForReturn && pausedAfterClick && overlay != null) {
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
        waitingForReturn = false
        pausedAfterClick = false
        xClickedForCurrentAd = false
        old?.let {
            try {
                (it.parent as? ViewGroup)?.removeView(it)
            } catch (_: Exception) {
            }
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
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            activity.resources.displayMetrics
        ).toInt()

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else handler.post(block)
    }
}
