package com.deeper.autovault.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.CancellationException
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
    val activity = LocalActivity.current as FragmentActivity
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

    PinVerifier(pins, stringResource(R.string.unlock_title), onCorrect = onUnlock) {
        if (hasFingerprint) {
            SecondaryButton(
                stringResource(R.string.use_fingerprint),
                onClick = { askFingerprint() },
                icon = R.drawable.ic_fingerprint,
            )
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
    var failed by remember { mutableStateOf(false) }
    var errors by remember { mutableIntStateOf(0) }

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
        failed -> stringResource(R.string.pin_unexpected)
        attemptsLeft != null -> stringResource(R.string.pin_wrong, attemptsLeft!!)
        else -> ""
    }
    PinPad(
        title = title,
        status = status,
        tone = when {
            cooldown > 0 -> Tone.WARNING
            checking -> Tone.NEUTRAL
            else -> Tone.ERROR
        },
        checking = checking,
        errors = errors,
        length = entered.length,
        enabled = !checking && cooldown == 0L,
        onDigit = { digit ->
            if (entered.length < PinHasher.PIN_LENGTH) entered += digit
            if (entered.length == PinHasher.PIN_LENGTH && !checking) {
                checking = true
                failed = false
                val pin = entered
                scope.launch {
                    try {
                        when (val result = pins.verify(pin)) {
                            PinCheck.Correct -> onCorrect()
                            is PinCheck.Wrong -> {
                                attemptsLeft = result.attemptsLeft
                                errors++
                            }
                            is PinCheck.CoolingDown -> {
                                attemptsLeft = null
                                cooldown = result.millisLeft
                                errors++
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed = true
                        errors++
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
    var errors by remember { mutableIntStateOf(0) }

    PinPad(
        title = if (first == null) title else stringResource(R.string.pin_confirm_title),
        body = body,
        status = if (mismatch) stringResource(R.string.pin_mismatch) else "",
        tone = Tone.ERROR,
        checking = saving,
        errors = errors,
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
                        errors++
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

/** The keypad and its indicators, with no state of its own beyond the error shake. */
@Composable
internal fun PinPad(
    title: String,
    status: String,
    tone: Tone,
    length: Int,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    checking: Boolean = false,
    /** Goes up with every rejected entry; each step shakes the indicators once. */
    errors: Int = 0,
    body: String? = null,
    footer: @Composable () -> Unit = {},
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errors) {
        if (errors == 0) return@LaunchedEffect
        for (offset in listOf(10f, -8f, 6f, -3f, 0f)) shake.animateTo(offset, tween(45))
    }
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        // Short screens and landscape get smaller keys before they have to scroll.
        val key = if (maxHeight < 660.dp) 60.dp else 72.dp
        Column(
            Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl, vertical = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            IconBadge(R.drawable.ic_lock, Tone.INFO, Modifier.size(56.dp))
            Spacer(Modifier.height(Spacing.md))
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (body != null) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 360.dp),
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            val progress = stringResource(R.string.pin_progress, length, PinHasher.PIN_LENGTH)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier.offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                        .clearAndSetSemantics { contentDescription = progress },
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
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
            // A fixed minimum keeps the keypad still when a message appears.
            Box(
                Modifier.heightIn(min = 56.dp).padding(vertical = Spacing.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                contentAlignment = Alignment.Center,
            ) {
                if (checking) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else if (status.isNotEmpty()) {
                    StatusLine(status, tone)
                }
            }
            Keypad(key, enabled, onDigit, onDelete)
            Spacer(Modifier.height(Spacing.md))
            footer()
        }
    }
}

@Composable
private fun Keypad(size: Dp, enabled: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    val deleteLabel = stringResource(R.string.pin_delete_digit)
    // Phone keypads read left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            listOf("123", "456", "789", " 0<").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    row.forEach { key ->
                        when (key) {
                            ' ' -> Spacer(Modifier.size(size))
                            '<' -> IconButton(
                                onClick = onDelete,
                                enabled = enabled,
                                modifier = Modifier.size(size),
                            ) { Icon(painterResource(R.drawable.ic_backspace), contentDescription = deleteLabel) }
                            else -> Surface(
                                onClick = { onDigit(key) },
                                enabled = enabled,
                                shape = Radius.extraLarge,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, AutoVaultTheme.colors.border),
                                modifier = Modifier.size(size),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(key.toString(), style = MaterialTheme.typography.headlineMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
