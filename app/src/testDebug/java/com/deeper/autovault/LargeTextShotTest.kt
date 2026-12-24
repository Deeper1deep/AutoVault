package com.deeper.autovault

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.ui.HomeActions
import com.deeper.autovault.ui.HomeContent
import com.deeper.autovault.ui.HomeState
import com.deeper.autovault.ui.Picture
import com.deeper.autovault.ui.PinPad
import com.deeper.autovault.ui.PreviewContent
import com.deeper.autovault.ui.ThumbnailPlaceholder
import com.deeper.autovault.ui.Tone
import com.deeper.autovault.update.UpdateState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A small phone with the system font at its largest common setting, in Arabic. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-ldrtl-w320dp-h640dp-xhdpi")
class LargeTextShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun Large(content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, 1.8f), content = content)
    }

    @Test
    fun home() = rule.shot("large-home", dark = true) {
        Large {
            HomeContent(
                HomeState(
                    items = sampleItems(4),
                    settings = SettingsState(failedCount = 3),
                    media = AccessLevel.FULL,
                    notifications = true,
                    batteryExempt = false,
                    freeBytes = 41_000_000_000L,
                    running = false,
                    keyLost = false,
                    update = UpdateState(),
                    now = 1_800_000_000_000L,
                ),
                HomeActions(),
                thumbnail = { item, modifier -> ThumbnailPlaceholder(item.kind, modifier) },
            )
        }
    }

    @Test
    fun pin() = rule.shot("large-pin", dark = false) {
        Large {
            PinPad(
                title = stringResource(R.string.unlock_title),
                status = stringResource(R.string.pin_cooldown, 30),
                tone = Tone.WARNING,
                length = 0,
                enabled = false,
                onDigit = {},
                onDelete = {},
            )
        }
    }

    @Test
    fun viewer() = rule.shot("large-viewer", dark = true) {
        Large { PreviewContent(sampleItems(2)[1], Picture.Failed, false, {}, {}, {}) }
    }
}
