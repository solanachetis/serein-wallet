package app.serein.wallet.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import app.serein.wallet.core.ActivityTitle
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
import app.serein.wallet.SereinApp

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
        else -> d.format(DateTimeFormatter.ofPattern(ctx.getString(R.string.day_pattern), SereinApp.LOCALE)).replaceFirstChar { it.uppercase() }
    }
}

private fun time(t: Long?): String = t?.let {
    Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", SereinApp.LOCALE))
} ?: ""

/** Today's dollar value of the asset that moved: an estimate, said as such. */
internal fun WalletModel.approxUsd(l: ActivityLine): Double? {
    val mint = l.mint ?: return null
    val h = snapshot?.holdings?.firstOrNull { it.mint == mint && (it.counted || it.isSol) } ?: return null
    return h.priceUsd?.let { it * l.quantity }
}

/** "12 operations · Dec 2 to Dec 9": the span the list covers, read before scrolling. */
private fun rangeLabel(ctx: Context, lines: List<ActivityLine>): String? {
    val days = lines.mapNotNull { it.blockTime }.map { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    if (days.isEmpty()) return null
    val f = DateTimeFormatter.ofPattern(ctx.getString(R.string.range_day_pattern), SereinApp.LOCALE)
    val count = if (lines.size == 1) ctx.getString(R.string.ops_one) else ctx.getString(R.string.ops_many, lines.size)
    val from = days.min()
    val to = days.max()
    return if (from == to) ctx.getString(R.string.range_single, count, from.format(f))
    else ctx.getString(R.string.range_span, count, from.format(f), to.format(f))
}

/** The quick filters over the list. */
private enum class ActFilter(@androidx.annotation.StringRes val label: Int) {
    ALL(R.string.act_f_all), IN(R.string.act_f_in), OUT(R.string.act_f_out), SWAPS(R.string.act_f_swaps);

    fun keeps(l: ActivityLine): Boolean = when (this) {
        ALL -> true
        IN -> l.kind == ActivityKind.RECEIVED
        OUT -> l.kind == ActivityKind.SENT
        SWAPS -> l.kind == ActivityKind.SWAP || l.kind == ActivityKind.BUY || l.kind == ActivityKind.SELL
    }
}

/** A tiny transfer from an unknown address: often there to slip a lookalike address into the history. */
private fun WalletModel.isDust(l: ActivityLine, known: Map<String, String>): Boolean {
    if (l.kind != ActivityKind.RECEIVED || l.counterparty == null || l.counterparty in known) return false
    return (approxUsd(l) ?: 0.0) < 0.01
}

/** A short title: the amount is already on the line under it. */
private fun ActivityLine.shortTitle(): app.serein.wallet.core.Txt = when {
    titleKey == ActivityTitle.SENT_TO && titleArgs.size >= 2 -> app.serein.wallet.core.Txt(R.string.act_short_sent_to, titleArgs[1])
    titleKey == ActivityTitle.RECEIVED_FROM && titleArgs.size >= 2 -> app.serein.wallet.core.Txt(R.string.act_short_received_from, titleArgs[1])
    titleKey == ActivityTitle.SENT -> app.serein.wallet.core.Txt(R.string.act_short_sent)
    titleKey == ActivityTitle.RECEIVED -> app.serein.wallet.core.Txt(R.string.act_short_received)
    else -> title
}

@Composable
fun ActivityScreen(model: WalletModel) {
    val ctx = LocalContext.current
    LocalConfiguration.current
    var filter by remember { mutableStateOf(ActFilter.ALL) }
    var showDust by remember { mutableStateOf(false) }
    val known = remember(model.contacts, model.demo) { model.knownNames() }
    // Pulling the list down reads the history again.
    PullToRefreshBox(isRefreshing = model.activityLoading && model.activity.isNotEmpty(), onRefresh = { model.refreshActivity() }) {
        ScreenColumn {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Header(stringResource(R.string.tab_activity)) }
                // Also at the top: no need to scroll under the whole list to read it again.
                IconButton(onClick = { model.refreshActivity() }, enabled = !model.activityLoading, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh), modifier = Modifier.size(26.dp))
                }
            }
            rangeLabel(ctx, model.activity)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            model.activityError?.let { ErrorBox(it, onRetry = { model.refreshActivity() }) }
            if (model.activity.isEmpty()) {
                if (model.activityLoading) Busy(stringResource(R.string.act_reading))
                else if (model.activityError == null) Text(stringResource(R.string.act_empty), style = MaterialTheme.typography.bodyLarge)
            }
            if (model.activityLoading && model.activity.isNotEmpty()) Busy(stringResource(R.string.act_updating))
            val (dust, clean) = model.activity.partition { model.isDust(it, known) }
            if (model.activity.isNotEmpty()) {
                MonthCard(model, clean)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActFilter.entries.forEach { f -> Choice(stringResource(f.label), selected = filter == f, onClick = { filter = f }) }
                }
            }
            val shown = clean.filter { filter.keeps(it) }
            if (model.activity.isNotEmpty() && shown.isEmpty()) {
                Text(stringResource(R.string.act_f_none), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            shown.groupBy { dayLabel(ctx, it.blockTime) }.forEach { (day, lines) ->
                SectionTitle(day, modifier = Modifier.padding(top = 6.dp))
                Panel {
                    lines.forEachIndexed { i, l ->
                        if (i > 0) PanelDivider(inset = 70.dp)
                        ActivityRow(model, l)
                    }
                }
            }
            // Tiny transfers from unknown addresses: kept out of the list, folded in one warning line.
            if (dust.isNotEmpty() && (filter == ActFilter.ALL || filter == ActFilter.IN)) {
                val x = LocalExtra.current
                Row(
                    Modifier.fillMaxWidth().clip(Shape).border(1.dp, x.warn.copy(alpha = 0.5f), Shape).background(x.warn.copy(alpha = 0.08f))
                        .clickable(onClickLabel = stringResource(if (showDust) R.string.assets_hide else R.string.assets_show)) { showDust = !showDust }
                        .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = x.warn, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (dust.size == 1) stringResource(R.string.act_dust_one) else stringResource(R.string.act_dust_many, dust.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(stringResource(R.string.act_dust_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Plain, not yellow: nothing here invites to open the traps.
                    Text(stringResource(if (showDust) R.string.assets_hide else R.string.assets_show).uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                }
                if (showDust) Panel {
                    dust.forEachIndexed { i, l ->
                        if (i > 0) PanelDivider(inset = 70.dp)
                        ActivityRow(model, l, dust = true)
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
            }
        }
    }
}

/** This month in three figures: received, sent and network fees, in today's dollars. */
@Composable
private fun MonthCard(model: WalletModel, lines: List<ActivityLine>) {
    val x = LocalExtra.current
    val zone = ZoneId.systemDefault()
    val now = LocalDate.now()
    val month = lines.filter { l ->
        !l.failed && l.blockTime?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate().let { d -> d.year == now.year && d.month == now.month } } == true
    }
    val received = month.filter { it.kind == ActivityKind.RECEIVED }.sumOf { model.approxUsd(it) ?: 0.0 }
    val sent = month.filter { it.kind == ActivityKind.SENT }.sumOf { model.approxUsd(it) ?: 0.0 }
    // The fee is paid by whoever signs: not counted on what others sent to this wallet.
    val solPrice = model.snapshot?.holding(app.serein.wallet.core.Programs.WSOL_MINT)?.priceUsd
    val fees = solPrice?.let { p -> month.filter { it.kind != ActivityKind.RECEIVED }.sumOf { it.feeLamports / 1e9 } * p }
    // The list may not reach the first day of the month yet: then the figures cover what is listed.
    val oldest = model.activity.mapNotNull { it.blockTime }.minOrNull()?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() }
    val partial = !model.demo && model.activityMore && oldest != null && oldest.year == now.year && oldest.month == now.month && oldest.dayOfMonth > 1
    val monthName = now.format(DateTimeFormatter.ofPattern("LLLL", uiLocale()))
    Card {
        Text(stringResource(R.string.act_month, monthName).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Street mode or the eye: amounts hidden here too.
            val m = model.masked
            MonthFigure(if (m) MASK_USD else "+" + Fmt.usd(received), stringResource(R.string.act_month_in), x.positive, Modifier.weight(1f))
            MonthFigure(if (m) MASK_USD else "−" + Fmt.usd(sent), stringResource(R.string.act_month_out), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            MonthFigure(if (m) MASK_USD else fees?.let { Fmt.usd(it) } ?: "—", stringResource(R.string.act_month_fees), MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
        }
        if (partial) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.act_month_partial), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MonthFigure(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        FitText(value, MaterialTheme.typography.headlineSmall.copy(color = color), min = 14.sp)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ActivityRow(model: WalletModel, l: ActivityLine, dust: Boolean = false) {
    val x = LocalExtra.current
    val usd = model.approxUsd(l)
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
            Text(l.shortTitle().text(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    time(l.blockTime).takeIf { it.isNotEmpty() },
                    l.amount.trimStart('+', '−', '-').takeIf { it.isNotEmpty() }?.let { if (model.masked) MASK else it },
                    if (l.failed) stringResource(R.string.act_failed_short) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = if (l.failed) x.negative else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (dust) Text(stringResource(R.string.act_dust), style = MaterialTheme.typography.bodyMedium, color = x.warn)
        }
        Spacer(Modifier.width(12.dp))
        // A swap changes one asset for another: its value gets no sign and no green.
        val swap = l.kind == ActivityKind.SWAP
        val sign = if (swap) "" else if (l.positive) "+" else "−"
        Text(
            when {
                model.masked -> MASK_USD
                usd != null && usd >= 0.01 -> sign + Fmt.usd(usd)
                else -> l.amount.ifEmpty { "—" }
            },
            style = MaterialTheme.typography.titleMedium, maxLines = 1,
            color = if (l.positive && !swap) x.positive else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** What kind of operation, in one word, over the amount. */
private fun ActivityLine.kindLabel(): Int = when (kind) {
    ActivityKind.SENT -> R.string.act_short_sent
    ActivityKind.RECEIVED -> R.string.act_short_received
    ActivityKind.SWAP -> R.string.act_kind_swap
    ActivityKind.BUY -> R.string.act_kind_buy
    ActivityKind.SELL -> R.string.act_kind_sell
    ActivityKind.STAKE -> R.string.act_kind_stake
    ActivityKind.OTHER -> R.string.act_kind_other
}

/** One operation, laid out like the receipt after a send or a swap: status, amount, other side, details. */
@Composable
fun TxScreen(model: WalletModel, signature: String) {
    val l = model.activity.firstOrNull { it.signature == signature }
    val ctx = LocalContext.current
    val x = LocalExtra.current
    var name by remember { mutableStateOf("") }
    val contactAdded = stringResource(R.string.act_contact_added)
    val idLabel = stringResource(R.string.act_id_label)
    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Header(stringResource(R.string.act_detail), onBack = { model.back() }) }
            if (l != null) {
                val tone = if (l.failed) x.negative else x.positive
                Text(
                    stringResource(if (l.failed) R.string.act_failed_short else R.string.act_status_ok).uppercase(uiLocale()),
                    style = MaterialTheme.typography.labelMedium, color = tone,
                    modifier = Modifier.clip(Shape).border(1.dp, tone, Shape).background(tone.copy(alpha = 0.10f)).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        if (l == null) {
            Text(stringResource(R.string.act_gone), style = MaterialTheme.typography.bodyLarge)
            return@ScreenColumn
        }
        val usd = model.approxUsd(l)
        val m = model.masked
        val tone = if (l.failed) x.negative else x.positive

        // What happened, centred: the kind, the amount, its value today, when.
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(60.dp).clip(Shape).background(tone.copy(alpha = 0.14f)).border(1.5.dp, tone, Shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(l.icon(), contentDescription = null, tint = tone, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(l.kindLabel()).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            if (l.amount.isNotEmpty()) {
                // A swap changes one asset for another: no green, like in the list.
                val green = l.positive && l.kind != ActivityKind.SWAP && !l.failed
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (green) x.positive else MaterialTheme.colorScheme.onSurface) {
                    FitText(if (m) MASK else l.amount, MaterialTheme.typography.displaySmall, min = 22.sp)
                }
                if (usd != null && !m) Text(stringResource(R.string.act_amount_today, Fmt.usd(usd)), style = MaterialTheme.typography.titleSmall)
            } else {
                Text(l.title.text(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            l.blockTime?.let {
                Spacer(Modifier.height(2.dp))
                Text(stringResource(R.string.act_date_at, dayLabel(ctx, it), time(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // The other side: the whole address, grouped by 4, upright.
        l.counterparty?.let { who ->
            val known = model.knownNames()[who]
            Card {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(
                        stringResource(if (l.kind == ActivityKind.RECEIVED) R.string.act_sent_by else R.string.act_recipient).uppercase(uiLocale()),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    known?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        Fmt.grouped(who), style = mono(MaterialTheme.typography.bodyLarge),
                        modifier = Modifier.fillMaxWidth().clip(Shape).background(x.cardHigh).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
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

        // The details, quiet: status, date, fee, receipt.
        Column(Modifier.fillMaxWidth().clip(Shape).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.act_status), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Box(Modifier.size(8.dp).clip(CircleShape).background(tone))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (l.failed) R.string.act_failed_short else R.string.act_status_ok), style = MaterialTheme.typography.titleSmall, color = tone)
            }
            if (l.failed) Text(stringResource(R.string.act_status_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            l.blockTime?.let { Fact(stringResource(R.string.act_date), stringResource(R.string.act_date_at, dayLabel(ctx, it), time(it))) }
            val sol = l.feeLamports / 1e9
            val solPrice = model.snapshot?.holding(app.serein.wallet.core.Programs.WSOL_MINT)?.priceUsd
            val feeUsd = solPrice?.let { sol * it }
            Fact(
                stringResource(R.string.act_fee),
                when {
                    feeUsd == null -> Fmt.token(sol, "SOL")
                    feeUsd < 0.01 -> "< ${Fmt.usd(0.01)} (${Fmt.token(sol, "SOL")})"
                    else -> "${Fmt.usd(feeUsd)} (${Fmt.token(sol, "SOL")})"
                },
            )
            HorizontalDivider(color = x.line)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.swd_receipt, Fmt.short(signature)), style = mono(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                SmallAction(stringResource(R.string.swd_copy), Icons.Filled.ContentCopy, MaterialTheme.colorScheme.onSurface) { copy(ctx, idLabel, signature) }
                // Demo operations are made up: Solscan would only answer "not found".
                if (!model.demo) SmallAction("Solscan", Icons.Filled.OpenInNew, x.accentText) { ctx.openUrl("https://solscan.io/tx/$signature") }
            }
            if (model.demo) InfoLine(stringResource(R.string.demo_no_solscan))
        }
        Text(stringResource(R.string.act_usd_estimate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CoinGeckoCredit()
    }
}

fun copy(ctx: Context, label: String, text: String) {
    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
}
