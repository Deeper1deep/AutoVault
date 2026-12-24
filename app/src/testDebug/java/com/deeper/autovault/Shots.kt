package com.deeper.autovault

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.deeper.autovault.ui.AutoVaultTheme
import org.robolectric.shadows.ShadowDialog
import java.io.File

typealias ShotRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/** Renders [content] in the app theme and writes it to build/screenshots at one pixel per dp. */
fun ShotRule.shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
    // Endless animations would otherwise keep the clock from ever being idle.
    mainClock.autoAdvance = false
    setContent {
        AutoVaultTheme(dark = dark) { Surface(Modifier.fillMaxSize(), content = content) }
    }
    mainClock.advanceTimeBy(1_000)
    runOnUiThread {
        // A dialog has a window of its own.
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        val view = dialog?.window?.decorView ?: activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val density = activity.resources.displayMetrics.density
        val small = Bitmap.createScaledBitmap(
            bitmap,
            (view.width / density).toInt(),
            (view.height / density).toInt(),
            true,
        )
        val file = File("build/screenshots/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
