package com.siulyn.kotolia

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.app.Shell
import com.siulyn.kotolia.diagnostics.Diagnostics
import com.siulyn.kotolia.library.importVideo

class MainActivity : AppCompatActivity() {
    private val store by viewModels<LibraryStore>()

    override fun onStart() {
        super.onStart()
        Diagnostics.foreground(application)
    }

    override fun onStop() {
        Diagnostics.event("app.background")
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW &&
            level != android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            Diagnostics.event("app.memory_pressure", level)
            store.launch { store.request("releaseTranslation") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null)
            intent.data?.takeIf { it.scheme == "content" }?.let { store.importVideo(it) }
        setContent {
            val dark =
                when (store.appearance) {
                    "dark" -> true
                    "light" -> false
                    else -> isSystemInDarkTheme()
                }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val colors =
                if (dark)
                    darkColorScheme(
                        primary = Color(0xFF96C3FF),
                        onSurface = Color(0xFFEAF0F9),
                        onSurfaceVariant = Color(0xFFADB9CA),
                        surfaceContainerHigh = Color(0xFF2D3C50),
                        surfaceContainer = Color(0xFF202A38),
                        outlineVariant = Color(0xFF435064),
                        onPrimary = Color(0xFF092654),
                        secondaryContainer = Color(0xFF233D66),
                        onSecondaryContainer = Color(0xFFD8E7FF),
                        background = Color(0xFF10141B),
                        surface = Color(0xFF1B222E),
                        onBackground = Color.White,
                    )
                else
                    lightColorScheme(
                        primary = Color(0xFF0669D6),
                        onSurface = Color(0xFF14243A),
                        onSurfaceVariant = Color(0xFF536175),
                        onBackground = Color(0xFF14243A),
                        surfaceContainerHigh = Color(0xFFE7F0FB),
                        surfaceContainer = Color(0xFFFAFBFE),
                        outlineVariant = Color(0xFFC5CFDD),
                        secondaryContainer = Color(0xFFDCE9FF),
                        onSecondaryContainer = Color(0xFF154EAE),
                        background = Color(0xFFF4F6FA),
                        surface = Color.White,
                    )
            MaterialTheme(
                colorScheme = colors,
                shapes = Shapes(
                    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(16.dp),
                    medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(24.dp),
                    extraLarge = RoundedCornerShape(30.dp),
                ),
            ) { Shell(store) }
        }
    }
}
