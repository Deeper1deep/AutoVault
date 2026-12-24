package com.deeper.autovault

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.deeper.autovault.ui.AutoVaultCard
import com.deeper.autovault.ui.EmptyState
import com.deeper.autovault.ui.Notice
import com.deeper.autovault.ui.PrimaryButton
import com.deeper.autovault.ui.SecondaryButton
import com.deeper.autovault.ui.SectionHeader
import com.deeper.autovault.ui.SettingsRow
import com.deeper.autovault.ui.Spacing
import com.deeper.autovault.ui.StatusLine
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
class ComponentShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun componentsDark() = render("components-dark", true)

    @Test
    fun componentsLight() = render("components-light", false)

    private fun render(name: String, dark: Boolean) = rule.shot(name, dark) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SectionHeader("Section")
            Notice(Tone.WARNING, "Warning title", body = "A short explanation of what to do.") {
                PrimaryButton("Allow", {})
            }
            AutoVaultCard {
                StatusLine("All good", Tone.SUCCESS)
                StatusLine("Needs attention", Tone.WARNING)
                StatusLine("Failed", Tone.ERROR)
                SecondaryButton("Secondary", {})
            }
            AutoVaultCard(padding = 0.dp, spacing = 0.dp) {
                SettingsRow(com.deeper.autovault.R.drawable.ic_shield, "Settings row", hint = "Hint text", onClick = {})
                SettingsRow(com.deeper.autovault.R.drawable.ic_battery, "Another row", tone = Tone.WARNING, onClick = {})
            }
            EmptyState(com.deeper.autovault.R.drawable.ic_vault, "Empty", "Nothing here yet.")
        }
    }
}
