package app.serein.wallet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.serein.wallet.R
import app.serein.wallet.SereinApp
import app.serein.wallet.core.Fmt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What a swap gave and received, taken when the person signs, so the end screen stays whole
 * while the wallet refreshes behind it.
 */
data class SwapReceipt(
    val giveSymbol: String,
    val giveImage: String?,
    val giveAmount: Double,
    val giveUsd: Double?,
    val receiveMint: String,
    val receiveSymbol: String,
    val receiveImage: String?,
    val receiveAmount: Double,
    val receiveUsd: Double?,
    val feeLamports: Long?,
    val solPrice: Double?,
    val at: Long,
    val signature: String,
)

/** The end of a swap: a clear receipt of what left and what arrived, with the actions under the thumb. */
@Composable
fun SwapDone(model: WalletModel, r: SwapReceipt, confirmed: Boolean?) {
    val x = LocalExtra.current
    val ctx = LocalContext.current
    val ok = confirmed == true
    val m = model.masked
    Column(Modifier.fillMaxSize().padding(horizontal = Gutter).padding(bottom = 24.dp)) {
        // Title line: back, and a calm status pill.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Header(stringResource(R.string.action_swap), onBack = { model.back() }) }
            val pill = if (ok) x.positive else x.line
            Text(
                stringResource(if (ok) R.string.swd_confirmed else R.string.swd_pending).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = if (ok) x.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(Shape).border(1.dp, pill, Shape).background(pill.copy(alpha = 0.10f)).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Status, centred.
            Column(Modifier.fillMaxWidth().padding(top = 4.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(60.dp).clip(Shape)
                        .background(if (ok) x.positive.copy(alpha = 0.14f) else x.cardHigh)
                        .border(1.5.dp, if (ok) x.positive else x.line, Shape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (ok) Icons.Filled.Check else Icons.Filled.Schedule, contentDescription = null,
                        tint = if (ok) x.positive else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(if (ok) R.string.swap_done_ok else R.string.swap_done_pending).uppercase(uiLocale()),
                    style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(4.dp))
                if (ok) {
                    val time = Instant.ofEpochMilli(r.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", SereinApp.LOCALE))
                    Text(stringResource(R.string.swd_when, time), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (confirmed == null) Busy(stringResource(R.string.send_confirming))

            // The receipt: what left, what arrived.
            Column(
                Modifier.fillMaxWidth().clip(Shape).background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, x.positive.copy(alpha = 0.32f)), Shape),
            ) {
                ReceiptSide(
                    r.giveImage, r.giveSymbol, stringResource(R.string.swd_gave),
                    if (m) MASK else "−" + Fmt.token(r.giveAmount, r.giveSymbol),
                    big = false, right = r.giveUsd?.let { if (m) MASK_USD else Fmt.usd(it) }, note = null,
                )
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                    HorizontalDivider(color = x.line)
                    Box(Modifier.size(24.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = x.accentText, modifier = Modifier.size(16.dp))
                    }
                }
                ReceiptSide(
                    r.receiveImage, r.receiveSymbol, stringResource(R.string.swd_received),
                    if (m) MASK else "+" + Fmt.token(r.receiveAmount, r.receiveSymbol),
                    big = true, right = r.receiveUsd?.let { if (m) MASK_USD else "≈ " + Fmt.usd(it) },
                    note = stringResource(R.string.swd_in_wallet),
                )
            }

            // The details, quiet.
            Column(Modifier.fillMaxWidth().clip(Shape).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
                if (r.giveAmount > 0) {
                    Fact(stringResource(R.string.swd_rate), "1 ${r.giveSymbol} = ${Fmt.amount(r.receiveAmount / r.giveAmount)} ${r.receiveSymbol}")
                }
                r.feeLamports?.let { l ->
                    val sol = l / 1e9
                    val usd = r.solPrice?.let { sol * it }
                    val shown = when {
                        usd == null -> Fmt.token(sol, "SOL")
                        usd < 0.01 -> "< ${Fmt.usd(0.01)} (${Fmt.token(sol, "SOL")})"
                        else -> "${Fmt.usd(usd)} (${Fmt.token(sol, "SOL")})"
                    }
                    Fact(stringResource(R.string.act_fee), shown)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.swd_check), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(x.positive))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.swd_checked), style = MaterialTheme.typography.titleSmall, color = x.positive)
                }
                HorizontalDivider(color = x.line)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.swd_receipt, Fmt.short(r.signature)),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    SmallAction(stringResource(R.string.swd_copy), Icons.Filled.ContentCopy, MaterialTheme.colorScheme.onSurface) {
                        copy(ctx, "Signature", r.signature)
                    }
                    SmallAction("Solscan", Icons.Filled.OpenInNew, x.accentText) { ctx.openUrl("https://solscan.io/tx/${r.signature}") }
                }
            }
        }

        // Under the thumb.
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoinGeckoCredit()
                Text(" · " + stringResource(R.string.swd_estimated), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val held = model.snapshot?.holdings?.firstOrNull { it.mint == r.receiveMint && it.amount > 0 }
            if (held != null) {
                SecondaryButton(stringResource(R.string.swd_view, r.receiveSymbol), onClick = { model.open(Route.Token(held.key)) }, modifier = Modifier.fillMaxWidth())
            }
            PrimaryButton(stringResource(R.string.done), onClick = { model.back() }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun ReceiptSide(image: String?, symbol: String, label: String, amount: String, big: Boolean, right: String?, note: String?) {
    val x = LocalExtra.current
    Row(Modifier.fillMaxWidth().padding(16.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        TokenLogo(image, symbol, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (big) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides x.positive) {
                    FitText(amount, MaterialTheme.typography.headlineMedium, min = 18.sp)
                }
            } else {
                Text(amount, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (right != null) {
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(right, style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, color = if (big) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A small text action with its icon, at the end of a receipt line (Copy, Solscan). */
@Composable
internal fun SmallAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).clip(Shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}
