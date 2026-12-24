package com.deeper.autovault

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.deeper.autovault.capture.AccessLevel
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.ui.HomeActions
import com.deeper.autovault.ui.HomeContent
import com.deeper.autovault.ui.HomeState
import com.deeper.autovault.ui.ThumbnailPlaceholder
import com.deeper.autovault.update.UpdateState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val NOW = 1_800_000_000_000L

/** Made-up rows that exist only to fill these pictures. */
internal fun sampleItems(count: Int) = List(count) {
    VaultItem(
        id = it + 1L,
        kind = if (it % 3 == 1) MediaKind.VIDEO else MediaKind.IMAGE,
        displayName = "IMG_20261224_${1000 + it}.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 3_400_000L + it,
        mediaStoreSize = 0,
        dateModified = 0,
        dateTaken = NOW - it * 3_600_000L,
        relativePath = "DCIM/Camera/",
        mediaStoreId = it.toLong(),
        fileName = "file$it",
        iv = ByteArray(0),
        createdAt = NOW,
    )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h1300dp-xhdpi")
class HomeShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val normal = HomeState(
        items = sampleItems(9),
        settings = SettingsState(lastCopyAt = NOW - 300_000, lastRunAt = NOW - 60_000),
        media = AccessLevel.FULL,
        notifications = true,
        batteryExempt = true,
        freeBytes = 41_000_000_000L,
        running = false,
        keyLost = false,
        update = UpdateState(),
        now = NOW,
    )

    @Composable
    private fun Home(state: HomeState) = HomeContent(
        state,
        HomeActions(),
        thumbnail = { item, modifier -> ThumbnailPlaceholder(item.kind, modifier) },
    )

    @Test
    fun dark() = rule.shot("home-dark", dark = true) { Home(normal) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w360dp-h1300dp-xhdpi")
    fun arabicLightWithProblems() = rule.shot("home-ar-problems", dark = false) {
        Home(
            normal.copy(
                items = emptyList(),
                media = AccessLevel.PARTIAL,
                batteryExempt = false,
                settings = SettingsState(failedCount = 2, keepWatching = false),
            ),
        )
    }

    @Test
    fun loading() = rule.shot("home-loading", dark = true) { Home(normal.copy(items = null)) }
}
