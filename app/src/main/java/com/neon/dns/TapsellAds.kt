package com.neon.dns

import android.app.Activity
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import ir.tapsell.plus.AdRequestCallback
import ir.tapsell.plus.AdShowListener
import ir.tapsell.plus.TapsellPlus
import ir.tapsell.plus.model.TapsellPlusAdModel
import ir.tapsell.plus.model.TapsellPlusErrorModel

object TapsellAds {
    @androidx.compose.runtime.Stable
    var isInitialized by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun markInitialized() { isInitialized = true }
    private const val REWARDED_ZONE = "6b1d2a8f7f32831103c8a67b"
    private const val NATIVE_ZONE = "6b1d2a5812a52b386e5f0e23"

    fun showRewardedVideo(activity: Activity, onRewarded: () -> Unit, onError: (String) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        TapsellPlus.requestRewardedVideoAd(activity, REWARDED_ZONE, object : AdRequestCallback() {
            override fun response(ad: TapsellPlusAdModel) {
                super.response(ad)
                if (activity.isFinishing || activity.isDestroyed) return
                TapsellPlus.showRewardedVideoAd(activity, ad.responseId, object : AdShowListener() {
                    override fun onRewarded(model: TapsellPlusAdModel) {
                        super.onRewarded(model)
                        activity.runOnUiThread { onRewarded() }
                    }
                    override fun onError(error: TapsellPlusErrorModel) {
                        super.onError(error)
                        activity.runOnUiThread { onError(error.toString()) }
                    }
                })
            }
            override fun error(message: String) {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    activity.runOnUiThread { onError(message) }
                }
            }
        })
    }

    fun requestNative(activity: Activity, onReady: (String) -> Unit, onError: (String) -> Unit) {
        TapsellPlus.requestNativeAd(activity, NATIVE_ZONE, object : AdRequestCallback() {
            override fun response(ad: TapsellPlusAdModel) {
                super.response(ad)
                if (!activity.isFinishing && !activity.isDestroyed) onReady(ad.responseId)
            }
            override fun error(message: String) {
                if (!activity.isFinishing && !activity.isDestroyed) onError(message)
            }
        })
    }

    fun showNative(activity: Activity, responseId: String, container: FrameLayout) {
        val holder = TapsellPlus.createAdHolder(activity, container, ir.tapsell.plus.R.layout.native_banner)
        TapsellPlus.showNativeAd(activity, responseId, holder, object : AdShowListener() {
            override fun onOpened(model: TapsellPlusAdModel) {
                super.onOpened(model)
                Log.d("PingoDNS", "Native ad opened")
            }
            override fun onError(error: TapsellPlusErrorModel) {
                super.onError(error)
                Log.e("PingoDNS", "Native ad failed: $error")
            }
        })
    }
}

@Composable
fun TapsellNativeAdDialog(onDismiss: () -> Unit) {
    val activity = LocalContext.current as? Activity ?: return
    var responseId by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        TapsellAds.requestNative(activity, onReady = { responseId = it }, onError = { failed = true })
    }
    LaunchedEffect(failed) {
        if (failed) onDismiss()
    }

    if (responseId != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    // The close control closes the ad only; it never simulates an ad click.
                    TextButton(onClick = onDismiss) {
                        Text("✕", color = Color.White)
                    }
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 420.dp),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.WHITE)
                            TapsellAds.showNative(activity, responseId!!, this)
                        }
                    }
                )
            }
        }
    }
}
