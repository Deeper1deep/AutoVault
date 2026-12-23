package com.deeper.autovault.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.deeper.autovault.R
import com.deeper.autovault.security.PinCheck
import com.deeper.autovault.security.PinHasher
import com.deeper.autovault.security.PinStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STRONG = BiometricManager.Authenticators.BIOMETRIC_STRONG

@Composable
fun LockScreen(pins: PinStore, onUnlock: () -> Unit) {
    val activity = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hasFingerprint = remember {
        BiometricManager.from(activity).canAuthenticate(STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val title = stringResource(R.string.biometric_title)
    val usePin = stringResource(R.string.use_pin)
    val prompt = remember {
        BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlock()
            },
        )
    }
    val askFingerprint = {
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(STRONG)
                .setNegativeButtonText(usePin)
                .build(),
        )
    }
    LaunchedEffect(Unit) {
        if (hasFingerprint) lifecycle.withResumed { askFingerprint() }
    }

    PinVerifier(pins, stringResource(R.string.pin_enter_title), onCorrect = onUnlock) {
        if (hasFingerprint) {
            TextButton(onClick = askFingerprint) { Text(stringResource(R.string.use_fingerprint)) }
        }
    }
}

/** Keypad that checks against the stored PIN, including the cooldown. */
@Composable
private fun PinVerifier(
    pins: PinStore,
    title: String,
    onCorrect: () -> Unit,
    footer: @Composable () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var entered by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var attemptsLeft by remember { mutableStateOf<Int?>(null) }
    var cooldown by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) { cooldown = pins.cooldownLeft() }
    LaunchedEffect(cooldown > 0) {
        while (cooldown > 0) {
            delay(250)
            cooldown = pins.cooldownLeft()
        }
    }

    val status = when {
        cooldown > 0 -> stringResource(R.string.pin_cooldown, ((cooldown + 999) / 1000).toInt())
        checking -> stringResource(R.string.pin_checking)
        attemptsLeft != null -> stringResource(R.string.pin_wrong, attemptsLeft!!)
        else -> ""
    }
    PinPad(
        title = title,
        status = status,
        statusIsError = !checking,
        length = entered.length,
        enabled = !checking && cooldown == 0L,
        onDigit = { digit ->
            if (entered.length < PinHasher.PIN_LENGTH) entered += digit
            if (entered.length == PinHasher.PIN_LENGTH && !checking) {
                checking = true
                val pin = entered
                scope.launch {
                    when (val result = pins.verify(pin)) {
                        PinCheck.Correct -> onCorrect()
                        is PinCheck.Wrong -> attemptsLeft = result.attemptsLeft
                        is PinCheck.CoolingDown -> {
                            attemptsLeft = null
                            cooldown = result.millisLeft
                        }
                    }
                    entered = ""
                    checking = false
                }
            }
        },
        onDelete = { entered = entered.dropLast(1) },
        footer = footer,
    )
}

/** Asks twice for a new PIN and stores it. */
@Composable
private fun NewPin(pins: PinStore, title: String, body: String?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var entered by remember { mutableStateOf("") }
    var mismatch by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    PinPad(
        title = if (first == null) title else stringResource(R.string.pin_confirm_title),
        body = body,
        status = if (mismatch) stringResource(R.string.pin_mismatch) else "",
        statusIsError = true,
        length = entered.length,
        enabled = !saving,
        onDigit = { digit ->
            if (entered.length < PinHasher.PIN_LENGTH) entered += digit
            if (entered.length == PinHasher.PIN_LENGTH && !saving) {
                val pin = entered
                val previous = first
                entered = ""
                mismatch = false
                when {
                    previous == null -> first = pin
                    previous != pin -> {
                        first = null
                        mismatch = true
                    }
                    else -> {
                        saving = true
                        // Saving can remove this screen and cancel the coroutine,
                        // so the follow-up runs even then.
                        scope.launch {
                            try {
                                pins.set(pin)
                            } finally {
                                onDone()
                            }
                        }
                    }
                }
            }
        },
        onDelete = { entered = entered.dropLast(1) },
    )
}

@Composable
fun SetupPinScreen(pins: PinStore, onDone: () -> Unit) {
    NewPin(
        pins,
        stringResource(R.string.pin_create_title),
        stringResource(R.string.pin_create_body),
        onDone,
    )
}

@Composable
fun ChangePinScreen(pins: PinStore, onBack: () -> Unit, onDone: () -> Unit) {
    var verified by remember { mutableStateOf(false) }
    val cancel: @Composable () -> Unit = {
        TextButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
    }
    if (!verified) {
        PinVerifier(pins, stringResource(R.string.pin_current_title), onCorrect = { verified = true }, cancel)
    } else {
        NewPin(pins, stringResource(R.string.pin_new_title), null, onDone)
    }
}

@Composable
private fun PinPad(
    title: String,
    status: String,
    statusIsError: Boolean,
    length: Int,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    body: String? = null,
    footer: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_vault),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(PinHasher.PIN_LENGTH) { index ->
                    val dot = Modifier.size(14.dp).clip(CircleShape)
                    Box(
                        if (index < length) {
                            dot.background(MaterialTheme.colorScheme.primary)
                        } else {
                            dot.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        },
                    )
                }
            }
        }
        Text(
            status,
            modifier = Modifier.padding(vertical = 12.dp),
            color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        val deleteLabel = stringResource(R.string.pin_delete_digit)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                listOf("123", "456", "789", " 0<").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { key ->
                            when (key) {
                                ' ' -> Spacer(Modifier.size(72.dp))
                                '<' -> TextButton(
                                    onClick = onDelete,
                                    enabled = enabled,
                                    modifier = Modifier.size(72.dp).semantics { contentDescription = deleteLabel },
                                ) { Text("⌫", style = MaterialTheme.typography.titleLarge) }
                                else -> FilledTonalButton(
                                    onClick = { onDigit(key) },
                                    enabled = enabled,
                                    modifier = Modifier.size(72.dp),
                                ) { Text(key.toString(), style = MaterialTheme.typography.titleLarge) }
                            }
                        }
                    }
                }
            }
        }
        footer()
    }
}
