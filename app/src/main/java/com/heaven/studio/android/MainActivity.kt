package com.heaven.studio.android

import android.content.ComponentCallbacks2
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.heaven.studio.android.data.local.Canvas2DCompositionRenderer
import com.heaven.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.studio.android.ui.HeavenStudioApp

object MemoryTrimDispatcher {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Boolean) -> Unit>()

    fun register(listener: (Boolean) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun dispatch(aggressive: Boolean) {
        listeners.forEach { listener -> runCatching { listener(aggressive) } }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        PerformanceDiagnostics.installDebugStrictMode()
        super.onCreate(savedInstanceState)
        PerformanceDiagnostics.prewarmAppInBackground(applicationContext)
        enableEdgeToEdge()
        applyImmersiveFullscreen()

        setContent {
            HeavenStudioApp()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            val aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            Canvas2DCompositionRenderer.trimMemory(aggressive)
            MemoryTrimDispatcher.dispatch(aggressive)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Canvas2DCompositionRenderer.trimMemory(aggressive = true)
        MemoryTrimDispatcher.dispatch(aggressive = true)
    }

    private fun applyImmersiveFullscreen() {
        runCatching {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}
