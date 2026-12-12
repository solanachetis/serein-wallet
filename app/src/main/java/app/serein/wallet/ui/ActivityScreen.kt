package app.serein.wallet.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Sell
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import app.serein.wallet.core.ActivityKind
import app.serein.wallet.core.ActivityLine
import app.serein.wallet.core.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun ActivityLine.icon(): ImageVector = when (kind) {
    ActivityKind.SENT -> Icons.Filled.ArrowUpward
    ActivityKind.RECEIVED -> Icons.Filled.ArrowDownward
    ActivityKind.SWAP -> Icons.Filled.SwapHoriz
    ActivityKind.BUY -> Icons.Filled.ShoppingBag
    ActivityKind.SELL -> Icons.Filled.Sell
    ActivityKind.STAKE -> Icons.Filled.Savings
    ActivityKind.OTHER -> if (failed) Icons.Filled.ErrorOutline else Icons.Filled.Apps
}

private fun dayLabel(ctx: Context, t: Long?): String {
    if (t == null) return ctx.getString(R.string.date_unknown)
    val d = Instant.ofEpochSecond(t).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> ctx.getString(R.string.today)
        today.minusDays(1) -> ctx.getString(R.string.yesterday)
        else -> d.format(DateTimeFormatter.ofPattern(ctx.getString(R.string.day_pattern), Locale.getDefault())).replaceFirstChar { it.uppercase() }
    }
}

private fun time(t: Long?): String = t?.let {
    Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
} ?: ""

/** Today's dollar value of the asset that moved: an estimate, said as such. */
private fun WalletModel.approxUsd(l: ActivityLine): Double? {
    val mint = l.mint ?: return null
    val h = snapshot?.holdings?.firstOrNull { it.mint == mint && (it.counted || it.isSol) } ?: return null
    return h.priceUsd?.let { it * l.quantity }
}

/** "12 operations · Dec 2 to Dec 9": the span the list covers, read before scrolling. */
private fun rangeLabel(ctx: Context, lines: List<ActivityLine>): String? {
    val days = lines.mapNotNull { it.blockTime }.map { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    if (days.isEmpty()) return null
    val f = DateTimeFormatter.ofPattern(ctx.getString(R.string.range_day_pattern), Locale.getDefault())
    val count = if (lines.size == 1) ctx.getString(R.string.ops_one) else ctx.getString(R.string.ops_many, lines.size)
    val from = days.min()
    val to = days.max()
    return if (from == to) ctx.getString(R.string.range_single, count, from.format(f))
    else ctx.getString(R.string.range_span, count, from.format(f), to.format(f))
}

@Composable
fun ActivityScreen(model: WalletModel) {
    val ctx = LocalContext.current
    LocalConfiguration.current
    ScreenColumn {
        Header(stringResource(R.string.tab_activity))
        rangeLabel(ctx, model.activity)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        model.activityError?.let { ErrorBox(it, onRetry = { model.refreshActivity() }) }
        if (model.activity.isEmpty()) {
            if (model.activityLoading) Busy(stringResource(R.string.act_reading))
            else if (model.activityError == null) Text(stringResource(R.string.act_empty), style = MaterialTheme.typography.bodyLarge)
        }
        if (model.activityLoading && model.activity.isNotEmpty()) Busy(stringResource(R.string.act_updating))
        model.activity.groupBy { dayLabel(ctx, it.blockTime) }.forEach { (day, lines) ->
            SectionTitle(day, modifier = Modifier.padding(top = 6.dp))
            Panel {
                lines.forEachIndexed { i, l ->
                    if (i > 0) PanelDivider(inset = 70.dp)
                    ActivityRow(model, l)
                }
            }
        }
        // Older history, 15 transactions at a time, back to the wallet's very first one. The demo has no more.
        if (model.activity.isNotEmpty() && !model.demo) {
            val olderError = model.olderError
            when {
                model.olderLoading -> Busy(stringResource(R.string.act_older_loading))
                olderError != null -> ErrorBox(olderError, onRetry = { model.loadOlderActivity() })
                model.activityMore -> SecondaryButton(stringResource(R.string.act_older), onClick = { model.loadOlderActivity() })
                else -> InfoLine(stringResource(R.string.act_history_start))
            }
        }
        if (model.activity.isNotEmpty()) {
            Text(
                stringResource(R.string.act_usd_estimate),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CoinGeckoCredit()
            SecondaryButton(stringResource(R.string.refresh), onClick = { model.refreshActivity() })
        }
    }
}

@Composable
private fun ActivityRow(model: WalletModel, l: ActivityLine) {
    val x = LocalExtra.current
    val usd = model.approxUsd(l)
    val dust = l.kind == ActivityKind.RECEIVED && l.counterparty != null && l.counterparty !in model.knownNames() && (usd ?: 0.0) < 0.01
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.act_see_detail)) { model.open(Route.Tx(l.signature)) }
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
            Icon(l.icon(), contentDescription = null, modifier = Modifier.size(24.dp), tint = if (l.failed) x.negative else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(l.title.text(), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (usd != null && usd >= 0.01) {
                    Spacer(Modifier.width(12.dp))
                    // A swap changes one asset for another: its value gets no sign and no green.
                    val swap = l.kind == ActivityKind.SWAP
                    Text(
                        (if (swap) "" else if (l.positive) "+" else "−") + Fmt.usd(usd), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        color = if (l.positive && !swap) x.positive else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(time(l.blockTime), if (l.failed) stringResource(R.string.act_failed_short) else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = if (l.failed) x.negative else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    l.amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                )
            }
            if (dust) Text(stringResource(R.string.act_dust), style = MaterialTheme.typography.bodyMedium, color = x.warn)
        }
    }
}

@Composable
fun TxScreen(model: WalletModel, signature: String) {
    val l = model.activity.firstOrNull { it.signature == signature }
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    val contactAdded = stringResource(R.string.act_contact_added)
    val idLabel = stringResource(R.string.act_id_label)
    ScreenColumn {
        Header(stringResource(R.string.act_detail), onBack = { model.back() })
        if (l == null) {
            Text(stringResource(R.string.act_gone), style = MaterialTheme.typography.bodyLarge)
            return@ScreenColumn
        }
        Text(l.title.text(), style = MaterialTheme.typography.headlineSmall)
        val usd = model.approxUsd(l)
        Card {
            Fact(stringResource(R.string.act_status), stringResource(if (l.failed) R.string.act_status_failed else R.string.act_status_ok))
            l.blockTime?.let { Fact(stringResource(R.string.act_date), stringResource(R.string.act_date_at, dayLabel(ctx, it), time(it))) }
            if (l.amount.isNotEmpty()) Fact(stringResource(R.string.act_amount), l.amount + (usd?.let { "\n" + stringResource(R.string.act_amount_today, Fmt.usd(it)) } ?: ""))
            Fact(stringResource(R.string.act_fee), Fmt.token(l.feeLamports / 1e9, "SOL"))
        }
        l.counterparty?.let { who ->
            val known = model.knownNames()[who]
            Card {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(
                        stringResource(if (l.kind == ActivityKind.RECEIVED) R.string.act_sent_by else R.string.act_recipient).uppercase(uiLocale()),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    known?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    Text(Fmt.grouped(who), style = mono(MaterialTheme.typography.bodyLarge), color = if (known != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
                if (model.contacts.none { it.address == who } && l.kind != ActivityKind.RECEIVED) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(30) }, label = { Text(stringResource(R.string.act_contact_name)) },
                        singleLine = true, shape = Shape, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(stringResource(R.string.act_add_contact), icon = Icons.Filled.PersonAdd, enabled = name.isNotBlank(), onClick = {
                        model.saveContact(name, who)
                        Toast.makeText(ctx, contactAdded, Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }
        Card {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.act_id).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(signature, style = mono(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            SecondaryButton(stringResource(R.string.act_copy_id), icon = Icons.Filled.ContentCopy, onClick = { copy(ctx, idLabel, signature) })
            Spacer(Modifier.height(8.dp))
            // Demo operations are made up: Solscan would only answer "not found".
            if (model.demo) InfoLine(stringResource(R.string.demo_no_solscan))
            else SecondaryButton(stringResource(R.string.act_solscan), icon = Icons.Filled.OpenInNew, onClick = { ctx.openUrl("https://solscan.io/tx/$signature") })
        }
    }
}

fun copy(ctx: Context, label: String, text: String) {
    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
}
