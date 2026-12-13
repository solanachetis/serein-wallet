package app.serein.wallet.ui

import android.app.Activity
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Severity
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.Warning
import app.serein.wallet.security.ScreenGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

val Shape = RoundedCornerShape(8.dp)

/** Side margin of every screen: titles and content line up on it. */
val Gutter = 16.dp

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Opens a web page in the browser. */
fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** While this is on screen: no screenshot, no screen recording. */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(Unit) {
        ScreenGuard.secure(activity, true)
        onDispose { ScreenGuard.secure(activity, false) }
    }
}

/**
 * Screen title in slanted capitals. Screens already sit on the [Gutter], so the title starts on it;
 * the back arrow is pulled left so its drawing, not its touch area, lines up with the content.
 */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp).size(52.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(28.dp))
            }
        }
        // One line always: a long title shrinks a little rather than wrapping under the arrow.
        FitText(title.uppercase(uiLocale()), MaterialTheme.typography.headlineMedium, min = 22.sp, modifier = Modifier.weight(1f).semantics { heading() })
    }
}

/** The theme's signature: a yellow label slanted like the letters, naming a zone. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    val x = LocalExtra.current
    Text(
        text.uppercase(uiLocale()),
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 22.sp),
        color = x.onAccent,
        modifier = modifier
            .drawBehind {
                val lean = size.height * 0.21f
                drawPath(
                    Path().apply {
                        moveTo(lean, 0f); lineTo(size.width, 0f); lineTo(size.width - lean, size.height); lineTo(0f, size.height); close()
                    },
                    x.accent,
                )
            }
            .padding(start = 12.dp, end = 14.dp, top = 3.dp, bottom = 3.dp),
    )
}

/**
 * The language the screens are shown in, read from the configuration so a language change redraws them.
 * (Locale.getDefault() would keep the old one until the app restarts.)
 */
@Composable
@ReadOnlyComposable
fun uiLocale(): Locale = LocalConfiguration.current.locales[0]

/** Section title in slanted capitals, with an optional quieter part after it. */
@Composable
fun SectionTitle(title: String, after: String? = null, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            append(title.uppercase(uiLocale()))
            if (after != null) withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)) {
                append(" · " + after.uppercase(uiLocale()))
            }
        },
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.semantics { heading() },
    )
}

/** "SEREIN." with the yellow full stop. */
@Composable
fun Wordmark() {
    Text(
        buildAnnotatedString {
            append("SEREIN")
            withStyle(SpanStyle(color = LocalExtra.current.accentText)) { append(".") }
        },
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.semantics { contentDescription = "Serein" },
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Shape)
            .background(LocalExtra.current.card)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null) {
    val x = LocalExtra.current
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = Shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = x.accent, contentColor = x.onAccent,
            disabledContainerColor = x.cardHigh, disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp, color = x.onAccent)
            Spacer(Modifier.width(12.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val x = LocalExtra.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = Shape,
        border = BorderStroke(1.dp, x.line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = x.card, contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (enabled) x.accentText else LocalContentColor.current, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * A big action: Envoyer is the yellow one, Recevoir and Échanger are anthracite with a yellow icon.
 * [muted] greys it out (sends paused) while it can still be touched to read why.
 */
@Composable
fun BigAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, muted: Boolean = false) {
    val x = LocalExtra.current
    Column(
        modifier
            .clip(Shape)
            .background(if (primary) x.accent else x.card)
            .clickable(onClickLabel = label, onClick = onClick)
            .heightIn(min = 100.dp)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = when { primary -> x.onAccent; muted -> MaterialTheme.colorScheme.onSurfaceVariant; else -> x.accentText }, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            label.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge, maxLines = 1,
            color = when { primary -> x.onAccent; muted -> MaterialTheme.colorScheme.onSurfaceVariant; else -> MaterialTheme.colorScheme.onSurface },
        )
    }
}

/**
 * One counter of the "Aujourd'hui" board: a small label, a big figure, a line under it.
 * [todo] fills it with yellow: the one thing worth doing today.
 */
@Composable
fun StatTile(
    label: String,
    modifier: Modifier = Modifier,
    todo: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.(Color) -> Unit,
) {
    val x = LocalExtra.current
    val ink = if (todo) x.onAccent else MaterialTheme.colorScheme.onSurface
    val soft = if (todo) x.onAccent else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(Shape)
            .background(if (todo) x.accent else x.card)
            .let { if (onClick != null) it.clickable(onClickLabel = onClickLabel, onClick = onClick) else it }
            .heightIn(min = 118.dp)
            .padding(14.dp),
    ) {
        Text(label.uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = soft)
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
            content(soft)
        }
    }
}

/** A progress bar slanted like the letters. */
@Composable
fun SlantBar(progress: Float, modifier: Modifier = Modifier) {
    val x = LocalExtra.current
    val track = if (x.card == x.cardHigh) x.line else x.cardHigh
    Spacer(
        modifier.fillMaxWidth().height(10.dp).drawBehind {
            val lean = size.height * 0.4f
            fun bar(w: Float, c: Color) = drawPath(
                Path().apply { moveTo(lean, 0f); lineTo(w, 0f); lineTo(w - lean, size.height); lineTo(0f, size.height); close() }, c,
            )
            bar(size.width, track)
            val p = progress.coerceIn(0f, 1f)
            // A tiny progress still shows as a short block, never as a thin slash.
            if (p > 0f) bar(maxOf(lean * 3f, lean + (size.width - lean) * p), x.accent)
        },
    )
}

/**
 * Where the person is in a flow: one slanted bar per step, filled up to [step] (counted from 1),
 * and the step's name after "Step 1 of 2" when given.
 */
@Composable
fun StepBars(step: Int, total: Int = 3, name: String? = null) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i -> SlantBar(if (i < step) 1f else 0f, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.step_of, step, total) + (name?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Keeps this element, the button under a text field, above the keyboard while the person types. Compose only
 * scrolls the field itself into view, so the button would stay hidden. Runs again whenever one of [keys] changes,
 * for a button that only appears once a value is typed.
 */
@Composable
fun Modifier.aboveKeyboard(vararg keys: Any?): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(requester, *keys) {
        // The keyboard slides in over a few frames: wait until it has stopped moving.
        snapshotFlow { ime.getBottom(density) }.collectLatest { bottom ->
            if (bottom > 0) {
                delay(80)
                requester.bringIntoView()
            }
        }
    }
    return bringIntoViewRequester(requester)
}

/** The question a step asks, in big slanted capitals. */
@Composable
fun StepTitle(text: String) {
    Text(text.uppercase(uiLocale()), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
}

/** Addresses stay in a plain, upright monospace: every character must be told apart. */
fun mono(style: TextStyle): TextStyle = style.copy(fontFamily = FontFamily.Monospace, fontStyle = FontStyle.Normal, fontWeight = FontWeight.Medium)

/** One pick among a few: the chosen one is yellow. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val x = LocalExtra.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge.copy(fontSize = 19.sp, lineHeight = 22.sp)) },
        modifier = modifier.heightIn(min = 44.dp),
        shape = Shape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = x.card,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = x.accent,
            selectedLabelColor = x.onAccent,
        ),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, borderColor = x.line, selectedBorderColor = x.accent),
    )
}

/** Rows grouped on one board, like a list on a gym wall: no gap between them, a thin line instead. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(Shape).background(LocalExtra.current.card), content = content)
}

/** The line between two rows of a [Panel], starting under the text rather than under the icon. */
@Composable
fun PanelDivider(inset: Dp = 16.dp) {
    HorizontalDivider(Modifier.padding(start = inset), color = LocalExtra.current.line)
}

/** A setting that is on or off: the whole line switches it, not only the little switch. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A line to tick: the whole line is the touch area, and the box sits on the margin. */
@Composable
fun TickLine(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 2.dp, end = 14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** One step of a numbered list on a [Panel]: the number in a square, like a station number on a gym wall. */
@Composable
fun NumberedStep(n: Int, text: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(Shape).background(LocalExtra.current.cardHigh), contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** A text action at the end of a row: yellow when it is something to do, plain otherwise. */
@Composable
fun RowAction(text: String, todo: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(
            text.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge,
            color = if (todo) LocalExtra.current.accentText else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A dialog in the app's look: the title in slanted capitals, the word that confirms in yellow. */
@Composable
fun SereinDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismiss: String = stringResource(R.string.cancel),
    onDismissButton: () -> Unit = onDismiss,
    content: @Composable () -> Unit,
) {
    val x = LocalExtra.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = Shape,
        containerColor = x.card,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text(title.uppercase(uiLocale()), style = MaterialTheme.typography.headlineSmall) },
        text = content,
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    confirm.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge,
                    color = if (confirmEnabled) x.accentText else LocalContentColor.current,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissButton, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(dismiss.uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        },
    )
}

/** A label on the left, its value on the right. */
@Composable
fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        // The label keeps the width it needs, up to a cap; the value gets the rest.
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 140.dp))
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/**
 * The end of a send or a swap: a green square once the network has confirmed it,
 * a grey one while it is still on its way.
 */
@Composable
fun Done(confirmed: Boolean, title: String, line: String? = null) {
    val x = LocalExtra.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {}) {
        Box(
            Modifier.size(88.dp).clip(Shape).background(if (confirmed) x.positive else x.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (confirmed) Icons.Filled.Check else Icons.Filled.Schedule, contentDescription = null,
                tint = if (confirmed) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(52.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(title.uppercase(uiLocale()), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
        if (line != null) {
            Spacer(Modifier.height(8.dp))
            Text(line, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** What happened and what to do. Never a technical message. */
@Composable
fun ErrorBox(message: UserMessage, onRetry: (() -> Unit)? = null) {
    val c = LocalExtra.current.negative
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(c.copy(alpha = 0.12f)).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = c, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(message.title.text(), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(message.action.text(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onRetry != null) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.heightIn(min = 48.dp).clip(Shape).clickable(role = Role.Button, onClick = onRetry).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(stringResource(R.string.retry), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun WarningBox(w: Warning) {
    val stop = w.severity == Severity.STOP
    val c = if (stop) LocalExtra.current.negative else LocalExtra.current.warn
    Row(Modifier.fillMaxWidth().clip(Shape).background(c.copy(alpha = 0.13f)).padding(16.dp)) {
        Icon(if (stop) Icons.Filled.Report else Icons.Filled.WarningAmber, contentDescription = null, tint = c, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(w.title.text(), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(w.detail.text(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun InfoLine(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ChangeText(pct: Double?, prefix: String = "", suffix: String = "", style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) {
    if (pct == null) {
        Text("$prefix—", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val c = when {
        Fmt.isFlat(pct) -> MaterialTheme.colorScheme.onSurfaceVariant
        pct > 0 -> LocalExtra.current.positive
        else -> LocalExtra.current.negative
    }
    Text(prefix + Fmt.pct(pct) + suffix, style = style, color = c, fontWeight = FontWeight.SemiBold)
}

/** CoinGecko's license asks for this credit wherever its data shows. */
@Composable
fun CoinGeckoCredit(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Text(
        stringResource(R.string.cg_credit),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textDecoration = TextDecoration.Underline,
        modifier = modifier.offset(x = (-4).dp).clip(Shape).clickable(onClickLabel = stringResource(R.string.cg_open)) { ctx.openUrl("https://www.coingecko.com/en/api/") }
            .padding(vertical = 10.dp, horizontal = 4.dp),
    )
}

/**
 * Shown when prices are not fresh: never an empty screen, always the last known values with their age.
 * The clock ticks every 30 s, so the note appears (and its minutes move) while the screen stays open.
 */
@Composable
fun StaleNote(at: Long, onRefresh: (() -> Unit)? = null) {
    val now by produceState(System.currentTimeMillis(), at) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000)
        }
    }
    if (at <= 0 || now - at < 3 * 60_000) return
    val x = LocalExtra.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.updated_ago, Fmt.ago(at, now).text()), style = MaterialTheme.typography.bodyMedium, color = x.warn)
        if (onRefresh != null) {
            // One touch to read the wallet again, without hunting for the gesture.
            Spacer(Modifier.width(4.dp))
            Row(
                Modifier.heightIn(min = 48.dp).clip(Shape).clickable(role = Role.Button, onClick = onRefresh).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, tint = x.warn, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.refresh), style = MaterialTheme.typography.titleSmall, color = x.warn)
            }
        }
    }
}

private object Logos {
    val cache = LruCache<String, Bitmap>(80)

    /** Only CoinGecko logos over HTTPS, small and decoded once. */
    suspend fun load(url: String): Bitmap? = cache.get(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            val u = URL(url)
            if (u.protocol != "https" || !(u.host == "coingecko.com" || u.host.endsWith(".coingecko.com"))) return@runCatching null
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            c.instanceFollowRedirects = false
            val bytes = c.inputStream.use { it.readBytes() }
            c.disconnect()
            if (bytes.size > 1_000_000) return@runCatching null
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()?.also { cache.put(url, it) }
    }
}

@Composable
fun TokenLogo(url: String?, symbol: String, size: Dp = 44.dp) {
    val img by produceState<ImageBitmap?>(null, url) { value = url?.let { Logos.load(it) }?.asImageBitmap() }
    Box(
        Modifier.size(size).clip(CircleShape).background(LocalExtra.current.cardHigh),
        contentAlignment = Alignment.Center,
    ) {
        val i = img
        if (i != null) {
            Image(i, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Text(symbol.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun Busy(text: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A [Txt] written out in the person's language; follows a language change while the screen is open. */
@Composable
fun Txt.text(): String {
    LocalConfiguration.current
    return resolve(LocalContext.current)
}
