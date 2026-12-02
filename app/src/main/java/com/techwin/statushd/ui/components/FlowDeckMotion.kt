package com.techwin.statushd.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

object FlowDeckMotion {
    const val QUICK_MS = 200
    const val STANDARD_MS = 320
    const val EXPRESSIVE_MS = 520
    const val EMPHASIZED_MAX_MS = 850
    const val DOCK_ENTRY_MS = 320
    const val NAV_PILL_MS = 260

    val ARTWORK_DRIFT_DP = 14.dp
    val DOCK_TRANSLATE_DP = 14.dp

    fun resolveDuration(durationMs: Int, reducedMotion: Boolean): Int {
        return if (reducedMotion) 0 else durationMs
    }

    fun isReducedMotionEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

@Composable
fun rememberFlowDeckReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reducedMotion by remember(context) {
        mutableStateOf(FlowDeckMotion.isReducedMotionEnabled(context))
    }

    DisposableEffect(context, lifecycleOwner) {
        reducedMotion = FlowDeckMotion.isReducedMotionEnabled(context)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reducedMotion = FlowDeckMotion.isReducedMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return reducedMotion
}
