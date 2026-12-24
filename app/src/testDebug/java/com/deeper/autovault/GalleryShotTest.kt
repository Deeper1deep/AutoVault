package com.deeper.autovault

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.deeper.autovault.ui.GalleryScreen
import com.deeper.autovault.ui.Picture
import com.deeper.autovault.ui.PreviewContent
import com.deeper.autovault.ui.ThumbnailPlaceholder
import com.deeper.autovault.ui.UnavailableThumbnail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class GalleryShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun Gallery(grid: Boolean) = GalleryScreen(
        items = sampleItems(11),
        grid = grid,
        thumbnail = { item, modifier ->
            if (item.id == 3L) UnavailableThumbnail(modifier) else ThumbnailPlaceholder(item.kind, modifier)
        },
        onToggle = {},
        onBack = {},
        onOpen = {},
    )

    @Test
    fun grid() = rule.shot("gallery-grid-dark", dark = true) { Gallery(true) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w360dp-h780dp-xhdpi")
    fun list() = rule.shot("gallery-list-ar", dark = false) { Gallery(false) }

    @Test
    fun viewerVideo() {
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.DKGRAY)
        rule.shot("viewer-video", dark = false) {
            PreviewContent(sampleItems(2)[1], Picture.Ready(bitmap), false, {}, {}, {})
        }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w360dp-h780dp-xhdpi")
    fun viewerMissing() = rule.shot("viewer-missing-ar", dark = true) {
        PreviewContent(sampleItems(1)[0], Picture.Missing, false, {}, {}, {})
    }
}
