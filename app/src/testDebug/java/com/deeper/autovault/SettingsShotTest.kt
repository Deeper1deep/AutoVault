package com.deeper.autovault

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.deeper.autovault.capture.GalleryFolder
import com.deeper.autovault.data.BackupMode
import com.deeper.autovault.data.BackupSelection
import com.deeper.autovault.data.SettingsState
import com.deeper.autovault.ui.FoldersContent
import com.deeper.autovault.ui.PasswordDialog
import com.deeper.autovault.ui.SettingsActions
import com.deeper.autovault.ui.SettingsContent
import com.deeper.autovault.update.UpdateState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h1150dp-xhdpi")
class SettingsShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "ar-ldrtl-w360dp-h1150dp-xhdpi")
    fun settings() = rule.shot("settings-ar", dark = false) {
        SettingsContent(SettingsState(), false, UpdateState(), "1.1.0", SettingsActions())
    }

    @Test
    fun settingsDark() = rule.shot("settings-dark", dark = true) {
        SettingsContent(SettingsState(keepWatching = false), true, UpdateState(), "1.1.0", SettingsActions())
    }

    @Test
    fun folders() = rule.shot("folders-dark", dark = true) {
        FoldersContent(
            folders = listOf(
                GalleryFolder("DCIM/Camera/", "Camera", 120),
                GalleryFolder("Pictures/Screenshots/", "Screenshots", 14),
            ),
            selection = BackupSelection(BackupMode.CAMERA),
            hasAccess = true,
            onSelection = {},
            onAllow = {},
            onBack = {},
        )
    }

    @Test
    fun exportDialog() = rule.shot("export-dialog-dark", dark = true) {
        PasswordDialog("Export encrypted backup", "Items: 9 · 31 MB", export = true, onCancel = {}, onStart = { _, _ -> })
    }
}
