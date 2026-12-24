package com.deeper.autovault

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.deeper.autovault.ui.PinPad
import com.deeper.autovault.ui.SecondaryButton
import com.deeper.autovault.ui.Tone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class LockShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun unlockDark() = rule.shot("unlock-dark", dark = true) {
        PinPad(
            title = stringResource(R.string.unlock_title),
            status = stringResource(R.string.pin_wrong, 3),
            tone = Tone.ERROR,
            length = 2,
            enabled = true,
            onDigit = {},
            onDelete = {},
        ) {
            SecondaryButton(stringResource(R.string.use_fingerprint), {}, icon = R.drawable.ic_fingerprint)
        }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w320dp-h568dp-xhdpi")
    fun createPinArabicSmall() = rule.shot("pin-create-ar-small", dark = false) {
        PinPad(
            title = stringResource(R.string.pin_create_title),
            body = stringResource(R.string.pin_create_body),
            status = "",
            tone = Tone.ERROR,
            length = 4,
            enabled = true,
            onDigit = {},
            onDelete = {},
        )
    }
}
