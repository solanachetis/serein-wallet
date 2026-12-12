package app.serein.wallet.ui

import androidx.compose.ui.semantics.heading

import app.serein.wallet.core.TokenSafety

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Messages
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.TokenWhy
import app.serein.wallet.core.UserMessage
import app.serein.wallet.data.Holding
import app.serein.wallet.data.Priced
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AssetsScreen(model: WalletModel) {
    val snap = model.snapshot
    ScreenColumn {
        Header(stringResource(R.string.tab_assets))
        if (snap == null) {
            if (model.loading) Busy(stringResource(R.string.home_reading))
            model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }
            return@ScreenColumn
        }
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.assets_total).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FitText(Fmt.usd(snap.totalUsd), MaterialTheme.typography.displayMedium, min = 32.sp)
            StaleNote(snap.pricesAt)
        }
        model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }
        val (main, risky) = snap.holdings.partition { it.counted || it.isSol }
        HoldingPanel(main, model.reported) { model.open(Route.Token(it.key)) }
        if (risky.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp)) {
                SectionTitle(stringResource(R.string.assets_excluded))
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.assets_excluded_why),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HoldingPanel(risky, model.reported) { model.open(Route.Token(it.key)) }
        }
        Text(stringResource(R.string.assets_tap_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CoinGeckoCredit()
    }
}

@Composable
private fun HoldingPanel(list: List<Holding>, reported: Set<String>, onOpen: (Holding) -> Unit) {
    if (list.isEmpty()) return
    Panel {
        list.forEachIndexed { i, h ->
            if (i > 0) PanelDivider(inset = 70.dp)
            HoldingRow(h, h.mint in reported) { onOpen(h) }
        }
    }
}

@Composable
private fun HoldingRow(h: Holding, reported: Boolean, onClick: () -> Unit) {
    val shown = h.counted || h.isSol
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.assets_see, h.name), onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(h.image, h.symbol, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Fmt.token(h.amount, h.symbol), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The label says why: the person's own report first, then a known scam, then a plain doubt.
            when {
                reported -> Text(stringResource(R.string.badge_reported), color = LocalExtra.current.negative, style = MaterialTheme.typography.labelMedium)
                h.verdict.why == TokenWhy.SCAM -> Text(stringResource(R.string.badge_scam), color = LocalExtra.current.negative, style = MaterialTheme.typography.labelMedium)
                h.verdict.trust == TokenTrust.SUSPICIOUS || h.verdict.trust == TokenTrust.BLOCKED ->
                    Text(stringResource(R.string.badge_suspicious), color = LocalExtra.current.negative, style = MaterialTheme.typography.labelMedium)
                h.verdict.trust == TokenTrust.UNVERIFIED -> Text(stringResource(R.string.badge_unknown), color = LocalExtra.current.warn, style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(h.valueUsd?.takeIf { shown }?.let { Fmt.usd(it) } ?: "—", style = MaterialTheme.typography.titleMedium)
            // No 24 h change known (CoinGecko has none for some tokens): nothing, rather than a dash that reads as "no value".
            if (shown && h.change24hPct != null) ChangeText(h.change24hPct, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun TokenScreen(model: WalletModel, key: String) {
    val h = model.snapshot?.holdings?.firstOrNull { it.key == key }
    ScreenColumn {
        Header(h?.name ?: stringResource(R.string.asset_default), onBack = { model.back() })
        if (h == null) {
            Text(stringResource(R.string.asset_gone), style = MaterialTheme.typography.bodyLarge)
            return@ScreenColumn
        }
        val usd = h.valueUsd?.takeIf { h.counted || h.isSol }
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            TokenLogo(h.image, h.symbol, 56.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                if (usd != null) {
                    FitText(Fmt.usd(usd), MaterialTheme.typography.displaySmall, min = 24.sp)
                    Text(Fmt.token(h.amount, h.symbol), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FitText(Fmt.token(h.amount, h.symbol), MaterialTheme.typography.headlineSmall, min = 20.sp)
                }
            }
        }
        // The title and the sentence under it say the same thing: a known scam, the person's own report, or a doubt.
        val reportedByMe = h.mint in model.reported
        if (h.verdict.trust != TokenTrust.KNOWN || reportedByMe) {
            val (title, why) = when {
                h.verdict.why == TokenWhy.SCAM -> Txt(R.string.badge_scam) to h.verdict.text()
                reportedByMe -> Txt(R.string.badge_reported) to Txt(R.string.safe_reported)
                h.verdict.trust == TokenTrust.UNVERIFIED -> Txt(R.string.chk_unknown_token) to h.verdict.text()
                else -> Txt(R.string.chk_suspicious) to h.verdict.text()
            }
            WarningBox(app.serein.wallet.core.Warning(app.serein.wallet.core.Severity.CAREFUL, title, why))
        }
        val coin = h.coinId
        val trusted = h.counted || h.isSol
        when {
            // Listed coins: CoinGecko's price across all markets. Other tokens: the line of their own trades on chain.
            coin != null && trusted -> PriceChartCard(model, "coin:$coin", h.priceUsd) { days ->
                if (model.demo) app.serein.wallet.demo.Demo.chart(coin, days) else model.app.market.chart(coin, days)
            }
            h.verdict.trust == TokenTrust.KNOWN || h.verdict.trust == TokenTrust.UNVERIFIED -> PriceChartCard(model, "mint:${h.mint}", h.priceUsd.takeIf { trusted }, onchain = true) { days ->
                if (model.demo) app.serein.wallet.demo.Demo.tokenChart(h.mint, days) else model.app.market.tokenChart(h.mint, days)
            }
            else -> InfoLine(stringResource(R.string.asset_no_chart))
        }
        if (!h.isSol) MarketCheckCard(model, h)

        if (!h.isSol && h.mint !in app.serein.wallet.core.TokenSafety.KNOWN) {
            val reported = h.mint in model.reported
            Column {
                SecondaryButton(
                    stringResource(if (reported) R.string.asset_unreport else R.string.asset_report),
                    onClick = { model.report(h.mint, !reported) },
                    icon = if (reported) Icons.Filled.Undo else Icons.Filled.Flag,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.asset_report_why),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!h.isSol) InfoLine(stringResource(R.string.asset_mint, Fmt.short(h.mint)))
        CoinGeckoCredit()
    }
}

/** [key] names what is charted; [load] fetches 1, 7 or 30 days of it (called off the main thread). */
@Composable
private fun PriceChartCard(model: WalletModel, key: String, price: Double?, onchain: Boolean = false, load: (Int) -> Priced<List<Pair<Long, Double>>>) {
    var days by remember { mutableStateOf(1) }
    var data by remember { mutableStateOf<Priced<List<Pair<Long, Double>>>?>(null) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(key, days, attempt, model.demo) {
        error = null
        try {
            data = withContext(Dispatchers.IO) { load(days) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Messages.of(e)
        }
    }
    Card {
        price?.let {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.asset_price).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FitText(Fmt.price(it), MaterialTheme.typography.displaySmall, min = 24.sp)
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to stringResource(R.string.range_24h), 7 to stringResource(R.string.range_7d), 30 to stringResource(R.string.range_30d)).forEach { (d, label) ->
                Choice(label, selected = days == d, onClick = { days = d })
            }
        }
        Spacer(Modifier.height(12.dp))
        val pts = data?.value
        when {
            error != null && pts == null -> ErrorBox(error!!, onRetry = { attempt++ })
            pts == null -> Busy(stringResource(R.string.chart_loading))
            pts.size < 2 -> Text(stringResource(R.string.chart_too_little), style = MaterialTheme.typography.bodyLarge)
            else -> {
                PriceChart(pts, days)
                data?.let { if (it.stale) StaleNote(it.cachedAt) }
            }
        }
        if (onchain) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.chart_onchain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * "Market check · CoinGecko Onchain": who trades the token, how much money is behind it, who holds it and who
 * controls it. Comes with the wallet's last refresh for unknown tokens; read when the screen opens otherwise.
 */
@Composable
private fun MarketCheckCard(model: WalletModel, h: Holding) {
    val wellKnown = h.mint in TokenSafety.KNOWN
    var check by remember(h.mint) { mutableStateOf(h.check) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(h.mint, attempt, model.demo) {
        val fresh = check?.let { System.currentTimeMillis() - it.checkedAt < TokenSafety.CHECK_MAX_AGE_MS } == true
        if (fresh && attempt == 0) return@LaunchedEffect
        error = null
        try {
            check = if (model.demo) app.serein.wallet.demo.Demo.check(h.mint) else withContext(Dispatchers.IO) { model.app.market.check(h.mint) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (check == null) error = Messages.of(e)
        }
    }
    val x = LocalExtra.current
    Card {
        Text(
            (stringResource(R.string.mc_title) + " · " + stringResource(R.string.mc_source)).uppercase(),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        val c = check
        when {
            c == null && error != null -> ErrorBox(error!!, onRetry = { attempt++ })
            c == null -> Busy(stringResource(R.string.mc_loading))
            // Not listed: the warning below already says so, in the same words.
            !c.listed -> Unit
            else -> {
                c.gtScore?.let { score ->
                    val tint = when {
                        score >= 60 -> x.positive
                        score >= TokenSafety.LOW_SCORE -> x.warn
                        else -> x.negative
                    }
                    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom) {
                        Text(score.toInt().toString(), style = MaterialTheme.typography.displaySmall, color = tint)
                        Text("/100", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.padding(bottom = 4.dp)) {
                            Text(stringResource(R.string.mc_score), style = MaterialTheme.typography.titleMedium)
                            if (c.verified) Text(stringResource(R.string.mc_verified), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                c.liquidityUsd?.let { Fact(stringResource(R.string.mc_liquidity), Fmt.usdShort(it)) }
                c.volume24hUsd?.let { Fact(stringResource(R.string.mc_volume), Fmt.usdShort(it)) }
                c.traders24h?.let { Fact(stringResource(R.string.mc_traders), Fmt.count(it)) }
                if (c.buys24h != null && c.sells24h != null) Fact(stringResource(R.string.mc_buys_sells), "${Fmt.count(c.buys24h)} · ${Fmt.count(c.sells24h)}")
                c.holders?.let { Fact(stringResource(R.string.mc_holders), Fmt.count(it)) }
                c.top10Pct?.let { Fact(stringResource(R.string.mc_top10_fact), Fmt.share(it)) }
                c.firstTradedAt?.let { Fact(stringResource(R.string.mc_first_trade), firstTradeText(it)) }
                c.mintAuthority?.let { Fact(stringResource(R.string.mc_supply), stringResource(if (it) R.string.mc_supply_open else R.string.mc_supply_fixed)) }
                c.freezeAuthority?.let { Fact(stringResource(R.string.mc_freeze_fact), stringResource(if (it) R.string.mc_freeze_yes else R.string.mc_freeze_no)) }
            }
        }
        if (c != null) {
            val warnings = TokenSafety.marketWarnings(c, wellKnown)
            Spacer(Modifier.height(10.dp))
            when {
                warnings.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { warnings.forEach { WarningBox(it) } }
                wellKnown -> InfoLine(stringResource(R.string.mc_well_known))
                else -> InfoLine(stringResource(R.string.mc_all_clear))
            }
        }
    }
}

/** When a token first traded: "5 h ago" if recent, "Jan 2026" if older. */
@Composable
internal fun firstTradeText(at: Long): String {
    val now = System.currentTimeMillis()
    return if (now - at < 60L * 86_400_000) Fmt.ago(at, now).text()
    else Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM yyyy", uiLocale()))
}

/** A plain line chart. Touch or slide a finger on it to read the price at that moment. */
@Composable
fun PriceChart(points: List<Pair<Long, Double>>, days: Int) {
    var touched by remember(points) { mutableStateOf<Int?>(null) }
    val first = points.first().second
    val last = points.last().second
    val up = last >= first
    val color = if (up) LocalExtra.current.positive else LocalExtra.current.negative
    val shown = touched?.let { points[it] } ?: points.last()
    val longPattern = stringResource(R.string.chart_time_pattern_long)
    val fmt = DateTimeFormatter.ofPattern(if (days == 1) "HH:mm" else longPattern, uiLocale())
    val change = (last - first) / first * 100

    Text(
        if (touched != null) "${Fmt.price(shown.second)} — ${Instant.ofEpochMilli(shown.first).atZone(ZoneId.systemDefault()).format(fmt)}"
        else stringResource(R.string.chart_period, Fmt.pct(change)),
        style = MaterialTheme.typography.bodyLarge,
        color = if (touched != null) MaterialTheme.colorScheme.onSurface else color,
    )
    Spacer(Modifier.height(6.dp))
    val min = points.minOf { it.second }
    val max = points.maxOf { it.second }
    val guide = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .pointerInput(points) {
                fun pick(x: Float) { touched = ((x / size.width) * (points.size - 1)).toInt().coerceIn(0, points.size - 1) }
                detectTapGestures(onPress = { pick(it.x); tryAwaitRelease(); touched = null })
            }
            .pointerInput(points) {
                detectDragGestures(
                    onDragStart = { touched = ((it.x / size.width) * (points.size - 1)).toInt().coerceIn(0, points.size - 1) },
                    onDragEnd = { touched = null },
                    onDragCancel = { touched = null },
                ) { change, _ -> touched = ((change.position.x / size.width) * (points.size - 1)).toInt().coerceIn(0, points.size - 1) }
            }
            .padding(vertical = 8.dp),
    ) {
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        fun pos(i: Int) = Offset(
            x = i.toFloat() / (points.size - 1) * size.width,
            y = (size.height - ((points[i].second - min) / span * size.height)).toFloat(),
        )
        val path = Path()
        points.indices.forEach { i -> val p = pos(i); if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
        touched?.let { i ->
            val p = pos(i)
            drawLine(guide, Offset(p.x, 0f), Offset(p.x, size.height), strokeWidth = 1.5.dp.toPx())
            drawCircle(color, radius = 7.dp.toPx(), center = p)
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.chart_low, Fmt.price(min)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.chart_high, Fmt.price(max)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
