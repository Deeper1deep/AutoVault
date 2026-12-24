package com.deeper.autovault.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deeper.autovault.R

/** Meaning of a status or notice; each comes with its own icon so colour is never the only sign. */
enum class Tone { NEUTRAL, INFO, SUCCESS, WARNING, ERROR }

@Composable
fun Tone.color(): Color = when (this) {
    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.INFO -> MaterialTheme.colorScheme.primary
    Tone.SUCCESS -> AutoVaultTheme.colors.success
    Tone.WARNING -> AutoVaultTheme.colors.warning
    Tone.ERROR -> MaterialTheme.colorScheme.error
}

@Composable
private fun Tone.container(): Color = when (this) {
    Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest
    Tone.INFO -> MaterialTheme.colorScheme.primaryContainer
    Tone.SUCCESS -> AutoVaultTheme.colors.successContainer
    Tone.WARNING -> AutoVaultTheme.colors.warningContainer
    Tone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

/** Keeps lines readable on tablets and in landscape. */
fun Modifier.contentWidth(): Modifier = widthIn(max = 640.dp).fillMaxWidth()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoVaultTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) BarIcon(R.drawable.ic_back, stringResource(R.string.back), onBack)
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    )
}

@Composable
fun BarIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
}

/** A tonal surface with a hairline border; the app's only kind of card. */
@Composable
fun AutoVaultCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    spacing: Dp = Spacing.sm,
    /** Zero for a group of full-width rows, which bring their own. */
    padding: Dp = Spacing.md,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = color,
        // Named, because a selected card would otherwise inherit the muted variant colour.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = Radius.large,
        border = BorderStroke(1.dp, AutoVaultTheme.colors.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    busy: Boolean = false,
) {
    Button(onClick, modifier.heightIn(min = Spacing.touch), enabled = enabled, shape = Radius.medium) {
        ButtonContent(text, icon, busy)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    busy: Boolean = false,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = Spacing.touch),
        enabled = enabled,
        shape = Radius.medium,
        border = BorderStroke(1.dp, AutoVaultTheme.colors.border),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) {
        ButtonContent(text, icon, busy)
    }
}

@Composable
private fun ButtonContent(text: String, icon: Int?, busy: Boolean) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(Spacing.xs))
    } else if (icon != null) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.xs))
    }
    Text(text, textAlign = TextAlign.Center)
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = Spacing.xxs).semantics { heading() },
    )
}

@Composable
fun IconBadge(@DrawableRes icon: Int, tone: Tone = Tone.INFO, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(Radius.medium).background(tone.container()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tone.color(), modifier = Modifier.size(22.dp))
    }
}

@Composable
fun StatusLine(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(
                when (tone) {
                    Tone.SUCCESS -> R.drawable.ic_check
                    Tone.WARNING -> R.drawable.ic_warning
                    Tone.ERROR -> R.drawable.ic_error
                    Tone.NEUTRAL, Tone.INFO -> R.drawable.ic_info
                },
            ),
            contentDescription = null,
            tint = tone.color(),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tone.color())
    }
}

/** For permissions, errors and warnings that need a title, an explanation and actions. */
@Composable
fun Notice(
    tone: Tone,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    @DrawableRes icon: Int = if (tone == Tone.ERROR) R.drawable.ic_error else R.drawable.ic_warning,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AutoVaultCard(modifier, color = tone.container()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = tone.color())
            Spacer(Modifier.width(Spacing.sm))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium)
        actions?.invoke(this)
    }
}

/** A tappable settings line. [trailing] defaults to a chevron when the row leads somewhere. */
@Composable
fun SettingsRow(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tone: Tone = Tone.INFO,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick, role = Role.Button) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tone)
        Spacer(Modifier.width(Spacing.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(Spacing.xs))
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = AutoVaultTheme.colors.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A switch whose whole row toggles; [modifier] carries the toggleable behaviour. */
@Composable
fun SwitchTrailing(checked: Boolean) {
    Switch(checked = checked, onCheckedChange = null)
}

@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier.size(80.dp).clip(Radius.extraLarge).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** A quietly pulsing placeholder in the shape of what is loading. */
@Composable
fun Skeleton(modifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Box(
        modifier
            .alpha(pulse)
            .clip(Radius.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics {},
    )
}
