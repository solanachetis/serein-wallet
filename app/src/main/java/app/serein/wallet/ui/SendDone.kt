package app.serein.wallet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.serein.wallet.R
import app.serein.wallet.SereinApp
import app.serein.wallet.core.Fmt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What a send took and where it went, kept when the person signs, so the end screen stays whole
 * while the wallet refreshes behind it.
 */
data class SendReceipt(
    val symbol: String,
    val image: String?,
    val amount: Double,
    val usd: Double?,
    val toAddress: String,
    val toName: String?,
    val toSkr: String?,
    val feeLamports: Long?,
    val solPrice: Double?,
    val at: Long,
    val signature: String,
)

/** The end of a send, laid out like the end of a swap: status, receipt, details, actions under the thumb. */
@Composable
fun SendDone(model: WalletModel, r: SendReceipt, confirmed: Boolean?) {
    SecureScreen()
    val x = LocalExtra.current
    val ctx = LocalContext.current
    val ok = confirmed == true
    val m = model.masked
    var contactName by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = Gutter).padding(bottom = 16.dp)) {
        // Title line: back, and a calm status pill.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Header(stringResource(R.string.action_send), onBack = { model.back() }) }
            val pill = if (ok) x.positive else x.line
            Text(
                stringResource(if (ok) R.string.swd_confirmed else R.string.swd_pending).uppercase(uiLocale()),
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
                    stringResource(
                        when (confirmed) {
                            true -> R.string.send_done_ok
                            false -> R.string.send_done_pending
                            null -> R.string.send_done_going
                        },
                    ).uppercase(uiLocale()),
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

            // The receipt: what left, and who it went to.
            Column(
                Modifier.fillMaxWidth().clip(Shape).background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, x.positive.copy(alpha = 0.32f)), Shape),
            ) {
                ReceiptSide(
                    r.image, r.symbol, stringResource(R.string.snd_sent),
                    if (m) MASK else "−" + Fmt.token(r.amount, r.symbol),
                    big = false, right = r.usd?.let { if (m) MASK_USD else Fmt.usd(it) }, note = null,
                )
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                    HorizontalDivider(color = x.line)
                    Box(Modifier.size(24.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = x.accentText, modifier = Modifier.size(16.dp))
                    }
                }
                val name = listOfNotNull(r.toName, r.toSkr).distinct().joinToString(" · ").ifEmpty { null }
                Row(Modifier.fillMaxWidth().padding(16.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    TokenLogo(null, name ?: "?", size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.snd_to_label).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(name ?: Fmt.short(r.toAddress), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (name != null) Text(Fmt.short(r.toAddress), style = mono(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (ok) R.string.snd_delivered else R.string.snd_on_way),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (ok) x.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // The details, quiet.
            Column(Modifier.fillMaxWidth().clip(Shape).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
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
                model.effectiveLimit?.let { limit ->
                    val left = (limit - model.sentTodayUsd()).coerceAtLeast(0.0)
                    Fact(stringResource(R.string.snd_limit_left), if (m) MASK_USD else Fmt.usd(left))
                }
                HorizontalDivider(color = x.line)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.swd_receipt, Fmt.short(r.signature)),
                        style = mono(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    SmallAction(stringResource(R.string.swd_copy), Icons.Filled.ContentCopy, MaterialTheme.colorScheme.onSurface) {
                        copy(ctx, "Signature", r.signature)
                    }
                    SmallAction("Solscan", Icons.Filled.OpenInNew, x.accentText) { ctx.openUrl("https://solscan.io/tx/${r.signature}") }
                }
            }

            // A new recipient: one field to keep their address for next time.
            if (model.contacts.none { it.address == r.toAddress } && !saved) {
                Card {
                    Text(stringResource(R.string.send_save_q), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = contactName, onValueChange = { contactName = it.take(30) }, singleLine = true, shape = Shape,
                            label = { Text(stringResource(R.string.send_contact_hint)) },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        SmallAction(stringResource(R.string.snd_save), Icons.Filled.Person, if (contactName.isNotBlank()) x.accentText else MaterialTheme.colorScheme.onSurfaceVariant) {
                            if (contactName.isNotBlank()) { model.saveContact(contactName, r.toAddress); saved = true }
                        }
                    }
                }
            }
        }

        // Under the thumb.
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoinGeckoCredit()
                Text(" · " + stringResource(R.string.swd_estimated), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SecondaryButton(stringResource(R.string.snd_view_activity), onClick = {
                model.stack.clear()
                model.tab = Tab.ACTIVITY
            })
            PrimaryButton(stringResource(R.string.done), onClick = { model.back() })
        }
    }
}
